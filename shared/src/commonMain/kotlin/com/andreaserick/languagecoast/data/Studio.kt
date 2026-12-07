package com.andreaserick.languagecoast.data

/*
 * The Studio: where a language is used rather than drilled. Conversation (role-play with the AI provider),
 * Writing (a journal the AI corrects) and Reading (a text to read with any word explained). Each can save
 * what the learner meets as a card, onto an island of its own. This file holds what the three share: the
 * level a coast is pitched at, the islands the cards go on, and reading a model's labelled answer.
 */

/** The island a studio saves its cards onto, with its emoji. */
enum class StudioIsland(val islandName: String, val emoji: String) {
    Conversation("Conversations", "💬"),
    Writing("Journal", "✍️"),
    Reading("Reading", "📖")
}

/**
 * Which of a coast's [islands] is [studio]'s: the one it made, kept by ID in Settings ([storedId]), or else, for
 * cards saved before the IDs were kept, the island with the studio's name and emoji. Null if it has none yet.
 * A topic of the learner's own that happens to be called "Reading" is not the studio's.
 */
fun studioIslandOf(studio: StudioIsland, islands: List<LanguageIsland>, storedId: Int?): LanguageIsland? =
    islands.firstOrNull { it.islandId == storedId }
        ?: islands.firstOrNull { it.name == studio.islandName && it.emoji == studio.emoji }

/** A name for a new island of [studio] that none of [islands] has: its own name, unless a topic of the learner's took it. */
fun freeStudioIslandName(studio: StudioIsland, islands: List<LanguageIsland>): String {
    val taken = islands.mapTo(HashSet()) { it.name }
    return sequenceOf(studio.islandName, "${studio.islandName} (Studio)")
        .plus(generateSequence(2) { it + 1 }.map { "${studio.islandName} (Studio $it)" })
        .first { it !in taken }
}

/**
 * A card's target text as studios compare it, to tell whether it is saved already: trimmed, its spacing and final
 * punctuation set aside, in lower case.
 */
fun studioCardKey(targetText: String): String =
    targetText.trim().trimEnd('.', '!', '?', '。', '！', '？', ' ').replace(Regex("\\s+"), " ").lowercase()

/** Below this many remembered cards a coast is pitched at A1; see [studioLevelFor]. */
const val STUDIO_A2_FROM_LEARNED = 150

/** From this many remembered cards a coast is pitched at B1; see [studioLevelFor]. */
const val STUDIO_B1_FROM_LEARNED = 450

/** From this many remembered cards a coast is pitched at B2; see [studioLevelFor]. */
const val STUDIO_B2_FROM_LEARNED = 1_000

/** From this many remembered cards a coast is pitched at C1; see [studioLevelFor]. */
const val STUDIO_C1_FROM_LEARNED = 2_000

/** From this many remembered cards a coast is pitched at C2; see [studioLevelFor]. */
const val STUDIO_C2_FROM_LEARNED = 3_500

/**
 * How many days a card's memory must hold ([Flashcard.stability]) to count towards [studioLevelFor]. A card seen
 * once, even one got wrong, holds a day or two; one that holds a week was answered right more than once, days apart.
 */
const val STUDIO_REMEMBERED_STABILITY_DAYS = 7.0

/**
 * How many of [cards] the learner remembers ([STUDIO_REMEMBERED_STABILITY_DAYS]): what [studioLevelFor] counts.
 * A card only looked at, or a big deck clicked through once, says little about what a learner can read.
 */
fun rememberedCardCount(cards: List<WorksheetSourceCard>): Int =
    cards.count { (it.stability ?: 0.0) >= STUDIO_REMEMBERED_STABILITY_DAYS }

/**
 * The level a studio starts at on a coast with [rememberedCards] cards the learner remembers (see
 * [rememberedCardCount]). A guess the learner can change, and a careful one: a level too high makes every studio
 * hard to follow, one too low is only easy.
 */
fun studioLevelFor(rememberedCards: Int): Level = when {
    rememberedCards >= STUDIO_C2_FROM_LEARNED -> Level.C2
    rememberedCards >= STUDIO_C1_FROM_LEARNED -> Level.C1
    rememberedCards >= STUDIO_B2_FROM_LEARNED -> Level.B2
    rememberedCards >= STUDIO_B1_FROM_LEARNED -> Level.B1
    rememberedCards >= STUDIO_A2_FROM_LEARNED -> Level.A2
    else -> Level.A1
}

/** "the German of Austria", or "German" without a region; for a prompt. */
internal fun studioLanguage(targetLanguage: String, region: String?): String =
    region?.trim()?.takeIf { it.isNotEmpty() }?.let { "the $targetLanguage of $it" } ?: targetLanguage

/** Languages in which capital letters are grammar (every noun starts with one), not style. */
private val CASE_MATTERS = setOf("German", "Luxembourgish")

/** Whether a learner's capital letters in [targetLanguage] are grammar: German nouns, for one. */
fun capitalsAreGrammar(targetLanguage: String?): Boolean = targetLanguage in CASE_MATTERS

/**
 * A model's answer of `LABEL: value` lines, read leniently: markdown, bullets, numbering ("1. MISTAKE:",
 * "MISTAKE 2:", "Mistake #3:"), a plural ("MISTAKES:") and the case of a label are ignored, and a value runs on over
 * lines until the next label. A label that appears more than once (a list, such as MISTAKE) keeps every value in
 * order. Values that say there is none ("NONE", "N/A", "None needed", "keine") and placeholders in brackets are dropped.
 */
class LabelledAnswer private constructor(private val values: Map<String, List<String>>, private val seen: Set<String>) {

    /** The first value given for [label], or null. */
    operator fun get(label: String): String? = values[label]?.firstOrNull()

