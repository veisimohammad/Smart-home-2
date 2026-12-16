package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RelayMetadataDao {
    @Query("SELECT * FROM relay_metadata ORDER BY channel ASC")
    fun observeAll(): Flow<List<RelayMetadataEntity>>

    @Query("SELECT COUNT(*) FROM relay_metadata")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RelayMetadataEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RelayMetadataEntity)
}

@Dao
interface SceneDao {
    @Query("SELECT * FROM scenes ORDER BY isBuiltIn DESC, updatedAt DESC")
    fun observeAll(): Flow<List<SceneEntity>>

    @Query("SELECT COUNT(*) FROM scenes")
    suspend fun count(): Int

    @Query("SELECT * FROM scenes WHERE id = :sceneId LIMIT 1")
    suspend fun getById(sceneId: String): SceneEntity?

    @Query("SELECT * FROM scenes")
    suspend fun getAllOnce(): List<SceneEntity>

    @Query("DELETE FROM scenes WHERE isBuiltIn = 0 AND id NOT IN (:serverIds)")
    suspend fun deleteCustomExcept(serverIds: List<String>)

    @Query("DELETE FROM scenes WHERE isBuiltIn = 0")
    suspend fun deleteAllCustom()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(scene: SceneEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(scenes: List<SceneEntity>)

    @Query("DELETE FROM scenes WHERE id = :sceneId")
    suspend fun deleteById(sceneId: String)
}

@Dao
interface EventLogDao {
    @Query("SELECT * FROM event_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeRecent(): Flow<List<EventLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: EventLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<EventLogEntity>)

    @Query("DELETE FROM event_logs WHERE id NOT IN (SELECT id FROM event_logs ORDER BY timestamp DESC LIMIT :keepCount)")
    suspend fun pruneOld(keepCount: Int)

    @Query("DELETE FROM event_logs")
    suspend fun clearAll()
}
