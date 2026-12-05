package com.mguarinos.fridgetorecipe.model.download

import android.content.Context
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
import kotlinx.coroutines.CancellationException

/** Each retry resumes from the part file, so a generous limit only matters on very poor networks. */
const val MAX_DOWNLOAD_ATTEMPTS = 20

class ModelDownloadWorker(context: Context, params: WorkerParameters, private val environment: () -> ModelEnvironment) :
    TransferWorker(context, params) {
    /** Used by WorkManager's default factory. */
    constructor(context: Context, params: WorkerParameters) : this(context, params, { modelEnvironment(context) })

    override val notificationTitle = R.string.model_notification_downloading

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(ModelWork.KEY_MODEL_ID)
        return try {
            val env = environment()
            val spec = env.specs.firstOrNull { it.id == modelId } ?: return failure(modelId, ModelError.UNKNOWN)
            report(spec, TransferPhase.TRANSFERRING, 0, 0)
            env.downloader.download(spec) { phase, bytes, total -> report(spec, phase, bytes, total) }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModelException) {
            if (e.retryable && runAttemptCount + 1 < MAX_DOWNLOAD_ATTEMPTS) {
                Result.retry()
            } else {
                failure(modelId, e.error)
            }
        } catch (e: Exception) {
            failure(modelId, ModelError.UNKNOWN)
        }
    }

    private fun failure(modelId: String?, error: ModelError) =
        Result.failure(workDataOf(ModelWork.KEY_MODEL_ID to modelId, ModelWork.KEY_ERROR to error.name))
}
