package com.mguarinos.fridgetorecipe.ui.licences

import android.content.res.AssetManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Generated from THIRD_PARTY_NOTICES.md by the build. */
internal const val NOTICES_ASSET = "third_party_notices.md"

internal sealed interface NoticesState {
    data object Loading : NoticesState
    data object Missing : NoticesState
    data class Loaded(val blocks: List<MarkdownBlock>) : NoticesState
}

internal fun loadNotices(assets: AssetManager, name: String = NOTICES_ASSET): NoticesState = try {
    val blocks = Markdown.parse(assets.open(name).bufferedReader().use { it.readText() })
    if (blocks.isEmpty()) NoticesState.Missing else NoticesState.Loaded(blocks)
} catch (e: IOException) {
    NoticesState.Missing
}

@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val notices by produceState<NoticesState>(NoticesState.Loading, context) {
        value = withContext(Dispatchers.IO) { loadNotices(context.assets) }
    }
    LicencesContent(notices, onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LicencesContent(notices: NoticesState, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_licences)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.legal_back))
                    }
                }
            )
        }
    ) { padding ->
        CompositionLocalProvider(LocalUriHandler provides rememberSafeUriHandler()) {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding).testTag("licences"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { SectionTitle(stringResource(R.string.legal_model_terms)) }
                item { Text(stringResource(R.string.legal_model_terms_note), Modifier.padding(horizontal = 16.dp)) }
                item { ModelTermsLinks() }
                item { HorizontalDivider() }
                item { SectionTitle(stringResource(R.string.legal_third_party)) }
                when (notices) {
                    NoticesState.Loading -> item { CircularProgressIndicator(Modifier.padding(16.dp)) }

                    NoticesState.Missing -> item {
                        Text(stringResource(R.string.legal_notices_missing), Modifier.padding(16.dp))
                    }

                    is NoticesState.Loaded -> items(notices.blocks) { Block(it) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun Block(block: MarkdownBlock) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    when (block) {
        is MarkdownBlock.Heading -> Text(
            block.text,
            modifier.padding(top = 8.dp).semantics { heading() },
            style = if (block.level <= 2) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.titleSmall
            }
        )

        is MarkdownBlock.Paragraph -> Text(inline(block.text), modifier)

        is MarkdownBlock.Bullet -> Text(inline("• " + block.text), modifier.padding(start = 8.dp))

        is MarkdownBlock.TableRow -> Text(
            inline(block.cells.filter { it.isNotEmpty() }.joinToString(" · ")),
            modifier,
            fontWeight = if (block.header) FontWeight.Bold else null
        )

        is MarkdownBlock.Code ->
            Text(block.text, modifier, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun inline(text: String): AnnotatedString {
    val style = TextLinkStyles(
        SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    )
    return buildAnnotatedString {
        Markdown.spans(text).forEach { span ->
            if (span.url == null) {
                append(span.text)
            } else {
                withLink(LinkAnnotation.Url(span.url, style)) { append(span.text) }
            }
        }
    }
}
