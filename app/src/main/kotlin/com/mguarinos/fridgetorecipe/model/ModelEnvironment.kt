package com.mguarinos.fridgetorecipe.model

import android.content.Context
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.model.download.HfHttp
import com.mguarinos.fridgetorecipe.model.download.ModelDownloader
import com.mguarinos.fridgetorecipe.model.importer.ModelImporter
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.storage.StorageChecker
import com.mguarinos.fridgetorecipe.model.verify.ExpectedHashResolver

/** The collaborators shared by the repository and its workers. */
class ModelEnvironment(
    val specs: List<ModelSpec>,
    supported: () -> List<ModelSpec>,
    val storage: ModelStorage,
    http: HfHttp,
    tokens: TokenStore,
    space: StorageChecker
) {
    private val hashes = ExpectedHashResolver(storage, http, tokens)
    val downloader = ModelDownloader(storage, http, tokens, hashes, space)
    val importer = ModelImporter(specs, supported, storage, hashes, space, downloader)
}

/** WorkManager creates workers itself, possibly in a fresh process, so they reach the app's repository. */
internal fun modelEnvironment(context: Context): ModelEnvironment =
    ((context.applicationContext as App).container.models as DefaultModelRepository).environment
