package com.cyzer.cyzerpass

import android.content.Context
import android.net.Uri
import androidx.core.content.edit

/** Idle timeout choices for automatic locking. A null millis value means never lock on idle. */
enum class AutoLockTimeout(val millis: Long?) {
    FIFTEEN_SECONDS(15_000L),
    THIRTY_SECONDS(30_000L),
    ONE_MINUTE(60_000L),
    FIVE_MINUTES(5 * 60_000L),
    FIFTEEN_MINUTES(15 * 60_000L),
    NEVER(null);

    companion object {
        fun fromKey(key: String?): AutoLockTimeout =
            entries.firstOrNull { it.name == key } ?: FIFTEEN_MINUTES
    }
}

enum class EntrySort {
    MANUAL,
    NAME_AZ,
    RECENTLY_USED,
    RECENTLY_EDITED;

    companion object {
        fun fromKey(key: String?): EntrySort =
            entries.firstOrNull { it.name == key } ?: MANUAL
    }
}

/**
 * Non-sensitive app preferences (auto-lock, sort order, backup schedule/health).
 * Vault secrets stay in SecurePrefs; nothing here is exported or backed up.
 */
object AppSettings {
    private const val PREFS_NAME = "cyzer_app_prefs"
    private const val KEY_AUTO_LOCK = "auto_lock_timeout"
    private const val KEY_LOCK_ON_SCREEN_OFF = "lock_on_screen_off"
    private const val KEY_SORT_MODE = "entry_sort"
    private const val KEY_LAST_BACKUP = "last_backup_at"
    private const val KEY_BACKUP_REMINDER = "backup_reminder_enabled"
    private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
    private const val KEY_AUTO_BACKUP_URI = "auto_backup_uri"
    private const val KEY_AUTO_BACKUP_LAST_ERROR = "auto_backup_last_error"

    const val BACKUP_REMINDER_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000L
    const val AUTO_BACKUP_FILE_NAME = "cyzerpass-auto-backup.enc"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAutoLockTimeout(context: Context): AutoLockTimeout =
        AutoLockTimeout.fromKey(prefs(context).getString(KEY_AUTO_LOCK, null))

    fun setAutoLockTimeout(context: Context, timeout: AutoLockTimeout) {
        prefs(context).edit { putString(KEY_AUTO_LOCK, timeout.name) }
    }

    fun isLockOnScreenOff(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOCK_ON_SCREEN_OFF, true)

    fun setLockOnScreenOff(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_LOCK_ON_SCREEN_OFF, enabled) }
    }

    fun getSortMode(context: Context): EntrySort =
        EntrySort.fromKey(prefs(context).getString(KEY_SORT_MODE, null))

    fun setSortMode(context: Context, sort: EntrySort) {
        prefs(context).edit { putString(KEY_SORT_MODE, sort.name) }
    }

    fun getLastBackupAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_BACKUP, 0L)

    fun setLastBackupAt(context: Context, at: Long = System.currentTimeMillis()) {
        prefs(context).edit { putLong(KEY_LAST_BACKUP, at) }
    }

    fun isBackupReminderEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BACKUP_REMINDER, false)

    fun setBackupReminderEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_BACKUP_REMINDER, enabled) }
    }

    fun isAutoBackupEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_BACKUP_ENABLED, false)

    fun setAutoBackupEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled) }
    }

    fun getAutoBackupUri(context: Context): String? =
        prefs(context).getString(KEY_AUTO_BACKUP_URI, null)?.takeIf { it.isNotBlank() }

    fun setAutoBackupUri(context: Context, uri: String?) {
        prefs(context).edit { putString(KEY_AUTO_BACKUP_URI, uri) }
    }

    fun getAutoBackupLastError(context: Context): String? =
        prefs(context).getString(KEY_AUTO_BACKUP_LAST_ERROR, null)

    fun setAutoBackupLastError(context: Context, error: String?) {
        prefs(context).edit { putString(KEY_AUTO_BACKUP_LAST_ERROR, error) }
    }

    /** True when a reminder is enabled and a backup is overdue (or has never happened). */
    fun isBackupOverdue(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (!isBackupReminderEnabled(context)) return false
        val last = getLastBackupAt(context)
        return last <= 0L || now - last >= BACKUP_REMINDER_AGE_MILLIS
    }

    /** How many days since the last backup, or null if there has never been one. */
    fun daysSinceLastBackup(context: Context, now: Long = System.currentTimeMillis()): Long? {
        val last = getLastBackupAt(context)
        if (last <= 0L) return null
        return ((now - last).coerceAtLeast(0L)) / (24 * 60 * 60 * 1000L)
    }

    /**
     * Human-readable folder name for a persisted SAF tree URI. SAF tree URIs look like
     * content://.../tree/primary%3ADownload, so prefer the document id segment after ':'.
     */
    fun backupFolderLabel(uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        val decoded = runCatching { Uri.decode(uriString) }.getOrDefault(uriString)
        val treePart = decoded.substringAfterLast("/tree/", decoded)
        val idPart = treePart.substringBefore('/')
        val afterColon = idPart.substringAfter(':', idPart)
        return afterColon.trim('/').ifBlank { idPart }.ifBlank { null }
    }
}
