package com.cyzer.cyzerpass

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

enum class VaultError { LOAD_FAILED, SAVE_FAILED }

class MainViewModel : ViewModel() {
    private val repository = PasswordRepository(MyApp.appContext)
    private val gson = VaultSerialization.gson

    // Full, unfiltered vault contents. Exposed so the UI can compute the
    // original position of an entry for undo and so tag counts stay stable
    // regardless of the active search/filter.
    private val _entries = MutableStateFlow<List<PasswordEntry>>(emptyList())
    val allEntries: StateFlow<List<PasswordEntry>> = _entries

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _categoryFilter = MutableStateFlow<CategoryFilter>(CategoryFilter.All)
    val categoryFilter: StateFlow<CategoryFilter> = _categoryFilter

    private val _sortMode = MutableStateFlow(AppSettings.getSortMode(MyApp.appContext))
    val sortMode: StateFlow<EntrySort> = _sortMode

    val entries: StateFlow<List<PasswordEntry>> = combine(
        _entries, _searchQuery, _categoryFilter, _sortMode
    ) { entries, query, categoryFilter, sortMode ->
        EntryOrganization.sort(
            entries.filter { entry ->
                EntryOrganization.matchesQuery(entry, query) && categoryFilter.matches(entry)
            },
            sortMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSortMode(mode: EntrySort) {
        AppSettings.setSortMode(MyApp.appContext, mode)
        _sortMode.value = mode
    }

    /** Distinct custom tags with usage counts, most-used first. */
    val customTags: StateFlow<List<CustomTag>> = _entries.map { list ->
        val byKey = LinkedHashMap<String, Pair<String, Int>>()
        list.forEach { entry ->
            val label = entry.customLabel?.let(VaultTags::normalize)
                ?.takeIf { it.isNotEmpty() } ?: return@forEach
            val key = label.lowercase()
            val current = byKey[key]
            byKey[key] = (current?.first ?: label) to ((current?.second ?: 0) + 1)
        }
        byKey.values
            .map { CustomTag(label = it.first, count = it.second) }
            .sortedWith(compareByDescending<CustomTag> { it.count }.thenBy { it.label.lowercase() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCategoryFilter(filter: CategoryFilter) {
        _categoryFilter.value = filter
    }

    private val _vaultError = MutableStateFlow<VaultError?>(null)
    val vaultError: StateFlow<VaultError?> = _vaultError

    fun clearVaultError() {
        _vaultError.value = null
    }

    fun loadEntries() {
        viewModelScope.launch {
            when (val result = repository.loadEntries()) {
                is LoadResult.Success -> {
                    _entries.value = result.entries
                    _vaultError.value = null
                }
                is LoadResult.Failure -> {
                    // Do not stay "unlocked" with an empty list: the next save
                    // would overwrite a vault we failed to read. Lock and show
                    // the error on the lock screen instead.
                    lock()
                    _vaultError.value = VaultError.LOAD_FAILED
                }
            }
        }
    }

    fun addEntry(entry: PasswordEntry) {
        if (_isLocked.value) return
        val now = System.currentTimeMillis()
        persist { current ->
            current + entry.copy(updatedAt = now, lastUsedAt = 0L).copyWithCurrentSchema()
        }
    }

    /**
     * Undo support: re-insert a deleted entry at its previous position. The
     * position is clamped because the list may have changed in the meantime.
     */
    fun insertEntryAt(entry: PasswordEntry, index: Int) {
        if (_isLocked.value) return
        viewModelScope.launch {
            VaultWriteLock.mutex.withLock {
                val updated = _entries.value.toMutableList()
                val safeIndex = index.coerceIn(0, updated.size)
                updated.add(safeIndex, entry.copyWithCurrentSchema())
                saveAndPublish(updated)
            }
        }
    }

    fun updateEntry(updatedEntry: PasswordEntry) {
        if (_isLocked.value) return
        val now = System.currentTimeMillis()
        persist { current ->
            current.map { existing ->
                if (existing.id == updatedEntry.id) {
                    updatedEntry.copy(
                        passwordHistory = PasswordHistory.mergeForUpdate(existing, updatedEntry, now),
                        lastUsedAt = maxOf(existing.lastUsedAt, updatedEntry.lastUsedAt),
                        updatedAt = now,
                        schemaVersion = VaultSchema.CURRENT
                    )
                } else {
                    existing
                }
            }
        }
    }

    /** Records that a credential from this entry was copied or filled. */
    fun markUsed(entryId: Long) {
        if (_isLocked.value) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            VaultWriteLock.mutex.withLock {
                val current = _entries.value
                if (current.none { it.id == entryId }) return@withLock
                val updated = current.map { entry ->
                    if (entry.id == entryId) entry.copy(lastUsedAt = now) else entry
                }
                saveAndPublish(updated)
            }
        }
    }

    fun deleteEntry(entry: PasswordEntry) {
        if (_isLocked.value) return
        persist { current -> current.filter { it.id != entry.id } }
    }

    /** Adds imported entries (CSV) to the vault without touching existing ones. */
    fun importEntries(entries: List<PasswordEntry>) {
        if (_isLocked.value || entries.isEmpty()) return
        persist { current -> current + entries.map { it.copyWithCurrentSchema() } }
    }

    /**
     * Reorders by stable entry id. The UI can be filtered, so positional
     * indices from the visible list must never be applied to the full list.
     */
    fun moveEntry(fromId: Long, toId: Long) {
        if (_isLocked.value) return
        viewModelScope.launch {
            VaultWriteLock.mutex.withLock {
                val previous = _entries.value
                val currentList = previous.toMutableList()
                val fromIndex = currentList.indexOfFirst { it.id == fromId }
                val toIndex = currentList.indexOfFirst { it.id == toId }
                if (fromIndex < 0 || toIndex < 0 || fromIndex == toIndex) return@withLock

                Collections.swap(currentList, fromIndex, toIndex)
                // Applied optimistically so drag-reordering feels instant;
                // reverted below if the reordered list fails to persist.
                _entries.value = currentList
                when (repository.saveEntries(currentList)) {
                    is SaveResult.Success -> {}
                    is SaveResult.Failure -> {
                        _entries.value = previous
                        _vaultError.value = VaultError.SAVE_FAILED
                    }
                }
            }
        }
    }

    /** Rename a tag across every entry that uses it (case-insensitive). */
    fun renameTag(oldLabel: String, newLabel: String) {
        if (_isLocked.value) return
        val normalized = VaultTags.normalize(newLabel)
        if (!VaultTags.isValid(normalized)) return
        if (oldLabel.isBlank()) return

        persist { current ->
            current.map { entry ->
                if (entry.customLabel?.equals(oldLabel, ignoreCase = true) == true) {
                    entry.copy(customLabel = normalized)
                } else {
                    entry
                }
            }
        }
        if (_categoryFilter.value is CategoryFilter.Custom &&
            (_categoryFilter.value as CategoryFilter.Custom).label.equals(oldLabel, ignoreCase = true)
        ) {
            _categoryFilter.value = CategoryFilter.Custom(normalized)
        }
    }

    /**
     * Delete a tag. Affected entries keep their built-in category and simply
     * lose the tag; nothing is deleted from the vault.
     */
    fun deleteTag(label: String) {
        if (_isLocked.value) return
        if (label.isBlank()) return
        persist { current ->
            current.map { entry ->
                if (entry.customLabel?.equals(label, ignoreCase = true) == true) {
                    entry.copy(customLabel = null)
                } else {
                    entry
                }
            }
        }
        if (_categoryFilter.value is CategoryFilter.Custom &&
            (_categoryFilter.value as CategoryFilter.Custom).label.equals(label, ignoreCase = true)
        ) {
            _categoryFilter.value = CategoryFilter.All
        }
    }

    /** Applies [transform] to the current list and persists the result. */
    private fun persist(transform: (current: List<PasswordEntry>) -> List<PasswordEntry>) {
        viewModelScope.launch {
            VaultWriteLock.mutex.withLock {
                saveAndPublish(transform(_entries.value))
            }
        }
    }

    private suspend fun saveAndPublish(updated: List<PasswordEntry>) {
        when (repository.saveEntries(updated)) {
            is SaveResult.Success -> _entries.value = updated
            is SaveResult.Failure -> _vaultError.value = VaultError.SAVE_FAILED
        }
    }

    private fun PasswordEntry.copyWithCurrentSchema(): PasswordEntry =
        copy(schemaVersion = VaultSchema.CURRENT)

    private var _isLocked = MutableStateFlow(true)
    val isLocked: StateFlow<Boolean> = _isLocked

    init {
        viewModelScope.launch {
            AppLockManager.lockRequested.collect { requested ->
                if (requested) lock()
            }
        }
        viewModelScope.launch {
            VaultEvents.changes.collect {
                if (!_isLocked.value) loadEntries()
            }
        }
    }

    /** Wipes the in-memory key and entries and returns to the lock screen. */
    fun lock() {
        repository.clearEncryptionKey()
        VaultSession.clear()
        _entries.value = emptyList()
        _vaultError.value = null
        _isLocked.value = true
        AppLockManager.acknowledgeLock()
    }

    fun setEncryptionKey(key: javax.crypto.SecretKey) {
        repository.setEncryptionKey(key)
        VaultSession.setKey(key)
        _isLocked.value = false
        AppLockManager.acknowledgeUnlock()
        loadEntries()
    }

    fun getEncryptionKey(): javax.crypto.SecretKey? {
        // This is a bit insecure to expose but needed for biometric setup
        return repository.getEncryptionKey()
    }

    fun changeMasterPassword(
        context: Context,
        oldPassword: String,
        newPassword: String,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val newKey = VaultWriteLock.mutex.withLock {
                withContext(Dispatchers.IO) {
                    val oldChars = oldPassword.toCharArray()
                    val newChars = newPassword.toCharArray()
                    try {
                        // 1. Verify old password and get current encryption key.
                        val salt = SecurePrefs.getSalt(context) ?: return@withContext null
                        val storedVerifier = SecurePrefs.getVerifier(context) ?: return@withContext null
                        val oldIterations = SecurePrefs.getIterations(context)
                        val kdfVersion = SecurePrefs.getKdfVersion(context)

                        val oldKeys = CryptoManager.deriveKeysSuspending(oldChars, salt, oldIterations)
                        val verifierMatches = if (kdfVersion <= CryptoManager.KDF_VERSION_LEGACY) {
                            // Legacy vaults stored the AES key itself as the verifier.
                            oldKeys.encryptionKey.encoded.contentEquals(storedVerifier)
                        } else {
                            oldKeys.verifier.contentEquals(storedVerifier)
                        }
                        if (!verifierMatches) return@withContext null

                        // 2. Decrypt the current vault using the old key.
                        val encryptedFile = File(context.filesDir, VAULT_FILE_NAME)
                        val entries = if (encryptedFile.exists()) {
                            val encryptedData = encryptedFile.readBytes()
                            val decryptedJson = CryptoManager.decrypt(
                                encryptedData, oldKeys.encryptionKey
                            ).toString(Charsets.UTF_8)
                            val type = object : TypeToken<List<PasswordEntry>>() {}.type
                            VaultSchema.migrate(
                                gson.fromJson<List<PasswordEntry>>(decryptedJson, type) ?: emptyList()
                            )
                        } else {
                            emptyList()
                        }

                        // 3. Generate new salt and derive new keys (upgrading to current work factor).
                        val newSalt = CryptoManager.generateSalt()
                        val newKeys = CryptoManager.deriveKeysSuspending(
                            newChars, newSalt, CryptoManager.ITERATIONS
                        )

                        // 4. Re-encrypt and atomically replace the vault.
                        val json = gson.toJson(entries)
                        val newEncrypted = CryptoManager.encrypt(
                            json.toByteArray(Charsets.UTF_8), newKeys.encryptionKey
                        )
                        SecureFile.writeAtomic(encryptedFile, newEncrypted)

                        // 5. Save the new salt/iteration count/verifier.
                        SecurePrefs.saveSalt(context, newSalt)
                        SecurePrefs.saveIterations(context, CryptoManager.ITERATIONS)
                        SecurePrefs.saveVerifier(context, newKeys.verifier)
                        SecurePrefs.saveKdfVersion(context, CryptoManager.KDF_VERSION_CURRENT)

                        newKeys.encryptionKey
                    } catch (_: Exception) {
                        null
                    } finally {
                        oldChars.fill('\u0000')
                        newChars.fill('\u0000')
                    }
                }
            }

            if (newKey == null) {
                onResult(false)
                return@launch
            }

            // The biometric-wrapped key was encrypted with the previous vault
            // key, so it can no longer unwrap anything. Disable biometrics and
            // drop the wrapped key instead of failing later on unlock.
            SecurePrefs.setBiometricEnabled(context, false)
            SecurityManager.deleteBiometricKey()
            SecurePrefs.saveEncryptedKey(context, ByteArray(0))

            // Keep the unlocked session consistent: autofill reads VaultSession
            // and would otherwise keep using the old key after a password change.
            repository.setEncryptionKey(newKey)
            VaultSession.setKey(newKey)
            loadEntries()
            onResult(true)
        }
    }

    companion object {
        private const val VAULT_FILE_NAME = "passwords.enc"
    }
}
