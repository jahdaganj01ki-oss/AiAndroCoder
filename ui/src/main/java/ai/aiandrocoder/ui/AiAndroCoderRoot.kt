package ai.aiandrocoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ai.aiandrocoder.core.CoreInfo
import ai.aiandrocoder.ui.theme.AiAndroCoderTheme

/**
 * Root composable. M0 shows a placeholder screen that proves the module
 * wiring (app -> ui -> core) compiles and runs. Real navigation arrives
 * with the onboarding milestone.
 */
@Composable
fun AiAndroCoderRoot() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "AiAndroCoder",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Meilenstein 0: Fundament steht.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                text = "Config-Schema v${CoreInfo.CONFIG_SCHEMA_VERSION}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AiAndroCoderRootPreview() {
    AiAndroCoderTheme {
        AiAndroCoderRoot()
    }
}
