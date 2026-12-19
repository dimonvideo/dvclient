/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.db;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.time.Instant;

@Entity(tableName = "read_marks", indices = {
        @Index(value = {"lid", "razdel"}, unique = true),
        @Index(value = {"marked_at"})
})
public class ReadMarkEntity {
    @PrimaryKey(autoGenerate = true)
    public int id;

    @ColumnInfo(name = "lid")
    public int lid;

    @ColumnInfo(name = "razdel")
    public String razdel;

    @ColumnInfo(name = "status")
    public int status;

    @ColumnInfo(name = "marked_at", defaultValue = "0")
    public long markedAt = Instant.now().getEpochSecond();
}
