package com.andreaserick.languagecoast.data

import kotlin.random.Random

/*
 * The prompt that asks a model for a custom sheet's exercises, and reading its answer.
 *
 * A custom sheet practises what the learner's brief asks for ("Plural from the singular"), not the cards
 * themselves: the cards are only the words the model should reach for first. What an exercise must be comes
 * in the order it matters, as on a translation sheet: correct first, then a single right answer that the
 * task doesn't give away, then the length, and the learner's own words last. The 2026-11-15 sheet redesign
 * showed that a model told to reuse words above all bends its sentences to fit them.
 *
 * The reply is one line per exercise, `form || instruction || task || answer || options || word help`, split
 * on `||` as a translation sheet's reply is. The options field is only asked for when multiple choice may
 * appear, and word help only where the sheet prints it, so the parser reads the fields after the answer by
 * the exercise's form rather than by position.
 */

/** The exercise forms a custom sheet can have, in the order a mixed sheet names them. */
internal val CUSTOM_SHEET_FORMS = listOf(ExerciseForm.GapFill, ExerciseForm.MultipleChoice, ExerciseForm.ShortAnswer)

/** The forms a custom sheet of [picked] forms uses: the ones picked, or every one when none was. */
internal fun customSheetForms(picked: Set<ExerciseForm>): List<ExerciseForm> =
    CUSTOM_SHEET_FORMS.filter { it in picked }.ifEmpty { CUSTOM_SHEET_FORMS }

/** Whether a sheet of [picked] forms is "Mixed: let the AI choose": none picked, or every one. */
internal fun isMixed(picked: Set<ExerciseForm>): Boolean = customSheetForms(picked).size == CUSTOM_SHEET_FORMS.size

/** The forms whose ticks show as ticked for [picked]: on a mixed sheet, all of them, since all may appear. */
internal fun tickedForms(picked: Set<ExerciseForm>): Set<ExerciseForm> = customSheetForms(picked).toSet()

/**
 * The forms picked once the learner taps [form]'s tick: it comes off or goes on. The last ticked form stays,
 * since a sheet with no form could have no exercise, and ticking every form is mixed again, stored as none
 * picked so the sheet is back on the default.
 */
internal fun tickForm(picked: Set<ExerciseForm>, form: ExerciseForm): Set<ExerciseForm> {
    val ticked = tickedForms(picked)
    val after = if (form in ticked) ticked - form else ticked + form
    return when {
        after.isEmpty() -> picked
        isMixed(after) -> emptySet()
        else -> after
    }
}

/**
 * The line under the form chips, saying in words what the sheet will have: the mix of all three, or only
 * the forms that are on, named in the order the chips show them.
 */
internal fun formsLine(picked: Set<ExerciseForm>): String {
    if (isMixed(picked)) return "The AI mixes all three."
    val names = customSheetForms(picked).map {
        when (it) {
            ExerciseForm.GapFill -> "gap fills"
            ExerciseForm.MultipleChoice -> "multiple choice"
            ExerciseForm.ShortAnswer -> "short answers"
        }
    }
    return if (names.size == 1) "Only ${names[0]}." else names.joinToString(" and ").replaceFirstChar { it.uppercaseChar() } + "."
}

/** A brief longer than this is cut short in the prompt; the box takes a sentence or two, not an essay. */
internal const val BRIEF_LINE = 300

/**
 * The name the prompt gives [language]: Norwegian is written in Bokmål unless the coast's [region] says
 * Nynorsk, since the app has one Norwegian and most learners mean Bokmål.
 */
internal fun customSheetLanguage(language: String, region: String?): String = when {
    language != "Norwegian" -> language
    region?.contains("nynorsk", ignoreCase = true) == true -> "Norwegian Nynorsk"
    else -> "Norwegian Bokmål"
}

/** How long and how built an exercise of [difficulty] is, as the prompt says it after "It is". */
private fun customLengthRule(difficulty: WorksheetDifficulty): String = when (difficulty) {
    WorksheetDifficulty.Easy -> "short: a word, a phrase or one short clause, with one thing to change"
    WorksheetDifficulty.Medium -> "an everyday sentence or phrase, with one thing to get right"
    WorksheetDifficulty.Hard -> "longer: a sentence in two parts, or one with two things to get right at once (such as the case and the ending)"
}

