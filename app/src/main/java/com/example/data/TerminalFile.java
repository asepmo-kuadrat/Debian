package com.example.data;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import androidx.room.Ignore;

@Entity(tableName = "terminal_files", indices = {@Index(value = {"path"}, unique = true)})
public class TerminalFile {
    @PrimaryKey(autoGenerate = true)
    private int id = 0;
    
    private String path;          // Absolute path e.g. "/home/debian/notes.txt"
    private String name;          // e.g. "notes.txt"
    private String parentPath;    // e.g. "/home/debian"
    private String content;
    private boolean isDir;
    private long updatedAt;

    public TerminalFile() {
        this.updatedAt = System.currentTimeMillis();
    }

    @Ignore
    public TerminalFile(String path, String name, String parentPath, String content, boolean isDir) {
        this.path = path;
        this.name = name;
        this.parentPath = parentPath;
        this.content = content;
        this.isDir = isDir;
        this.updatedAt = System.currentTimeMillis();
    }

    @Ignore
    public TerminalFile(int id, String path, String name, String parentPath, String content, boolean isDir, long updatedAt) {
        this.id = id;
        this.path = path;
        this.name = name;
        this.parentPath = parentPath;
        this.content = content;
        this.isDir = isDir;
        this.updatedAt = updatedAt;
    }

    // Getters and Setters
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getParentPath() { return parentPath; }
    public void setParentPath(String parentPath) { this.parentPath = parentPath; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public boolean isDir() { return isDir; }
    public void setDir(boolean dir) { isDir = dir; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
