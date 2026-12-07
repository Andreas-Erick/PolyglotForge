package com.andreaserick.languagecoast.data

/*
 * Conversation Studio: a role-play with the AI provider. The model plays someone in a scene (a waiter, a
 * doctor, a new colleague), answers at the learner's level, and checks each of the learner's messages on the
 * way: a mistake comes back corrected with a line on why, and a message written in the learner's own language
 * comes back as how to say it. The model only ever sees the prompt, so each turn sends the conversation so far.
 */

/**
 * A scene to role-play.
 *
 * @property role Who the model plays, for the prompt ("a waiter in a busy café").
 * @property situation What is going on, for the prompt.
 */
data class Scenario(
    val id: String,
    val emoji: String,
    val title: String,
    val role: String,
    val situation: String,
    val level: Level? = null
)

/** The scenes offered, roughly from the first things a learner needs to the harder ones. */
val SCENARIOS = listOf(
    Scenario("cafe", "☕", "Ordering at a café", "a friendly waiter in a busy café", "The learner has just sat down and wants to order something to drink and eat.", Level.A1),
    Scenario("meet", "👋", "Meeting someone new", "a friendly person the learner has just met at a party", "You are getting to know each other: names, where you're from, what you do.", Level.A1),
    Scenario("shop", "🛍️", "Shopping for clothes", "a shop assistant in a clothes shop", "The learner is looking for something to wear and needs a size and a price.", Level.A1),
    Scenario("directions", "🗺️", "Asking the way", "a local on the street", "The learner is lost and asks how to get somewhere in town.", Level.A1),
    Scenario("hotel", "🏨", "Checking in at a hotel", "a hotel receptionist", "The learner arrives to check in; there is a small problem with the booking.", Level.A2),
    Scenario("doctor", "🩺", "At the doctor's", "a doctor", "The learner doesn't feel well and explains what's wrong.", Level.A2),
    Scenario("plans", "📅", "Making weekend plans", "a friend of the learner", "You are deciding together what to do this weekend and when to meet.", Level.A2),
    Scenario("flat", "🏠", "Renting a flat", "a landlord showing a flat", "The learner is viewing a flat and asks about rent, rooms and the neighbourhood.", Level.A2),
    Scenario("interview", "💼", "A job interview", "an interviewer at a company", "The learner is interviewing for a job and talks about their experience and strengths.", Level.B1),
    Scenario("complaint", "📦", "Making a complaint", "a customer service agent", "Something the learner bought arrived broken, and they want it sorted out.", Level.B1),
    Scenario("opinion", "💭", "Sharing opinions", "a curious friend", "You chat about a topic in the news or daily life, and ask the learner what they think and why.", Level.B1),
    Scenario("salary", "🤝", "Negotiating a salary", "a hiring manager who has made the learner a job offer", "The learner wants a better salary and conditions; you have a budget and push back politely.", Level.B2),
    Scenario("debate", "⚖️", "A friendly debate", "a friend who likes to argue the other side", "You debate whether remote work is better than the office. Take the opposite side to the learner and challenge their arguments.", Level.B2),
    Scenario("landlord", "🔧", "Sorting out a problem at home", "a landlord who isn't keen to pay for repairs", "The heating has broken and the learner wants it fixed quickly and at your cost.", Level.B2),
    Scenario("meeting", "📊", "A work meeting", "a colleague chairing a project meeting", "The project is behind schedule. Discuss why, what to do, and who does what.", Level.C1),
    Scenario("doctorate", "🎓", "Defending an idea", "a sharp professor on a panel", "The learner presents an idea they care about, and you question its assumptions and evidence.", Level.C1),
    Scenario("press", "🎙️", "A press interview", "a probing journalist", "The learner is interviewed about a decision they made as the head of an organisation. Ask hard follow-up questions.", Level.C2),
    Scenario("philosophy", "🍷", "A late-night discussion", "a witty, well-read friend over dinner", "A wide-ranging conversation about art, ethics and what makes a good life, full of jokes and asides.", Level.C2)
)

/** A scene the learner describes themselves, such as "buying a train ticket to Porto". */
fun customScenario(description: String) = Scenario(
    id = "custom",
    emoji = "✨",
    title = description.trim(),
    role = "whoever fits the scene best",
    situation = description.trim()
)

/** A scene about one of the learner's own topics (an island), so they use the words they learned for it. */
fun topicScenario(islandName: String, emoji: String) = Scenario(
    id = "topic:$islandName",
    emoji = emoji,
    title = islandName,
    role = "a friendly conversation partner",
    situation = "A relaxed chat about \"$islandName\", the topic the learner has been studying flashcards on. Ask them about it and share a little yourself."
)

