package com.mguarinos.fridgetorecipe.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private const val SETTINGS_STORE_NAME = "settings"

internal fun buildSettingsDataStore(
    file: File,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    scope = scope,
    produceFile = { file }
)

private val stores = mutableMapOf<String, DataStore<Preferences>>()

/** DataStore allows one active instance per file; see `appDatabase` for why this is keyed by path. */
internal fun settingsDataStore(context: Context): DataStore<Preferences> = synchronized(stores) {
    val file = context.applicationContext.preferencesDataStoreFile(SETTINGS_STORE_NAME)
    stores.getOrPut(file.absolutePath) { buildSettingsDataStore(file) }
}