/** What the prompt says an exercise of [form] is. */
private fun formRule(form: ExerciseForm): String = when (form) {
    ExerciseForm.ShortAnswer ->
        "A \"${form.token}\" exercise is a task the learner answers in writing: a word or phrase to change into another form, " +
            "or a short sentence to rewrite. Its answer is exactly what the learner writes, and nothing more."
    ExerciseForm.GapFill ->
        "A \"${form.token}\" exercise is a sentence with exactly one gap, written as $GAP, where a word or a few words are missing. " +
            "The base form of what is missing goes in round brackets right after the gap, such as \"$GAP (base form)\", so the learner knows which word to change. " +
            "Its answer is exactly what goes in the gap, and nothing more."
    // The options have a field of their own: in the task they would be printed twice, and a task that lists
    // them shows its answer, so the check drops it.
    ExerciseForm.MultipleChoice ->
        "A \"${form.token}\" exercise is a sentence with a gap ($GAP) or a short question, with three options: exactly one of them is right, " +
            "and the other two are real forms a learner could mix up with it. The options go in their own field, not in the task. " +
            "Its answer is the right option, written out."
}

/**
 * The prompt that asks a model for [count] exercises in [targetLanguage] that practise what the learner's
 * [brief] asks for, using the words of [cards] where it can.
 *
 * @param forms The exercise forms the exercises may take; see [customSheetForms].
 * @param region Where the language will be used; for Norwegian it also says Bokmål or Nynorsk.
 * @param avoid Tasks already on this sheet, when asking for more.
 * @param level The level the learner has reached on the coast's route, or null when the route says nothing about them.
 * @param wording How the learner speaks of themselves, so an exercise about "I" comes out in the right gender.
 * @param wordHelp Whether to ask for the task's words that are on no card, to print under it.
 */
fun buildCustomSheetPrompt(
    brief: String,
    forms: List<ExerciseForm>,
    cards: List<WorksheetCard>,
    targetLanguage: String,
    nativeLanguage: String,
    count: Int,
    difficulty: WorksheetDifficulty,
    region: String? = null,
    avoid: List<String> = emptyList(),
    level: Level? = null,
    wording: Wording = Wording.Unspecified,
    wordHelp: Boolean = true,
    goal: String? = null
): String {
    val language = customSheetLanguage(targetLanguage, region)
    val where = region?.trim()?.takeIf { it.isNotEmpty() }?.let { " from $it" } ?: ""
    val levelClause = level?.let { " and their level is about ${it.label}" } ?: ""
    val goalClause = goal?.let(WorksheetCardDealer::oneLine)?.takeIf { it.isNotEmpty() }
        ?.let { " Why they are learning $language: \"${shortened(it, GOAL_LINE)}\"." } ?: ""
    val asked = shortened(WorksheetCardDealer.oneLine(brief), BRIEF_LINE)
    val flashcards = cards.joinToString("\n") { "${it.targetText} = ${it.nativeText}" }
    val exercises = if (count == 1) "1 exercise" else "$count exercises"
    val formNames = forms.map { "\"${it.token}\"" }
    val formsSentence = if (forms.size == 1) "Every exercise is a ${formNames.single()} exercise." else
        "Each exercise is one of these forms: ${formNames.joinToString(", ")}; pick the form that suits each exercise best and vary them."
    val intro = """
        You are a native $language speaker$where who teaches $language to adults. You are writing a grammar exercise for one learner. Their native language is $nativeLanguage$levelClause.$goalClause

        What the learner wants to practise, in their own words: "$asked"

        These are the learner's flashcards, one per line, as "$language = $nativeLanguage":
    """.trimIndent()
    val task = "Write $exercises that practise exactly that. $formsSentence"

    val suits = if (level != null) "Its words and grammar suit level ${level.label}." else "Its words and grammar suit the learner, whose level the flashcards show."
    val newWords = if (wordHelp) "; list the ones that are not on the flashcards in the last field" else ""
    val notes = buildList {
        forms.map(::formRule).filter { it.isNotEmpty() }.forEach { add("- $it") }
        add(
            "- The instruction is in $nativeLanguage and says in a few words what to do, such as \"Write the plural.\" " +
                "Exercises that are done the same way have the same instruction, word for word."
        )
        add("- The task, its hints and the answer are in $language.")
        // Its own line, not a clause of rule 2: a sentence added to rule 2 measured worse (2026-11-23). Asked for
        // the accusative of a Norwegian noun, a model otherwise writes drills whose answer is the word as it was.
        add(
            "- If $language does not have what the learner asked for (such as a case its nouns don't take), practise the nearest thing " +
                "$language really has (for the accusative, the object pronouns) and say so in the instruction. Never make up forms."
        )
        speakerRule(wording, language).takeIf { it.isNotEmpty() }?.let { add(it) }
        if (avoid.isNotEmpty()) add("- Do not repeat any of these, which are already in the exercise: " + avoid.joinToString(" | "))
    }
    val rules = """
        What matters, most important first:
        1. Every exercise practises what the learner asked for, and is correct, natural $language: what a native speaker$where would really say, with every ending, article, case, preposition and the word order right.
        2. It has a single right answer, and the answer is never visible in the task. Where more than one answer would fit, add a short hint in round brackets to the task, such as the base form of the word to change, so that only one does.
        3. It is ${customLengthRule(difficulty)}. $suits
        4. It leans on what the learner knows. When an exercise needs a noun, verb or adjective to work on, take it from the flashcards first. Other common, everyday words are welcome where they are needed$newWords.
        5. No two exercises are the same or differ by a single word.
    """.trimIndent() + notes.joinToString("") { "\n$it" }

    val options = if (ExerciseForm.MultipleChoice in forms) " || [the three options, as \"a) option; b) option; c) option\", or - if it is not multiple choice]" else ""
    val words = if (wordHelp) {
        " || [the $language words of the task that are not on the flashcards, each with its $nativeLanguage meaning, " +
            "as \"word = meaning; word = meaning\", or - if there are none]"
    } else ""
    val form = if (forms.size == 1) forms.single().token else "[form: ${forms.joinToString(", ") { it.token }}]"
    val format = "Answer with exactly one line per exercise and nothing else, in this format:\n" +
        "$form || [instruction in $nativeLanguage] || [task in $language] || [answer in $language]$options$words"

    return "$intro\n\n$flashcards\n\n$task\n\n$rules\n\n$format"
}

