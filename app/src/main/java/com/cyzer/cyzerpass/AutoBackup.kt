package com.cyzer.cyzerpass

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Schedules the optional daily encrypted backup into a user-picked SAF folder.
 *
 * Uses JobScheduler (part of the platform) instead of WorkManager so the app keeps its
 * minimal permission footprint: WorkManager's manifest adds WAKE_LOCK, ACCESS_NETWORK_STATE,
 * RECEIVE_BOOT_COMPLETED and FOREGROUND_SERVICE, none of which a local backup needs.
 * No network access either: the only destination is the tree URI the user granted.
 *
 * The job is not persisted across reboots (that would need RECEIVE_BOOT_COMPLETED);
 * [MyApp.onCreate] re-schedules it whenever the app is opened instead.
 */
object AutoBackupScheduler {
    private const val JOB_ID = 0x43505A33
    private const val INTERVAL_MILLIS = 24L * 60 * 60 * 1000L

    fun sync(context: Context) {
        val appContext = context.applicationContext
        val jobScheduler = runCatching { appContext.getSystemService(JobScheduler::class.java) }.getOrNull()
            ?: return
        val enabled = AppSettings.isAutoBackupEnabled(appContext) &&
            AppSettings.getAutoBackupUri(appContext) != null
        if (!enabled) {
            jobScheduler.cancel(JOB_ID)
            return
        }
        val component = ComponentName(appContext, AutoBackupJobService::class.java)
        val job = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(INTERVAL_MILLIS)
            .setRequiresCharging(true)
            .setRequiresBatteryNotLow(true)
            .setPersisted(false)
            .build()
        runCatching { jobScheduler.schedule(job) }
    }
}

class AutoBackupJobService : JobService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching { runAutoBackup(applicationContext) }.getOrDefault(false)
            mainHandler.post { jobFinished(params, !result) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}

/**
 * Writes one encrypted backup into the configured SAF folder and updates backup health.
 * Returns true on success, false when the backup could not be written.
 */
internal suspend fun runAutoBackup(context: Context): Boolean {
    val appContext = context.applicationContext
    if (!AppSettings.isAutoBackupEnabled(appContext)) return true
    val uriString = AppSettings.getAutoBackupUri(appContext) ?: return true

    val backup = withContext(Dispatchers.IO) {
        VaultWriteLock.mutex.withLock {
            runCatching { BackupManager.createBackup(appContext) }.getOrNull()
        }
    }
    if (backup == null) {
        AppSettings.setAutoBackupLastError(appContext, "unavailable")
        return false
    }
    return try {
        withContext(Dispatchers.IO) {
            writeToTree(appContext, Uri.parse(uriString), AppSettings.AUTO_BACKUP_FILE_NAME, backup)
        }
        AppSettings.setLastBackupAt(appContext)
        AppSettings.setAutoBackupLastError(appContext, null)
        true
    } catch (e: Exception) {
        AppSettings.setAutoBackupLastError(appContext, e.javaClass.simpleName)
        false
    }
}

/** Replaces (or creates) [fileName] inside the persisted SAF tree. */
private fun writeToTree(context: Context, treeUri: Uri, fileName: String, bytes: ByteArray) {
    val resolver = context.contentResolver
    val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
    val treeDocumentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)

    var existingId: String? = null
    resolver.query(
        childrenUri,
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        ),
        null,
        null,
        null
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            if (cursor.getString(1) == fileName) {
                existingId = cursor.getString(0)
                break
            }
        }
    }
    val documentUri = if (existingId != null) {
        DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId)
    } else {
        DocumentsContract.createDocument(resolver, treeDocumentUri, "application/octet-stream", fileName)
            ?: throw IllegalStateException("Could not create backup file")
    }
    resolver.openOutputStream(documentUri, "wt")?.use { out ->
        out.write(bytes)
        out.flush()
    } ?: throw IllegalStateException("Could not open backup file")
}
