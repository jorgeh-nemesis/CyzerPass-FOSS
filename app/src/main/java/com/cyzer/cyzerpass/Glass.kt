package com.cyzer.cyzerpass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * True only where the full glass treatment can be rendered properly: Android 12+ has
 * RenderEffect blur, so sheets/dialogs get a real blurred backdrop and the
 * translucent sheen. Older devices get the original flat solid surfaces instead of a
 * half-glass imitation.
 */
@Composable
fun rememberGlassEnabled(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Tracks how many glass sheets/dialogs are currently open so the activity root can blur
 * its own content behind them. This blurs inside our window with RenderEffect, which
 * works even on OEMs (MIUI, etc.) that ignore cross-window blur, and it is a no-op when
 * no glass surface is present.
 */
@Stable
class GlassBackdropController {
    var activeCount by mutableIntStateOf(0)
        private set

    fun acquire() {
        activeCount++
    }

    fun release() {
        activeCount = (activeCount - 1).coerceAtLeast(0)
    }
}

val LocalGlassBackdropController = staticCompositionLocalOf { GlassBackdropController() }

/**
 * Cyzer glass, distilled from cyzer-brand.css: a translucent dark fill, a 155-degree
 * white-to-black sheen and a hairline border with a faint top highlight.
 * Drawn in a single cached pass with no animated shaders. On Android 12+ the host
 * sheet/dialog draws over the blurred activity content (see [GlassWindowBackdrop]);
 * on older devices this falls back to the original flat solid surface.
 */
@Composable
fun Modifier.cyzerGlass(
    shape: Shape,
    base: Color = CyzerColors.GlassCardFill,
    borderWidth: Float = 1f,
): Modifier {
    if (!rememberGlassEnabled()) {
        return this.clip(shape).background(CyzerColors.SurfaceElevated)
    }
    return this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val border = borderWidth.dp.toPx()
            val sheen =
                Brush.linearGradient(
                    colors = listOf(Color(0x16FFFFFF), Color(0x04FFFFFF), Color(0x2E000000)),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            val line =
                Brush.linearGradient(
                    colors = listOf(Color(0x66FFFFFF), Color(0x1FFFFFFF), Color(0x12FFFFFF)),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            val borderPath = Path().apply { addOutline(outline) }
            onDrawBehind {
                drawOutline(outline, base)
                drawOutline(outline, sheen)
                drawPath(borderPath, line, style = Stroke(width = border))
                drawLine(
                    color = CyzerColors.GlassHighlight,
                    start = Offset(border * 2f, border),
                    end = Offset(size.width - border * 2f, border),
                    strokeWidth = border,
                )
            }
        }
}

/**
 * Quiet frosted panel for inline cards: translucent obsidian fill, faint vertical sheen,
 * hairline border and a short top-edge highlight. No blur pass is needed because it sits
 * over the ambient canvas, so it scrolls cheaply in lists. Mirrors Cyzer Gen's cards.
 */
@Composable
fun Modifier.cyzerFrostedPanel(
    shape: Shape,
    base: Color = CyzerColors.GlassPanelFill,
    borderWidth: Float = 1f,
): Modifier {
    val fill = if (rememberGlassEnabled()) base else CyzerColors.SurfaceElevated
    return this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val border = borderWidth.dp.toPx()
            val sheen =
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to CyzerColors.GlassPanelSheenTop,
                        0.45f to CyzerColors.GlassPanelSheenMid,
                        1f to CyzerColors.GlassPanelSheenBottom,
                    ),
                    startY = 0f,
                    endY = size.height,
                )
            val line =
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to CyzerColors.GlassPanelBorderTop,
                        0.5f to CyzerColors.GlassPanelBorderMid,
                        1f to CyzerColors.GlassPanelBorderBottom,
                    ),
                    startY = 0f,
                    endY = size.height,
                )
            val borderPath = Path().apply { addOutline(outline) }
            onDrawBehind {
                drawOutline(outline, fill)
                drawOutline(outline, sheen)
                drawPath(borderPath, line, style = Stroke(width = border))
                drawLine(
                    color = CyzerColors.GlassPanelTopEdge,
                    start = Offset(size.width * 0.18f, border),
                    end = Offset(size.width * 0.82f, border),
                    strokeWidth = border,
                )
            }
        }
}

/** Rounded-top sheet shape shared by the modal sheets. */
val CyzerSheetShape: Shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

