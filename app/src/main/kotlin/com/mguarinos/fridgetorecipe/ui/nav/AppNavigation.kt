package com.mguarinos.fridgetorecipe.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.ui.chat.ChatScreen
import com.mguarinos.fridgetorecipe.ui.chat.ChatViewModel
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsScreen
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsViewModel
import com.mguarinos.fridgetorecipe.ui.diagnostics.StatsScreen
import com.mguarinos.fridgetorecipe.ui.diagnostics.StatsViewModel
import com.mguarinos.fridgetorecipe.ui.input.InputScreen
import com.mguarinos.fridgetorecipe.ui.input.InputViewModel
import com.mguarinos.fridgetorecipe.ui.licences.LicencesScreen
import com.mguarinos.fridgetorecipe.ui.race.RaceScreen
import com.mguarinos.fridgetorecipe.ui.race.RaceViewModel
import com.mguarinos.fridgetorecipe.ui.results.ResultsScreen
import com.mguarinos.fridgetorecipe.ui.results.ResultsViewModel
import com.mguarinos.fridgetorecipe.ui.saved.SavedDetailScreen
import com.mguarinos.fridgetorecipe.ui.saved.SavedDetailViewModel
import com.mguarinos.fridgetorecipe.ui.saved.SavedListScreen
import com.mguarinos.fridgetorecipe.ui.saved.SavedListViewModel
import com.mguarinos.fridgetorecipe.ui.settings.AboutScreen
import com.mguarinos.fridgetorecipe.ui.settings.SettingsScreen
import com.mguarinos.fridgetorecipe.ui.settings.SettingsViewModel
import com.mguarinos.fridgetorecipe.ui.setup.SetupScreen
import com.mguarinos.fridgetorecipe.ui.setup.SetupViewModel
import com.mguarinos.fridgetorecipe.ui.welcome.WelcomeScreen
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable data object WelcomeKey : NavKey

@Serializable data object SetupKey : NavKey

@Serializable data object InputKey : NavKey

@Serializable data class ResultsKey(val request: RecipeRequest) : NavKey

@Serializable data object SavedListKey : NavKey

@Serializable data class SavedDetailKey(val id: Long) : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object AboutKey : NavKey

@Serializable data object LicencesKey : NavKey

@Serializable data object DiagnosticsKey : NavKey

@Serializable data object StatsKey : NavKey

@Serializable data class ChatKey(val recipe: Recipe? = null, val avoid: List<String> = emptyList()) : NavKey

@Serializable data object RaceKey : NavKey

@Composable
fun AppNavigation(container: AppContainer) {
    val start by produceState<NavKey?>(null) {
        val settings = container.settings.settings.first()
        val ready = settings.disclaimerAccepted && container.models.installedFile(settings.activeModelId) != null
        value = when {
            !settings.disclaimerAccepted -> WelcomeKey
            ready -> InputKey
            else -> SetupKey
        }
    }
    start?.let { AppBackStack(container, it) }
}

@Composable
private fun AppBackStack(container: AppContainer, start: NavKey) {
    val backStack = rememberNavBackStack(start)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    val open: (NavKey) -> Unit = { if (backStack.lastOrNull() != it) backStack.add(it) }

    NavDisplay(
        backStack = backStack,
        onBack = back,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = entryProvider {
            entry<WelcomeKey> {
                WelcomeScreen(
                    onStart = {
                        backStack.add(SetupKey)
                        backStack.remove(WelcomeKey)
                    }
                )
            }
            entry<SetupKey> {
                SetupScreen(
                    vm = viewModel(factory = SetupViewModel.factory(container)),
                    onDone = {
                        backStack.add(InputKey)
                        backStack.removeAll { it != InputKey }
                    },
                    onOpenDiagnostics = { open(DiagnosticsKey) }
                )
            }
            entry<InputKey> {
                InputScreen(
                    vm = viewModel(factory = InputViewModel.factory(container)),
                    onGenerate = { open(ResultsKey(it)) },
                    onOpenSaved = { open(SavedListKey) },
                    onOpenSettings = { open(SettingsKey) },
                    onOpenSetup = { open(SetupKey) },
                    onOpenChat = { open(ChatKey()) },
                    onOpenRace = { open(RaceKey) }
                )
            }
            entry<ResultsKey> { key ->
                ResultsScreen(
                    viewModel(factory = ResultsViewModel.factory(container, key.request)),
                    onBack = back,
                    onAsk = { open(ChatKey(it, key.request.avoid)) }
                )
            }
            entry<SavedListKey> {
                SavedListScreen(
                    vm = viewModel(factory = SavedListViewModel.factory(container)),
                    onOpen = { open(SavedDetailKey(it)) },
                    onBack = back
                )
            }
            entry<SavedDetailKey> { key ->
                SavedDetailScreen(viewModel(factory = SavedDetailViewModel.factory(container, key.id)), onBack = back)
            }
            entry<SettingsKey> {
                SettingsScreen(
                    vm = viewModel(factory = SettingsViewModel.factory(container)),
                    onOpenSetup = { open(SetupKey) },
                    onOpenLicences = { open(LicencesKey) },
                    onOpenDiagnostics = { open(DiagnosticsKey) },
                    onOpenStats = { open(StatsKey) },
                    onOpenAbout = { open(AboutKey) },
                    onBack = back
                )
            }
            entry<AboutKey> { AboutScreen(onOpenLicences = { open(LicencesKey) }, onBack = back) }
            entry<LicencesKey> { LicencesScreen(onBack = back) }
            entry<DiagnosticsKey> {
                DiagnosticsScreen(
                    vm = viewModel(factory = DiagnosticsViewModel.factory(container)),
                    onOpenStats = { open(StatsKey) },
                    onBack = back
                )
            }
            entry<ChatKey> { key ->
                ChatScreen(viewModel(factory = ChatViewModel.factory(container, key.recipe, key.avoid)), onBack = back)
            }
            entry<RaceKey> { RaceScreen(viewModel(factory = RaceViewModel.factory(container)), onBack = back) }
            entry<StatsKey> { StatsScreen(viewModel(factory = StatsViewModel.factory(container)), onBack = back) }
        }
    )
}
