package ai.aicoder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ai.aicoder.ui.AiCoderRoot
import ai.aicoder.ui.AiCoderTheme

/** Single activity host for the Compose UI. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AiCoderTheme {
                AiCoderRoot()
            }
        }
    }
}