/**
 * Parses a model's reply to [buildCustomSheetPrompt]: one exercise per line, as `form || instruction || task
 * || answer`, then the options of a multiple-choice exercise, then word help. It is as forgiving as
 * [parseWorksheetResponse]: numbering, bullets, markdown, brackets, quotes and lines wrapped at `||` are all
 * read, and so are options that went on lines of their own. A gap fill whose answer is the whole sentence,
 * the gap filled in, is mended to what goes in the gap. Dropped are the lines whose form isn't one of
 * [ExerciseForm], the format line sent back, exercises with no task or no answer, ones whose task shows the
 * answer, and repeats ([exerciseKey]).
 *
 * @param language The coast's language, and [brief] what the learner asked for: in a language without noun
 *     cases ([GrammarProfile.cases]), a drill of a case the learner asked for that leaves the word as it was
 *     practises nothing, and is dropped.
 */
fun parseCustomSheetResponse(text: String, language: String? = null, brief: String = ""): List<Exercise> {
    val caseless = language != null && GrammarProfiles.of(language)?.cases?.isEmpty() == true
    return coalesceWrappedWorksheetLines(joinWrappedOptions(text.replace("```", "").replace("**", "").lines()))
        .filter { it.contains("||") }
        .mapNotNull { parseExerciseLine(it, caseless, brief) }
        .distinctBy(::exerciseKey)
}

/**
 * What makes two exercises the same one: the words of the task, its hints left out, and of the answer. The
 * instruction is no part of it: models word the same drill in more than one way ("Write the plural." and
 * "Plural:"). The answer is, since "der Mann" into the accusative and "der Mann" into the dative are two
 * different drills.
 */
internal fun exerciseKey(exercise: Exercise): Pair<List<String>, List<String>> =
    normalizedWords(exercise.task.replace(HINT, " ")) to normalizedWords(exercise.answer)

/** An option at the start of a line of its own: "a) den", "(b) dem", "C. der". */
private val OPTION_LINE = Regex("^\\(?[a-cA-C][).]\\s")

/**
 * [lines] with the options of a multiple-choice exercise put back on its line when the model wrote each on a
 * line of its own: "a) den," starts the options field, and "b) dem," and "c) der" carry it on.
 */
private fun joinWrappedOptions(lines: List<String>): List<String> {
    val joined = ArrayList<String>(lines.size)
    for (raw in lines) {
        val line = raw.trim()
        val previous = joined.lastOrNull()
        if (previous == null || "||" in line || "||" !in previous || !OPTION_LINE.containsMatchIn(line)) {
            joined += raw
            continue
        }
        val opensOptions = line.trimStart('(').first().lowercaseChar() == 'a'
        joined[joined.lastIndex] = if (opensOptions && !previous.trimEnd().endsWith("||")) "$previous || $line" else "$previous $line"
    }
    return joined
}

