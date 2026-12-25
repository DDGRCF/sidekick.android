package dev.ddgrcf.sidekick.core.store

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [SessionEntity::class, MessageEntity::class, HistoryEntity::class, CacheEntryEntity::class],
    version = 9,
    exportSchema = false,
)
abstract class SidekickDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun historyDao(): HistoryDao
    abstract fun cacheDao(): CacheDao

    companion object {
        private val upgradeFromGo = object : Migration(4, 5) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE messages ADD COLUMN messageId TEXT NOT NULL DEFAULT ''")
            }
        }

        private val separateTitleProgress = object : Migration(5, 6) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE session_ai_meta ADD COLUMN titleMsgSeq INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val historyRelations = object : Migration(6, 7) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE history ADD COLUMN parentId TEXT NOT NULL DEFAULT ''")
                connection.execSQL("ALTER TABLE history ADD COLUMN relation TEXT NOT NULL DEFAULT ''")
                connection.execSQL("ALTER TABLE history ADD COLUMN resumable INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val nativePreview = object : Migration(7, 8) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE sessions ADD COLUMN lastReplyPreview TEXT NOT NULL DEFAULT ''")
                connection.execSQL("DROP TABLE IF EXISTS session_ai_meta")
            }
        }

        private val localSnapshotCache = object : Migration(8, 9) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS cache_entries (" +
                        "bridgeId TEXT NOT NULL, kind TEXT NOT NULL, scopeKey TEXT NOT NULL, " +
                        "payload BLOB NOT NULL, updatedMs INTEGER NOT NULL, " +
                        "PRIMARY KEY(bridgeId, kind, scopeKey))",
                )
            }
        }

        fun create(context: Context): SidekickDatabase =
            Room.databaseBuilder(context.applicationContext, SidekickDatabase::class.java, "sidekick.db")
                .addMigrations(upgradeFromGo, separateTitleProgress, historyRelations, nativePreview, localSnapshotCache)
                .build()
    }
}
