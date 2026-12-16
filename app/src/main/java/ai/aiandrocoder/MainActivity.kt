package ai.aiandrocoder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ai.aiandrocoder.ui.AiAndroCoderRoot
import ai.aiandrocoder.ui.theme.AiAndroCoderTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AiAndroCoderApp).container
        setContent {
            AiAndroCoderTheme {
                AiAndroCoderRoot(container)
            }
        }
    }
}
