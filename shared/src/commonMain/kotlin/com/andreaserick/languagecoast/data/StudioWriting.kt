package com.andreaserick.languagecoast.data

/*
 * Writing Studio: a journal in the language being learned. The learner answers a prompt (or writes about
 * anything), the AI provider corrects the entry the way a kind teacher would, and each mistake can become a
 * card: the right form on the back, what it means on the front.
 */

/** Things to write about, by level: everyday, about the learner, and answerable with the words of that level. */
val JOURNAL_PROMPTS: Map<Level, List<String>> = mapOf(
    Level.A1 to listOf(
        "Describe your morning today.",
        "What did you eat today?",
        "Introduce yourself: your name, where you live, what you do.",
        "Describe your room or your home.",
        "Who is in your family? Describe one person.",
        "What is the weather like today, and what will you do?",
        "What do you like to do at the weekend?",
        "Describe your best friend.",
        "What is in your bag right now?",
        "What did you buy this week?"
    ),
    Level.A2 to listOf(
        "What did you do last weekend?",
        "Describe a typical day at work or school.",
        "Write about your last holiday.",
        "What are your plans for next month?",
        "Describe your town to someone who has never been there.",
        "Write a message inviting a friend to dinner.",
        "What was the best meal you ever had?",
        "Describe a person you admire and why.",
        "What did you do yesterday evening?",
        "Write about a film or series you watched recently."
    ),
    Level.B1 to listOf(
        "Tell the story of a day that didn't go as planned.",
        "Is it better to live in a city or in the countryside? Why?",
        "Describe a habit you want to change, and how.",
        "What would you do if you didn't have to work for a year?",
        "Write about a moment you were proud of.",
        "Why are you learning this language, and what has been hardest?",
        "Describe a tradition from where you grew up.",
        "Write a short review of a place you visited.",
        "What advice would you give your younger self?",
        "Should phones be banned in schools? Give your opinion with reasons."
    ),
    Level.B2 to listOf(
        "Write a formal email complaining about a service that let you down.",
        "What are the pros and cons of social media for young people?",
        "Describe a decision that changed the course of your life.",
        "Write a review of a book that made you think.",
        "Should tourism be limited in popular cities? Argue your view.",
        "How has technology changed the way people work?",
        "Write a cover letter for your dream job.",
        "Describe a cultural difference that surprised you.",
        "What would you change about the education system, and why?",
        "Tell the story of a misunderstanding, and what it taught you."
    ),
    Level.C1 to listOf(
        "To what extent should governments regulate artificial intelligence?",
        "Write an opinion piece on the future of cities.",
        "Reflect on a belief you held strongly and later changed.",
        "Compare two ways of raising children, weighing their merits.",
        "Write a speech for a friend's wedding.",
        "Is economic growth compatible with protecting the environment?",
        "Describe a piece of art or music and what it evokes in you.",
        "Write a proposal to your manager for a new way of working.",
        "What makes a translation good? Discuss with examples.",
        "Write about a place that has shaped who you are."
    ),
    Level.C2 to listOf(
        "Write a short satirical piece about modern office life.",
        "Is it ever right to break the law? Explore the question.",
        "Write a eulogy for an object you have owned for years.",
        "Discuss how language shapes the way we think.",
        "Write the opening of a novel set in your home town.",
        "Critique a widely held assumption of your generation.",
        "Write a letter to someone you will never meet.",
        "What is lost, and what is gained, when a language dies?",
        "Describe a memory in a way that makes the reader feel it.",
        "Write a persuasive essay for a position you disagree with."
    )
)

/** The longest journal entry the AI provider is asked to correct in one go. */
const val JOURNAL_ENTRY_LIMIT = 2_000

/**
 * The longest entry a model on the phone is asked to correct: its answer holds the entry again, corrected, and its
 * mistakes, in [LOCAL_AI_MAX_OUTPUT_TOKENS]. A longer one ran out of room before the last mistake.
 */
const val JOURNAL_ENTRY_LIMIT_ON_PHONE = 600

/** The most mistakes a correction lists; past that a learner learns little from more. */
const val JOURNAL_MAX_MISTAKES = 8

/** The most mistakes a model on the phone is asked for, so its answer fits; see [JOURNAL_ENTRY_LIMIT_ON_PHONE]. */
const val JOURNAL_MAX_MISTAKES_ON_PHONE = 4

/**
 * One mistake in an entry.
 *
 * @property wrong The part as the learner wrote it.
 * @property right How to write it.
 * @property meaning What [right] means, in the learner's language: a card's front.
 * @property why Why, in a short sentence in the learner's language; empty if the model didn't say.
 */
data class JournalMistake(val wrong: String, val right: String, val meaning: String, val why: String)

/** The AI provider's correction of an entry. */
data class JournalReview(
    val corrected: String,
    val meaning: String?,
    val mistakes: List<JournalMistake>,
    val praise: String?
) {
    /**
     * Whether the teacher changed [entry] but no mistake could be read from the answer: the list is then missing,
     * not empty, and "no mistakes" would be untrue.
     */
    fun mistakesUnread(entry: String): Boolean = mistakes.isEmpty() && !sameMessage(corrected, entry, caseSensitive = true)
}

private val JOURNAL_LABELS = listOf("CORRECTED", "MEANING", "MISTAKE", "PRAISE")

