package com.cyzer.cyzerpass

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Copies sensitive text (passwords, etc.) to the clipboard, marking it as sensitive on API 33+ so
 * the OS hides it in previews/suggestions, and wipes the clipboard after [clearAfterMillis] so a
 * copied credential doesn't linger for other apps to read.
 *
 * The timer runs in a process-wide scope rather than a screen scope, so it is not cancelled when
 * the vault locks or the screen leaves composition, and it holds only a SHA-256 digest of the
 * secret for the duration (never the plaintext).
 *
 * Android 10+ hides the clipboard contents from apps that are not in the foreground. When the
 * clipboard cannot be read, the app cannot tell whether it still holds the secret, so it clears
 * it anyway: leaving a credential behind is worse than losing a later copy. When the contents are
 * readable and differ from the secret, they are left alone.
 */
object ClipboardGuard {
    private const val DEFAULT_CLEAR_MILLIS = 45_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingClearJob: Job? = null

    fun copySensitive(
        context: Context,
        label: String,
        text: String,
        clearAfterMillis: Long = DEFAULT_CLEAR_MILLIS
    ) {
        if (text.isEmpty()) return
        val appContext = context.applicationContext
        val clipboard = appContext.getSystemService(ClipboardManager::class.java) ?: return

        val clipData = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clipData.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        pendingClearJob?.cancel()
        clipboard.setPrimaryClip(clipData)

        val digest = sha256(text)
        pendingClearJob = scope.launch {
            delay(clearAfterMillis)
            clearIfOwned(clipboard, digest)
        }
    }

    private fun clearIfOwned(clipboard: ClipboardManager, expectedDigest: ByteArray) {
        val clip = try {
            clipboard.primaryClip
        } catch (_: SecurityException) {
            null
        }
        val visible = clip != null && clip.itemCount > 0
        val currentText = if (visible) clip?.getItemAt(0)?.text?.toString() else null
        if (!shouldClear(visible, currentText, expectedDigest)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }

    /**
     * Decision rule, kept free of Android types so it can be unit-tested: an unreadable clipboard is
     * cleared, a readable one only when its text is exactly the secret that was copied.
     */
    internal fun shouldClear(clipVisible: Boolean, currentText: String?, expectedDigest: ByteArray): Boolean {
        if (!clipVisible) return true
        return currentText != null && MessageDigest.isEqual(sha256(currentText), expectedDigest)
    }

    internal fun sha256(text: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
}
