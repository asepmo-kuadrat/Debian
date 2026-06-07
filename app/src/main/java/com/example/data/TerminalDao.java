package com.example.data;

import androidx.room.*;
import kotlinx.coroutines.flow.Flow;
import java.util.List;

@Dao
public interface TerminalDao {
    @Query("SELECT * FROM terminal_files ORDER BY isDir DESC, name ASC")
    Flow<List<TerminalFile>> getAllFiles();

    @Query("SELECT * FROM terminal_files WHERE path = :path LIMIT 1")
    TerminalFile getFileByPath(String path);

    @Query("SELECT * FROM terminal_files WHERE parentPath = :parentPath ORDER BY isDir DESC, name ASC")
    Flow<List<TerminalFile>> getFilesByParent(String parentPath);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertFile(TerminalFile file);

    @Delete
    void deleteFile(TerminalFile file);

    @Query("DELETE FROM terminal_files WHERE path = :path OR path LIKE :prefix")
    void deleteFileAndDescendants(String path, String prefix);

    @Query("SELECT * FROM command_history ORDER BY id DESC LIMIT 100")
    Flow<List<CommandHistory>> getHistory();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertHistory(CommandHistory history);

    @Query("DELETE FROM command_history")
    void clearHistory();

    @Query("SELECT * FROM settings WHERE `key` = :key LIMIT 1")
    ThemeSetting getSetting(String key);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertSetting(ThemeSetting setting);
}
