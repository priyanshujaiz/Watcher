package com.priyanshu.trivio.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Local cache of past interviews so the history list works offline. Filled from the backend later. */
@Entity(tableName = "interviews")
data class InterviewEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val personaTitle: String,
    val startedAtMillis: Long,
    val durationMin: Int,
    val score: Int?,
)

@Dao
interface InterviewDao {
    @Query("SELECT * FROM interviews ORDER BY startedAtMillis DESC")
    fun observeAll(): Flow<List<InterviewEntity>>

    @Upsert
    suspend fun upsert(items: List<InterviewEntity>)
}

@Database(entities = [InterviewEntity::class], version = 1, exportSchema = false)
abstract class TrivioDatabase : RoomDatabase() {
    abstract fun interviewDao(): InterviewDao
}