/**
 * Static ambient backdrop: obsidian canvas with soft signal-green blooms. The blooms
 * are what the frosted panels diffuse/tint, so they sit low on the screen and along
 * the edges where cards can pick them up without ever competing with text.
 */
fun Modifier.cyzerAmbientBackground(): Modifier =
    drawWithCache {
        val topGlow =
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to CyzerColors.PanelBloomPrimary,
                    0.45f to CyzerColors.PanelBloomPrimarySoft,
                    1f to Color.Transparent,
                ),
                center = Offset(size.width * 0.14f, size.height * 0.10f),
                radius = size.width * 0.82f,
            )
        val lowerGlow =
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to CyzerColors.PanelBloomSecondary,
                    0.5f to CyzerColors.PanelBloomSecondarySoft,
                    1f to Color.Transparent,
                ),
                center = Offset(size.width * 0.88f, size.height * 0.82f),
                radius = size.width * 0.85f,
            )
        val bottomGlow =
            Brush.radialGradient(
                colors = listOf(CyzerColors.AmbientGlowSoft, Color.Transparent),
                center = Offset(size.width * 0.20f, size.height * 0.98f),
                radius = size.width * 0.72f,
            )
        onDrawBehind {
            drawRect(CyzerColors.Background)
            drawRect(topGlow)
            drawRect(lowerGlow)
            drawRect(bottomGlow)
        }
    }

/**
 * Lock-screen backdrop: the obsidian canvas with two soft signal blooms placed behind
 * the unlock card. Static gradients only; the blooms exist so the Haze blur on the
 * card has a visible, Apple-like frosted edge to diffuse.
 */
fun Modifier.cyzerLockAmbientBackground(): Modifier =
    drawWithCache {
        val topGlow =
            Brush.radialGradient(
                colors = listOf(CyzerColors.AmbientGlow, Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.02f),
                radius = size.width * 1.05f,
            )
        val bottomGlow =
            Brush.radialGradient(
                colors = listOf(CyzerColors.AmbientGlowSoft, Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.98f),
                radius = size.width * 0.8f,
            )
        val leftBloom =
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to CyzerColors.LockBloomPrimary,
                    0.45f to CyzerColors.LockBloomPrimarySoft,
                    1f to Color.Transparent,
                ),
                center = Offset(size.width * 0.16f, size.height * 0.32f),
                radius = size.width * 0.62f,
            )
        val rightBloom =
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to CyzerColors.LockBloomSecondary,
                    0.5f to CyzerColors.LockBloomSecondarySoft,
                    1f to Color.Transparent,
                ),
                center = Offset(size.width * 0.88f, size.height * 0.70f),
                radius = size.width * 0.58f,
            )
        onDrawBehind {
            drawRect(CyzerColors.Background)
            drawRect(topGlow)
            drawRect(bottomGlow)
            drawRect(leftBloom)
            drawRect(rightBloom)
        }
    }

/** Blur radius applied to the backdrop behind glass surfaces; mirrors the brand range. */
val GlassWindowBlurRadius = 28.dp

/**
 * Must be called from inside a sheet/dialog that uses the glass treatment. On Android
 * 12+ it asks the activity root to blur its content behind this window, which gives a
 * real backdrop blur that OEM window managers cannot strip. No-op on devices that get
 * the flat fallback.
 */
@Composable
fun GlassWindowBackdrop() {
    if (!rememberGlassEnabled()) return
    val controller = LocalGlassBackdropController.current
    DisposableEffect(controller) {
        controller.acquire()
        onDispose { controller.release() }
    }
}

/** Solid flat fill for sheets on devices without full glass support; blurred glass otherwise. */
@Composable
fun rememberGlassSheetFill(): Color =
    if (rememberGlassEnabled()) CyzerColors.GlassSheetFillBlurred else CyzerColors.SurfaceElevated

/** Solid flat fill for card-style dialogs on devices without full glass support. */
@Composable
fun rememberGlassCardFill(): Color =
    if (rememberGlassEnabled()) CyzerColors.GlassCardFillBlurred else CyzerColors.SurfaceElevated

/**
 * Overflow menu rendered with the same glass surface as the dialogs. The popup is its
 * own window, so [GlassWindowBackdrop] blurs the activity content behind it while it
 * is open; devices without full glass support get a flat solid menu.
 */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val fill = rememberGlassCardFill()
    val glass = rememberGlassEnabled()
    if (expanded && glass) GlassWindowBackdrop()
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.cyzerGlass(shape, fill),
        shape = shape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = if (glass) 10.dp else 4.dp,
        content = content
    )
}
