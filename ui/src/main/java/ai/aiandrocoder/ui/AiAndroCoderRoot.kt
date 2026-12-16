package ai.aiandrocoder.ui

import ai.aiandrocoder.ui.providers.ModelCatalogScreen
import ai.aiandrocoder.ui.providers.OnboardingScreen
import ai.aiandrocoder.ui.providers.ProvidersScreen
import ai.aiandrocoder.ui.providers.ProvidersViewModel
import ai.aiandrocoder.ui.providers.RoutingSettingsScreen
import ai.aiandrocoder.ui.providers.StatsScreen
import ai.aiandrocoder.ui.providers.TestChatScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

private enum class Tab(val label: String) {
    PROVIDERS("Provider"),
    ROUTING("Wechsel"),
    STATS("Statistik"),
    CHAT("Test-Chat")
}

/**
 * Root composable: onboarding gate, then bottom navigation across the
 * provider management screens of milestone M2.
 */
@Composable
fun AiAndroCoderRoot(dependencies: AppDependencies) {
    val viewModel = remember { ProvidersViewModel(dependencies) }
    val state by viewModel.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.PROVIDERS) }
    var modelsForProvider by remember { mutableStateOf<String?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !state.loaded -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.onboardingNeeded -> OnboardingScreen(state, viewModel)
            else -> Scaffold(
                bottomBar = {
                    NavigationBar {
                        Tab.entries.forEach { entry ->
                            NavigationBarItem(
                                selected = tab == entry && modelsForProvider == null,
                                onClick = {
                                    tab = entry
                                    modelsForProvider = null
                                },
                                icon = { Text(entry.label.take(1)) },
                                label = { Text(entry.label) }
                            )
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    val modelsProviderId = modelsForProvider
                    when {
                        modelsProviderId != null -> ModelCatalogScreen(
                            providerId = modelsProviderId,
                            state = state,
                            viewModel = viewModel,
                            onBack = { modelsForProvider = null }
                        )
                        tab == Tab.PROVIDERS -> ProvidersScreen(
                            state = state,
                            viewModel = viewModel,
                            onOpenModels = { modelsForProvider = it }
                        )
                        tab == Tab.ROUTING -> RoutingSettingsScreen(state, viewModel)
                        tab == Tab.STATS -> StatsScreen(state)
                        tab == Tab.CHAT -> TestChatScreen(state, viewModel)
                    }
                }
            }
        }
    }
}
