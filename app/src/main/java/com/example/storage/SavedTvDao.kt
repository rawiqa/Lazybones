package com.example.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedTvDao {
    @Query("SELECT * FROM saved_tvs ORDER BY lastConnectedAt DESC")
    fun observeSavedTvs(): Flow<List<SavedTvEntity>>

    @Query("SELECT * FROM saved_tvs ORDER BY lastConnectedAt DESC LIMIT 1")
    suspend fun getLastConnectedTv(): SavedTvEntity?

    @Query("SELECT * FROM saved_tvs WHERE ipAddress = :ipAddress LIMIT 1")
    suspend fun findByIp(ipAddress: String): SavedTvEntity?

    @Query("SELECT * FROM saved_tvs WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SavedTvEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTv(entity: SavedTvEntity)

    @Query("DELETE FROM saved_tvs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM saved_tvs")
    suspend fun deleteAll()
}