    /** Every value given for [label], in order. */
    fun all(label: String): List<String> = values[label].orEmpty()

    /**
     * Whether the answer had a line for [label] at all, even one saying there is none. An answer missing the last
     * label it was asked for most likely stopped before it was done.
     */
    fun has(label: String): Boolean = label in seen

    companion object {
        fun parse(text: String, labels: List<String>): LabelledAnswer {
            val cleaned = text.replace(Regex("```[a-zA-Z]*"), "").replace("**", "")
            val labelPattern = Regex(
                "^\\s*(?:\\d+[.)]\\s*)?[-*•#>]*\\s*(?:\\d+[.)]\\s*)?(${labels.joinToString("|") { Regex.escape(it) }})S?\\s*(?:#?\\d+)?\\s*[:：]\\s?(.*)$",
                RegexOption.IGNORE_CASE
            )
            val values = LinkedHashMap<String, MutableList<String>>()
            val seen = HashSet<String>()
            var current: String? = null
            val buffer = StringBuilder()
            fun flush() {
                val label = current ?: return
                val value = clean(buffer.toString())
                if (value != null) values.getOrPut(label) { ArrayList() }.add(value)
                buffer.clear()
            }
            for (line in cleaned.lines()) {
                val match = labelPattern.find(line)
                if (match != null) {
                    flush()
                    current = labels.first { it.equals(match.groupValues[1], ignoreCase = true) }
                    seen += current
                    buffer.append(match.groupValues[2])
                } else if (current != null) {
                    buffer.append('\n').append(line)
                }
            }
            flush()
            return LabelledAnswer(values, seen)
        }

        private fun clean(raw: String): String? {
            var value = raw.trim()
            if (value.length >= 2 && value.startsWith("[") && value.endsWith("]") && '[' !in value.substring(1, value.length - 1)) {
                value = value.substring(1, value.length - 1).trim()
            }
            value = value.replace(Regex("\\n{3,}"), "\n\n")
            return value.takeIf { it.isNotEmpty() && !isNoValue(it) }
        }
    }
}

// Words a model starts a value with to say there is none. In English a comma may follow ("None, it is correct");
// in other languages it may not, since "Ei, kiitos." or "Nada, gracias." is a sentence, not an empty value.
private const val NO_VALUE_OPEN = "[\\s(\\[*_\"'`]*"
private const val NO_VALUE_CLOSE = "[\\s)\\]*_\"'`]*"
private val NO_VALUE = Regex(
    "^$NO_VALUE_OPEN(?:" +
        "(?:none|n/a|n\\.a\\.|nil|null|nothing|no corrections?|no mistakes?|no errors?|no changes?|not needed|not applicable|correct|perfect)" +
        "$NO_VALUE_CLOSE(?:$|[.!,;:(–—-]|\\s+(?:needed|necessary|required|to correct)\\b)" +
        "|" +
        "(?:keine?|kein fehler|ingen|inget|intet|ei|nada|ninguno|ninguna|aucune?|rien|nessuno|nessuna|nenhum|nenhuma|geen|brak)" +
        "$NO_VALUE_CLOSE(?:$|[.!;:(–—-])" +
        ")",
    RegexOption.IGNORE_CASE
)

/** The longest value [isNoValue] looks at: a story or a corrected entry may start with "Nada." and still be one. */
private const val NO_VALUE_MAX_LENGTH = 160

/**
 * Whether [value] says there is nothing: "NONE", "None – your message is correct", "(none)", "N/A", "No correction
 * needed", "Keine.", "-", or a scrap without a letter or digit in it.
 */
internal fun isNoValue(value: String): Boolean {
    val text = value.trim()
    if (text.none { it.isLetterOrDigit() }) return true
    if ('\n' in text || text.length > NO_VALUE_MAX_LENGTH) return false
    // A dash or two in front ("- none", "— keine") is a bullet, not the value.
    return NO_VALUE.containsMatchIn(text.trimStart('-', '–', '—', ' '))
}

/** The sentence of [text] around character [offset]: from after the last sentence end before it to the next one. */
fun sentenceAround(text: String, offset: Int): String {
    if (text.isEmpty()) return ""
    val at = offset.coerceIn(0, text.length - 1)
    fun isEnd(c: Char) = c == '.' || c == '!' || c == '?' || c == '。' || c == '！' || c == '？' || c == '\n'
    var start = at
    while (start > 0 && !isEnd(text[start - 1])) start--
    var end = at
    while (end < text.length && !isEnd(text[end])) end++
    if (end < text.length && text[end] != '\n') end++
    // Closing quotes and brackets belong to the sentence they close.
    while (end < text.length && text[end] in "\"'»”’)」』") end++
    return text.substring(start, end).trim()
}

/**
 * The word of [text] at character [offset], as start and end offsets, or null when [offset] is not on a
 * word. Letters, digits, apostrophes and hyphens inside a word count as part of it. In scripts written without
 * spaces (Japanese, Chinese) a run of them is one "word", which [sentenceAround] then explains in context.
 */
fun wordRangeAt(text: String, offset: Int): IntRange? {
    if (offset !in text.indices) return null
    fun isWordChar(i: Int): Boolean {
        val c = text[i]
        if (c.isLetterOrDigit()) return true
        // An apostrophe or hyphen joins two letters ("l'eau", "Rhein-Main"), but doesn't start or end a word.
        return (c == '\'' || c == '’' || c == '-') && i > 0 && i < text.length - 1 && text[i - 1].isLetterOrDigit() && text[i + 1].isLetterOrDigit()
    }
    if (!isWordChar(offset)) return null
    var start = offset
    while (start > 0 && isWordChar(start - 1)) start--
    var end = offset
    while (end < text.length - 1 && isWordChar(end + 1)) end++
    return start..end
}
