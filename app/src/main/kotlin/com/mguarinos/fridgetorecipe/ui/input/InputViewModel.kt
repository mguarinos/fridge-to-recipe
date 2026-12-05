package com.mguarinos.fridgetorecipe.ui.input

import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.UnitSystem
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChipField { INGREDIENTS, AVOID, STAPLES }

data class InputUiState(
    /** False until the settings have been read. */
    val loaded: Boolean = false,
    val ingredients: List<String> = emptyList(),
    val avoid: List<String> = emptyList(),
    val staples: List<String> = emptyList(),
    val minutes: Int = 30,
    val servings: Int = 2,
    val language: AppLanguage = AppLanguage.EN,
    @StringRes val modelNameRes: Int? = null,
    val modelReady: Boolean = false,
    val allowExtras: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC
) {
    fun chips(field: ChipField): List<String> = when (field) {
        ChipField.INGREDIENTS -> ingredients
        ChipField.AVOID -> avoid
        ChipField.STAPLES -> staples
    }

    fun withChips(field: ChipField, chips: List<String>): InputUiState = when (field) {
        ChipField.INGREDIENTS -> copy(ingredients = chips)
        ChipField.AVOID -> copy(avoid = chips)
        ChipField.STAPLES -> copy(staples = chips)
    }
}

/**
 * Avoid foods, staples, minutes and servings follow the settings until edited here. When the
 * settings change after an edit, list changes are applied on top of the edit, so a food newly
 * added to "avoid" in the settings is never lost.
 */
