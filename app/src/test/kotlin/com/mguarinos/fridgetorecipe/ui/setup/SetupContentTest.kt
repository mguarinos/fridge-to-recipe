package com.mguarinos.fridgetorecipe.ui.setup

import android.content.Context
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SetupContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val gemma3 = ModelCatalog.byId(ModelCatalog.GEMMA3_1B_CPU)

    private fun text(res: Int) = context.getString(res)

    private fun state(status: ModelStatus = ModelStatus.NotInstalled, hasToken: Boolean = false) = SetupUiState(
        loading = false,
        hasToken = hasToken,
        models = listOf(ModelItem(gemma3, status, active = true))
    )

    private fun scrollTo(value: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(value))
    }

    private fun click(res: Int) {
        scrollTo(text(res))
        compose.onNodeWithText(text(res)).performClick()
    }

    private fun expand() = click(gemma3.displayNameRes)

    @Test
    fun collapsedCardShowsDownloadProgressWithoutDetails() {
        compose.setContent { SetupContent(state(ModelStatus.Downloading(1_000, 2_000)), SetupActions()) }

        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertExists()
        compose.onNodeWithText(text(R.string.setup_cancel_download)).assertDoesNotExist()
        expand()
        scrollTo(text(R.string.setup_cancel_download))
    }

    @Test
    fun gatedModelGuidesThroughLicenceAndToken() {
        val links = mutableListOf<String>()
        var saved = ""
        compose.setContent {
            SetupContent(state(), SetupActions(openLink = { links += it }, saveToken = { saved = String(it) }))
        }

        expand()
        click(R.string.setup_step_licence_button)
        click(R.string.setup_step_token_button)
        scrollTo(text(R.string.setup_token_label))
        compose.onNode(hasSetTextAction()).performTextInput("hf_testtoken123")
        click(R.string.setup_token_save)

        assertEquals(
            listOf(
                "https://huggingface.co/litert-community/Gemma3-1B-IT",
                "https://huggingface.co/settings/tokens/new?tokenType=read"
            ),
            links
        )
        assertEquals("hf_testtoken123", saved)
        scrollTo(text(R.string.setup_download))
        compose.onNodeWithText(text(R.string.setup_download)).assertIsNotEnabled()
    }

    @Test
    fun downloadIsEnabledOnceATokenIsSaved() {
        compose.setContent { SetupContent(state(hasToken = true), SetupActions()) }
        expand()

        scrollTo(text(R.string.setup_download))
        compose.onNodeWithText(text(R.string.setup_download)).assertIsEnabled()
    }

    @Test
    fun missingTokenErrorSaysSo() {
        compose.setContent { SetupContent(state(ModelStatus.Error(ModelError.BAD_TOKEN)), SetupActions()) }
        expand()

        scrollTo(text(R.string.setup_error_no_token))
    }
}
