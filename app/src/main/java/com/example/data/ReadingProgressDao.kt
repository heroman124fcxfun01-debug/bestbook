package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ReadingProgressDao {

    @Query("SELECT * FROM reading_progress ORDER BY timestamp DESC")
    suspend fun getAll(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE bookMd5 = :md5 LIMIT 1")
    suspend fun getByMd5(md5: String): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE localBookId = :localBookId LIMIT 1")
    suspend fun getByLocalBookId(localBookId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReadingProgressEntity>)

    @Query("DELETE FROM reading_progress WHERE bookMd5 = :md5")
    suspend fun deleteByMd5(md5: String)
}
