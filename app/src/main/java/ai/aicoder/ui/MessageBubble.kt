package ai.aicoder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Chip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun MessageBubble(mod: androidx.compose.ui.Modifier = Modifier, message: ai.aicoder.data.MessageEntity) {
    var isUser by remember { message.role == "user" }
    Column(
        modifier = Modifier.padding(4.dp),
        arrangement = Arrangement.End,
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            text = when {
                message.role == "user" -> "Du: " + message.content
                message.role == "assistant" -> "Agent: " + message.content
                message.role == "tool" -> "Tool: " + message.content
                else -> message.content
            },
            style = androidx.compose.material3.Typography.bodyMedium,
            modifier = Modifier
                .background(
                    if (isUser) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.material3.MaterialTheme.colorScheme.surface,
                    androidx.compose.ui.unit.dp(16),
                )
                .padding(if (isUser) 4.dp else 16.dp,
                    if (isUser) 4.dp else 16.dp,
                    4.dp,
                    4.dp),
        )
    }
}