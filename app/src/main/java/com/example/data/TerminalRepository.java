package com.example.data;

import kotlinx.coroutines.flow.Flow;
import java.util.List;

public class TerminalRepository {
    private final TerminalDao dao;

    public TerminalRepository(TerminalDao dao) {
        this.dao = dao;
    }

    public Flow<List<TerminalFile>> getAllFiles() {
        return dao.getAllFiles();
    }

    public Flow<List<CommandHistory>> getCommandHistory() {
        return dao.getHistory();
    }

    public Flow<List<TerminalFile>> getFilesByParent(String parentPath) {
        return dao.getFilesByParent(parentPath);
    }

    public TerminalFile getFileByPath(String path) {
        return dao.getFileByPath(path);
    }

    public void insertFile(TerminalFile file) {
        dao.insertFile(file);
    }

    public void deleteFile(TerminalFile file) {
        dao.deleteFile(file);
    }

    public void deleteFileAndDescendants(String path) {
        String prefix = path.endsWith("/") ? path + "%" : path + "/%";
        dao.deleteFileAndDescendants(path, prefix);
    }

    public void addHistory(String command) {
        dao.insertHistory(new CommandHistory(command));
    }

    public void clearHistory() {
        dao.clearHistory();
    }

    public String getSetting(String key) {
        ThemeSetting setting = dao.getSetting(key);
        return setting != null ? setting.getValue() : null;
    }

    public void saveSetting(String key, String value) {
        dao.insertSetting(new ThemeSetting(key, value));
    }
}
