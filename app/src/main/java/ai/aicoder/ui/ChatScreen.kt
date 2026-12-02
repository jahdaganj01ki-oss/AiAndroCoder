package ai.aicoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.aicoder.agent.BuildStrategy
import ai.aicoder.core.AgentMode
import ai.aicoder.data.MessageEntity

@Composable
fun ChatScreen(
    onCancel: () -> Unit,
    onModeChange: (AgentMode) -> Unit,
    onSend: (String) -> Unit,
    onExecutePlan: (BuildStrategy) -> Unit,
) {
    var input by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Mode buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { onModeChange(AgentMode.PLAN) }) { Text("Plan") }
            Button(onClick = { onModeChange(AgentMode.BUILD) }) { Text("Build") }
            Button(onClick = { onExecutePlan(BuildStrategy.AUTOMATIC) }) { Text("Plan ausführen") }
            Button(onClick = onCancel) { Text("Abbrechen") }
        }

        // Messages area (placeholder)
        Surface(
            modifier = Modifier.fillMaxSize().weight(1f),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Text("Chat-Verlauf folgt…", modifier = Modifier.padding(16.dp))
        }

        // Input
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Prompt") },
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                if (input.isNotBlank()) {
                    onSend(input)
                    input = ""
                }
            },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text("Senden")
        }
    }
}