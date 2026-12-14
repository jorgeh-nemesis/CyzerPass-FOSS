package com.cyzer.cyzerpass

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Crash-safe writes for the vault and restore payload.
 *
 * Data is written to a sibling temp file, flushed to the filesystem, and then
 * atomically renamed over the target. The previous target is also copied to a
 * `.bak` file first (best effort) so a corrupt write never leaves the user with
 * no recoverable copy.
 */
object SecureFile {
    fun writeAtomic(target: File, data: ByteArray) {
        val directory = target.parentFile
            ?: throw IOException("File has no parent directory: ${target.name}")

        val temp = File(directory, "${target.name}.tmp")
        FileOutputStream(temp).use { output ->
            output.write(data)
            output.flush()
            output.fd.sync()
        }

        if (target.exists()) {
            runCatching {
                target.copyTo(File(directory, "${target.name}.bak"), overwrite = true)
            }
        }

        if (!temp.renameTo(target)) {
            // Some filesystems refuse rename-over-existing. Fall back to a
            // delete+rename, still before reporting success.
            val replaced = target.delete() && temp.renameTo(target)
            if (!replaced) {
                temp.delete()
                throw IOException("Could not atomically replace ${target.name}")
            }
        }
    }
}
