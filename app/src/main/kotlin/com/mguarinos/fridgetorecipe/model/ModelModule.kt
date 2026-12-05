package com.mguarinos.fridgetorecipe.model

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.llm.createDeviceCapabilities
import com.mguarinos.fridgetorecipe.model.download.HfHttp
import com.mguarinos.fridgetorecipe.model.storage.FileStorageChecker
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.token.EncryptedTokenStore
import com.mguarinos.fridgetorecipe.model.token.KeystoreTokenCipher
import com.mguarinos.fridgetorecipe.model.token.TOKEN_STORE_NAME
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Call once per process: DataStore allows a single instance per file. */
fun createTokenStore(context: Context): TokenStore {
    val appContext = context.applicationContext
    return EncryptedTokenStore(
        PreferenceDataStoreFactory.create { appContext.preferencesDataStoreFile(TOKEN_STORE_NAME) },
        KeystoreTokenCipher()
    )
}

fun createModelRepository(context: Context, settings: SettingsRepository, tokens: TokenStore): ModelRepository {
    val appContext = context.applicationContext
    val root = File(appContext.filesDir, "models")
    val device by lazy { createDeviceCapabilities(appContext) }
    val environment = ModelEnvironment(
        specs = ModelCatalog.all,
        supported = { ModelCatalog.availableFor(device.profile()) },
        storage = ModelStorage(root),
        http = HfHttp(),
        tokens = tokens,
        space = FileStorageChecker(root)
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository = DefaultModelRepository(appContext, environment, settings, scope) { devImportDirectory(appContext) }
    if (repository.devImportAvailable) runCatching { repository.scanDevImportFolder() }
    return repository
}
