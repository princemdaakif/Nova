package com.nova.aakif.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_history")
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawUtterance: String,
    val cleanedUtterance: String,
    val languageCode: String,
    val engineUsed: String,
    val actionSummary: String,
    val succeeded: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)
