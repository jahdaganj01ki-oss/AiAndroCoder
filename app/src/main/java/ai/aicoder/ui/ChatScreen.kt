package ai.aicoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IconButtonScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.text.basicText
import androidx.compose.foundation.text.keyboardActions
import androidx.compose.foundation.text.imePopup
import androidx.compose.material3.ActionButtonInvocation
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Chip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ImageBitmap
import androidx.compose.material3 outlinedTextField
import androidx.compose.material3.Padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.focus.semanticsFocus
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.keyboardDefaults
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.sideeffect.closeKeyboard
import androidx.compose.ui.text.input.KeyboardShortcut
import androidx.compose.ui.text.input.KeyboardShortcutKey
import androidx.compose.ui.text.input.KeyboardShortcutModifiers
import androidx.activity.compose.textKeyboarding
import androidx.activity.compose.textKeyboardingTextKeyboarding
import ai.aicoder.AppViewModel
import ai.aicoder.core.AgentMode
import androidx.compose.foundation.layout.Arrangement

@Composable
fun ChatScreen(
    onCancel: () -> Unit,
    onModeChange: (AgentMode) -> Unit,
    onSend: (String) -> Unit,
    onExecutePlan: (BuildStrategy) -> Unit,
) {
    val viewModel: AppViewModel = viewModel(factory = { (it as androidx.app.ComponentActivity).application as ai.aicoder.AiCoderApp })
    val chat = viewModel.chat
    val messages = viewModel.messages
    val currentMode = viewModel.currentMode
    val projectUri = viewModel.projectUri

    var input by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.Start,
    ) {
        // Chat area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .padding(8.dp),
        ) {
            // Message list
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.ui.unit.dp(8),
                arrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
            ) {
                items(messages.value) { message ->
                    MessageBubble(message = message)
                }
            }
            // Streaming text overlay
            if (chat.value.running && chat.value.streamingText.isNotBlank()) {
                Surface(
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = chat.value.streamingText,
                        style = androidx.compose.material3.Typography.bodyMedium,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }

        // Input area
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Nachricht") },
            keyboardOptions = keyboardOptions(
                ImeAction.Send,
                keyboardType = KeyboardType.Text,
            ),
            onImeAction = {
                onSend(input)
                input = ""
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(4.dp),
        )

        Button(
            onClick = {
                onSend(input)
                input = ""
            },
            modifier = Modifier
                .align(Alignment.EndOfLine.End)
                .padding(8.dp),
            enabled = input.isNotBlank(),
        ) {
            Text("Senden")
        }
    }
}