package com.mguarinos.fridgetorecipe.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.BuildConfig
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.ui.licences.LegalLinks
import com.mguarinos.fridgetorecipe.ui.licences.ModelTermsLinks
import com.mguarinos.fridgetorecipe.ui.licences.rememberSafeUriHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onOpenLicences: () -> Unit, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_about)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        CompositionLocalProvider(LocalUriHandler provides rememberSafeUriHandler()) {
            val uriHandler = LocalUriHandler.current
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
                    Text(stringResource(R.string.settings_about_body))
                    Text(stringResource(R.string.settings_about_safety))
                }
                LinkRow(stringResource(R.string.settings_source_code)) { uriHandler.openUri(LegalLinks.SOURCE_CODE) }
                LinkRow(stringResource(R.string.title_licences), onOpenLicences)
                SectionHeader(stringResource(R.string.legal_model_terms))
                ModelTermsLinks()
            }
        }
    }
}
