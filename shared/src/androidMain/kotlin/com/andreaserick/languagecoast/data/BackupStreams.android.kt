package com.andreaserick.languagecoast.data

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/**
 * Backups are refused above this many bytes: about half a million cards with their progress, far more than
 * anyone studies, and still small enough to read on a phone. A backup the app wrote is read the same way it was
 * written, a piece at a time, so the file never has to fit in memory as one piece of text.
 */
const val MAX_BACKUP_BYTES: Long = 160L * 1024 * 1024

/** Writes [backup] to [output] as it is turned into JSON, so a large collection isn't held as one string first. */
@OptIn(ExperimentalSerializationApi::class)
fun writeBackup(backup: Backup, output: OutputStream) {
    output.buffered().let { buffered ->
        backupJson.encodeToStream(Backup.serializer(), backup, buffered)
        buffered.flush()
    }
}

/**
 * The backup [input] holds, read a piece at a time. Throws [BackupException] for what [decodeBackup] refuses,
 * and for a file over [maxBytes]; [IOException] if the file can't be read.
 */
@OptIn(ExperimentalSerializationApi::class)
fun readBackup(input: InputStream, maxBytes: Long = MAX_BACKUP_BYTES): Backup {
    val guarded = JsonGuardStream(skipByteOrderMark(input.buffered()), maxBytes)
    val backup = try {
        backupJson.decodeFromStream(Backup.serializer(), guarded)
    } catch (e: Exception) {
        // The parser may wrap what the guard threw in an exception of its own, so the guard's reason is asked for.
        guarded.refusal?.let { throw BackupException(it) }
        when (e) {
            is SerializationException, is IllegalArgumentException -> throw BackupException("That file isn't a Polyglot Forge backup.")
            else -> throw e
        }
    }
    return checkedBackup(backup)
}

/** [input] without the UTF-8 byte order mark some editors put at the start of a file. */
private fun skipByteOrderMark(input: InputStream): InputStream {
    val pushback = PushbackInputStream(input, 3)
    val head = ByteArray(3)
    var read = 0
    while (read < 3) {
        val n = pushback.read(head, read, 3 - read)
        if (n == -1) break
        read += n
    }
    val isMark = read == 3 && head[0] == 0xEF.toByte() && head[1] == 0xBB.toByte() && head[2] == 0xBF.toByte()
    if (!isMark && read > 0) pushback.unread(head, 0, read)
    return pushback
}

/**
 * Passes JSON bytes through while checking what [isJsonNestingSafe] checks on a whole text, and that there are
 * no more than [maxBytes]. The structural characters of JSON are single bytes in UTF-8 that never occur inside
 * a longer character, so looking at bytes finds the same nesting as looking at characters.
 */
private class JsonGuardStream(input: InputStream, private val maxBytes: Long) : FilterInputStream(input) {

    /** The file is too large, or nested too deeply to be read safely. */
    private class Refused(message: String) : IOException(message)

    /** Why reading was stopped, in words for the user; null while nothing was refused. */
    var refusal: String? = null
        private set

    private fun refuse(reason: String): Nothing {
        refusal = reason
        throw Refused(reason)
    }

    private var count = 0L
    private var depth = 0
    private var inString = false
    private var escaped = false

    override fun read(): Int {
        val b = super.read()
        if (b != -1) inspect(b)
        return b
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = super.read(buffer, offset, length)
        for (i in offset until offset + maxOf(n, 0)) inspect(buffer[i].toInt() and 0xFF)
        return n
    }

    // Skipping would let bytes past unchecked; the parser never skips, so neither does this.
    override fun skip(n: Long): Long = 0L

    override fun markSupported(): Boolean = false

    private fun inspect(b: Int) {
        if (++count > maxBytes) refuse("This backup is too large to restore.")
        if (inString) {
            when {
                escaped -> escaped = false
                b == '\\'.code -> escaped = true
                b == '"'.code -> inString = false
            }
            return
        }
        when (b) {
            '"'.code -> inString = true
            '{'.code, '['.code -> if (++depth > MAX_JSON_NESTING_DEPTH) refuse("That file isn't a Polyglot Forge backup.")
            '}'.code, ']'.code -> if (depth > 0) depth--
        }
    }
}
