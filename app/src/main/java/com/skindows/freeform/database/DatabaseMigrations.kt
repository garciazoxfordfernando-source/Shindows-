package com.skindows.freeform.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `notification_apps` (" +
                    "`package_name` TEXT NOT NULL, " +
                    "`user_id` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`package_name`, `user_id`))"
            )
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            addColumnIfMissing(db, "freeform_apps", "sort_num", "INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            addColumnIfMissing(db, "freeform_apps", "user_id", "INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            addColumnIfMissing(db, "freeform_apps", "is_favorite", "INTEGER NOT NULL DEFAULT 1")
        }
    }

    /**
     * Migración explícita v5 -> v6:
     * Amplía freeform_apps con configuración de perfil por aplicación y crea la tabla window_profiles
     * preservando todos los registros existentes sin pérdida de datos.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            addColumnIfMissing(db, "freeform_apps", "is_favorite", "INTEGER NOT NULL DEFAULT 1")
            addColumnIfMissing(db, "freeform_apps", "aspect_ratio", "TEXT NOT NULL DEFAULT 'free'")
            addColumnIfMissing(db, "freeform_apps", "initial_size", "TEXT NOT NULL DEFAULT 'medium'")
            addColumnIfMissing(db, "freeform_apps", "width_dp", "INTEGER NOT NULL DEFAULT 300")
            addColumnIfMissing(db, "freeform_apps", "height_dp", "INTEGER NOT NULL DEFAULT 460")
            addColumnIfMissing(db, "freeform_apps", "custom_dpi", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "freeform_apps", "opacity", "REAL NOT NULL DEFAULT 1.0")
            addColumnIfMissing(db, "freeform_apps", "anti_fullscreen", "INTEGER NOT NULL DEFAULT 1")
            addColumnIfMissing(db, "freeform_apps", "preferred_orientation", "TEXT NOT NULL DEFAULT 'portrait'")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `window_profiles` (" +
                    "`package_name` TEXT NOT NULL, " +
                    "`user_id` INTEGER NOT NULL DEFAULT 0, " +
                    "`aspect_ratio` TEXT NOT NULL DEFAULT 'free', " +
                    "`initial_size` TEXT NOT NULL DEFAULT 'medium', " +
                    "`width_dp` INTEGER NOT NULL DEFAULT 300, " +
                    "`height_dp` INTEGER NOT NULL DEFAULT 460, " +
                    "`custom_dpi` INTEGER NOT NULL DEFAULT 0, " +
                    "`opacity` REAL NOT NULL DEFAULT 1.0, " +
                    "`anti_fullscreen` INTEGER NOT NULL DEFAULT 1, " +
                    "`preferred_orientation` TEXT NOT NULL DEFAULT 'portrait', " +
                    "`updated_at` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`package_name`, `user_id`))"
            )
        }
    }

    private fun addColumnIfMissing(
        db: SupportSQLiteDatabase,
        tableName: String,
        columnName: String,
        definition: String
    ) {
        val cursor = db.query("PRAGMA table_info(`$tableName`)")
        var exists = false
        cursor.use {
            val nameIdx = it.getColumnIndex("name")
            while (it.moveToNext()) {
                if (nameIdx >= 0 && it.getString(nameIdx) == columnName) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $definition")
        }
    }

    val ALL = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6
    )
}
