package com.mguarinos.fridgetorecipe.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.BuildConfig
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA3_1B_CPU
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_CPU
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_NPU_G5
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelStatus
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val fakes = SettingsFakes()
    private val opened = mutableListOf<String>()

    private fun show() {
        val vm = fakes.viewModel(Dispatchers.Unconfined)
        compose.setContent {
            SettingsScreen(
                vm = vm,
                onOpenSetup = { opened += "setup" },
                onOpenLicences = { opened += "licences" },
                onOpenDiagnostics = { opened += "diagnostics" },
                onOpenStats = { opened += "stats" },
                onOpenAbout = { opened += "about" },
                onBack = {}
            )
        }
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test
    fun usingAnotherModelSwitchesTheEngine() {
        fakes.install(GEMMA3_1B_CPU, GEMMA4_E2B_CPU)
        show()

        tap("use-$GEMMA4_E2B_CPU")

        compose.runOnIdle { assertEquals(listOf("switch $GEMMA4_E2B_CPU"), fakes.log) }
    }

    @Test
    fun deletingAModelAsksFirst() {
        fakes.install(GEMMA3_1B_CPU)
        show()

        tap("delete-$GEMMA3_1B_CPU")
        compose.runOnIdle { assertEquals(emptyList<String>(), fakes.log) }
        compose.onNodeWithTag("confirm").performClick()

        compose.runOnIdle { assertEquals(listOf("unload", "delete $GEMMA3_1B_CPU"), fakes.log) }
    }

    @Test
    fun aGatedDownloadWithoutATokenOpensSetup() {
        show()

        tap("download-$GEMMA3_1B_CPU")

        compose.runOnIdle {
            assertEquals(listOf("setup"), opened)
            assertEquals(emptyList<String>(), fakes.log)
        }
    }

    @Test
    fun errorsAndProgressAreExplained() {
        fakes.models.status(GEMMA3_1B_CPU).value = ModelStatus.Error(ModelError.LICENCE_NOT_ACCEPTED)
        fakes.models.status(GEMMA4_E2B_CPU).value = ModelStatus.Downloading(1_000_000, 2_000_000)
        show()

        compose.onNodeWithText("Accept the model licence on Hugging Face, then try again.")
            .performScrollTo().assertIsDisplayed()
        tap("cancel-$GEMMA4_E2B_CPU")

        compose.runOnIdle { assertEquals(listOf("cancel $GEMMA4_E2B_CPU"), fakes.log) }
    }

    @Test
    fun aFailedSelfTestOffersTheCpuModels() {
        fakes.install(GEMMA4_E2B_NPU_G5, GEMMA4_E2B_CPU)
        fakes.probe.stored.value = NpuProbeResult.Failed("no TPU")
        show()

        compose.onNodeWithText("NPU unavailable on this phone or build: no TPU").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("use-$GEMMA4_E2B_NPU_G5").performScrollTo().assertIsNotEnabled()
        tap("fallback-$GEMMA4_E2B_CPU")

        compose.runOnIdle { assertEquals(listOf("switch $GEMMA4_E2B_CPU"), fakes.log) }
    }

    @Test
    fun pickingALanguageStoresAndAppliesIt() {
        show()

        tap("language-menu")
        compose.onNodeWithTag("language-fr").performClick()

        compose.runOnIdle { assertEquals(listOf("apply fr"), fakes.log) }
    }

    @Test
    fun typingASeparatorAddsAnAvoidedFoodThatCanBeRemoved() {
        show()

        compose.onNodeWithTag("avoid-field").performScrollTo().performTextInput("peanuts,")
        compose.runOnIdle { assertEquals(listOf("peanuts"), fakes.current.avoid) }
        compose.onNodeWithContentDescription("Remove peanuts").performScrollTo().performClick()

        compose.runOnIdle { assertEquals(emptyList<String>(), fakes.current.avoid) }
    }

    @Test
    fun theTokenIsDeletedAfterConfirmation() {
        fakes.tokens.hasToken.value = true
        show()

        tap("delete-token")
        compose.onNodeWithTag("confirm").performClick()

        compose.runOnIdle { assertEquals(listOf("clear token"), fakes.log) }
    }

    @Test
    fun theOtherScreensAreReachable() {
        show()

        listOf("Licences", "Diagnostics", "Performance statistics", "About").forEach {
            compose.onNodeWithText(it).performScrollTo().performClick()
        }

        compose.runOnIdle { assertEquals(listOf("licences", "diagnostics", "stats", "about"), opened) }
    }

    @Test
    fun aboutShowsTheVersionAndTheModelTerms() {
        compose.setContent { AboutScreen(onOpenLicences = {}, onBack = {}) }

        listOf(
            "Version ${BuildConfig.VERSION_NAME}",
            "Source code",
            "Gemma Terms of Use",
            "Gemma Prohibited Use Policy",
            "Gemma 4 licence"
        ).forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }
}
