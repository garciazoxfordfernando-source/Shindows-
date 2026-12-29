package com.skindows.freeform.repository

import com.skindows.freeform.database.FreeFormAppsDao
import com.skindows.freeform.database.FreeFormAppsEntity
import com.skindows.freeform.database.NotificationAppsDao
import com.skindows.freeform.database.NotificationAppsEntity
import com.skindows.freeform.database.WindowProfileDao
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.model.InitialWindowSize
import kotlinx.coroutines.flow.Flow

/**
 * Perfil de lanzamiento inicial para Freeform nativo.
 * Conserva únicamente el tamaño inicial opcional (dp); no impone relación de aspecto,
 * orientación, DPI personalizado, opacidad ni confinamiento sobre la aplicación.
 */
data class ResolvedAppProfile(
    val packageName: String,
    val userId: Int,
    val initialSize: InitialWindowSize,
    val widthDp: Int,
    val heightDp: Int
)

class AppProfileRepository(
    private val freeFormDao: FreeFormAppsDao,
    private val profileDao: WindowProfileDao,
    private val notificationDao: NotificationAppsDao
) {
    val favoriteApps: Flow<List<FreeFormAppsEntity>> = freeFormDao.observeFavorites()
    val allConfiguredApps: Flow<List<FreeFormAppsEntity>> = freeFormDao.observeAll()
    val allProfiles: Flow<List<WindowProfileEntity>> = profileDao.observeAll()
    val notificationApps: Flow<List<NotificationAppsEntity>> = notificationDao.observeAll()

    suspend fun toggleFavorite(packageName: String, userId: Int, isFavorite: Boolean) {
        val existing = freeFormDao.getApp(packageName, userId)
        if (existing != null) {
            freeFormDao.update(existing.copy(isFavorite = isFavorite))
        } else if (isFavorite) {
            freeFormDao.upsert(
                FreeFormAppsEntity(
                    packageName = packageName,
                    userId = userId,
                    isFavorite = true
                )
            )
        }
    }

    suspend fun saveProfile(profile: WindowProfileEntity) {
        val cleanProfile = profile.copy(
            aspectRatio = "free",
            customDpi = 0,
            opacity = 1.0f,
            antiFullscreen = false,
            preferredOrientation = "auto",
            updatedAt = System.currentTimeMillis()
        )
        profileDao.upsert(cleanProfile)
        val existing = freeFormDao.getApp(profile.packageName, profile.userId)
        val merged = (existing ?: FreeFormAppsEntity(
            packageName = profile.packageName,
            userId = profile.userId,
            isFavorite = false
        )).copy(
            initialSize = cleanProfile.initialSize,
            widthDp = cleanProfile.widthDp,
            heightDp = cleanProfile.heightDp
        )
        freeFormDao.upsert(merged)
    }

    suspend fun deleteProfile(packageName: String, userId: Int) {
        profileDao.deleteProfile(packageName, userId)
    }

    suspend fun resolveProfile(packageName: String, userId: Int): ResolvedAppProfile? {
        val profile = profileDao.getProfile(packageName, userId)
        if (profile != null) {
            return ResolvedAppProfile(
                packageName = profile.packageName,
                userId = profile.userId,
                initialSize = InitialWindowSize.fromKey(profile.initialSize),
                widthDp = profile.widthDp.coerceIn(140, 1600),
                heightDp = profile.heightDp.coerceIn(180, 1800)
            )
        }
        val appEntity = freeFormDao.getApp(packageName, userId) ?: return null
        return ResolvedAppProfile(
            packageName = appEntity.packageName,
            userId = appEntity.userId,
            initialSize = InitialWindowSize.fromKey(appEntity.initialSize),
            widthDp = appEntity.widthDp.coerceIn(140, 1600),
            heightDp = appEntity.heightDp.coerceIn(180, 1800)
        )
    }

    suspend fun setNotificationForwarding(packageName: String, userId: Int, enabled: Boolean) {
        if (enabled) {
            notificationDao.upsert(NotificationAppsEntity(packageName, userId))
        } else {
            notificationDao.deleteByKey(packageName, userId)
        }
    }

    suspend fun updateSortOrder(ordered: List<FreeFormAppsEntity>) {
        ordered.forEachIndexed { index, entity ->
            freeFormDao.update(entity.copy(sortNum = index))
        }
    }
}