/**
 * The prompt that has a teacher correct [entry], written at [level] in answer to [prompt] (null: free writing).
 * [onPhone] asks for less, so the answer fits what a model on the phone writes: no translation of the whole entry,
 * and at most [JOURNAL_MAX_MISTAKES_ON_PHONE] mistakes.
 */
fun buildJournalReviewPrompt(
    entry: String,
    prompt: String?,
    level: Level,
    nativeLanguage: String,
    targetLanguage: String,
    region: String?,
    wording: Wording,
    onPhone: Boolean = false
): String = buildString {
    val language = studioLanguage(targetLanguage, region)
    appendLine("You are a kind, precise teacher of $language. A learner at level ${level.label} (${level.title}) whose native language is $nativeLanguage wrote this journal entry${if (prompt != null) " in answer to \"$prompt\"" else ""}:")
    appendLine()
    appendLine("\"\"\"")
    appendLine(entry.trim())
    appendLine("\"\"\"")
    appendLine()
    appendLine("Correct it:")
    appendLine("- Fix spelling, grammar, word choice and word order, and make phrasing that no native speaker would use natural.")
    appendLine("- Keep the learner's words and sentences wherever they are right. Don't rewrite a correct sentence into a fancier one, and keep the level of the entry.")
    appendLine("- If parts are written in $nativeLanguage, put them into $targetLanguage and list each as a mistake.")
    speakerRule(wording, targetLanguage).takeIf { it.isNotEmpty() }?.let { appendLine(it) }
    appendLine()
    appendLine("Format your EXACT response like this (no other text):")
    appendLine("CORRECTED: [the whole corrected entry in $targetLanguage]")
    if (!onPhone) appendLine("MEANING: [what the entry says, in $nativeLanguage]")
    appendLine("MISTAKE: [the wrong words, exactly as the learner wrote them] || [the corrected words] || [what the corrected words mean, in $nativeLanguage] || [why, in one short $nativeLanguage sentence]")
    val most = if (onPhone) JOURNAL_MAX_MISTAKES_ON_PHONE else JOURNAL_MAX_MISTAKES
    appendLine("(one MISTAKE line for each mistake, the most important first, at most $most; write MISTAKE: NONE if there are none)")
    append("PRAISE: [one short sentence in $nativeLanguage about something the learner did well]")
}

/**
 * Reads a reply to [buildJournalReviewPrompt]; null without a corrected entry. Mistakes are read however a model
 * lists them: one MISTAKE line each, numbered or not, or bullets under one MISTAKES heading; their parts split by
 * "||", " | ", "→" or "->"; and without the "why" if it left that out.
 */
fun parseJournalReview(text: String): JournalReview? {
    val answer = LabelledAnswer.parse(text, JOURNAL_LABELS)
    val corrected = answer["CORRECTED"] ?: return null
    val mistakes = mistakeLines(answer.all("MISTAKE")).mapNotNull { line ->
        val parts = line.split(MISTAKE_SEPARATOR).map { it.trim().trim('[', ']', '"', '“', '”', '„').trim() }
        if (parts.size < 3 || parts[1].isEmpty() || parts[2].isEmpty()) return@mapNotNull null
        // A "mistake" that changes nothing teaches nothing; one that only fixes a capital letter does.
        if (sameMessage(parts[0], parts[1], caseSensitive = true)) return@mapNotNull null
        JournalMistake(wrong = parts[0], right = parts[1], meaning = parts[2], why = parts.drop(3).joinToString(" ").trim())
    }.distinctBy { it.wrong to it.right }.take(JOURNAL_MAX_MISTAKES)
    return JournalReview(corrected = corrected, meaning = answer["MEANING"], mistakes = mistakes, praise = answer["PRAISE"])
}

/**
 * Whether [text] is a whole reply to [buildJournalReviewPrompt]: one that can be read and reached its last line,
 * PRAISE. A model on the phone doesn't say when it ran out of room, and a correction cut off in the middle would
 * pass for one with fewer mistakes.
 */
fun isWholeJournalReview(text: String): Boolean =
    parseJournalReview(text) != null && LabelledAnswer.parse(text, JOURNAL_LABELS).has("PRAISE")

// Arrows are turned into "||" first, so "ich bin → bin ich | I went" splits like the format asked for.
private val MISTAKE_SEPARATOR = Regex("\\s*\\|\\|\\s*|\\s+\\|\\s+")
private val MISTAKE_ARROW = Regex("\\s*(?:→|->|=>)\\s*")
private val LIST_MARK = Regex("^(?:[-*•]+|\\d+[.)])\\s*")

/**
 * The MISTAKE [values] as one line per mistake, arrows turned into "||". A value can hold several (bullets under a
 * MISTAKES heading); a line without a separator carries on the mistake before it, as a wrapped "why" does.
 */
private fun mistakeLines(values: List<String>): List<String> {
    val lines = ArrayList<String>()
    for (value in values) {
        var startsNew = true
        for (raw in value.lines()) {
            val line = raw.trim().replace(LIST_MARK, "").replace(MISTAKE_ARROW, " || ")
            if (line.isEmpty()) continue
            if (startsNew || MISTAKE_SEPARATOR.containsMatchIn(line)) lines += line
            else lines[lines.lastIndex] = lines.last() + " " + line
            startsNew = false
        }
    }
    return lines
}