private fun parseExerciseLine(line: String, caseless: Boolean = false, brief: String = ""): Exercise? {
    var parts = line.split("||").map { unwrapped(it.trim()) }
    var first = unwrapped(parts[0].replace(BULLET, "").trim())
    // "2 || short || ..." puts the number in a field of its own; "1. short || ..." and "[4] short || ..." before the form.
    if (NUMBER_ALONE.matches(first)) {
        parts = parts.drop(1)
        first = unwrapped(parts.firstOrNull().orEmpty().replace(BULLET, "").trim())
    }
    NUMBERED_FORM.matchEntire(first)?.let { first = unwrapped(it.groupValues[1].trim()) }
    val form = formOf(first) ?: return null
    val instruction = parts.getOrNull(1)?.takeUnless { it.isEmpty() || it == "-" || it.equals("none", ignoreCase = true) }
    // A multiple-choice sentence may have a gap too, printed the same way.
    val gapped = form == ExerciseForm.GapFill || form == ExerciseForm.MultipleChoice
    val task = parts.getOrNull(2).orEmpty().let { if (gapped) it.replace(GAP_MARKER, GAP) else it }
    val written = parts.getOrNull(3).orEmpty()
    if (task.isEmpty() || written.isEmpty()) return null
    if (isFieldEcho(task) || isFieldEcho(written) || instruction != null && isFieldEcho(instruction)) return null
    val rest = parts.drop(4)
    val options = if (form == ExerciseForm.MultipleChoice) choiceOptions(rest) ?: return null else emptyList()
    val answer = when (form) {
        ExerciseForm.MultipleChoice -> chosenOption(written, options) ?: return null
        ExerciseForm.GapFill -> when (GAP_MARKER.findAll(task).count()) {
            // A model may write the whole sentence as the answer, the gap filled in: what fills it is the answer.
            1 -> filledIn(task, written) ?: written
            // A German or Dutch separable verb is split in two ("Ich ___ um 7 Uhr ___ (aufstehen)."): one verb, so
            // one base form. Two gaps with a hint each are two exercises in one, and dropped.
            2 -> separableAnswer(written).takeIf { HINT.findAll(task).count() <= 1 } ?: return null
            else -> return null
        }
        ExerciseForm.ShortAnswer -> written
    }
    // A small model may write a multiple choice as another form, its options where the answer goes ("a) In
    // Berlin. b) In Berlin. c) In Berlin."): there is no one answer for the key, so the exercise is dropped.
    if (form != ExerciseForm.MultipleChoice && LETTERED_LIST.containsMatchIn(answer)) return null
    if (normalizedWords(answer).isEmpty()) return null
    // Asked for a case the language doesn't have (the accusative of a Norwegian noun), a drill that leaves the
    // word as it was practises nothing. In a language with cases the same answer can be right: "die Katze" in
    // the accusative is still "die Katze".
    val noCaseToPractise = caseless && (CASE_WORDS.containsMatchIn(brief) || CASE_WORDS.containsMatchIn(instruction.orEmpty()))
    if (gapped) {
        // The hint may name the answer ("Ich sehe ___ (die Katze)."): telling the learner the word to change is
        // the point. And a one-word answer is often another word of the sentence too ("Mit dem Auto fahre ich zu
        // ___ (der) Bahnhof." || dem) without giving anything away; a phrase that is there word for word does.
        val sentence = task.replace(HINT, " ")
        if (gapAnswers(task, answer).any { normalizedWords(it).size > 1 && shows(sentence, it) }) return null
        // An answer that is most of the sentence around the gap again ("har to biler" for "Jeg har to ___"), and
        // couldn't be mended above, would print the sentence twice over in the key.
        if (GAP_MARKER.findAll(task).count() == 1 && repeatsTheSentence(task, answer)) return null
        if (noCaseToPractise && HINT.find(task)?.let { normalizedWords(it.value) == normalizedWords(answer) } == true) return null
    } else if (shows(task, answer)) {
        // "et hus" into the plural is "hus", and "barn" stays "barn": a noun whose form doesn't change is a
        // fair drill, not one that gives its answer away.
        if (form != ExerciseForm.ShortAnswer || noCaseToPractise || !isUnchangedForm(task, answer)) return null
    }
    // A multiple-choice exercise gets no word help: it would point at the right option.
    val help = if (form == ExerciseForm.MultipleChoice) emptyList() else {
        val answerWords = normalizedWords(answer).toSet()
        parseWordHelp(rest.lastOrNull().orEmpty())
            .filter { entry -> normalizedWords(entry.word).none { it in answerWords } }
            .take(WORKSHEET_WORD_HELP)
    }
    return Exercise(form, instruction, task, answer, options, help)
}

/** An answer that is a list of lettered options: "a) " at its start and "b) " further on. */
private val LETTERED_LIST = Regex("^\\(?[aA][).]\\s.*\\s\\(?[bB][).]\\s")

/** "a) ", "B. " or "(c) " before an option or an answer. */
private val OPTION_LETTER = Regex("^\\(?([a-cA-C])[).]\\s*")

/** Where the next option starts in "a) den b) dem c) der", written with nothing between the options. */
private val NEXT_OPTION = Regex("\\s+(?=\\(?[b-cB-C][).]\\s)")

