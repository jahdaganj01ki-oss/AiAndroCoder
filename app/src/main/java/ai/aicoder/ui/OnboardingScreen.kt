package ai.aicoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.basicText
import androidx.compose.foundation.text.keyboardActions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Dialog
import androidx.compose.material3.DialogPane
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ImageBitmap
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Tooltip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveState
import androidx.compose.runtime.saveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.LayoutUnit
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.highlight
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.sideeffect.closeKeyboard
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardShortcut
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.rememberSaveable
import androidx.activity.compose.backHandler
import androidx.activity.compose.glideAppGlideAppGlideAppGlideAppGlide
import androidx.documentfile.provider.DocumentFile
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityResultContracts
import androidx.core.view.hideSoftInputFromWindow
import androidx.compose.ui.nativeerror.NativeError
import android.widget.Toast
import java.util.concurrent.CompletionException

@Composable
fun OnboardingScreen(
    onFinish: (Uri) -> Unit,
    onSkip: () -> Unit,
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = onFinish,
    )

    var selectedFolder by remember { mutableStateOf<Uri?>(null) }
    var providerSelected by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf<String?>(null) }
    var apiKey by remember { mutableStateOf("") }
    var selectedAlias by remember { mutableStateOf<String?>("default") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopAppBar(
            title = {
                Text("Willkommen bei AiAndroCoder")
            },
            navigationIcon = {
                IconButton(onClick = onSkip) {
                    Icon(Icons.Filled.ArrowBack, "Zurück")
                }
            },
        )

        if (error?.isNotEmpty() == true) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                elevation = 8.dp,
            ) {
                Text(
                    text = error,
                    style = androidx.compose.material3.Typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "Bitte wähle einen Provider und gib deinen API-Schlüssel ein.",
            style = androidx.compose.material3.Typography.headlineSmall,
            textAlign = androidx.compose.ui.Alignment.Center,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Provider Dropdown
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Provider: ")
            DropdownMenu(
                expanded = true,
                onDismissRequest = {},
            ) {
                DropdownMenuItem(onClick = { providerSelected = "openrouter"; closeDropdown() }) {
                    Text("OpenRouter")
                }
                DropdownMenuItem(onClick = { providerSelected = "nvidia"; closeDropdown() }) {
                    Text("NVIDIA NIM")
                }
                DropdownMenuItem(onClick = { providerSelected = "kilo"; closeDropdown() }) {
                    Text("Kilo Gateway")
                }
            }
            // placeholder for selected
            val providerStr = providerSelected ?: "Provider wählen"
            OutlinedTextField(
                value = providerStr,
                readOnly = true,
                placeholder = "Provider",
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Account/Key input
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API-Schlüssel") },
            keyboardType = KeyboardType.Text,
            singleLine = true,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Account label / weight
        OutlinedTextField(
            value = accountId ?: "auto-generiert",
            onValueChange = { accountId = it },
            label = { Text("Account-ID") },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Alias selection
        OutlinedTextField(
            value = selectedAlias ?: "default",
            onValueChange = { selectedAlias = it },
            label = { Text("Modell-Alias") },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = {
                // Basic validation
                if (providerSelected == null || providerSelected.isBlank()) {
                    error = "Bitte Provider wählen"
                    return@Column
                }
                if (apiKey.isBlank()) {
                    error = "API-Schlüssel fehlt"
                    return@Column
                }

                // Create account if not exists, then persist key
                val accountLabel = accountId?.takeIf { it.isNotBlank() } ?: "primary"
                val weight = 100
                val costLimit = 0.0

                viewModel.saveConfig { cfg ->
                    cfg.copy(providers = cfg.providers.map { p ->
                        if (p.id == providerSelected) {
                            val updated = p.copy(
                                accounts = p.accounts + ai.aicoder.core.AccountConfig(
                                    id = accountId ?: UUID.randomUUID().toString(),
                                    label = accountLabel,
                                    weight = weight,
                                    costLimit = costLimit,
                                )
                            )
                        } else p
                    })
                }

                viewModel.setAccountKey(providerSelected, apiKey) // simplified key handling

                // Pick folder
                launcher.launch(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                )
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = providerSelected != null && !providerSelected.isBlank() && !apiKey.isBlank(),
        ) {
            Text("Fertigstellen")
        }
    }
}