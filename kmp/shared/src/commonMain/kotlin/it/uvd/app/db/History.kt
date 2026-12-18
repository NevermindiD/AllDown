package it.uvd.app.db

import androidx.room3.AutoMigration
import androidx.room3.ColumnInfo
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import kotlinx.coroutines.flow.Flow

/** Same columns as the Python table download_history; status uses the Python values (in_progress, completed, failed, cancelled, interrupted). */
@Entity(tableName = "download_history", indices = [Index("created_at", name = "idx_history_created_at")])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val platform: String,
    @ColumnInfo(name = "format_id") val formatId: String? = null,
    @ColumnInfo(name = "file_path") val filePath: String? = null,
    @ColumnInfo(name = "file_size", defaultValue = "0") val fileSize: Long? = 0,
    val status: String,
    /** Epoch millis, UTC. */
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "error_message") val errorMessage: String? = null,
    @ColumnInfo(defaultValue = "'download'") val kind: String = "download", // "download" | "conversion"
    @ColumnInfo(name = "source_path") val sourcePath: String? = null,
    /** The site's own id of the video (null on rows from before version 2), so a retry can find the file already on disk. */
    @ColumnInfo(name = "video_id") val videoId: String? = null,
)

@Entity(tableName = "settings")
data class Setting(@PrimaryKey val key: String, val value: String)

// shortcut: LIKE '%q%' cannot use an index and % or _ typed by the user act as wildcards; fine for a personal history, add FTS if it gets slow.
@Dao
interface HistoryDao {
    @Insert suspend fun insert(entry: HistoryEntry): Long

    @Insert suspend fun insertAll(entries: List<HistoryEntry>): List<Long>

    @Query("SELECT * FROM download_history WHERE id = :id")
    suspend fun get(id: Long): HistoryEntry?

    /** Like the Python update_entry: null arguments leave the column unchanged. */
    @Query(
        "UPDATE download_history SET status = :status, file_path = COALESCE(:filePath, file_path), " +
            "file_size = COALESCE(:fileSize, file_size), error_message = COALESCE(:errorMessage, error_message) WHERE id = :id",
    )
    suspend fun update(id: Long, status: String, filePath: String? = null, fileSize: Long? = null, errorMessage: String? = null)

    @Query("SELECT * FROM download_history ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun list(limit: Int, offset: Int = 0): List<HistoryEntry>

    @Query("SELECT * FROM download_history ORDER BY created_at DESC, id DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<HistoryEntry>>

    @Query("SELECT COUNT(*) FROM download_history")
    suspend fun count(): Int

    @Query(
        "SELECT * FROM download_history WHERE title LIKE '%' || :query || '%' OR platform LIKE '%' || :query || '%' " +
            "ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset",
    )
    suspend fun search(query: String, limit: Int, offset: Int = 0): List<HistoryEntry>

    /** Points rows at a file that moved: [old] -> [new] in both the result and the source path. */
    @Query("UPDATE download_history SET file_path = CASE WHEN file_path = :old THEN :new ELSE file_path END, source_path = CASE WHEN source_path = :old THEN :new ELSE source_path END WHERE file_path = :old OR source_path = :old")
    suspend fun movePath(old: String, new: String)

    @Query("DELETE FROM download_history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM download_history")
    suspend fun clear()

    /** Call once at startup: rows left running by a crash become "interrupted". Returns how many. */
    @Query(
        "UPDATE download_history SET status = 'interrupted', error_message = 'Interrotto: il programma è stato chiuso durante l''operazione' " +
            "WHERE status IN ('in_progress', 'downloading')",
    )
    suspend fun markInterrupted(): Int
}

@Dao
interface SettingsDao {
    @Query("SELECT value FROM settings WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("INSERT OR REPLACE INTO settings (key, value) VALUES (:key, :value)")
    suspend fun put(key: String, value: String)

    @Query("DELETE FROM settings WHERE key = :key")
    suspend fun remove(key: String)

    @Query("INSERT OR IGNORE INTO settings (key, value) VALUES (:key, :value)")
    suspend fun putIfAbsent(key: String, value: String)
}

@Database(entities = [HistoryEntry::class, Setting::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
    abstract fun settings(): SettingsDao
}

@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
