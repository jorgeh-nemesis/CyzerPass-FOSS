package com.cyzer.cyzerpass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * App-wide vault lock trigger. Locks the vault after [IDLE_TIMEOUT_MILLIS] of
 * user inactivity, or immediately whenever the whole app (not just one
 * activity) is sent to the background. MainActivity forwards touch/key
 * events via [notifyUserInteraction]; MainViewModel observes [lockRequested]
 * and clears the in-memory encryption key when it fires.
 */
object AppLockManager : DefaultLifecycleObserver {
    // Default idle timeout. The user can change it in Settings (AppSettings).
    const val IDLE_TIMEOUT_MILLIS = 15 * 60 * 1000L

    // Document pickers (SAF) launch a separate activity, which would
    // otherwise background the app and lock the vault mid-flow. Suppression
    // is time-bounded so a forgotten picker can't keep the key alive forever.
    private const val PICKER_GRACE_MILLIS = 5 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob())
    private var idleJob: Job? = null

    @Volatile
    private var pickerGraceUntil = 0L

    private val _lockRequested = MutableStateFlow(false)
    val lockRequested: StateFlow<Boolean> = _lockRequested

    fun initialize(context: Context? = null) {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        if (context != null) registerScreenOffReceiver(context.applicationContext)
    }

    private fun registerScreenOffReceiver(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF &&
                    AppSettings.isLockOnScreenOff(ctx)
                ) {
                    lockNow()
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    /** Locks immediately, regardless of the idle timer (used by "Lock now"). */
    fun lockNow() {
        pickerGraceUntil = 0L
        idleJob?.cancel()
        requestLock()
    }

    override fun onStop(owner: LifecycleOwner) {
        // Fires once the last visible activity of the whole process has
        // stopped, i.e. the app truly left the foreground (not a rotation).
        if (System.currentTimeMillis() < pickerGraceUntil) {
            // An external picker is in front of us. pauseLocking() already
            // scheduled a hard lock at the end of the grace window, so leave
            // that job running instead of cancelling it here.
            return
        }
        idleJob?.cancel()
        // Screen-off also delivers onStop. Honour the user's "lock when screen turns off"
        // preference there; leaving the app in any other way still locks immediately.
        val screenOff = runCatching {
            val pm = MyApp.appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isInteractive.not()
        }.getOrDefault(false)
        if (screenOff && !AppSettings.isLockOnScreenOff(MyApp.appContext)) {
            return
        }
        requestLock()
    }

    override fun onStart(owner: LifecycleOwner) {
        resetIdleTimer()
    }

    fun notifyUserInteraction() {
        resetIdleTimer()
    }

    /** Call immediately before launching an external document picker. */
    fun pauseLocking() {
        pickerGraceUntil = System.currentTimeMillis() + PICKER_GRACE_MILLIS
        idleJob?.cancel()
        // Hard backstop: if the user never returns from the picker, lock at
        // the end of the grace window instead of keeping the key alive.
        idleJob = scope.launch {
            delay(PICKER_GRACE_MILLIS)
            if (System.currentTimeMillis() >= pickerGraceUntil) {
                requestLock()
            }
        }
    }

    /** Call when the picker returns or is cancelled. */
    fun resumeLocking() {
        pickerGraceUntil = 0L
        resetIdleTimer()
    }

    /** Called by the ViewModel once it has acted on a lock request. */
    fun acknowledgeLock() {
        _lockRequested.value = false
    }

    /** Called once the vault is unlocked again, to restart the idle countdown. */
    fun acknowledgeUnlock() {
        _lockRequested.value = false
        resetIdleTimer()
    }

    // Clear the cross-component key here, not only in the ViewModel. The
    // autofill service can be the only live consumer of VaultSession (when
    // AutofillUnlockActivity was used without MainActivity), and in that case
    // no ViewModel collector exists to react to lockRequested.
    private fun requestLock() {
        VaultSession.clear()
        _lockRequested.value = true
    }

    private fun resetIdleTimer() {
        idleJob?.cancel()
        val timeout = AppSettings.getAutoLockTimeout(MyApp.appContext).millis ?: return
        idleJob = scope.launch {
            delay(timeout)
            requestLock()
        }
    }
}