/**
 * How the options of a multiple-choice field may be set apart: as asked, with slashes, not at all, or with
 * commas. Commas come last, since an option may be a phrase with a comma in it ("Ja, gerne").
 */
private val OPTION_SEPARATORS = listOf(Regex(";"), Regex("/"), NEXT_OPTION, Regex(","))

/** A note in brackets after a multiple-choice answer, as in "b) dem (dative)". */
private val ANSWER_NOTE = Regex("\\s*\\([^)]*\\)\\s*$")

/** A full stop or other mark after a multiple-choice answer, as in "dem." or "b.". */
private val ANSWER_MARK = Regex("[\\s.,;:!]+$")

/**
 * The three options of a multiple-choice line, from the fields after its answer: "a) den; b) dem; c) der" as
 * asked, or the same with slashes, with nothing between them, or with each option in a field of its own.
 * Null unless there are exactly three, all different: with two the guess is too easy, and with four the
 * sheet prints something the learner wasn't told to expect.
 */
private fun choiceOptions(fields: List<String>): List<String>? {
    val separate = fields.take(3).takeIf { it.size == 3 && it.all(OPTION_LETTER::containsMatchIn) }
    val field = fields.firstOrNull().orEmpty()
    val pieces = separate ?: OPTION_SEPARATORS.map { field.split(it) }.firstOrNull { it.size > 1 } ?: return null
    // "a) den, b) dem, c) der" splits before each letter and leaves the commas behind: they are no part of the option.
    val options = pieces.map { unwrapped(it.trim().replace(OPTION_LETTER, "").trim().trimEnd(',', ';').trim()) }.filter { it.isNotEmpty() }
    return options.takeIf { it.size == 3 && options.map { option -> option.lowercase() }.distinct().size == 3 }
}

/**
 * The option a multiple-choice [answer] names, spelled as the option is: the answer may be the option itself,
 * its letter ("b") or both ("b) dem"). An answer that is one of the options word for word is that option
 * rather than a letter, since Italian "a" is a word too. A full stop or a note in brackets after it ("dem.",
 * "b) dem (dative)") is read past. Null when the answer is none of the [options].
 */
private fun chosenOption(written: String, options: List<String>): String? {
    options.firstOrNull { it.equals(written.trim(), ignoreCase = true) }?.let { return it }
    val answer = written.replace(ANSWER_NOTE, "").replace(ANSWER_MARK, "").trim()
    options.firstOrNull { it.equals(answer, ignoreCase = true) }?.let { return it }
    val letter = OPTION_LETTER.find(answer)
        ?: return answer.trim().lowercase().singleOrNull()?.let { options.getOrNull(it - 'a') }
    val named = options[letter.groupValues[1].lowercase()[0] - 'a']
    val word = answer.substring(letter.range.last + 1).trim()
    return named.takeIf { word.isEmpty() || it.equals(word, ignoreCase = true) }
}

/**
 * The [count] exercises of [candidates] a custom sheet keeps, in the order the model wrote them. Only the
 * sheet's [forms] are kept, shared out between them as evenly as the candidates allow (the first of each
 * form first), and an exercise that nearly repeats one already taken, or whose task was on one of the last
 * sheets of the brief ([recentTasks]), waits until the others are in. There is no ranking beyond that: a
 * model asked for grammar is not measured by how close it stays to the cards.
 */
internal fun pickExercises(
    candidates: List<Exercise>,
    forms: List<ExerciseForm>,
    count: Int,
    recentTasks: List<String> = emptyList()
): List<Exercise> {
    // The task's words and the answer's: a drill of two or three words ("der Hund" || "die Hunde") has too few
    // in its task alone for the overlap to mean anything.
    val wordSets = HashMap<Exercise, Set<String>>()
    fun words(exercise: Exercise) = wordSets.getOrPut(exercise) {
        (normalizedWords(exercise.task.replace(HINT, " ")) + normalizedWords(exercise.answer)).toHashSet()
    }
    val recent = recentTasks.mapTo(HashSet()) { normalizedWords(it.replace(HINT, " ")) }
    val fresh = ArrayList<Exercise>()
    val waiting = ArrayList<Exercise>()
    for (exercise in candidates.filter { it.form in forms }) {
        val printedBefore = normalizedWords(exercise.task.replace(HINT, " ")) in recent
        if (printedBefore || fresh.any { isNearRepeat(words(it), words(exercise)) }) waiting += exercise else fresh += exercise
    }
    // Round by round, one of each form, until the sheet is full.
    val queues = forms.map { form -> ArrayDeque(fresh.filter { it.form == form }) }
    val taken = HashSet<Exercise>()
    while (taken.size < count && queues.any { it.isNotEmpty() }) {
        for (queue in queues) if (taken.size < count) queue.removeFirstOrNull()?.let { taken += it }
    }
    waiting.take(count - taken.size).forEach { taken += it }
    return candidates.filter { it in taken }
}

