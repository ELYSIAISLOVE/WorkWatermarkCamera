package com.watermark.camera.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database for the application.
 *
 * Stores:
 * - Photo index records for quick access in collage feature
 */
@Database(
    entities = [PhotoEntity::class],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    /**
     * Provides access to photo DAO.
     */
    abstract fun photoDao(): PhotoDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photos ADD COLUMN workProjectId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_photos_workProjectId_timestamp ON photos (workProjectId, timestamp)")
            }
        }
    }
}
