package com.andreaserick.languagecoast.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock

/**
 * An entry of the Writing Studio's journal, on one coast.
 *
 * @property prompt What the learner wrote about, or null for free writing.
 * @property text The entry as the learner wrote it.
 * @property review The AI provider's correction as it answered (see [parseJournalReview]), or null while the
 *     entry hasn't been corrected. Kept whole, so a correction shows the same however the screen changes.
 */
@Entity(
    tableName = "journal_entries",
    foreignKeys = [
        ForeignKey(entity = Coast::class, parentColumns = ["coastId"], childColumns = ["coastId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("coastId")]
)
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val entryId: Int = 0,
    val coastId: Int,
    val prompt: String?,
    val text: String,
    val review: String? = null,
    val creationDate: Long = Clock.System.now().toEpochMilliseconds()
) {
    /** The correction, read from [review]; null without one. */
    val parsedReview: JournalReview? get() = review?.let(::parseJournalReview)
}

/** Room queries and writes for the journal. */
@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries WHERE coastId = :coastId ORDER BY creationDate DESC, entryId DESC")
    fun observeEntries(coastId: Int): Flow<List<JournalEntry>>

    @Query("SELECT * FROM journal_entries ORDER BY entryId ASC")
    suspend fun getAll(): List<JournalEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: JournalEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<JournalEntry>)

    @Query("DELETE FROM journal_entries WHERE entryId = :entryId")
    suspend fun delete(entryId: Int)

    /** Sets the review of entry [entryId]; does nothing (and returns 0) if the entry is gone. */
    @Query("UPDATE journal_entries SET review = :review WHERE entryId = :entryId")
    suspend fun setReview(entryId: Int, review: String?): Int

    @Query("DELETE FROM journal_entries")
    suspend fun deleteAll()
}

/** The journal of the Writing Studio. */
class JournalRepository(private val dao: JournalDao) {
    fun observeEntries(coastId: Int): Flow<List<JournalEntry>> = dao.observeEntries(coastId)

    /** Saves [entry], new or changed, and returns its ID. */
    suspend fun save(entry: JournalEntry): Int = dao.upsert(entry).toInt()

    /**
     * Puts [review] on entry [entryId], if it is still there: an entry deleted while it was being corrected stays
     * deleted. Returns whether it was.
     */
    suspend fun saveReview(entryId: Int, review: String): Boolean = dao.setReview(entryId, review) > 0

    suspend fun delete(entry: JournalEntry) = dao.delete(entry.entryId)

    /** Puts back an entry removed by [delete], with its ID. */
    suspend fun restore(entry: JournalEntry) { dao.upsert(entry) }

    suspend fun getAll(): List<JournalEntry> = dao.getAll()

    /** Replaces every entry with [entries] (for restoring a backup); entries of coasts that don't exist are left out by the caller. */
    suspend fun replaceAll(entries: List<JournalEntry>) {
        dao.deleteAll()
        if (entries.isNotEmpty()) dao.insertAll(entries)
    }
}
