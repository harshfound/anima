package com.anima.app.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.anima.app.core.engine.SwrCacheRecord
import com.anima.app.core.engine.SwrCacheStorage

@Database(
    entities = [
        WatchHistoryEntity::class,
        WatchlistEntity::class,
        AnimePlaybackPrefsEntity::class,
        CatalogCacheEntity::class,
        ProviderMappingEntity::class,
        EngineCacheEntity::class,
        DownloadEntity::class,
        ArtworkCacheEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class AnimaDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun animePlaybackPrefsDao(): AnimePlaybackPrefsDao
    abstract fun catalogCacheDao(): CatalogCacheDao
    abstract fun providerMappingDao(): ProviderMappingDao
    abstract fun engineCacheDao(): EngineCacheDao
    abstract fun downloadDao(): DownloadDao
    abstract fun artworkCacheDao(): ArtworkCacheDao

    companion object {
        const val DATABASE_NAME = "anima.db"

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `downloadId` TEXT NOT NULL,
                        `animePrimaryId` TEXT NOT NULL,
                        `anilistId` INTEGER,
                        `malId` INTEGER,
                        `animeTitle` TEXT NOT NULL,
                        `posterUrl` TEXT,
                        `episodeNumber` INTEGER NOT NULL,
                        `episodeId` TEXT,
                        `episodeTitle` TEXT,
                        `thumbnailUrl` TEXT,
                        `category` TEXT NOT NULL,
                        `serverName` TEXT,
                        `addonId` TEXT,
                        `streamUrl` TEXT NOT NULL,
                        `streamFormat` TEXT NOT NULL,
                        `headersJson` TEXT NOT NULL,
                        `subtitlesJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `progressFraction` REAL NOT NULL,
                        `bytesDownloaded` INTEGER NOT NULL,
                        `contentLengthBytes` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`downloadId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_animePrimaryId` ON `downloads` (`animePrimaryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_updatedAtEpochMs` ON `downloads` (`updatedAtEpochMs`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artwork_cache` (
                        `primaryId` TEXT NOT NULL,
                        `anilistId` INTEGER,
                        `malId` INTEGER,
                        `kitsuId` INTEGER,
                        `tmdbId` INTEGER,
                        `tvdbId` INTEGER,
                        `imdbId` TEXT,
                        `posterUrl` TEXT,
                        `backdropUrl` TEXT,
                        `logoUrl` TEXT,
                        `metahubChecked` INTEGER NOT NULL,
                        `fetchedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`primaryId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_artwork_cache_fetchedAtEpochMs` ON `artwork_cache` (`fetchedAtEpochMs`)")
            }
        }

        fun create(context: Context): AnimaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AnimaDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}

class EngineCacheRoomStorage(
    private val engineCacheDao: EngineCacheDao,
) : SwrCacheStorage {
    override suspend fun getEntry(addonId: String, cacheKey: String): SwrCacheRecord? {
        val entity = engineCacheDao.getEntry(addonId = addonId, cacheKey = cacheKey) ?: return null
        return SwrCacheRecord(
            addonId = entity.addonId,
            cacheKey = entity.cacheKey,
            value = entity.valueJson,
            storedAtMs = entity.storedAtMs,
            ttlMs = entity.ttlMs,
            swrMs = entity.swrMs,
        )
    }

    override suspend fun upsert(record: SwrCacheRecord) {
        val expiresAtMs = record.storedAtMs + record.ttlMs.coerceAtLeast(0L) + record.swrMs.coerceAtLeast(0L)
        engineCacheDao.upsert(
            EngineCacheEntity(
                addonId = record.addonId,
                cacheKey = record.cacheKey,
                valueJson = record.value,
                storedAtMs = record.storedAtMs,
                ttlMs = record.ttlMs,
                swrMs = record.swrMs,
                expiresAtMs = expiresAtMs,
            ),
        )
    }

    override suspend fun delete(addonId: String, cacheKey: String) {
        engineCacheDao.delete(addonId = addonId, cacheKey = cacheKey)
    }

    override suspend fun clearAddon(addonId: String) {
        engineCacheDao.clearAddon(addonId = addonId)
    }

    override suspend fun pruneExpired(nowMs: Long) {
        engineCacheDao.pruneExpired(nowMs = nowMs)
    }

    override suspend fun clearAll() {
        engineCacheDao.clearAll()
    }
}
