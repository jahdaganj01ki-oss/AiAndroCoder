package ai.aicoder.agent

import ai.aicoder.core.StepStatus
import ai.aicoder.data.PlanStepEntity
import kotlinx.serialization.Serializable

/** A single step within an execution plan. */
@Serializable
data class PlanStep(
    val id: String,
    val title: String,
    val detail: String = "",
    val status: StepStatus = StepStatus.OPEN,
    val files: List<String> = emptyList(),
    val risks: List<String> = emptyList(),
    val orderIndex: Int = 0,
)

/** A structured, persistable plan for a session. */
@Serializable
data class PlanRecord(
    val id: String,
    val sessionId: String,
    val title: String,
    val steps: List<PlanStep> = emptyList(),
    val risks: List<String> = emptyList(),
)

/** Mapping between domain [PlanStep] and its Room entity. */
object PlanMappers {

    fun toEntity(step: PlanStep, sessionId: String): PlanStepEntity = PlanStepEntity(
        id = step.id,
        sessionId = sessionId,
        title = step.title,
        detail = step.detail,
        status = step.status.name,
        filesJson = PlanJson.encode(step.files),
        risksJson = PlanJson.encode(step.risks),
        orderIndex = step.orderIndex,
    )

    fun fromEntity(entity: PlanStepEntity): PlanStep = PlanStep(
        id = entity.id,
        title = entity.title,
        detail = entity.detail,
        status = runCatching { StepStatus.valueOf(entity.status) }.getOrDefault(StepStatus.OPEN),
        files = PlanJson.decode(entity.filesJson),
        risks = PlanJson.decode(entity.risksJson),
        orderIndex = entity.orderIndex,
    )
}

/** Small JSON helper for string lists stored in Room columns. */
object PlanJson {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    fun encode(list: List<String>): String =
        kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.builtins.serializer<String>())
            .let { ser -> json.encodeToString(ser, list) }

    fun decode(raw: String): List<String> =
        runCatching {
            val ser = kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.builtins.serializer<String>())
            json.decodeFromString(ser, raw)
        }.getOrDefault(emptyList())
}