package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DriveDao {
    @Query("SELECT * FROM drives ORDER BY startedAtMs DESC")
    fun observeAllDrives(): Flow<List<DriveEntity>>

    @Query("SELECT * FROM drives ORDER BY startedAtMs DESC")
    suspend fun getAllDrivesOnce(): List<DriveEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDrive(drive: DriveEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDrives(drives: List<DriveEntity>)

    @Query(
        """
        UPDATE drives
        SET coachingSummary = :summary,
            coachingHighlight = :highlight,
            coachingTipsJson = :tipsJson,
            estimatedFuelSavedPct = :estimatedFuelSavedPct,
            updatedAtMs = :updatedAtMs
        WHERE id = :id
        """
    )
    suspend fun updateCoaching(
        id: Long,
        summary: String,
        highlight: String,
        tipsJson: String,
        estimatedFuelSavedPct: Double,
        updatedAtMs: Long
    )

    @Query("DELETE FROM drives WHERE id = :id")
    suspend fun deleteDriveById(id: Long)

    @Query("DELETE FROM drives")
    suspend fun deleteAllDrives()
}
