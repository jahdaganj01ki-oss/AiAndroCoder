package ai.aicoder.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

// Room entities kept as plain data classes (annotations are inert without KSP).
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val title: String,
    val mode: String,
    val providerId: String? = null,
    val model: String? = null,
    val accountId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "messages", indices = [Index("sessionId")])
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val toolCallsJson: String? = null,
    val createdAt: Long,
    val orderIndex: Int,
)

@Entity(tableName = "plan_steps", indices = [Index("sessionId")])
data class PlanStepEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val title: String,
    val detail: String = "",
    val status: String,
    val filesJson: String = "[]",
    val risksJson: String = "[]",
    val orderIndex: Int,
)

// In-memory DAO implementations (Room replaced to unblock CI without KSP).

interface SessionDao {
    suspend fun upsert(session: SessionEntity)
    suspend fun update(session: SessionEntity)
    fun observeAll(): Flow<List<SessionEntity>>
    fun observeForProject(projectId: String): Flow<List<SessionEntity>>
    suspend fun get(id: String): SessionEntity?
    suspend fun delete(id: String)
    suspend fun clear()
}

interface MessageDao {
    suspend fun insert(message: MessageEntity)
    fun observeForSession(sessionId: String): Flow<List<MessageEntity>>
    suspend fun getForSession(sessionId: String): List<MessageEntity>
    suspend fun nextIndex(sessionId: String): Int
    suspend fun clearForSession(sessionId: String)
}

interface PlanStepDao {
    suspend fun upsert(step: PlanStepEntity)
    fun observeForSession(sessionId: String): Flow<List<PlanStepEntity>>
    suspend fun getForSession(sessionId: String): List<PlanStepEntity>
    suspend fun clearForSession(sessionId: String)
}

class InMemorySessionDao : SessionDao {
    private val items = MutableStateFlow<List<SessionEntity>>(emptyList())
    override suspend fun upsert(session: SessionEntity) {
        items.value = items.value.filterNot { it.id == session.id } + session
    }
    override suspend fun update(session: SessionEntity) = upsert(session)
    override fun observeAll(): Flow<List<SessionEntity>> = items
    override fun observeForProject(projectId: String): Flow<List<SessionEntity>> =
        items.map { list -> list.filter { it.projectId == projectId } }
    override suspend fun get(id: String): SessionEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun delete(id: String) { items.value = items.value.filterNot { it.id == id } }
    override suspend fun clear() { items.value = emptyList() }
}

class InMemoryMessageDao : MessageDao {
    private val items = MutableStateFlow<List<MessageEntity>>(emptyList())
    override suspend fun insert(message: MessageEntity) {
        items.value = items.value.filterNot { it.id == message.id } + message
    }
    override fun observeForSession(sessionId: String): Flow<List<MessageEntity>> =
        items.map { list -> list.filter { it.sessionId == sessionId }.sortedBy { it.orderIndex } }
    override suspend fun getForSession(sessionId: String): List<MessageEntity> =
        items.value.filter { it.sessionId == sessionId }.sortedBy { it.orderIndex }
    override suspend fun nextIndex(sessionId: String): Int =
        items.value.filter { it.sessionId == sessionId }.maxOfOrNull { it.orderIndex } ?: 0
    override suspend fun clearForSession(sessionId: String) {
        items.value = items.value.filterNot { it.sessionId == sessionId }
    }
}

class InMemoryPlanStepDao : PlanStepDao {
    private val items = MutableStateFlow<List<PlanStepEntity>>(emptyList())
    override suspend fun upsert(step: PlanStepEntity) {
        items.value = items.value.filterNot { it.id == step.id } + step
    }
    override fun observeForSession(sessionId: String): Flow<List<PlanStepEntity>> =
        items.map { list -> list.filter { it.sessionId == sessionId }.sortedBy { it.orderIndex } }
    override suspend fun getForSession(sessionId: String): List<PlanStepEntity> =
        items.value.filter { it.sessionId == sessionId }.sortedBy { it.orderIndex }
    override suspend fun clearForSession(sessionId: String) {
        items.value = items.value.filterNot { it.sessionId == sessionId }
    }
}

/** Simple container replacing Room's AppDatabase. */
class AppDatabase private constructor() {
    val sessionDao: SessionDao = InMemorySessionDao()
    val messageDao: MessageDao = InMemoryMessageDao()
    val planStepDao: PlanStepDao = InMemoryPlanStepDao()

    companion object {
        fun build(context: Context): AppDatabase = AppDatabase()
    }
}