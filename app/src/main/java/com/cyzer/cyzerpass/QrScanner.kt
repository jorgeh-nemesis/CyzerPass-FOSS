package com.cyzer.cyzerpass

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val SCANNER_TAG = "QrScanner"

/**
 * Full-screen QR scanner used to import TOTP setup codes. Camera2 + the ZXing core
 * decoder already shipped for QR sharing: no extra library, no Play Services, no
 * frame leaves the device. Preview frames are decoded on a background thread and
 * the first successful QR payload is handed back once.
 */
@Composable
fun QrScannerDialog(
    onDismiss: () -> Unit,
    onScanned: (String) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var denied by remember { mutableStateOf(false) }
    var handled by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        denied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (hasPermission) {
                CameraQrPreview(
                    modifier = Modifier.fillMaxSize(),
                    onDecoded = { value ->
                        if (!handled) {
                            handled = true
                            onScanned(value)
                        }
                    }
                )
                // Aiming frame.
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(240.dp)
                        .border(
                            width = 2.dp,
                            color = CyzerColors.Accent.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(24.dp)
                        )
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(
                            if (denied) R.string.qr_camera_permission_denied
                            else R.string.qr_camera_permission_needed
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    if (denied) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text(stringResource(R.string.qr_grant_camera))
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = stringResource(R.string.qr_scan_totp_title),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.qr_scan_totp_hint),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}

private class QrCameraController(private val context: Context) {
    private val handlerThread = HandlerThread("cyzer-qr-camera").apply { start() }
    private val handler = Handler(handlerThread.looper)
    private val released = AtomicBoolean(false)
    private val previewSize = AtomicReference<android.util.Size?>(null)
    private val decodeBusy = AtomicBoolean(false)
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null

    fun start(textureView: TextureView, onDecoded: (String) -> Unit) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        handler.post {
            try {
                if (released.get()) return@post
                val cameraId = manager.cameraIdList.firstOrNull { id ->
                    manager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                } ?: manager.cameraIdList.firstOrNull() ?: return@post

                val characteristics = manager.getCameraCharacteristics(cameraId)
                val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    ?: return@post
                val sizes = map.getOutputSizes(SurfaceTexture::class.java) ?: return@post
                val chosen = sizes.minByOrNull { s ->
                    kotlin.math.abs(s.width.toLong() * s.height - 1280L * 720L)
                } ?: return@post
                previewSize.set(chosen)
                textureView.surfaceTexture?.setDefaultBufferSize(chosen.width, chosen.height)

                val ir = ImageReader.newInstance(
                    chosen.width, chosen.height, ImageFormat.YUV_420_888, 2
                )
                imageReader = ir
                ir.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        if (decodeBusy.compareAndSet(false, true)) {
                            val text = decode(image)
                            if (text != null) {
                                Handler(context.mainLooper).post { onDecoded(text) }
                            }
                            decodeBusy.set(false)
                        }
                    } catch (e: Exception) {
                        Log.d(SCANNER_TAG, "Frame skipped: ${e.javaClass.simpleName}")
                        decodeBusy.set(false)
                    } finally {
                        runCatching { image.close() }
                    }
                }, handler)

                manager.openCamera(
                    cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            if (released.get()) {
                                camera.close()
                                return
                            }
                            device = camera
                            try {
                                val previewSurface = Surface(textureView.surfaceTexture)
                                val readerSurface = ir.surface
                                val request = camera.createCaptureRequest(
                                    CameraDevice.TEMPLATE_PREVIEW
                                ).apply {
                                    addTarget(previewSurface)
                                    addTarget(readerSurface)
                                    set(
                                        CaptureRequest.CONTROL_AF_MODE,
                                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                    )
                                }
                                camera.createCaptureSession(
                                    listOf(previewSurface, readerSurface),
                                    object : CameraCaptureSession.StateCallback() {
                                        override fun onConfigured(s: CameraCaptureSession) {
                                            if (released.get()) {
                                                s.close()
                                                return
                                            }
                                            session = s
                                            runCatching {
                                                s.setRepeatingRequest(request.build(), null, handler)
                                            }
                                        }

                                        override fun onConfigureFailed(s: CameraCaptureSession) {
                                            Log.d(SCANNER_TAG, "Capture session failed")
                                        }
                                    },
                                    handler
                                )
                            } catch (e: Exception) {
                                Log.d(SCANNER_TAG, "Camera start failed: ${e.javaClass.simpleName}")
                            }
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            Log.d(SCANNER_TAG, "Camera error $error")
                            camera.close()
                        }
                    },
                    handler
                )
            } catch (e: Exception) {
                Log.d(SCANNER_TAG, "Camera open failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun decode(image: android.media.Image): String? {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val data = ByteArray(width * height)
        val row = ByteArray(rowStride)
        buffer.rewind()
        for (r in 0 until height) {
            val pos = r * rowStride
            if (pos + rowStride > buffer.limit()) break
            buffer.position(pos)
            buffer.get(row, 0, rowStride)
            if (pixelStride == 1) {
                System.arraycopy(row, 0, data, r * width, width)
            } else {
                for (c in 0 until width) {
                    data[r * width + c] = row[c * pixelStride]
                }
            }
        }
        val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        val result = runCatching {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        }.getOrNull()
        reader.reset()
        return result?.text?.takeIf { it.isNotBlank() }
    }

    fun transform(textureView: TextureView, viewWidth: Int, viewHeight: Int) {
        val size = previewSize.get() ?: return
        val rotation = textureView.display?.rotation ?: Surface.ROTATION_0
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        // Buffer is sized in the sensor's natural (landscape) orientation.
        val bufferRect = RectF(0f, 0f, size.height.toFloat(), size.width.toFloat())
        val cx = viewRect.centerX()
        val cy = viewRect.centerY()
        when (rotation) {
            Surface.ROTATION_90, Surface.ROTATION_270 -> {
                bufferRect.offset(cx - bufferRect.centerX(), cy - bufferRect.centerY())
                matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
                val scale = maxOf(
                    viewHeight / size.height.toFloat(),
                    viewWidth / size.width.toFloat()
                )
                matrix.postScale(scale, scale, cx, cy)
                matrix.postRotate(90f * (rotation - 2), cx, cy)
            }
            Surface.ROTATION_180 -> matrix.postRotate(180f, cx, cy)
        }
        textureView.setTransform(matrix)
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        handler.post {
            runCatching { session?.close() }
            runCatching { device?.close() }
            runCatching { imageReader?.close() }
            session = null
            device = null
            imageReader = null
            handlerThread.quitSafely()
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CameraQrPreview(
    modifier: Modifier = Modifier,
    onDecoded: (String) -> Unit
) {
    val context = LocalContext.current
    val currentOnDecoded by rememberUpdatedState(onDecoded)
    val controller = remember { QrCameraController(context) }
    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        controller.start(this@apply, onDecoded = { currentOnDecoded(it) })
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) = Unit

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        controller.release()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
                addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
                    controller.transform(view as TextureView, right - left, bottom - top)
                }
            }
        }
    )
}
