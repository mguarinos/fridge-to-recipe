package com.mguarinos.fridgetorecipe.model

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.model.download.ModelDownloadWorker
import com.mguarinos.fridgetorecipe.model.importer.ModelImportWorker
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The repository and both workers running on a test WorkManager against MockWebServer. */
@RunWith(RobolectricTestRunner::class)
class DefaultModelRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = MockWebServer()
    private val spec = testSpec()
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
    }
    private lateinit var environment: ModelEnvironment

    @Before
    fun setUp() {
        server.start()
        environment = testEnvironment(File(folder.root, "models"), server)
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = if (workerClassName == ModelDownloadWorker::class.java.name) {
                ModelDownloadWorker(appContext, workerParameters) { environment }
            } else {
                ModelImportWorker(appContext, workerParameters) { environment }
            }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(factory).build()
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    private fun repository(devFolder: File? = null) =
        DefaultModelRepository(context, environment, settings, scope) { devFolder }

    private fun ModelRepository.await(predicate: (ModelStatus) -> Boolean): ModelStatus = runBlocking {
        withTimeout(TIMEOUT) { status(spec.id).first(predicate) }
    }

    private fun downloads(): List<WorkInfo> = runBlocking {
        withTimeout(TIMEOUT) {
            WorkManager.getInstance(context).getWorkInfosByTagFlow(ModelWork.DOWNLOAD_TAG).first { it.isNotEmpty() }
        }
    }

    /** The test driver stands in for the device meeting the constraints. */
    private fun meetConstraints() {
        val id = downloads().first { !it.state.isFinished }.id
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(id)
    }

    @Test
    fun downloadWaitsForUnmeteredNetworkByDefaultThenInstalls() {
        server.enqueue(response(200, CONTENT))
        val repository = repository()

        repository.startDownload(spec.id)

        val info = downloads().single()
        assertEquals(androidx.work.NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertEquals(true, info.constraints.requiresStorageNotLow())
        assertEquals(0, server.requestCount)
        meetConstraints()
        repository.await { it is ModelStatus.Installed }
        assertArrayEquals(CONTENT, repository.installedFile(spec.id)!!.readBytes())
    }

    @Test
    fun meteredDownloadsAreAllowedWhenChosen() {
        runBlocking { settings.update { it.copy(wifiOnly = false) } }
        val repository = repository()

        repository.startDownload(spec.id)

        assertEquals(androidx.work.NetworkType.CONNECTED, downloads().single().constraints.requiredNetworkType)
    }

    @Test
    fun cancelledDownloadReturnsToNotInstalled() {
        val repository = repository()
        repository.startDownload(spec.id)
        downloads()
        repository.await { it is ModelStatus.Downloading }

        repository.cancelDownload(spec.id)

        repository.await { it == ModelStatus.NotInstalled }
        environment.storage.modelDir(spec).mkdirs()
        environment.storage.downloadPart(spec).writeText("partial")
        assertEquals(true, repository.hasPartialDownload(spec.id))
        runBlocking { repository.delete(spec.id) }
        assertFalse(repository.hasPartialDownload(spec.id))
    }

    @Test
    fun permanentFailureIsShownUntilDismissedEvenAfterARestart() {
        server.enqueue(response(404))
        val repository = repository()
        repository.startDownload(spec.id)
        meetConstraints()

        assertEquals(ModelStatus.Error(ModelError.UNKNOWN), repository.await { it is ModelStatus.Error })
        repository.dismissError(spec.id)
        repository.await { it == ModelStatus.NotInstalled }

        assertEquals(ModelStatus.NotInstalled, repository().await { it !is ModelStatus.Downloading })
    }

    @Test
    fun serverErrorsAreRetried() {
        server.enqueue(response(503))
        val repository = repository()
        repository.startDownload(spec.id)
        meetConstraints()

        runBlocking {
            withTimeout(TIMEOUT) {
                WorkManager.getInstance(context).getWorkInfosByTagFlow(ModelWork.DOWNLOAD_TAG)
                    .first { infos -> infos.any { it.runAttemptCount == 1 && it.state == WorkInfo.State.ENQUEUED } }
            }
        }
        repository.await { it is ModelStatus.Downloading }
    }

    @Test
    fun importInstallsAndDeleteRemovesEverything() {
        val source = folder.newFile("picked.litertlm").apply { writeBytes(CONTENT) }
        val repository = repository()

        repository.startImport(Uri.fromFile(source))

        repository.await { it is ModelStatus.Installed }
        assertEquals(true, source.exists())
        runBlocking { repository.delete(spec.id) }
        assertEquals(ModelStatus.NotInstalled, repository.status(spec.id).value)
        assertNull(repository.installedFile(spec.id))
        assertFalse(environment.storage.modelDir(spec).exists())
    }

    @Test
    fun unmatchedImportSetsImportError() {
        val source = folder.newFile("wrong.litertlm").apply { writeText("not a model") }
        val repository = repository()

        repository.startImport(Uri.fromFile(source))

        runBlocking {
            assertEquals(ModelError.WRONG_FILE, withTimeout(TIMEOUT) { repository.importError.first { it != null } })
        }
        repository.dismissError(null)
        runBlocking { withTimeout(TIMEOUT) { repository.importError.first { it == null } } }
    }

    @Test
    fun devFolderImportMovesVerifiedFiles() {
        val devFolder = folder.newFolder("adb")
        val pushed = File(devFolder, "pushed.litertlm").apply { writeBytes(CONTENT) }
        val ignored = File(devFolder, "notes.txt").apply { writeText("x") }
        val repository = repository(devFolder)

        repository.scanDevImportFolder()

        repository.await { it is ModelStatus.Installed }
        runBlocking { withTimeout(TIMEOUT) { repository.importRunning.first { !it } } }
        assertFalse(pushed.exists())
        assertEquals(true, ignored.exists())
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
