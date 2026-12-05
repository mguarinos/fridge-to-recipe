package com.mguarinos.fridgetorecipe.model.importer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.model.ModelEnvironment
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelWork
import com.mguarinos.fridgetorecipe.model.TransferPhase
import com.mguarinos.fridgetorecipe.model.TransferWorker
import com.mguarinos.fridgetorecipe.model.modelEnvironment
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException

class ModelImportWorker(context: Context, params: WorkerParameters, private val environment: () -> ModelEnvironment) :
    TransferWorker(context, params) {
    /** Used by WorkManager's default factory. */
    constructor(context: Context, params: WorkerParameters) : this(context, params, { modelEnvironment(context) })

    override val notificationTitle = R.string.model_notification_importing

    override suspend fun doWork(): Result {
        val uri = inputData.getString(ModelWork.KEY_URI)?.let(Uri::parse) ?: return failure(null, ModelError.UNKNOWN)
        val result = try {
            report(null, TransferPhase.TRANSFERRING, 0, 0)
            val imported = environment().importer.import(source(uri), id.toString()) { spec, phase, bytes, total ->
                report(spec, phase, bytes, total)
            }
            // Only the debug adb folder asks for its source to be moved rather than copied.
            if (imported.copied && uri.scheme == "file" && inputData.getBoolean(ModelWork.KEY_DELETE_SOURCE, false)) {
                uri.path?.let { File(it).delete() }
            }
            Result.success(workDataOf(ModelWork.KEY_MODEL_ID to imported.spec.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModelException) {
            failure(e.modelId, e.error)
        } catch (e: Exception) {
            failure(null, ModelError.UNKNOWN)
        }
        releasePermission(uri)
        return result
    }

    private fun source(uri: Uri): ImportSource {
        if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path))
            return ImportSource(file.length()) { FileInputStream(file) }
        }
        val resolver = applicationContext.contentResolver
        val size = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
            }
        }.getOrNull()
        return ImportSource(size?.takeIf { it > 0 }) {
            resolver.openInputStream(uri) ?: throw IOException("Cannot open the document")
        }
    }

    private fun releasePermission(uri: Uri) {
        runCatching {
            applicationContext.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun failure(modelId: String?, error: ModelError) =
        Result.failure(workDataOf(ModelWork.KEY_MODEL_ID to modelId, ModelWork.KEY_ERROR to error.name))
}