class InputViewModel(
    private val settings: SettingsRepository,
    models: ModelRepository,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(InputUiState(ingredients = savedList(ChipField.INGREDIENTS.key).orEmpty()))
    val state: StateFlow<InputUiState> = mutableState.asStateFlow()

    // Text being typed is Compose state: routing it through a flow can make the cursor jump.
    private val drafts = mutableStateMapOf<ChipField, String>().apply {
        ChipField.entries.forEach { put(it, saved.get<String>(it.draftKey).orEmpty()) }
    }
    private var latest = AppSettings(AppLanguage.EN)

    init {
        viewModelScope.launch { settings.settings.collect(::applySettings) }
        viewModelScope.launch {
            settings.settings.map { it.activeModelId }.distinctUntilChanged().collectLatest { id ->
                val name = ModelCatalog.all.firstOrNull { it.id == id }?.displayNameRes
                mutableState.update { it.copy(modelNameRes = name, modelReady = false) }
                models.status(id).collect { status ->
                    mutableState.update { it.copy(modelReady = status is ModelStatus.Installed) }
                }
            }
        }
    }

    fun draft(field: ChipField): String = drafts[field].orEmpty()

    /** Typing a separator turns the text before it into chips; pasting a list converts all of it. */
    fun onDraftChange(field: ChipField, value: String) {
        if (value.none { it in SEPARATORS }) {
            setDraft(field, value)
            return
        }
        val inserted = insertedText(draft(field), value)
        val pasted = inserted.length > 1 && inserted.any { it in SEPARATORS }
        val cut = if (pasted) value.length else value.indexOfLast { it in SEPARATORS } + 1
        if (addChips(field, value.substring(0, cut))) {
            setDraft(field, value.substring(cut).trimStart())
        } else {
            setDraft(field, value.replace('\n', ' '))
        }
    }

    fun commitDraft(field: ChipField) {
        if (addChips(field, draft(field))) setDraft(field, "")
    }

    fun removeChip(field: ChipField, index: Int) {
        val chips = state.value.chips(field)
        if (index in chips.indices) setChips(field, chips.filterIndexed { i, _ -> i != index })
    }

    /** Replaces one chip in place. Blank text removes it; separators split it into several chips. */
    fun replaceChip(field: ChipField, index: Int, text: String) {
        val chips = state.value.chips(field)
        if (index !in chips.indices) return
        val room = IngredientParser.MAX_CHIPS - chips.size + 1
        val replacement = IngredientParser.parse(text).take(room)
        val head = IngredientParser.merge(chips.take(index), replacement)
        setChips(field, IngredientParser.merge(head, chips.drop(index + 1)))
    }

    /** The language of the recipes; the interface keeps its own. */
    fun setRecipeLanguage(language: AppLanguage) {
        mutableState.update { it.copy(language = language) }
        viewModelScope.launch { settings.update { it.copy(recipeLanguage = language) } }
    }

    fun setUnits(units: UnitSystem) {
        mutableState.update { it.copy(units = units) }
        viewModelScope.launch { settings.update { it.copy(units = units) } }
    }

    fun setAllowExtras(allow: Boolean) {
        mutableState.update { it.copy(allowExtras = allow) }
        viewModelScope.launch { settings.update { it.copy(allowExtras = allow) } }
    }

    fun setMinutes(value: Int) {
        val minutes = value.coerceIn(MINUTES)
        saved[KEY_MINUTES] = minutes
        saved[KEY_MINUTES_BASE] = latest.defaultMinutes
        mutableState.update { it.copy(minutes = minutes) }
        viewModelScope.launch { settings.update { it.copy(defaultMinutes = minutes) } }
    }

    fun setServings(value: Int) {
        val servings = value.coerceIn(SERVINGS)
        saved[KEY_SERVINGS] = servings
        saved[KEY_SERVINGS_BASE] = latest.defaultServings
        mutableState.update { it.copy(servings = servings) }
        viewModelScope.launch { settings.update { it.copy(defaultServings = servings) } }
    }

    fun canGenerate(current: InputUiState): Boolean = current.loaded &&
        current.modelReady &&
        !avoidWouldBeLost(current) &&
        (current.ingredients.isNotEmpty() || IngredientParser.parse(draft(ChipField.INGREDIENTS)).isNotEmpty())

    /** Includes text still being typed. Null when generation isn't possible. */
    fun buildRequest(): RecipeRequest? {
        if (!canGenerate(state.value)) return null
        ChipField.entries.forEach(::commitDraft)
        val current = state.value
        if (current.ingredients.isEmpty()) return null
        return RecipeRequest(
            ingredients = current.ingredients,
            maxMinutes = current.minutes,
            servings = current.servings,
            avoid = current.avoid,
            staples = current.staples,
            language = current.language,
            allowExtras = current.allowExtras,
            units = current.units
        )
    }

    /** True when a full list would silently drop an avoided food that is still being typed. */
    private fun avoidWouldBeLost(current: InputUiState) =
        current.avoid.size >= IngredientParser.MAX_CHIPS && draft(ChipField.AVOID).isNotBlank()

    /** Returns false when the list is full and nothing could be taken from [text]. */
    private fun addChips(field: ChipField, text: String): Boolean {
        val added = IngredientParser.parse(text)
        if (added.isEmpty()) return true
        val chips = state.value.chips(field)
        if (chips.size >= IngredientParser.MAX_CHIPS) return false
        setChips(field, IngredientParser.merge(chips, added))
        return true
    }

    private fun setDraft(field: ChipField, value: String) {
        drafts[field] = value
        saved[field.draftKey] = value
    }

    private fun setChips(field: ChipField, chips: List<String>) {
        saved[field.key] = ArrayList(chips)
        when (field) {
            ChipField.AVOID -> saved[field.baseKey] = ArrayList(latest.avoid)
            ChipField.STAPLES -> saved[field.baseKey] = ArrayList(latest.staples)
            ChipField.INGREDIENTS -> Unit
        }
        mutableState.update { it.withChips(field, chips) }
    }

    private fun applySettings(new: AppSettings) {
        latest = new
        val avoid = rebase(ChipField.AVOID, new.avoid)
        val staples = rebase(ChipField.STAPLES, new.staples)
        val minutes = override(KEY_MINUTES, KEY_MINUTES_BASE, new.defaultMinutes)
        val servings = override(KEY_SERVINGS, KEY_SERVINGS_BASE, new.defaultServings)
        mutableState.update {
            it.copy(
                loaded = true,
                language = new.recipeLanguage ?: new.language,
                allowExtras = new.allowExtras,
                units = new.units,
                avoid = avoid,
                staples = staples,
                minutes = minutes.coerceIn(MINUTES),
                servings = servings.coerceIn(SERVINGS)
            )
        }
    }

    private fun rebase(field: ChipField, current: List<String>): List<String> {
        val edited = savedList(field.key) ?: return current
        val base = savedList(field.baseKey).orEmpty()
        if (base == current) return edited
        val removed = (base - current.toSet()).map { it.lowercase() }.toSet()
        val kept = edited.filterNot { it.lowercase() in removed }
        // Additions from the settings go first so that the chip limit can't drop them.
        val result = IngredientParser.merge(current - base.toSet(), kept)
        saved[field.key] = ArrayList(result)
        saved[field.baseKey] = ArrayList(current)
        return result
    }

    /** A changed default replaces an earlier local edit. */
    private fun override(key: String, baseKey: String, default: Int): Int {
        val edited = saved.get<Int>(key) ?: return default
        if (saved.get<Int>(baseKey) == default) return edited
        saved.remove<Int>(key)
        return default
    }

    private fun savedList(key: String): List<String>? = saved.get<ArrayList<String>>(key)

    companion object {
        val MINUTES = 5..180
        val SERVINGS = 1..12
        const val MINUTES_STEP = 5

        private const val SEPARATORS = ",;\n"
        private const val KEY_MINUTES = "minutes"
        private const val KEY_MINUTES_BASE = "minutesBase"
        private const val KEY_SERVINGS = "servings"
        private const val KEY_SERVINGS_BASE = "servingsBase"
        private val ChipField.key get() = name
        private val ChipField.baseKey get() = "${name}_base"
        private val ChipField.draftKey get() = "${name}_draft"

        private fun insertedText(old: String, new: String): String {
            val prefix = old.commonPrefixWith(new).length
            val suffix = old.substring(prefix).commonSuffixWith(new.substring(prefix)).length
            return new.substring(prefix, new.length - suffix)
        }

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { InputViewModel(container.settings, container.models, createSavedStateHandle()) }
        }
    }
}
