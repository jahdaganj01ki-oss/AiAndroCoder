package ai.aicoder.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.UUID

@Composable
fun OnboardingScreen(
    onFinish: (Uri) -> Unit,
    onSkip: () -> Unit,
) {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri -> uri?.let(onFinish) },
    )

    var providerSelected by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopAppBar(
            title = { Text("Willkommen bei AiAndroCoder") },
            navigationIcon = {
                IconButton(onClick = onSkip) {
                    Icon(Icons.Filled.ArrowBack, "Zurück")
                }
            },
        )

        if (error != null) {
            Card(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                Text(
                    text = error!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Bitte wähle einen Provider und gib deinen API-Schlüssel ein.",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Provider selection
        Text("Provider:")
        DropdownMenu(
            expanded = providerSelected == null,
            onDismissRequest = {},
        ) {
            listOf("openrouter" to "OpenRouter", "nvidia" to "NVIDIA NIM", "kilo" to "Kilo Gateway").forEach { (id, label) ->
                DropdownMenuItem(
                    onClick = { providerSelected = id },
                    text = { Text(label) },
                )
            }
        }
        Text(providerSelected ?: "Kein Provider gewählt")

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API-Schlüssel") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = accountId,
            onValueChange = { accountId = it },
            label = { Text("Account-ID (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                val pid = providerSelected
                if (pid.isNullOrBlank()) {
                    error = "Bitte Provider wählen"
                    return@Button
                }
                if (apiKey.isBlank()) {
                    error = "API-Schlüssel fehlt"
                    return@Button
                }
                error = null
                launcher.launch(null)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Projektordner wählen")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onSkip,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Überspringen")
        }
    }
}