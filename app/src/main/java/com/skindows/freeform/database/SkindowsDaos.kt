package com.skindows.freeform.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FreeFormAppsDao {
    @Query("SELECT * FROM freeform_apps ORDER BY sort_num ASC, package_name ASC")
    fun observeAll(): Flow<List<FreeFormAppsEntity>>

    @Query("SELECT * FROM freeform_apps WHERE is_favorite = 1 ORDER BY sort_num ASC, package_name ASC")
    fun observeFavorites(): Flow<List<FreeFormAppsEntity>>

    @Query("SELECT * FROM freeform_apps WHERE package_name = :packageName AND user_id = :userId LIMIT 1")
    suspend fun getApp(packageName: String, userId: Int): FreeFormAppsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FreeFormAppsEntity)

    @Update
    suspend fun update(entity: FreeFormAppsEntity)

    @Delete
    suspend fun delete(entity: FreeFormAppsEntity)

    @Query("DELETE FROM freeform_apps WHERE package_name = :packageName AND user_id = :userId")
    suspend fun deleteByKey(packageName: String, userId: Int)

    @Query("DELETE FROM freeform_apps")
    suspend fun deleteAll()
}

@Dao
interface WindowProfileDao {
    @Query("SELECT * FROM window_profiles ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<WindowProfileEntity>>

    @Query("SELECT * FROM window_profiles WHERE package_name = :packageName AND user_id = :userId LIMIT 1")
    suspend fun getProfile(packageName: String, userId: Int): WindowProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: WindowProfileEntity)

    @Query("DELETE FROM window_profiles WHERE package_name = :packageName AND user_id = :userId")
    suspend fun deleteProfile(packageName: String, userId: Int)
}

@Dao
interface NotificationAppsDao {
    @Query("SELECT * FROM notification_apps ORDER BY package_name ASC")
    fun observeAll(): Flow<List<NotificationAppsEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NotificationAppsEntity)

    @Query("DELETE FROM notification_apps WHERE package_name = :packageName AND user_id = :userId")
    suspend fun deleteByKey(packageName: String, userId: Int)

    @Query("DELETE FROM notification_apps")
    suspend fun deleteAll()
}
