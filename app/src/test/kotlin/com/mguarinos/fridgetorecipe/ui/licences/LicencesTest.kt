package com.mguarinos.fridgetorecipe.ui.licences

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.App
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LicencesTest {
    @get:Rule
    val compose = createComposeRule()

    private fun scrollTo(text: String) {
        compose.onNodeWithTag("licences").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun anAbsentNoticesFileIsNotAnError() {
        val assets = ApplicationProvider.getApplicationContext<App>().assets

        assertEquals(NoticesState.Missing, loadNotices(assets, "no_such_file.md"))
    }

    @Test
    fun modelTermsAreShownEvenWithoutNotices() {
        compose.setContent { LicencesContent(NoticesState.Missing, onBack = {}) }

        scrollTo("Gemma Terms of Use")
        scrollTo("Gemma Prohibited Use Policy")
        scrollTo("Gemma 4 licence")
        scrollTo("The third-party notices are not included in this build.")
    }

    @Test
    fun noticesAreRendered() {
        val blocks = Markdown.parse("# Notices\n\n- **OkHttp**: Apache-2.0")
        compose.setContent { LicencesContent(NoticesState.Loaded(blocks), onBack = {}) }

        scrollTo("Notices")
        scrollTo("• OkHttp: Apache-2.0")
    }

    @Test
    fun parsesTheMarkdownUsedInNotices() {
        val source = """
            <!-- generated -->
            # Third-party notices

            First line
            second line.

            | Library | Licence |
            |---------|:-------:|
            | OkHttp  | Apache  |

            ---
            * item
            ```
            Copyright
              indented
            ```
        """.trimIndent()

        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "Third-party notices"),
                MarkdownBlock.Paragraph("First line second line."),
                MarkdownBlock.TableRow(listOf("Library", "Licence"), header = true),
                MarkdownBlock.TableRow(listOf("OkHttp", "Apache"), header = false),
                MarkdownBlock.Bullet("item"),
                MarkdownBlock.Code("Copyright\n  indented")
            ),
            Markdown.parse(source)
        )
    }

    @Test
    fun findsLinksAndLeavesUnsafeTargetsAsText() {
        assertEquals(
            listOf(
                MarkdownSpan("See "),
                MarkdownSpan("the licence", "https://a.example/l"),
                MarkdownSpan(", "),
                MarkdownSpan("https://b.example", "https://b.example"),
                MarkdownSpan(" and "),
                MarkdownSpan("https://c.example/x", "https://c.example/x"),
                MarkdownSpan(". "),
                MarkdownSpan("file")
            ),
            Markdown.spans(
                "See [the licence](https://a.example/l), <https://b.example> and https://c.example/x. [file](LICENSE)"
            )
        )
    }
}
