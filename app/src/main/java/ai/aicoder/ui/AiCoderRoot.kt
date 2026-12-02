package ai.aicoder.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ai.aicoder.AiCoderApp
import ai.aicoder.AppViewModel

@Composable
fun AiCoderRoot() {
    val navController = rememberNavController()
    val viewModel: AppViewModel = viewModel(
        factory = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(
            androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application,
        ),
    )

    Surface(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = "onboarding") {
            composable("onboarding") {
                OnboardingScreen(
                    onFinish = { uri ->
                        viewModel.setProjectFolder(uri)
                        navController.navigate("chat") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    },
                    onSkip = {
                        navController.navigate("chat") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    },
                )
            }

            composable("chat") {
                ChatScreen(
                    onCancel = { viewModel.cancel() },
                    onModeChange = { mode -> viewModel.setSessionMode(mode) },
                    onSend = { prompt -> viewModel.sendPrompt(prompt) },
                    onExecutePlan = { strategy -> viewModel.executePlan(strategy) },
                )
            }
        }
    }
}