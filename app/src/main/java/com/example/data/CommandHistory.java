package com.example.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import androidx.room.Ignore;

@Entity(tableName = "command_history")
public class CommandHistory {
    @PrimaryKey(autoGenerate = true)
    private int id = 0;
    private String command;
    private long timestamp;

    public CommandHistory() {
        this.timestamp = System.currentTimeMillis();
    }

    @Ignore
    public CommandHistory(String command) {
        this.command = command;
        this.timestamp = System.currentTimeMillis();
    }

    @Ignore
    public CommandHistory(String command, long timestamp) {
        this.command = command;
        this.timestamp = timestamp;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getCommand() { return command; }
    public void setCommand(String command) { this.command = command; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