/** Who said a line of the conversation. */
enum class Speaker { Partner, Learner }

/**
 * One line of the conversation.
 *
 * @property text What was said, in the target language (for the learner: as they wrote it).
 * @property meaning What the partner's line means, in the learner's language.
 * @property corrected For the learner's line: how to say it right, if it had mistakes (or how to say it in the
 *     target language, if they wrote in their own).
 * @property note Why it was corrected, in the learner's language.
 */
data class ConversationTurn(
    val speaker: Speaker,
    val text: String,
    val meaning: String? = null,
    val corrected: String? = null,
    val note: String? = null
) {
    /** What the line said in the target language, as the model should remember it: corrected where it was. */
    val spoken: String get() = corrected ?: text
}

/** How many earlier lines each turn is sent with; older ones are left out to keep the prompt short. */
const val CONVERSATION_MEMORY = 16

/**
 * How many characters of earlier lines a model on the phone is sent at most, newest first: it reads a short prompt
 * only, and sixteen long lines would fill it.
 */
const val CONVERSATION_MEMORY_CHARS_ON_PHONE = 3_000

/**
 * The last of [turns] to send with a prompt: at most [CONVERSATION_MEMORY], and with [maxChars] only as many of the
 * newest as fit in that many characters (always the newest one).
 */
internal fun recentTurns(turns: List<ConversationTurn>, maxChars: Int? = null): List<ConversationTurn> {
    val recent = turns.takeLast(CONVERSATION_MEMORY)
    if (maxChars == null) return recent
    var used = 0
    val kept = recent.asReversed().takeWhile { turn ->
        used += turn.spoken.length
        used <= maxChars
    }
    return recent.takeLast(kept.size.coerceAtLeast(minOf(1, recent.size)))
}

/** The longest message a learner can send in one go. */
const val CONVERSATION_MESSAGE_LIMIT = 600

/** A partner's reply to [buildConversationPrompt], with the check of the learner's message. */
data class ConversationReply(val reply: String, val meaning: String?, val corrected: String?, val note: String?)

private val CONVERSATION_LABELS = listOf("CORRECTED", "NOTE", "REPLY", "MEANING")

/**
 * The prompt for the partner's next line in [scenario], at [level], after [turns]. The last turn, if the
 * learner's, is checked; with no turns the partner opens the scene. [historyChars] caps the earlier lines sent by
 * length too (see [CONVERSATION_MEMORY_CHARS_ON_PHONE]).
 */
fun buildConversationPrompt(
    scenario: Scenario,
    level: Level,
    nativeLanguage: String,
    targetLanguage: String,
    region: String?,
    wording: Wording,
    turns: List<ConversationTurn>,
    historyChars: Int? = null
): String = buildString {
    val language = studioLanguage(targetLanguage, region)
    val learnerMessage = turns.lastOrNull()?.takeIf { it.speaker == Speaker.Learner }
    appendLine("You are role-playing with someone learning $language to help them practise speaking. Their native language is $nativeLanguage.")
    appendLine()
    appendLine("The scene: ${scenario.situation}")
    appendLine("You play ${scenario.role}.")
    appendLine()
    appendLine("Rules:")
    appendLine("- Stay in character and keep the scene going. Write only $targetLanguage in your reply.")
    appendLine("- The learner is at level ${level.label} (${level.title}). Write ${level.writing}.")
    appendLine("- Keep each reply to one to three sentences, like real speech, and usually end with a question or something that invites an answer.")
    appendLine("- Never explain grammar or correct the learner inside your reply; corrections go in their own lines below.")
    // How the learner speaks of themselves, so a correction doesn't "fix" the forms they chose.
    speakerRule(wording, targetLanguage).takeIf { it.isNotEmpty() }?.let { appendLine(it) }
    appendLine()
    val earlier = recentTurns(if (learnerMessage != null) turns.dropLast(1) else turns, historyChars)
    if (earlier.isNotEmpty()) {
        appendLine("The conversation so far:")
        earlier.forEach { turn -> appendLine("${if (turn.speaker == Speaker.Partner) "You" else "Learner"}: ${turn.spoken}") }
        appendLine()
    }
    if (learnerMessage == null) {
        appendLine("Open the scene with your first line.")
        appendLine()
        appendLine("Format your EXACT response like this (no other text):")
        appendLine("REPLY: [your line in $targetLanguage]")
        append("MEANING: [what it means, in $nativeLanguage]")
    } else {
        appendLine("The learner just said: \"${learnerMessage.text.trim()}\"")
        appendLine()
        appendLine("First check the learner's message. If it has mistakes in spelling, grammar, word choice or word order, or sounds unnatural, give it corrected (keep their wording wherever it is right) and say in one short $nativeLanguage sentence what was wrong. If they wrote in $nativeLanguage, or mixed it in, give how to say it in $targetLanguage and write \"This is how to say it.\" in $nativeLanguage as the note. If the message is correct and natural, write NONE for both.")
        appendLine("Only fix real mistakes and phrasing no native speaker would use. Don't rewrite a correct message into a more advanced one: keep the learner's level and words.")
        appendLine(
            if (capitalsAreGrammar(targetLanguage)) "In $targetLanguage capital letters are grammar: a noun written in lower case is a mistake. A missing final full stop is not."
            else "Small slips of capitalisation or a missing final full stop are not mistakes."
        )
        appendLine("Then reply in character.")
        appendLine()
        appendLine("Format your EXACT response like this (no other text):")
        appendLine("CORRECTED: [the corrected $targetLanguage message, or NONE]")
        appendLine("NOTE: [what was wrong, in $nativeLanguage, or NONE]")
        appendLine("REPLY: [your line in $targetLanguage]")
        append("MEANING: [what your line means, in $nativeLanguage]")
    }
}

