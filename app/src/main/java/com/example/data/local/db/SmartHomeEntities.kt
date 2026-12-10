package com.example.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "relay_metadata")
data class RelayMetadataEntity(
    @PrimaryKey val channel: Int,
    val customName: String,
    val iconKey: String,
)

@Entity(tableName = "scenes")
data class SceneEntity(
    @PrimaryKey val id: String,
    val name: String,
    val iconKey: String,
    val relayTargetsJson: String,
    val isBuiltIn: Boolean,
    val updatedAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "'{}'") val commandDelaysJson: String = "{}",
    @androidx.room.ColumnInfo(defaultValue = "'{}'") val scheduleJson: String = "{}",
)

@Entity(tableName = "event_logs")
data class EventLogEntity(
    @PrimaryKey val id: String,
    val timestamp: Long,
    val typeKey: String,
    val title: String,
    val details: String,
    val actor: String?,
    val channel: Int?,
)
