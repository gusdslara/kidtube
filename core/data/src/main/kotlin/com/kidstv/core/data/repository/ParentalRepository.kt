package com.kidstv.core.data.repository

import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.sync.SyncPin
import com.kidstv.core.datastore.ParentalSettingsDataSource
import com.kidstv.core.datastore.PinHasher
import com.kidstv.core.model.ParentalSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Parental settings and PIN. [settings] is null until DataStore has been read once. */
@Singleton
class ParentalRepository @Inject constructor(
    private val source: ParentalSettingsDataSource,
    @ApplicationScope scope: CoroutineScope
) {
    private val loaded: StateFlow<ParentalSettings?> = source.settings
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** True once the real settings are known (the splash screen waits for it: kid lock must hold). */
    val isLoaded: StateFlow<Boolean> = loaded.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)

    val settings: StateFlow<ParentalSettings> = loaded.filterNotNull()
        .stateIn(scope, SharingStarted.Eagerly, ParentalSettings())

    suspend fun current(): ParentalSettings = loaded.filterNotNull().first()

    suspend fun setPin(pin: String): Boolean = source.setPin(pin)

    suspend fun verifyPin(pin: String): Boolean = source.verifyPin(pin)

    /** The PIN as its PBKDF2 hash, to copy it to the family's TV (null without a PBKDF2 PIN). */
    suspend fun pinForSync(): SyncPin? = source.pinHash()
        ?.takeIf { it.algorithm == PinHasher.ALGO_PBKDF2 }
        ?.let { SyncPin(it.algorithm, it.salt, it.hash) }

    suspend fun setPinFromSync(pin: SyncPin): Boolean = source.setPinHash(PinHasher.Hashed(pin.algorithm, pin.salt, pin.hash))

    suspend fun setKidLockActive(active: Boolean) = source.setKidLockActive(active)

    suspend fun setForceTvListOnlyMode(enabled: Boolean) = source.setForceTvListOnlyMode(enabled)

    suspend fun setStorageQuotaMb(quotaMb: Int) = source.setStorageQuotaMb(quotaMb)

    suspend fun setPairedTvBaseUrl(url: String?) = source.setPairedTvBaseUrl(url)

    suspend fun setLastTvName(name: String) = source.setLastTvName(name)

    suspend fun setMobileDataMaxHeight(height: Int) = source.setMobileDataMaxHeight(height)
}
