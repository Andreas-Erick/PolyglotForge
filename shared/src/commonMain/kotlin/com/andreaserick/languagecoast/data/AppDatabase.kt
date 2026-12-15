package com.andreaserick.languagecoast.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.runBlocking
import kotlin.time.Clock

/** The app's Room database: coasts, their islands, the islands' flashcards, and the Writing Studio's journal. */
@Database(
    entities = [Coast::class, LanguageIsland::class, Flashcard::class, SuggestedSentence::class, JournalEntry::class],
    version = 12
)
@TypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {

    /** The single DAO for all tables. */
    abstract fun languageCoastDao(): LanguageCoastDao

    /** The Writing Studio's journal. */
    abstract fun journalDao(): JournalDao

    companion object {
        const val NAME = "language_coast_database"

        /** v2 adds indexes on the foreign-key columns so cascading deletes don't scan whole tables. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcards_islandId` ON `flashcards` (`islandId`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_study_progress_cardId` ON `study_progress` (`cardId`)")
            }
        }

        /**
         * v3 adds coasts (one per target language) and moves every existing island onto a coast
         * for the language the user was studying before, read lazily via [legacyTargetLanguage].
         */
        fun migration2To3(legacyTargetLanguage: () -> String) = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `coasts` (`coastId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`language` TEXT NOT NULL, `creationDate` INTEGER NOT NULL)"
                )
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_coasts_language` ON `coasts` (`language`)")

                val hasIslands = connection.prepare("SELECT 1 FROM `language_islands` LIMIT 1").use { it.step() }
                if (hasIslands) {
                    connection.prepare("INSERT INTO `coasts` (`coastId`, `language`, `creationDate`) VALUES (1, ?, ?)").use {
                        it.bindText(1, legacyTargetLanguage())
                        it.bindLong(2, Clock.System.now().toEpochMilliseconds())
                        it.step()
                    }
                }

                // SQLite cannot add a foreign-key column with ALTER TABLE, so rebuild the islands table.
                // Room only enables foreign keys after migrations, so dropping the old table does not
                // cascade into flashcards.
                connection.execSQL(
                    "CREATE TABLE `language_islands_new` (`islandId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`coastId` INTEGER NOT NULL, `name` TEXT NOT NULL, `creationDate` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`coastId`) REFERENCES `coasts`(`coastId`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                connection.execSQL(
                    "INSERT INTO `language_islands_new` (`islandId`, `coastId`, `name`, `creationDate`) " +
                        "SELECT `islandId`, 1, `name`, `creationDate` FROM `language_islands`"
                )
                connection.execSQL("DROP TABLE `language_islands`")
                connection.execSQL("ALTER TABLE `language_islands_new` RENAME TO `language_islands`")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_language_islands_coastId` ON `language_islands` (`coastId`)")
            }
        }

        /** v4 adds an emoji and the time of the last completed study session to islands; both start empty. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `language_islands` ADD COLUMN `emoji` TEXT")
                connection.execSQL("ALTER TABLE `language_islands` ADD COLUMN `lastStudied` INTEGER")
            }
        }

        /**
         * v5 adds spaced repetition fields to flashcards; existing cards start as new cards, due right away.
         * It also drops the `study_progress` table, which was never written to.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `stability` REAL")
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `difficulty` REAL")
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `lastReviewed` INTEGER")
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `due` INTEGER")
                connection.execSQL("DROP TABLE IF EXISTS `study_progress`")
            }
        }

        /** v6 stores alternative translations and a note with each card; existing cards have none. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `alternatives` TEXT NOT NULL DEFAULT ''")
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `note` TEXT")
            }
        }

        /** v7 counts how often each card was forgotten (graded Again); existing cards start at none. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `flashcards` ADD COLUMN `lapses` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8 gives each coast a goal (why the user learns it) and stores the sentences suggested for the daily session. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `coasts` ADD COLUMN `goal` TEXT")
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `suggested_sentences` (`suggestionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`coastId` INTEGER NOT NULL, `nativeText` TEXT NOT NULL, `targetText` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`emoji` TEXT, `skipped` INTEGER NOT NULL, `creationDate` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`coastId`) REFERENCES `coasts`(`coastId`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_suggested_sentences_coastId` ON `suggested_sentences` (`coastId`)")
            }
        }

        /** v9 counts how many starter sentences the daily session has offered on each coast, so the basics come first. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `coasts` ADD COLUMN `bankOffered` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v10 adds the region a coast's language is learned for, and the natural-speech check's rewrite to suggestions. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `coasts` ADD COLUMN `region` TEXT")
                connection.execSQL("ALTER TABLE `suggested_sentences` ADD COLUMN `alternatives` TEXT NOT NULL DEFAULT ''")
                connection.execSQL("ALTER TABLE `suggested_sentences` ADD COLUMN `note` TEXT")
            }
        }
        /** v11 adds the Writing Studio's journal; there are no entries yet. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `journal_entries` (`entryId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`coastId` INTEGER NOT NULL, `prompt` TEXT, `text` TEXT NOT NULL, `review` TEXT, `creationDate` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`coastId`) REFERENCES `coasts`(`coastId`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_coastId` ON `journal_entries` (`coastId`)")
            }
        }

        /**
         * v12 widens the indexes on cards and islands to cover the due time and the island name, so due counts
         * and card lists stay quick with hundreds of thousands of cards.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcards_islandId_due` ON `flashcards` (`islandId`, `due`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcards_due` ON `flashcards` (`due`)")
                connection.execSQL("DROP INDEX IF EXISTS `index_flashcards_islandId`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_language_islands_coastId_name` ON `language_islands` (`coastId`, `name`)"
                )
                connection.execSQL("DROP INDEX IF EXISTS `index_language_islands_coastId`")
            }
        }
    }
}

/** Generated by Room for each platform. */
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

/**
 * Builds the database from a platform's [builder], which has already been given the file and the SQLite driver.
 * [settings] is only read when migrating a database from before coasts existed.
 */
fun buildAppDatabase(builder: RoomDatabase.Builder<AppDatabase>, settings: DataStore<Preferences>): AppDatabase =
    builder
        .addMigrations(
            AppDatabase.MIGRATION_1_2,
            // Migrations run on Room's background thread, so blocking on DataStore here is safe.
            AppDatabase.migration2To3 { runBlocking { settings.readLegacyTargetLanguage() } },
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7,
            AppDatabase.MIGRATION_7_8,
            AppDatabase.MIGRATION_8_9,
            AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11,
            AppDatabase.MIGRATION_11_12
        )
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

/** Stores [Flashcard.alternatives] as one line per alternative; an alternative never spans lines. */
class Converters {
    /** Joins [alternatives] into one newline-separated column value. */
    @TypeConverter
    fun alternativesToText(alternatives: List<String>): String = alternatives.joinToString("\n")

    /** Splits a stored column value back into alternatives, ignoring empty lines. */
    @TypeConverter
    fun textToAlternatives(text: String): List<String> = text.split("\n").filter { it.isNotBlank() }
}
