package com.mguarinos.fridgetorecipe.eval

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy.BATCH_OF_THREE
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy.ONE_PER_CALL
import com.mguarinos.fridgetorecipe.llm.ModelRule
import com.mguarinos.fridgetorecipe.llm.RequiresModel
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The evaluation: one test per model and strategy, roughly 25 minutes each. It needs the model
 * installed in the app and runs only with `-e eval true`; see docs/EVALUATION.md. A test fails when
 * it can't measure the requested model, never because a quality target is missed.
 */
@RunWith(AndroidJUnit4::class)
class EvalTest {
    @get:Rule
    val model = ModelRule()

    private fun evaluate(strategy: GenerationStrategy) {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue("Pass -e eval true to run the evaluation", arguments.getString("eval") == "true")
        // The rule also accepts a file still waiting for the dev import, which the engine can't load.
        assumeTrue(
            "${model.spec.id} is not installed yet; open the app and wait for the import",
            model.app.container.models.installedFile(model.spec.id) != null
        )
        val only = arguments.getString("evalCases").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        val timeout = arguments.getString("evalCaseTimeoutSeconds")?.toLong() ?: DEFAULT_CASE_TIMEOUT_SECONDS
        val runner = EvalRunner(
            app = model.app,
            testContext = InstrumentationRegistry.getInstrumentation().context,
            only = only,
            caseTimeoutMs = timeout * MILLIS_PER_SECOND
        )
        val report = runner.run(model.spec, strategy)
        assertTrue(
            "No case produced a completed model call",
            report.cases.any { case -> case.calls.any { it.stats != null } }
        )
    }

    @Test
    @RequiresModel(ModelCatalog.GEMMA3_1B_CPU)
    fun gemma3BatchOfThree() = evaluate(BATCH_OF_THREE)

    @Test
    @RequiresModel(ModelCatalog.GEMMA3_1B_CPU)
    fun gemma3OnePerCall() = evaluate(ONE_PER_CALL)

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_NPU_G5)
    fun gemma4NpuBatchOfThree() = evaluate(BATCH_OF_THREE)

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_NPU_G5)
    fun gemma4NpuOnePerCall() = evaluate(ONE_PER_CALL)

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_CPU)
    fun gemma4CpuBatchOfThree() = evaluate(BATCH_OF_THREE)

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_CPU)
    fun gemma4CpuOnePerCall() = evaluate(ONE_PER_CALL)

    private companion object {
        const val DEFAULT_CASE_TIMEOUT_SECONDS = 600L
        const val MILLIS_PER_SECOND = 1000L
    }
}
