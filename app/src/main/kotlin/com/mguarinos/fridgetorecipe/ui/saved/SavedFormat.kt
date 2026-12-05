package com.mguarinos.fridgetorecipe.ui.saved

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Falls back to the raw id for a model that has left the catalog. */
@Composable
internal fun modelName(modelId: String): String =
    ModelCatalog.all.firstOrNull { it.id == modelId }?.let { stringResource(it.displayNameRes) } ?: modelId

/** Each language is shown under its own name, whatever the interface language is. */
internal val AppLanguage.nativeName: String
    get() = when (this) {
        AppLanguage.EN -> "English"
        AppLanguage.FR -> "Français"
        AppLanguage.ES -> "Español"
    }

@Composable
internal fun formatDate(instant: Instant): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    .withLocale(LocalConfiguration.current.locales[0])
    .withZone(ZoneId.systemDefault())
    .format(instant)
