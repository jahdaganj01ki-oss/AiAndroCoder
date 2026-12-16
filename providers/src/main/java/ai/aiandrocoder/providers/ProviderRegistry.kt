package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.llm.ModelInfo

/** Built-in provider presets; generic providers carry a user-supplied base URL. */
object ProviderRegistry {

    data class Preset(
        val kind: ProviderKind,
        val defaultId: String,
        val displayName: String,
        val baseUrl: String
    )

    val presets: List<Preset> = listOf(
        Preset(ProviderKind.NVIDIA_NIM, "nvidia-nim", "NVIDIA NIM", ProvidersInfo.NVIDIA_NIM_BASE_URL),
        Preset(ProviderKind.OPENROUTER, "openrouter", "OpenRouter", ProvidersInfo.OPENROUTER_BASE_URL),
        Preset(ProviderKind.KILO_GATEWAY, "kilo-gateway", "Kilo Gateway", ProvidersInfo.KILO_GATEWAY_BASE_URL),
        Preset(ProviderKind.GENERIC_OPENAI, "generic", "OpenAI-kompatibel", "")
    )

    fun preset(kind: ProviderKind): Preset = presets.first { it.kind == kind }

    /** Creates an empty provider config from a preset (accounts are added in the UI). */
    fun createProvider(kind: ProviderKind, baseUrlOverride: String? = null, idSuffix: String = ""): ProviderConfig {
        val preset = preset(kind)
        return ProviderConfig(
            id = preset.defaultId + idSuffix,
            kind = kind,
            displayName = preset.displayName,
            baseUrl = baseUrlOverride ?: preset.baseUrl
        )
    }

    /** Free-model filter for the model catalog (OpenRouter `:free` ids and zero pricing). */
    fun freeModels(models: List<ModelInfo>): List<ModelInfo> = models.filter { it.isFree }
}
