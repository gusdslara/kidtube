package com.kidstv.core.datastore

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** v1 kept the PIN and settings in SharedPreferences; v2 must carry them over on first launch. */
@RunWith(RobolectricTestRunner::class)
class ParentalSettingsMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun carriesV1SettingsAndPinOver() = runTest(UnconfinedTestDispatcher()) {
        val salt = "c2FsdA=="
        context.getSharedPreferences("kidstv_parental_prefs", Context.MODE_PRIVATE).edit()
            .putString("pin_salt", salt)
            .putString("pin_hash", PinHasher.legacySha256("$salt:2468"))
            .putBoolean("kid_lock_active", true)
            .putInt("storage_quota_mb", 2048)
            .putString("paired_tv_url", "http://192.168.1.50:8787")
            .commit()
        context.getSharedPreferences("kidtube_tv", Context.MODE_PRIVATE).edit().putString("last_tv_name", "Sala").commit()

        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val store = PreferenceDataStoreFactory.create(
            migrations = listOf(SharedPreferencesMigration(context, "kidstv_parental_prefs"), SharedPreferencesMigration(context, "kidtube_tv")),
            scope = scope,
            produceFile = { File(context.filesDir, "datastore/test.preferences_pb") },
        )
        val source = ParentalSettingsDataSource(store, Dispatchers.Unconfined)
        val settings = source.settings.first()
        assertTrue(settings.hasPinConfigured)
        assertTrue(settings.isKidLockActive)
        assertEquals(2048, settings.storageQuotaMb)
        assertEquals("http://192.168.1.50:8787", settings.pairedTvBaseUrl)
        assertEquals("Sala", settings.lastTvName)
        assertTrue(source.verifyPin("2468"))
        assertTrue(source.verifyPin("2468")) // upgraded to PBKDF2 on the first entry, still valid
        scope.cancel()
    }

    private fun TestScope.cancel() = coroutineContext[kotlinx.coroutines.Job]?.cancel()
}
