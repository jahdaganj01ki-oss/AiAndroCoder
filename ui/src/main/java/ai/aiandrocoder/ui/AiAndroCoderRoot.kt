package ai.aiandrocoder.ui

import ai.aiandrocoder.ui.github.GitHubScreen
import ai.aiandrocoder.ui.github.GitHubViewModel
import ai.aiandrocoder.ui.projects.ProjectScreen
import ai.aiandrocoder.ui.projects.ProjectViewModel
import ai.aiandrocoder.ui.projects.ProjectsScreen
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector

private enum class Tab(val label: String, val icon: ImageVector) {
    AGENTS("Agenten", Icons.Filled.Home),
    PROVIDERS("Provider", Icons.Filled.Person),
    ROUTING("Wechsel", Icons.Filled.Refresh),
    STATS("Statistik", Icons.Filled.List)
}

/**
 * Root composable: onboarding gate, then the agent-centric bottom
 * navigation. The test chat opens as a session from the agents home.
 */
@Composable
fun AiAndroCoderRoot(dependencies: AppDependencies) {
    val viewModel = remember { ProvidersViewModel(dependencies) }
    val state by viewModel.state.collectAsState()
    val projectViewModel = remember { ProjectViewModel(dependencies) }
    val projectState by projectViewModel.state.collectAsState()
    val githubViewModel = remember { GitHubViewModel(dependencies) }
    var tab by remember { mutableStateOf(Tab.AGENTS) }
    var modelsForProvider by remember { mutableStateOf<String?>(null) }
    var chatOpen by remember { mutableStateOf(false) }
    var githubOpen by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !state.loaded -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            state.onboardingNeeded -> OnboardingScreen(state, viewModel)
            else -> Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        Tab.entries.forEach { entry ->
                            NavigationBarItem(
                                selected = tab == entry && modelsForProvider == null && !chatOpen && !githubOpen,
                                onClick = {
                                    tab = entry
                                    modelsForProvider = null
                                    chatOpen = false
                                    githubOpen = false
                                },
                                icon = { Icon(entry.icon, contentDescription = entry.label) },
                                label = { Text(entry.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    val modelsProviderId = modelsForProvider
                    when {
                        githubOpen -> GitHubScreen(
                            viewModel = githubViewModel,
                            onBack = { githubOpen = false },
                            onImported = { record ->
                                githubOpen = false
                                projectViewModel.reloadProjects()
                                projectViewModel.selectProject(record.id)
                            }
                        )
                        chatOpen -> TestChatScreen(state, viewModel, onBack = { chatOpen = false })
                        modelsProviderId != null -> ModelCatalogScreen(
                            providerId = modelsProviderId,
                            state = state,
                            viewModel = viewModel,
                            onBack = { modelsForProvider = null }
                        )
                        tab == Tab.AGENTS && projectState.selected != null -> ProjectScreen(
                            state = projectState,
                            viewModel = projectViewModel,
                            githubViewModel = githubViewModel
                        )
                        tab == Tab.AGENTS -> ProjectsScreen(
                            state = projectState,
                            viewModel = projectViewModel,
                            onOpenTestChat = { chatOpen = true },
                            onOpenProviders = { tab = Tab.PROVIDERS },
                            onOpenGitHub = { githubOpen = true }
                        )
                        tab == Tab.PROVIDERS -> ProvidersScreen(
                            state = state,
                            viewModel = viewModel,
                            onOpenModels = { modelsForProvider = it }
                        )
                        tab == Tab.ROUTING -> RoutingSettingsScreen(state, viewModel)
                        tab == Tab.STATS -> StatsScreen(state)
                    }
                }
            }
        }
    }
}
