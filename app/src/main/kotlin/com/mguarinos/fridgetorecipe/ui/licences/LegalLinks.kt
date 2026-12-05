package com.mguarinos.fridgetorecipe.ui.licences

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R

object LegalLinks {
    const val SOURCE_CODE = "https://github.com/mguarinos/fridge-to-recipe"
    const val GEMMA_TERMS = "https://ai.google.dev/gemma/terms"
    const val GEMMA_PROHIBITED_USE = "https://ai.google.dev/gemma/prohibited_use_policy"
    const val GEMMA4_LICENCE = "https://ai.google.dev/gemma/docs/gemma_4_license"
}

/** Opens links, showing the address instead of crashing when no app can open it. */
@Composable
fun rememberSafeUriHandler(): UriHandler {
    val platform = LocalUriHandler.current
    val context = LocalContext.current
    val message = stringResource(R.string.legal_cannot_open)
    return remember(platform, context, message) {
        object : UriHandler {
            @Suppress("TooGenericExceptionCaught")
            override fun openUri(uri: String) {
                try {
                    platform.openUri(uri)
                } catch (e: Exception) {
                    Toast.makeText(context, "$message $uri", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@Composable
fun ModelTermsLinks() {
    val uriHandler = LocalUriHandler.current
    Column {
        listOf(
            R.string.legal_gemma_terms to LegalLinks.GEMMA_TERMS,
            R.string.legal_gemma_prohibited_use to LegalLinks.GEMMA_PROHIBITED_USE,
            R.string.legal_gemma4_licence to LegalLinks.GEMMA4_LICENCE
        ).forEach { (label, url) ->
            Text(
                stringResource(label),
                Modifier.fillMaxWidth().clickable { uriHandler.openUri(url) }.heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline
            )
        }
    }
}
