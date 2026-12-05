package com.mguarinos.fridgetorecipe.eval

import android.content.Context
import android.os.Build
import android.util.Log
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.BuildConfig
import com.mguarinos.fridgetorecipe.MainActivity
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.prompt.PROMPT_VERSION
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

private const val TAG = "Eval"

/**
 * Runs the evaluation cases for one model and strategy through the app's real use case and engine
 * manager, writing the report after every case.
 *
 * @param only case ids to run; empty means all.
 */
class EvalRunner(
    private val app: App,
    private val testContext: Context,
    private val only: Set<String>,
    private val caseTimeoutMs: Long
) {
    private val container get() = app.container

    private fun cases(spec: ModelSpec) = CaseRunner(
        spec = spec,
        manager = container.engineManager,
        settings = container.settings,
        runStats = container.runStats,
        caseTimeoutMs = caseTimeoutMs
    )

    fun run(spec: ModelSpec, strategy: GenerationStrategy): EvalReport {
        val loaded = loadInputs(testContext)
        val cases = loaded.inputs.cases.filter { only.isEmpty() || it.id in only }
        require(cases.isNotEmpty()) { "No case matches $only" }

        val directory = checkNotNull(app.getExternalFilesDir("eval")) { "No external storage" }
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val file = File(directory, "results-$stamp-${spec.id}-${strategy.name}-p$PROMPT_VERSION.json")
        var report = header(spec, strategy, loaded)

        val previousModel = runBlocking { container.settings.settings.first().activeModelId }
        var scenario: ActivityScenario<MainActivity>? = null
        try {
            // Load before the first case: it also settles whether an NPU model really runs on the NPU.
            val served = try {
                runBlocking {
                    container.engineManager.switchTo(spec.id)
                    container.engineManager.ensureLoaded()
                }
                readyModel()
            } catch (error: Exception) {
                report.copy(loadError = "${error.javaClass.simpleName}: ${error.message}").writeTo(file)
                throw AssertionError("${spec.id} could not be loaded; see $file", error)
            }
            if (served != spec.id) {
                report.copy(fallbackModelId = served).writeTo(file)
                throw AssertionError("${spec.id} fell back to $served; nothing was evaluated. See $file")
            }

            scenario = showApp()
            report = report.copy(foregroundActivity = scenario != null)
            for ((index, case) in cases.withIndex()) {
                val record = runBlocking { cases(spec).run(case, strategy) }
                report = report.copy(cases = report.cases + record)
                report.writeTo(file)
                Log.i(
                    TAG,
                    "${spec.id} $strategy ${index + 1}/${cases.size} ${case.id}: ${record.outcome}, " +
                        "${record.recipes.size} shown, ${record.attempts} calls, ${record.elapsedMs} ms"
                )
                if (record.fallback) {
                    throw AssertionError("${case.id} was served by ${record.modelIds}, not ${spec.id}. See $file")
                }
            }
            report = report.copy(
                finishedAt = Instant.now().toString(),
                complete = cases.size == loaded.inputs.cases.size
            )
            report.writeTo(file)
            Log.i(TAG, "Report written to $file")
            return report
        } finally {
            runCatching { scenario?.close() }
            runBlocking {
                container.engineManager.switchTo(previousModel)
                container.engineManager.unload()
            }
        }
    }

    private fun readyModel(): String =
        checkNotNull(container.engineManager.state.value as? EngineState.Ready) { "Engine not ready" }.modelId

    /**
     * Keeps the app in front with the screen on, so that it is scheduled as in real use. Null when
     * the activity can't be started, for example behind a locked screen.
     */
    private fun showApp(): ActivityScenario<MainActivity>? = try {
        ActivityScenario.launch(MainActivity::class.java).also { scenario ->
            scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    } catch (error: Throwable) {
        Log.w(TAG, "Running without the app on screen", error)
        null
    }

    private fun header(spec: ModelSpec, strategy: GenerationStrategy, loaded: LoadedInputs): EvalReport {
        val profile = container.device.profile()
        return EvalReport(
            schemaVersion = SCHEMA_VERSION,
            startedAt = Instant.now().toString(),
            finishedAt = null,
            complete = false,
            requestedModelId = spec.id,
            expectedBackend = spec.backend.name,
            strategy = strategy.name,
            promptVersion = PROMPT_VERSION,
            appVersionName = BuildConfig.VERSION_NAME,
            modelFileName = spec.fileName,
            modelRevision = spec.revision,
            inputsSha256 = loaded.sha256,
            inputCount = loaded.inputs.cases.size,
            foregroundActivity = false,
            loadError = null,
            fallbackModelId = null,
            device = DeviceInfo(
                manufacturer = Build.MANUFACTURER,
                model = Build.MODEL,
                socManufacturer = profile.socManufacturer,
                socModel = profile.socModel,
                androidRelease = Build.VERSION.RELEASE,
                sdk = Build.VERSION.SDK_INT,
                fingerprint = Build.FINGERPRINT,
                totalRamBytes = profile.totalRamBytes
            ),
            cases = emptyList()
        )
    }
}
