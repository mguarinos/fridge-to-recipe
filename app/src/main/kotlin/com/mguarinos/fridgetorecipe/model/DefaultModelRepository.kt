package com.mguarinos.fridgetorecipe.model

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.model.download.ModelDownloadWorker
import com.mguarinos.fridgetorecipe.model.importer.ModelImportWorker
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BACKOFF_SECONDS = 15L

/**
 * [ModelRepository] backed by files in app storage (what is installed) and WorkManager (what is in
 * progress or failed), so that state survives the process.
 */
class DefaultModelRepository(
    context: Context,
    val environment: ModelEnvironment,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val devImportFolder: () -> File?
) : ModelRepository,
    ModelRepositoryExtras {
    private val context = context.applicationContext
    private val workManager get() = WorkManager.getInstance(context)
    private val storage = environment.storage
    private val statuses = environment.specs.associate { it.id to MutableStateFlow(initialStatus(it)) }
    private val dismissed = MutableStateFlow(readDismissed())

    @Volatile
    private var snapshot = WorkSnapshot(dismissed = dismissed.value)

    private val mutableImportError = MutableStateFlow<ModelError?>(null)
    override val importError: StateFlow<ModelError?> = mutableImportError.asStateFlow()

    private val mutableImportRunning = MutableStateFlow(false)
    override val importRunning: StateFlow<Boolean> = mutableImportRunning.asStateFlow()

    override val devImportAvailable: Boolean get() = devImportFolder() != null

    init {
        scope.launch {
            // WorkManager is absent in some local tests; the repository then only reflects the files.
            val manager = runCatching { workManager }.getOrNull() ?: return@launch
            combine(
                manager.getWorkInfosByTagFlow(ModelWork.DOWNLOAD_TAG),
                manager.getWorkInfosByTagFlow(ModelWork.IMPORT_TAG),
                dismissed
            ) { downloads, imports, hidden -> WorkSnapshot(downloads, imports, hidden) }
                .collect(::publish)
        }
    }

    override fun status(modelId: String): StateFlow<ModelStatus> =
        requireNotNull(statuses[modelId]) { "Unknown model $modelId" }

    override fun installedFile(modelId: String): File? = spec(modelId)?.let(storage::installedFile)

    override fun startDownload(modelId: String) {
        val spec = spec(modelId) ?: return
        if (storage.installedFile(spec) != null) return
        hideFailures(modelId)
        statuses.getValue(modelId).value = ModelStatus.Downloading(storage.downloadPart(spec).length(), spec.sizeBytes)
        scope.launch {
            val wifiOnly = settings.settings.first().wifiOnly
            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(ModelWork.KEY_MODEL_ID to modelId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .setRequiresStorageNotLow(true)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(ModelWork.DOWNLOAD_TAG)
                .addTag(ModelWork.modelTag(modelId))
                .build()
            workManager.enqueueUniqueWork(ModelWork.downloadName(modelId), ExistingWorkPolicy.KEEP, request)
        }
    }

    override fun cancelDownload(modelId: String) {
        workManager.cancelUniqueWork(ModelWork.downloadName(modelId))
    }

    override fun startImport(uri: Uri) {
        // Lets the copy continue if the process is restarted.
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        enqueueImport(ModelWork.PICKER_IMPORT_NAME, uri, deleteSource = false)
    }

    override fun cancelImport() {
        workManager.cancelAllWorkByTag(ModelWork.IMPORT_TAG)
    }

    override fun hasPartialDownload(modelId: String) = spec(modelId)?.let { storage.downloadPart(it).exists() } == true

    override fun scanDevImportFolder() {
        val sizes = environment.specs.filter { storage.installedFile(it) == null }.map { it.sizeBytes }.toSet()
        devImportFolder()?.listFiles()
            ?.filter { it.isFile && it.length() in sizes }
            ?.forEach { enqueueImport("model-dev-import-${it.name}", Uri.fromFile(it), deleteSource = true) }
    }

    override suspend fun delete(modelId: String) {
        val spec = spec(modelId) ?: return
        workManager.cancelUniqueWork(ModelWork.downloadName(modelId)).await()
        snapshot.imports
            .filter { !it.state.isFinished && it.progress.getString(ModelWork.KEY_MODEL_ID) == modelId }
            .forEach { workManager.cancelWorkById(it.id).await() }
        hideFailures(modelId)
        // Waits for a cancelled worker to stop writing before removing its files.
        environment.downloader.locked(modelId) {
            withContext(Dispatchers.IO) { storage.modelDir(spec).deleteRecursively() }
        }
        publish(snapshot.copy(dismissed = dismissed.value))
    }

    override fun dismissError(modelId: String?) {
        if (modelId == null) {
            hide(snapshot.imports.filter { it.outputData.getString(ModelWork.KEY_MODEL_ID) == null }.map { it.id })
        } else {
            hideFailures(modelId)
        }
    }

    private fun enqueueImport(name: String, uri: Uri, deleteSource: Boolean) {
        val request = OneTimeWorkRequestBuilder<ModelImportWorker>()
            .setInputData(workDataOf(ModelWork.KEY_URI to uri.toString(), ModelWork.KEY_DELETE_SOURCE to deleteSource))
            .addTag(ModelWork.IMPORT_TAG)
            .build()
        workManager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
    }

    private fun spec(modelId: String) = environment.specs.firstOrNull { it.id == modelId }

    private fun initialStatus(spec: ModelSpec): ModelStatus =
        environment.storage.installedFile(spec)?.let { ModelStatus.Installed(it) } ?: ModelStatus.NotInstalled

    private fun publish(next: WorkSnapshot) {
        snapshot = next
        environment.specs.forEach { spec ->
            statuses.getValue(spec.id).value =
                next.statusOf(spec, storage.installedFile(spec), storage.downloadPart(spec).length())
        }
        mutableImportError.value = next.unmatchedImportError()
        mutableImportRunning.value = next.importRunning()
    }

    private fun hideFailures(modelId: String) {
        val downloads = snapshot.downloads.filter { ModelWork.modelTag(modelId) in it.tags && it.state.isFinished }
        val imports = snapshot.imports.filter { it.outputData.getString(ModelWork.KEY_MODEL_ID) == modelId }
        hide((downloads + imports).map { it.id })
    }

    /** Finished work stays in WorkManager's database for a while, so dismissals are persisted. */
    private fun hide(ids: List<UUID>) {
        if (ids.isEmpty()) return
        dismissed.update { it + ids }
        runCatching {
            storage.root.mkdirs()
            storage.dismissedErrorsFile.writeText(dismissed.value.joinToString("\n"))
        }
    }

    private fun readDismissed(): Set<UUID> = runCatching {
        environment.storage.dismissedErrorsFile.readLines().map(UUID::fromString).toSet()
    }.getOrDefault(emptySet())
}
