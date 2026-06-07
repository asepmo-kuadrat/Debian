package com.example.data

import kotlinx.coroutines.flow.Flow

class TerminalRepository(private val dao: TerminalDao) {

    val allFiles: Flow<List<TerminalFile>> = dao.getAllFiles()
    val commandHistory: Flow<List<CommandHistory>> = dao.getHistory()

    fun getFilesByParent(parentPath: String): Flow<List<TerminalFile>> {
        return dao.getFilesByParent(parentPath)
    }

    suspend fun getFileByPath(path: String): TerminalFile? {
        return dao.getFileByPath(path)
    }

    suspend fun insertFile(file: TerminalFile) {
        dao.insertFile(file)
    }

    suspend fun deleteFile(file: TerminalFile) {
        dao.deleteFile(file)
    }

    suspend fun deleteFileAndDescendants(path: String) {
        val pathPrefix = if (path.endsWith("/")) "$path%" else "$path/%"
        dao.deleteFileAndDescendants(path, pathPrefix)
    }

    suspend fun addHistory(command: String) {
        dao.insertHistory(CommandHistory(command = command))
    }

    suspend fun clearHistory() {
        dao.clearHistory()
    }

    suspend fun getSetting(key: String): String? {
        return dao.getSetting(key)?.value
    }

    suspend fun saveSetting(key: String, value: String) {
        dao.insertSetting(ThemeSetting(key = key, value = value))
    }
}
