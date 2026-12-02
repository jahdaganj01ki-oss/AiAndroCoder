package ai.aicoder.agent

import ai.aicoder.core.AgentConfig
import ai.aicoder.core.AgentMode
import ai.aicoder.core.AppLog
import ai.aicoder.core.RouteTarget
import ai.aicoder.core.StepStatus
import ai.aicoder.data.PlanStepDao
import ai.aicoder.data.ProjectStore

/** How a build run proceeds through the plan. */
enum class BuildStrategy { STEPWISE, AUTOMATIC }

/** Error handling choice for a failed step. */
enum class FailureAction { RETRY, SKIP, ABORT }

/** Executes plan steps in BUILD mode, tracking per-step status. */
class BuildRunner(
    private val loop: AgentLoop,
    private val project: ProjectStore,
    private val planSteps: PlanStepDao,
) {

    interface Callbacks {
        fun onStatus(step: PlanStep, status: StepStatus) {}
        /** Invoked before each step in STEPWISE mode; return true to proceed. */
        suspend fun confirmStep(step: PlanStep): Boolean = true
        /** Invoked on failure; return the chosen action. */
        suspend fun onFailure(step: PlanStep, error: Throwable): FailureAction = FailureAction.ABORT
    }

    suspend fun run(
        sessionId: String,
        steps: List<PlanStep>,
        model: String,
        targets: List<RouteTarget>,
        agentConfig: AgentConfig,
        strategy: BuildStrategy,
        callbacks: Callbacks = object : Callbacks {},
    ) {
        val systemPrompt = AgentLoop.buildSystemPrompt(project, AgentMode.BUILD)
        for (step in steps) {
            if (strategy == BuildStrategy.STEPWISE && !callbacks.confirmStep(step)) {
                AppLog.i("Step skipped by user: ${step.title}")
                continue
            }
            var status = awaitStatus(step.id, sessionId)
            if (status == StepStatus.DONE) continue
            update(sessionId, step, StepStatus.ACTIVE, callbacks)
            val result = executeStep(sessionId, step, model, targets, agentConfig, systemPrompt)
            if (result.ok) {
                update(sessionId, step, StepStatus.DONE, callbacks)
            } else {
                update(sessionId, step, StepStatus.FAILED, callbacks)
                when (callbacks.onFailure(step, result.error ?: RuntimeException("failed"))) {
                    FailureAction.RETRY -> {
                        val retry = executeStep(sessionId, step, model, targets, agentConfig, systemPrompt)
                        update(sessionId, step, if (retry.ok) StepStatus.DONE else StepStatus.FAILED, callbacks)
                    }

                    FailureAction.SKIP -> continue
                    FailureAction.ABORT -> return
                }
            }
        }
    }

    private data class StepResult(val ok: Boolean, val error: Throwable?)

    private suspend fun executeStep(
        sessionId: String,
        step: PlanStep,
        model: String,
        targets: List<RouteTarget>,
        agentConfig: AgentConfig,
        systemPrompt: String,
    ): StepResult {
        val prompt = buildString {
            append(step.title)
            if (step.detail.isNotBlank()) append("\n\n").append(step.detail)
            if (step.files.isNotEmpty()) append("\n\nFiles: ").append(step.files.joinToString(", "))
        }
        val request = LoopRequest(
            sessionId = sessionId,
            prompt = prompt,
            mode = AgentMode.BUILD,
            model = model,
            targets = targets,
            agentConfig = agentConfig,
            systemPrompt = systemPrompt,
        )
        val result = loop.run(request)
        return StepResult(
            ok = !result.timedOut,
            error = if (result.timedOut) RuntimeException("Step timed out") else null,
        )
    }

    private suspend fun update(
        sessionId: String,
        step: PlanStep,
        status: StepStatus,
        callbacks: Callbacks,
    ) {
        val updated = step.copy(status = status)
        planSteps.upsert(PlanMappers.toEntity(updated, sessionId))
        callbacks.onStatus(updated, status)
    }

    private suspend fun awaitStatus(stepId: String, sessionId: String): StepStatus {
        val steps = planSteps.getForSession(sessionId)
        val found = steps.firstOrNull { it.id == stepId } ?: return StepStatus.OPEN
        return runCatching { StepStatus.valueOf(found.status) }.getOrDefault(StepStatus.OPEN)
    }
}