/**
 * One exercise as a custom sheet prints it.
 *
 * @property number Its number on the sheet and in the answer key.
 * @property instruction The instruction to print above it, or null when it is the same as the one before.
 */
data class CustomSheetRow(val number: Int, val exercise: Exercise, val instruction: String?) {
    /**
     * This row as it prints at the top of a page: with its run's instruction, which was printed above the
     * run's first exercise on the page before and can't be seen from here.
     */
    fun openingAPage(): CustomSheetRow = if (instruction == null && exercise.instruction != null) copy(instruction = exercise.instruction) else this
}

/** The order forms are printed in: the quick ones first, the ones to write out last. */
private val PRINTED_FORM_ORDER = listOf(ExerciseForm.GapFill, ExerciseForm.MultipleChoice, ExerciseForm.ShortAnswer)

/**
 * How a custom sheet prints [exercises]: grouped by form (gap fills, then multiple choice, then short
 * answers), numbered straight through, and each instruction printed once, above the first exercise of a run
 * that shares it. A run of "Write the plural." reads as one task, not ten.
 */
fun customSheetLayout(exercises: List<Exercise>): List<CustomSheetRow> {
    var last: String? = null
    var lastForm: ExerciseForm? = null
    return PRINTED_FORM_ORDER.flatMap { form -> exercises.filter { it.form == form } }.mapIndexed { index, exercise ->
        val instruction = exercise.instruction?.takeIf { it != last || exercise.form != lastForm }
        last = exercise.instruction
        lastForm = exercise.form
        CustomSheetRow(index + 1, exercise, instruction)
    }
}

/**
 * [exercise] with its options in an order drawn from [random], when it is multiple choice. Models tend to
 * put the right option in the same slot every time (often first), and a learner soon circles that letter
 * without reading. The answer is the option's own spelling, so [keyAnswer]'s letter follows the new order.
 */
internal fun shuffledOptions(exercise: Exercise, random: Random): Exercise =
    if (exercise.form == ExerciseForm.MultipleChoice) exercise.copy(options = exercise.options.shuffled(random)) else exercise

/** The letter of the option at [index]: a, b or c. */
private fun optionLetter(index: Int): Char = 'a' + index

/** A space a line is never broken at. */
private const val NO_BREAK_SPACE = ' '

/** An option shorter than this many characters is kept on one line of the sheet; a longer one may wrap. */
private const val OPTION_KEPT_WHOLE = 25

/**
 * A multiple-choice exercise's [options] as the sheet prints them, lettered on one line under the task:
 * "a) den     b) dem     c) der". The wide gaps keep three short options apart on paper. When the line
 * wraps, it wraps between options: each letter is held to its option, and a short option is held together.
 */
fun choiceLine(options: List<String>): String =
    options.mapIndexed { index, option ->
        val kept = if (option.length < OPTION_KEPT_WHOLE) option.replace(' ', NO_BREAK_SPACE) else option
        "${optionLetter(index)})$NO_BREAK_SPACE$kept"
    }.joinToString("     ")

/**
 * A multiple-choice [task] as it is printed: its gap as long as a gap fill's shortest, whichever option
 * goes in it. A gap sized by the answer, as a gap fill's is, would tell which option is right.
 */
fun printedChoiceTask(task: String): String = task.replace(GAP_MARKER, "_".repeat(PRINTED_GAP_MIN))

/**
 * What the answer key says for [exercise]: the letter and the word of a multiple-choice answer ("b) dem"),
 * quick to mark against what was circled, and the answer as it is for every other form.
 */
fun keyAnswer(exercise: Exercise): String {
    val index = exercise.options.indexOf(exercise.answer)
    return if (exercise.form == ExerciseForm.MultipleChoice && index >= 0) "${optionLetter(index)}) ${exercise.answer}" else exercise.answer
}

/** A handwritten answer takes about this many characters a line of a sheet's answer box. */
private const val ANSWER_BOX_LINE = 30

/** An answer of up to this many characters fits a box of one line. */
private const val ANSWER_BOX_ONE_LINE = 25

/** An answer box is never more lines than this, however long the key answer. */
const val ANSWER_BOX_MAX_LINES = 6

/**
 * How many writing lines the answer box of an exercise whose key answer is [answer] has: one for a word or
 * a phrase, more for a sentence, and a line for each line of a table such as a conjugation.
 */
fun answerBoxLines(answer: String): Int {
    val lines = answer.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size <= 1 && answer.trim().length <= ANSWER_BOX_ONE_LINE) return 1
    return lines.sumOf { (it.length + ANSWER_BOX_LINE - 1) / ANSWER_BOX_LINE }.coerceIn(1, ANSWER_BOX_MAX_LINES)
}

