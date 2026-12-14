package com.cyzer.cyzerpass

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex

/**
 * A single process-wide write gate for the vault file. The UI ViewModel, the
 * autofill service, and restore all write the same JSON blob; serializing them
 * prevents two coroutines from reading the same snapshot and losing an update.
 */
object VaultWriteLock {
    val mutex = Mutex()
}

/**
 * Emits after a non-ViewModel component (currently autofill) changes the
 * vault, so the open UI can reload instead of overwriting the new data with a
 * stale in-memory list.
 */
object VaultEvents {
    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes: SharedFlow<Unit> = _changes

    fun notifyChanged() {
        _changes.tryEmit(Unit)
    }
}
