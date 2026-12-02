package ai.aicoder.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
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

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Update
    suspend fun update(session: SessionEntity)

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE projectId = :projectId ORDER BY updatedAt DESC")
    fun observeForProject(projectId: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SessionEntity?

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    fun observeForSession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    suspend fun getForSession(sessionId: String): List<MessageEntity>

    @Query("SELECT COALESCE(MAX(orderIndex), 0) FROM messages WHERE sessionId = :sessionId")
    suspend fun nextIndex(sessionId: String): Int

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun clearForSession(sessionId: String)
}

@Dao
interface PlanStepDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(step: PlanStepEntity)

    @Query("SELECT * FROM plan_steps WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    fun observeForSession(sessionId: String): Flow<List<PlanStepEntity>>

    @Query("SELECT * FROM plan_steps WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    suspend fun getForSession(sessionId: String): List<PlanStepEntity>

    @Query("DELETE FROM plan_steps WHERE sessionId = :sessionId")
    suspend fun clearForSession(sessionId: String)
}

@Database(
    entities = [SessionEntity::class, MessageEntity::class, PlanStepEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun planStepDao(): PlanStepDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "aicoder.db")
                .build()
    }
}