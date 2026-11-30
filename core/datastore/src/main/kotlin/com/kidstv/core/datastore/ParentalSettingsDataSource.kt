package com.kidstv.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.kidstv.core.common.di.Dispatcher
import com.kidstv.core.common.di.KidDispatchers
import com.kidstv.core.model.ParentalSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Parental settings and the PIN hash, in DataStore (migrated from v1's SharedPreferences). */
@Singleton
class ParentalSettingsDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:Dispatcher(KidDispatchers.Default) private val cpu: CoroutineDispatcher
) {
    val settings: Flow<ParentalSettings> = dataStore.data.map { p ->
        ParentalSettings(
            hasPinConfigured = !p[Keys.PIN_HASH].isNullOrBlank(),
            isKidLockActive = p[Keys.KID_LOCK_ACTIVE] ?: false,
            forceTvListOnlyMode = p[Keys.FORCE_TV_LIST_ONLY] ?: false,
            storageQuotaMb = p[Keys.STORAGE_QUOTA_MB] ?: ParentalSettings.DEFAULT_QUOTA_MB,
            pairedTvBaseUrl = p[Keys.PAIRED_TV_URL],
            lastTvName = p[Keys.LAST_TV_NAME],
            mobileDataMaxHeight = p[Keys.MOBILE_MAX_HEIGHT] ?: ParentalSettings().mobileDataMaxHeight
        )
    }

    /** Saves a new PIN (at least 4 digits). Returns false when it is too short. */
    suspend fun setPin(rawPin: String): Boolean {
        if (!PinHasher.isValid(rawPin)) return false
        val hashed = withContext(cpu) { PinHasher.hash(rawPin) }
        dataStore.edit {
            it[Keys.PIN_ALGO] = hashed.algorithm
            it[Keys.PIN_SALT] = hashed.salt
            it[Keys.PIN_HASH] = hashed.hash
        }
        return true
    }

    /** Checks the PIN; a correct v1 (SHA-256) PIN is upgraded to PBKDF2 on the spot. */
    suspend fun verifyPin(rawPin: String): Boolean {
        val p = dataStore.data.first()
        val salt = p[Keys.PIN_SALT] ?: return false
        val hash = p[Keys.PIN_HASH] ?: return false
        val stored = PinHasher.Hashed(p[Keys.PIN_ALGO] ?: PinHasher.ALGO_LEGACY_SHA256, salt, hash)
        val ok = withContext(cpu) { PinHasher.verify(rawPin, stored) }
        if (ok && stored.algorithm != PinHasher.ALGO_PBKDF2) setPin(rawPin)
        return ok
    }

    /** The stored PIN hash (to copy the same PIN to the family's TV), or null without a PIN. */
    suspend fun pinHash(): PinHasher.Hashed? {
        val p = dataStore.data.first()
        val salt = p[Keys.PIN_SALT] ?: return null
        val hash = p[Keys.PIN_HASH]?.takeIf(String::isNotBlank) ?: return null
        return PinHasher.Hashed(p[Keys.PIN_ALGO] ?: PinHasher.ALGO_LEGACY_SHA256, salt, hash)
    }

    /** Saves a PIN hash made on another device (only PBKDF2). Returns false if it is not valid. */
    suspend fun setPinHash(hashed: PinHasher.Hashed): Boolean {
        if (hashed.algorithm != PinHasher.ALGO_PBKDF2 || hashed.salt.isBlank() || hashed.hash.isBlank()) return false
        dataStore.edit {
            it[Keys.PIN_ALGO] = hashed.algorithm
            it[Keys.PIN_SALT] = hashed.salt
            it[Keys.PIN_HASH] = hashed.hash
        }
        return true
    }

    suspend fun setKidLockActive(active: Boolean) = edit { it[Keys.KID_LOCK_ACTIVE] = active }

    suspend fun setForceTvListOnlyMode(enabled: Boolean) = edit { it[Keys.FORCE_TV_LIST_ONLY] = enabled }

    suspend fun setStorageQuotaMb(quotaMb: Int) = edit {
        it[Keys.STORAGE_QUOTA_MB] = quotaMb.coerceIn(ParentalSettings.MIN_QUOTA_MB, ParentalSettings.MAX_QUOTA_MB)
    }

    suspend fun setPairedTvBaseUrl(url: String?) = edit {
        val clean = url?.trim()?.trimEnd('/')?.takeIf(String::isNotEmpty)
        if (clean == null) it.remove(Keys.PAIRED_TV_URL) else it[Keys.PAIRED_TV_URL] = clean
    }

    suspend fun setLastTvName(name: String) = edit { it[Keys.LAST_TV_NAME] = name }

    suspend fun setMobileDataMaxHeight(height: Int) = edit { it[Keys.MOBILE_MAX_HEIGHT] = height }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }

    internal object Keys {
        // Same names as v1's SharedPreferences so SharedPreferencesMigration carries them over.
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_ALGO = stringPreferencesKey("pin_algo")
        val KID_LOCK_ACTIVE = booleanPreferencesKey("kid_lock_active")
        val FORCE_TV_LIST_ONLY = booleanPreferencesKey("force_tv_list_only")
        val STORAGE_QUOTA_MB = intPreferencesKey("storage_quota_mb")
        val PAIRED_TV_URL = stringPreferencesKey("paired_tv_url")
        val LAST_TV_NAME = stringPreferencesKey("last_tv_name")
        val MOBILE_MAX_HEIGHT = intPreferencesKey("mobile_max_height")
    }
}
