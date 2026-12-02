package ai.aicoder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.aicoder.data.MessageEntity

@Composable
fun MessageBubble(message: MessageEntity, modifier: Modifier = Modifier) {
    val isUser = message.role == "user"
    Column(
        modifier = modifier
            .background(
                if (isUser) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface,
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = when (message.role) {
                "user" -> "Du: " + message.content
                "assistant" -> "Agent: " + message.content
                "tool" -> "Tool: " + message.content
                else -> message.content
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isUser) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}