/** How a gap fill's gap is written, in the prompt and on every exercise read from a reply. */
internal const val GAP = "___"

/** A gap as models write it: two underscores or more. */
private val GAP_MARKER = Regex("_{2,}")

/** A hint in round brackets, such as a gap fill's base form. */
private val HINT = Regex("\\([^)]*\\)")

/**
 * The gap and the base-form hint that follows it, as the answer key fills them in, with a space left
 * before a full stop or a comma ("___ (Berlin) ."). No language sets a space there; French does before
 * "?" and "!", so those spaces stay.
 */
private val GAP_AND_HINT = Regex("_{2,}(?:\\s*\\([^)]*\\))?(?: (?=[.,]))?")

/** A gap is never printed shorter than this many underscores, room for a short word in handwriting. */
private const val PRINTED_GAP_MIN = 8

/** Nor longer than this many, so that a long answer doesn't push the sentence onto a line of its own. */
private const val PRINTED_GAP_MAX = 30

/** How the two parts of a gap fill's answer for two gaps are written: "stehe … auf". */
private const val GAP_ANSWER_PARTS = " … "

/** What the model may set the two parts of a separable verb apart with: an ellipsis, three dots, a slash, a comma or a semicolon. */
private val PART_SEPARATOR = Regex("\\s*(?:…|\\.{3}|/|,|;)\\s*")

/**
 * The answer of a gap fill with two gaps, as "stehe … auf": the two parts the model set apart, or the two
 * words of an answer such as "ruft an". Null when it doesn't come in two parts, since then which part goes
 * in which gap is a guess.
 */
