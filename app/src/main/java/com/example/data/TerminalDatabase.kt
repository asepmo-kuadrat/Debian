package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "terminal_files", indices = [Index(value = ["path"], unique = true)])
data class TerminalFile(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val path: String,          // Absolute path e.g. "/home/debian/notes.txt"
    val name: String,          // e.g. "notes.txt"
    val parentPath: String,    // e.g. "/home/debian"
    val content: String,
    val isDir: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "command_history")
data class CommandHistory(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val command: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class ThemeSetting(
    @PrimaryKey val key: String,
    val value: String
)

@Dao
interface TerminalDao {
    // Filesystem queries
    @Query("SELECT * FROM terminal_files ORDER BY isDir DESC, name ASC")
    fun getAllFiles(): Flow<List<TerminalFile>>

    @Query("SELECT * FROM terminal_files WHERE path = :path LIMIT 1")
    suspend fun getFileByPath(path: String): TerminalFile?

    @Query("SELECT * FROM terminal_files WHERE parentPath = :parentPath ORDER BY isDir DESC, name ASC")
    fun getFilesByParent(parentPath: String): Flow<List<TerminalFile>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: TerminalFile)

    @Delete
    suspend fun deleteFile(file: TerminalFile)

    @Query("DELETE FROM terminal_files WHERE path = :path OR path LIKE :prefix")
    suspend fun deleteFileAndDescendants(path: String, prefix: String)

    // History queries
    @Query("SELECT * FROM command_history ORDER BY id DESC LIMIT 100")
    fun getHistory(): Flow<List<CommandHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: CommandHistory)

    @Query("DELETE FROM command_history")
    suspend fun clearHistory()

    // Settings queries
    @Query("SELECT * FROM settings WHERE `key` = :key LIMIT 1")
    suspend fun getSetting(key: String): ThemeSetting?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetting(setting: ThemeSetting)
}

@Database(entities = [TerminalFile::class, CommandHistory::class, ThemeSetting::class], version = 1, exportSchema = false)
abstract class TerminalDatabase : RoomDatabase() {
    abstract val terminalDao: TerminalDao
}
