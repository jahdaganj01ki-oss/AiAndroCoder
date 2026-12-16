package ai.aiandrocoder.data

/**
 * Persistence lives in this module: Room database (via KSP), DataStore
 * settings, and Keystore-backed secret storage. API keys and GitHub tokens
 * are never stored in Room, only references to the encrypted store.
 */
object DataInfo {
    const val DATABASE_NAME: String = "aiandrocoder.db"
    const val DATABASE_VERSION: Int = 1
}
