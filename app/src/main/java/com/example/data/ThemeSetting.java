package com.example.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import androidx.room.Ignore;
import org.jetbrains.annotations.NotNull;

@Entity(tableName = "settings")
public class ThemeSetting {
    @PrimaryKey
    @NotNull
    private String key;
    private String value;

    public ThemeSetting() {
        this.key = "";
    }

    @Ignore
    public ThemeSetting(@NotNull String key, String value) {
        this.key = key;
        this.value = value;
    }

    @NotNull
    public String getKey() { return key; }
    public void setKey(@NotNull String key) { this.key = key; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
}