/**
 * Whether [text] is a whole reply to [buildConversationPrompt]: it reached MEANING, the last line asked for. A model
 * on the phone doesn't say when it ran out of room, and a reply cut off mid-line would read as a whole one.
 */
fun isWholeConversationReply(text: String): Boolean = LabelledAnswer.parse(text, CONVERSATION_LABELS).has("MEANING")

/**
 * Reads a reply to [buildConversationPrompt]; null without a reply. A correction equal to the message is none (in
 * [targetLanguage]'s terms: a German noun's capital letter is a correction; see [capitalsAreGrammar]), and so is
 * one that only says there is none ("NONE – your message is correct").
 */
fun parseConversationReply(text: String, learnerMessage: String?, targetLanguage: String? = null): ConversationReply? {
    val answer = LabelledAnswer.parse(text, CONVERSATION_LABELS)
    val reply = answer["REPLY"] ?: return null
    val corrected = answer["CORRECTED"]?.takeIf {
        learnerMessage == null || !sameMessage(it, learnerMessage, caseSensitive = capitalsAreGrammar(targetLanguage))
    }
    return ConversationReply(
        reply = reply,
        meaning = answer["MEANING"],
        corrected = corrected,
        note = answer["NOTE"]?.takeIf { corrected != null }
    )
}

/**
 * Whether two messages say the same once spacing and the final punctuation are set aside, and capitalisation
 * too unless [caseSensitive].
 */
internal fun sameMessage(a: String, b: String, caseSensitive: Boolean = false): Boolean {
    fun norm(s: String) = s.trim().trimEnd('.', '!', '?', '。', ' ').replace(Regex("\\s+"), " ").let { if (caseSensitive) it else it.lowercase() }
    return norm(a) == norm(b)
}

/** Something the learner could say next, with what it means. */
data class ReplyIdea(val text: String, val meaning: String)

/** The prompt for three things the learner could say next in the conversation. */
fun buildReplyIdeasPrompt(
    scenario: Scenario,
    level: Level,
    nativeLanguage: String,
    targetLanguage: String,
    region: String?,
    turns: List<ConversationTurn>,
    historyChars: Int? = null
): String = buildString {
    appendLine("A learner of ${studioLanguage(targetLanguage, region)} at level ${level.label} (${level.title}) is in a role-play. Their native language is $nativeLanguage.")
    appendLine("The scene: ${scenario.situation}")
    appendLine()
    appendLine("The conversation so far:")
    recentTurns(turns, historyChars).forEach { turn -> appendLine("${if (turn.speaker == Speaker.Partner) "Partner" else "Learner"}: ${turn.spoken}") }
    appendLine()
    appendLine("Suggest three different things the learner could say next, each one short sentence of ${level.writing}.")
    appendLine("Format your EXACT response like this (no other text):")
    appendLine("IDEA: [sentence in $targetLanguage] || [its meaning in $nativeLanguage]")
    appendLine("IDEA: [sentence in $targetLanguage] || [its meaning in $nativeLanguage]")
    append("IDEA: [sentence in $targetLanguage] || [its meaning in $nativeLanguage]")
}

/** Reads a reply to [buildReplyIdeasPrompt]; null without a usable idea. */
fun parseReplyIdeas(text: String): List<ReplyIdea>? =
    LabelledAnswer.parse(text, listOf("IDEA")).all("IDEA")
        .mapNotNull { line ->
            val parts = line.lineSequence().first().split("||").map { it.trim().trim('[', ']').trim() }
            if (parts.size >= 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) ReplyIdea(parts[0], parts[1]) else null
        }
        .take(3)
        .takeIf { it.isNotEmpty() }
