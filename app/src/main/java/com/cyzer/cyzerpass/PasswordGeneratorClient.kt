package com.cyzer.cyzerpass

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Client for the versioned Cyzer Gen password-generation contract.
 *
 * Keep in sync with `GeneratePasswordContract` in the Cyzer Gen repository. Cyzer Pass verifies
 * that the activity answering [ACTION_GENERATE_PASSWORD] belongs to [GEN_PACKAGE] and is signed
 * with the Cyzer suite certificate before launching it. The generated password comes back only
 * through the activity result: it is never logged and Cyzer Pass never asks Gen to copy it to
 * the clipboard.
 */
object PasswordGeneratorClient {
    const val CONTRACT_VERSION = 1

    const val ACTION_GENERATE_PASSWORD = "com.cyzer.cyzergen.action.GENERATE_PASSWORD"
    const val EXTRA_CONTRACT_VERSION = "com.cyzer.cyzergen.extra.CONTRACT_VERSION"
    const val EXTRA_GENERATED_PASSWORD = "com.cyzer.cyzergen.extra.GENERATED_PASSWORD"
    const val EXTRA_ERROR = "com.cyzer.cyzergen.extra.ERROR"

    const val ERROR_UNSUPPORTED_VERSION = "unsupported_version"

    const val GEN_PACKAGE = "com.cyzer.cyzergen"

    /** SHA-256 of the Cyzer suite signing certificate (lower-case hex, no separators). */
    const val SUITE_CERT_SHA256 = "57ad4c6e22752ed499cf37d5adff8f066f900868aeeeff943ba234875fb20a5c"

    internal fun isSupportedResponseVersion(version: Int): Boolean = version == CONTRACT_VERSION

    /**
     * True when the official Cyzer Gen activity is installed and signed with the suite key.
     * Package visibility for [GEN_PACKAGE] is declared in the manifest's `<queries>` block.
     */
    fun isAvailable(context: Context): Boolean {
        val packageManager = context.packageManager
        val resolved = runCatching {
            packageManager.resolveActivity(
                Intent(ACTION_GENERATE_PASSWORD).setPackage(GEN_PACKAGE),
                PackageManager.MATCH_DEFAULT_ONLY
            )
        }.getOrNull() ?: return false
        if (resolved.activityInfo?.packageName != GEN_PACKAGE) return false
        val signerCertificates = runCatching {
            currentSignerCertificates(packageManager, GEN_PACKAGE)
        }.getOrNull() ?: return false
        return signerCertificates.any { sha256Hex(it) == SUITE_CERT_SHA256 }
    }

    fun requestIntent(): Intent =
        Intent(ACTION_GENERATE_PASSWORD)
            .setPackage(GEN_PACKAGE)
            .putExtra(EXTRA_CONTRACT_VERSION, CONTRACT_VERSION)

    /** Returns the generated password, or null for a cancellation or a malformed response. */
    fun extractPassword(resultCode: Int, data: Intent?): String? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        if (!isSupportedResponseVersion(data.getIntExtra(EXTRA_CONTRACT_VERSION, -1))) return null
        return data.getStringExtra(EXTRA_GENERATED_PASSWORD)?.takeIf { it.isNotEmpty() }
    }

    fun errorFor(data: Intent?): String? = data?.getStringExtra(EXTRA_ERROR)

    private fun currentSignerCertificates(
        packageManager: PackageManager,
        packageName: String
    ): List<ByteArray> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
    }
}

internal fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = "0123456789abcdef"
    val out = StringBuilder(digest.size * 2)
    for (byte in digest) {
        val value = byte.toInt() and 0xFF
        out.append(hex[value ushr 4]).append(hex[value and 0x0F])
    }
    return out.toString()
}
