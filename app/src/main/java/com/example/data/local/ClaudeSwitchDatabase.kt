package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE provider_profiles ADD COLUMN authMode TEXT NOT NULL DEFAULT 'API_KEY_OPTIONAL'"
            )
            db.execSQL(
                "ALTER TABLE provider_profiles ADD COLUMN accountEmail TEXT"
            )
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        ProviderProfileEntity::class,
        DiagnosticLogEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class ClaudeSwitchDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun providerProfileDao(): ProviderProfileDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao

    companion object {
        const val DATABASE_NAME = "claude_switch.db"

        @Volatile
        private var instance: ClaudeSwitchDatabase? = null

        fun getInstance(context: Context): ClaudeSwitchDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClaudeSwitchDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
