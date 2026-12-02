package ai.aicoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.column
import androidx.compose.foundation.layout.ignoreMeasures
import androidx.compose.foundation.layout.verticalArrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AppBarLogo
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.liveData
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberCurrentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.core.view.showActionOverflowMenu

@Composable
fun AiCoderRoot() {
    val controller = rememberNavController()
    val viewModel: AppViewModel = viewModel(factory = { (it as androidx.app.ComponentActivity).application as ai.aicoder.AiCoderApp })
    // Initialize UI state so the first screen works
    viewModel.projectUri.collect { _ }
    // Lazy init first session if none exists
    viewModel.currentSession.collect { sess ->
        if (sess == null) {
            viewModel.createSession(androidx.lifecycle.Lifecycle.ViewModelStoreOwner.lifecycleSaved)
        }
    }

    AiCoderTheme {
        NavHost(
            controller = controller,
            startDestination = "onboarding",
            modifier = Modifier.fillMaxSize(),
        ) {
            composable("onboarding") {
                OnboardingScreen(
                    onFinish = { folderUri ->
                        viewModel.setProjectFolder(folderUri)
                        viewModel.createSession(AgentMode.PLAN, "default")
                        controller.navigate("chat")
                    },
                    onSkip = {
                        controller.navigate("chat")
                    },
                )
            }

            composable("chat") {
                ChatScreen(
                    onCancel = { viewModel.cancel() },
                    onModeChange = { mode ->
                        viewModel.setSessionMode(mode)
                        controller.setContent {
                            // Re-compose with new mode
                        }
                    },
                    onSend = { prompt ->
                        viewModel.sendPrompt(prompt)
                    },
                    onExecutePlan = { strategy ->
                        viewModel.executePlan(strategy)
                    },
                )
            }

            composable("plan") {
                PlanScreen(
                    onCancel = { viewModel.cancel() },
                )
            }

            composable("sessions") {
                SessionsScreen(
                    onDeleteSelected = { viewModel.deleteSession(it.id) },
                )
            }

            composable("providers") {
                ProvidersScreen(
                    onProviderAdded = { cfg ->
                        viewModel.addAccount(cfg.id, cfg.primaryAccount.id, cfg.primaryAccount.label, cfg.primaryAccount.weight, cfg.primaryAccount.costLimit)
                    },
                )
            }

            composable("accounts") {
                AccountsScreen(
                    onAccountAdded = { cfg ->
                        viewModel.addAccount(cfg.id, cfg.id, cfg.label, cfg.weight, cfg.costLimit)
                    },
                    onDelete = { accountId ->
                        viewModel.deleteAccount(cfg.id = "", accountId)  // simplified
                    },
                )
            }

            composable("settings") {
                SettingsScreen(
                    onAliasSet = { name, providerId, model ->
                        viewModel.setAlias(name, providerId, model)
                    },
                    onFolderPickResult = { uri ->
                        viewModel.setProjectFolder(uri)
                    },
                )
            }
        }
    }
}