package com.andreaserick.languagecoast.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What a coast's practice sheets remember between visits, apart from the translation sheets' history
 * ([WorksheetHistory]): the options picked last, so leaving the page and coming back finds the form as it was,
 * and the tasks of the last custom sheets of each brief, so the next sheet of the same brief is told to steer
 * clear of them. Both stay on this phone, like the briefs: a backup carries neither.
 */

/** How many tasks of one brief are remembered: about six sheets of ten. */
const val CUSTOM_TASKS_KEPT = 60

/**
 * The tasks of the last custom sheets of one brief, oldest first.
 *
 * @property brief The brief as [rememberBrief] writes it: on one line and trimmed.
 */
@Serializable
data class BriefTasks(val brief: String, val tasks: List<String>)

private val memoryJson = Json { ignoreUnknownKeys = true }

/** Two briefs are the same drill when they differ only in case or spacing, as [rememberBrief] has it. */
private fun sameDrill(brief: String): String = WorksheetCardDealer.oneLine(brief).replace(Regex("\\s+"), " ").trim().lowercase()

/** The tasks remembered for [brief] in [stored], oldest first; none for a brief never printed. */
fun recentCustomTasks(stored: List<BriefTasks>, brief: String): List<String> =
    sameDrill(brief).let { drill -> stored.firstOrNull { sameDrill(it.brief) == drill }?.tasks.orEmpty() }

/**
 * [stored] once a sheet of [brief] with [tasks] was printed: the tasks are added to the brief's (a task already
 * there moves to the end), only the newest [CUSTOM_TASKS_KEPT] stay, and only the [WORKSHEET_BRIEFS_KEPT]
 * briefs used last are kept, the newest last. A blank brief or no tasks change nothing.
 */
fun rememberCustomTasks(stored: List<BriefTasks>, brief: String, tasks: List<String>): List<BriefTasks> {
    val clean = WorksheetCardDealer.oneLine(brief).replace(Regex("\\s+"), " ").trim()
    val lines = tasks.map { WorksheetCardDealer.oneLine(it) }.filter { it.isNotEmpty() }
    if (clean.isEmpty() || lines.isEmpty()) return stored
    val drill = sameDrill(clean)
    val before = stored.firstOrNull { sameDrill(it.brief) == drill }?.tasks.orEmpty()
    val added = lines.toHashSet()
    val merged = (before.filterNot { it in added } + lines.distinct()).takeLast(CUSTOM_TASKS_KEPT)
    return (stored.filterNot { sameDrill(it.brief) == drill } + BriefTasks(clean, merged)).takeLast(WORKSHEET_BRIEFS_KEPT)
}

/** [stored] as it is kept in a setting. */
fun encodeCustomTasks(stored: List<BriefTasks>): String = memoryJson.encodeToString(stored)

/** A setting written by [encodeCustomTasks] read back; nothing when there is none or it can't be read. */
fun decodeCustomTasks(text: String?): List<BriefTasks> =
    text?.let { runCatching { memoryJson.decodeFromString<List<BriefTasks>>(it) }.getOrNull() }.orEmpty()

/** [options] as they are kept in a setting. */
fun encodeWorksheetOptions(options: WorksheetOptions): String = memoryJson.encodeToString(options)

/**
 * Options written by [encodeWorksheetOptions] read back, the count kept within [WORKSHEET_COUNT_RANGE]; null
 * when there are none or they can't be read (written by a version that had other options, say).
 */
fun decodeWorksheetOptions(text: String?): WorksheetOptions? {
    if (text.isNullOrBlank()) return null
    // A SerializationException is an IllegalArgumentException, as is an enum value this version doesn't have.
    val options = try {
        memoryJson.decodeFromString<WorksheetOptions>(text)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return options.copy(count = options.count.coerceIn(WORKSHEET_COUNT_RANGE))
}
