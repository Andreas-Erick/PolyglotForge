package com.andreaserick.languagecoast.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BackupStreamsTest {

    private val backup = Backup(
        createdAt = 1_760_000_000_000,
        settings = BackupSettings(nativeLanguage = "English", activeCoastId = 1, streakCount = 4, lastStudyDate = "2026-10-10"),
        coasts = listOf(BackupCoast(1, "Swedish", 100)),
        islands = listOf(BackupIsland(3, coastId = 1, name = "Resor", creationDate = 200)),
        cards = (1..500).map { id ->
            BackupCard(id, islandId = 3, nativeText = "Where is the station? $id", targetText = "Var ligger stationen? $id – åäö ✈️")
        }
    )

    private fun written(backup: Backup): ByteArray = ByteArrayOutputStream().also { writeBackup(backup, it) }.toByteArray()

    @Test
    fun aWrittenBackupReadsBackTheSame() {
        assertEquals(backup, readBackup(ByteArrayInputStream(written(backup))))
    }

    @Test
    fun aStreamedBackupIsWhatTheTextBackupIs() {
        assertEquals(encodeBackup(backup), written(backup).decodeToString())
    }

    @Test
    fun aByteOrderMarkAtTheStartIsSkipped() {
        val withMark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + written(backup)
        assertEquals(backup, readBackup(ByteArrayInputStream(withMark)))
    }

    @Test
    fun aFileOverTheLimitIsRefused() {
        val bytes = written(backup)
        val error = assertFailsWith<BackupException> { readBackup(ByteArrayInputStream(bytes), maxBytes = bytes.size - 1L) }
        assertEquals("This backup is too large to restore.", error.message)
    }

    @Test
    fun deeplyNestedJsonIsRefusedBeforeItIsParsed() {
        val deep = "{\"futureField\":" + "[".repeat(10_000) + "]".repeat(10_000) + "}"
        assertFailsWith<BackupException> { readBackup(ByteArrayInputStream(deep.encodeToByteArray())) }
    }

    @Test
    fun bracketsInsideTextDontCountAsNesting() {
        val bracketed = backup.copy(cards = listOf(backup.cards.first().copy(nativeText = "[".repeat(200) + "\\\"{")))
        assertEquals(bracketed, readBackup(ByteArrayInputStream(written(bracketed))))
    }

    @Test
    fun aDamagedBackupIsRefusedAsDecodeBackupRefusesIt() {
        val orphan = backup.copy(cards = backup.cards + backup.cards.first().copy(cardId = 9_999, islandId = 42))
        assertFailsWith<BackupException> { readBackup(ByteArrayInputStream(written(orphan))) }
        assertFailsWith<BackupException> { readBackup(ByteArrayInputStream("Front\tBack".encodeToByteArray())) }
    }
}