private fun separableAnswer(written: String): String? {
    val marked = written.split(PART_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
    val parts = if (marked.size > 1) marked else written.trim().split(Regex("\\s+"))
    return parts.takeIf { it.size == 2 }?.joinToString(GAP_ANSWER_PARTS)
}

/** What goes in each gap of [task]: the parts of a two-gap [answer] ("stehe … auf"), or the whole answer in every gap. */
private fun gapAnswers(task: String, answer: String): List<String> {
    val gaps = GAP_MARKER.findAll(task).count()
    val parts = answer.split(GAP_ANSWER_PARTS)
    return if (gaps > 1 && parts.size == gaps) parts else List(maxOf(gaps, 1)) { answer }
}

/**
 * A gap fill's [task] as it is printed: each gap a writing line long enough for its [answer] in handwriting,
 * which takes more room than print, and the base-form hint left as it is.
 */
fun printedGapFill(task: String, answer: String): String {
    val parts = gapAnswers(task, answer).iterator()
    return task.replace(GAP_MARKER) { "_".repeat((parts.next().length * 8 / 5).coerceIn(PRINTED_GAP_MIN, PRINTED_GAP_MAX)) }
}

/** A gap fill's [task] as the answer key shows it: the whole sentence, with [answer] in its gaps and no hint. */
fun filledGapFill(task: String, answer: String): String {
    val parts = gapAnswers(task, answer).iterator()
    return task.replace(GAP_AND_HINT) { if (parts.hasNext()) parts.next() else answer }.replace(SPACES, " ").trim()
}

private val SPACES = Regex(" {2,}")

/** The form a reply's first field names: "short", "Short answer", "gap-fill", "multiple choice", "MC". */
private fun formOf(field: String): ExerciseForm? {
    val word = field.lowercase().filter { it.isLetter() }
    return when {
        word.startsWith("short") -> ExerciseForm.ShortAnswer
        word.startsWith("gap") -> ExerciseForm.GapFill
        word == "mc" || word.endsWith("choice") -> ExerciseForm.MultipleChoice
        else -> null
    }
}

/** Whether [task] shows [answer]: the answer's words, one after the other, are among the task's. */
private fun shows(task: String, answer: String): Boolean {
    val taskWords = normalizedWords(task)
    val answerWords = normalizedWords(answer)
    if (answerWords.isEmpty()) return true
    return (0..taskWords.size - answerWords.size).any { start -> answerWords.indices.all { taskWords[start + it] == answerWords[it] } }
}

/**
 * What fills the gap of [task] when the model's answer [written] is the whole sentence with the gap filled in
 * ("Jeg har to biler." for "Jeg har to ___ (bil)."), spelled as the model wrote it; null when it isn't, or
 * when where the words of the gap start and end can't be told.
 */
private fun filledIn(task: String, written: String): String? {
    // A hint copied into the answer ("biler (bil)") leaves no telling where the gap's words end.
    val gap = GAP_MARKER.find(task)?.takeUnless { HINT.containsMatchIn(written) } ?: return null
    val before = normalizedWords(task.substring(0, gap.range.first).replace(HINT, " "))
    val after = normalizedWords(task.substring(gap.range.last + 1).replace(HINT, " "))
    if (before.isEmpty() && after.isEmpty()) return null
    val words = normalizedWords(written)
    val missing = words.size - before.size - after.size
    if (missing < 1 || words.subList(0, before.size) != before || words.subList(words.size - after.size, words.size) != after) return null
    // Back from words to what the model typed: the tokens that hold the gap's words, and nothing else.
    var counted = 0
    val gapTokens = ArrayList<String>()
    for (token in written.trim().split(WHITESPACE)) {
        val inToken = normalizedWords(token).size
        val start = counted
        counted += inToken
        if (inToken == 0) continue
        val inGap = start >= before.size && counted <= before.size + missing
        if (!inGap && start < before.size + missing && counted > before.size) return null
        if (inGap) gapTokens += token
    }
    return gapTokens.joinToString(" ").trim { !it.isLetterOrDigit() && it != '\'' && it != '’' }.takeIf { it.isNotEmpty() }
}

private val WHITESPACE = Regex("\\s+")

/** Whether [answer] has most of the words around the single gap of [task] in it, two of them at least. */
private fun repeatsTheSentence(task: String, answer: String): Boolean {
    val around = normalizedWords(task.replace(HINT, " ")).toSet()
    if (around.size < 2) return false
    val repeated = normalizedWords(answer).toSet().count { it in around }
    return repeated >= 2 && repeated * 2 >= around.size
}

/**
 * Words that only mark a noun as definite, indefinite or "some" in the languages of the app, as they come
 * before it: "et hus", "ett år", "the sheep", "der Lehrer". Read past when a short task's word is compared
 * with its answer.
 */
private val DETERMINERS = setOf(
    "en", "ei", "et", "ett", "den", "det", "de", "dei",
    "der", "die", "das", "ein", "eine", "einen", "einem", "einer", "eines", "dem", "des",
    "a", "an", "the", "some", "het", "een",
    "le", "la", "les", "l", "un", "une", "el", "los", "las", "una", "unos", "unas",
    "il", "lo", "gli", "uno", "o", "os", "as", "um", "uma"
)

/**
 * Whether a short-answer [task] of one to three words asks for a form that is spelled as its word already:
 * "barn" stays "barn" in the plural, "sheep" stays "sheep", "et hus" becomes "hus" and "ett år" becomes "år".
 * The answer must be the task's word with nothing changed but the article gone, or the bare word itself
 * when the task has no article; "die Hunde" given back as "die Hunde" still shows its answer.
 */
private fun isUnchangedForm(task: String, answer: String): Boolean {
    val taskWords = normalizedWords(task.replace(HINT, " "))
    if (taskWords.size !in 1..3) return false
    val answerWords = normalizedWords(answer)
    val taskCore = taskWords.dropWhile { it in DETERMINERS }
    if (taskCore.isEmpty() || taskCore != answerWords.dropWhile { it in DETERMINERS }) return false
    return taskCore.size == taskWords.size || answerWords != taskWords
}

/** A brief or an instruction that names a grammatical case, in English or as the Nordic languages write it. */
private val CASE_WORDS = Regex(
    "\\b(?:accusative|dative|genitive|nominative|objective case|a[ck]kusativ\\w*|dativ\\w*|genitiv\\w*|nominativ\\w*|kasus)\\b",
    RegexOption.IGNORE_CASE
)

/** "1. short", "4) short" or "[4] short" in the first field: a number before the form. */
private val NUMBERED_FORM = Regex("^[\\[(#]?\\s*\\d{1,3}\\s*[\\])]?[.):]?\\s+(.+)$")

/** The languages a placeholder of the prompt names: every language of the app, and Norwegian as the prompt writes it. */
private val ECHOED_LANGUAGES = Languages.ALL.map { it.name } + listOf("Norwegian Bokmål", "Norwegian Nynorsk")

/**
 * The prompt's own placeholders sent back as fields: "task in German", "answer in German", "instruction in
 * English", word for word with nothing after the language, and "form: gap, choice, short". An instruction
 * such as "Answer in the past tense." only starts the same way, and is the learner's task.
 */
private val FIELD_ECHO = Regex(
    "^(?:instruction|task|answer) in (?:${ECHOED_LANGUAGES.joinToString("|")})$|^form:",
    RegexOption.IGNORE_CASE
)

/** Whether [field] is one of the prompt's placeholders sent back ([FIELD_ECHO]). */
private fun isFieldEcho(field: String): Boolean = FIELD_ECHO.containsMatchIn(field.trim())
