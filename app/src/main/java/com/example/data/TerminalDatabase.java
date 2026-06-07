package com.example.data;

import androidx.room.Database;
import androidx.room.RoomDatabase;

@Database(entities = {TerminalFile.class, CommandHistory.class, ThemeSetting.class}, version = 1, exportSchema = false)
public abstract class TerminalDatabase extends RoomDatabase {
    public abstract TerminalDao getTerminalDao();
}
