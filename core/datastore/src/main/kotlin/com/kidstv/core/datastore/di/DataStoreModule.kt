package com.kidstv.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.common.di.Dispatcher
import com.kidstv.core.common.di.KidDispatchers
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    /** v1 kept these in two SharedPreferences files; both are migrated once and then deleted. */
    private const val LEGACY_PARENTAL_PREFS = "kidstv_parental_prefs"
    private const val LEGACY_TV_PREFS = "kidtube_tv"

    @Provides
    @Singleton
    fun parentalDataStore(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        @Dispatcher(KidDispatchers.IO) io: CoroutineDispatcher,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        migrations = listOf(
            SharedPreferencesMigration(context, LEGACY_PARENTAL_PREFS),
            SharedPreferencesMigration(context, LEGACY_TV_PREFS),
        ),
        scope = CoroutineScope(scope.coroutineContext + io),
        produceFile = { context.preferencesDataStoreFile("parental_settings") },
    )
}
