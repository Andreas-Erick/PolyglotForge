package com.andreaserick.languagecoast.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.LocaleList
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.andreaserick.languagecoast.ui.brand.LONGSHIP_ASPECT
import com.andreaserick.languagecoast.ui.brand.MarkGround
import com.andreaserick.languagecoast.ui.brand.OnestFaces
import com.andreaserick.languagecoast.ui.brand.drawLongship
import java.io.File
import java.io.IOException
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.toJavaLocalDate

/**
 * Draws practice sheets with Android's own PDF writer: the sentences with lines to write on, then the
 * answer key on a page of its own. The file goes to the folder of the cache that the app's FileProvider
 * shares, so a PDF viewer can be handed it.
 */
class AndroidWorksheetPrinter(private val context: Context) : WorksheetPrinter {
    override val isAvailable = true

    override suspend fun print(worksheet: Worksheet): WorksheetPdf? = withContext(Dispatchers.IO) {
        try {
            val paper = Paper.of(Locale.getDefault())
            val pages = SheetLayout(worksheet, paper, OnestFaces.load(context)).pages()
            val document = PdfDocument()
            try {
                pages.forEachIndexed { index, draw ->
                    val page = document.startPage(PdfDocument.PageInfo.Builder(paper.width, paper.height, index + 1).create())
                    draw(page.canvas)
                    document.finishPage(page)
                }
                val file = File(File(context.cacheDir, SHARED_FOLDER).apply { mkdirs() }, worksheet.fileName)
                file.outputStream().use(document::writeTo)
                WorksheetPdf(file.absolutePath, worksheet.fileName, pages.size)
            } finally {
                document.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            logError(TAG, "Couldn't write the practice sheet", e)
            null
        } catch (e: RuntimeException) {
            logError(TAG, "Couldn't draw the practice sheet", e)
            null
        }
    }

    private companion object {
        const val TAG = "WorksheetPrinter"

        /** The cache folder listed in the app's `file_paths.xml`. */
        const val SHARED_FOLDER = "shared"
    }
}

/** A page size in points (1/72 inch). */
private class Paper(val width: Int, val height: Int) {
    companion object {
        /** The countries that print on Letter paper; everywhere else it is A4. */
        private val LETTER_COUNTRIES = setOf("US", "CA", "MX", "PH", "CL", "CO", "VE", "GT", "CR", "PA", "DO", "PR")

        fun of(locale: Locale): Paper = if (locale.country in LETTER_COUNTRIES) Paper(612, 792) else Paper(595, 842)
    }
}

// Ink for paper: Snow's text colours, and its fjord blue as the one spot of colour.
private const val INK = 0xFF17252A.toInt()
private const val INK_SOFT = 0xFF4E6066.toInt()
private const val WRITING_LINE = 0xFFC2CFD3.toInt()
private const val HAIRLINE = 0xFFD6DFDD.toInt()
private const val FJORD = 0xFF1F4E6B.toInt()
private const val FJORD_PALE = 0xFFDCE6EA.toInt()

/** A chip at rest: a step darker than the paper, like the app's neutral chips. */
private const val CHIP = 0xFFE9EEEC.toInt()

/** Something drawn below what came before it on a page: a sentence with its lines, an answer, a heading. */
private class Block(val height: Float, val draw: (canvas: Canvas, top: Float) -> Unit)

/**
 * Lays a [Worksheet] out on [paper]: the sentences from the first page on, each with lines to write its
 * translation on and never split over two pages, then the answer key starting on a new page. A custom
 * sheet has its exercises in their place, grouped by form as [customSheetLayout] says, each with a box to
 * write the answer in.
 */
private class SheetLayout(private val sheet: Worksheet, private val paper: Paper, fonts: OnestFaces) {
    private val margin = 52f
    private val left = margin
    private val right = paper.width - margin
    private val contentWidth = right - left

    /** Where a page's content ends: above the footer. */
    private val bottom = paper.height - margin - 20f

    /** How far text is indented past its number. */
    private val numberColumn = 30f

    private fun paint(typeface: Typeface, size: Float, color: Int, spacing: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = size
            this.color = color
            letterSpacing = spacing
        }

    // Onest as the app sets it: titles in a calm medium weight tracked in a little, text regular or medium,
    // markings in small semibold capitals.
    private val regular = fonts.weight(400)
    private val medium = fonts.weight(500)
    private val semiBold = fonts.weight(600)

    private val label = paint(semiBold, 7f, INK_SOFT, spacing = 0.16f)
    private val coastTitle = paint(medium, 20f, INK, spacing = -0.015f)
    private val dateText = paint(medium, 10.5f, INK_SOFT)
    private val heading = paint(medium, 17f, INK, spacing = -0.012f)
    private val chipText = paint(medium, 8.5f, INK)
    private val instruction = paint(regular, 10f, INK_SOFT)
    private val number = paint(semiBold, 8.5f, FJORD).apply { textAlign = Paint.Align.CENTER }

    /**
     * The languages of the sentences, for the paints that draw them: the coast's first, then the learner's,
     * then the phone's. A letter that several scripts share gets its shape from the first that writes it,
     * so Japanese kanji are drawn as kanji and not as the Chinese hanzi a phone set to English falls back to.
     */
    private val sentenceLocales = LocaleList(
        *(listOf(sheet.targetLanguage, sheet.nativeLanguage).mapNotNull { Languages.code(it)?.let(Locale::forLanguageTag) } + Locale.getDefault())
            .distinct()
            .toTypedArray()
    )

    private fun sentencePaint(typeface: Typeface, size: Float, color: Int) = paint(typeface, size, color).apply { textLocales = sentenceLocales }

    /** Three digits only fit a sentence's badge a size smaller. */
    private val smallNumber = paint(semiBold, 7f, FJORD).apply { textAlign = Paint.Align.CENTER }
    private val sentenceText = sentencePaint(medium, 12.5f, INK)
    /** A multiple-choice exercise's options: as clear as its task, a little smaller. */
    private val optionText = sentencePaint(regular, 11.5f, INK)
    private val answerNumber = paint(semiBold, 9.5f, INK_SOFT).apply { textAlign = Paint.Align.RIGHT }
    private val answerText = sentencePaint(medium, 11.5f, INK)
    private val answerQuestion = sentencePaint(regular, 9f, INK_SOFT)
    private val footer = paint(medium, 7.5f, INK_SOFT)

    /** How far an answer is indented past its number: room for the sheet's largest one. */
    private val answerIndent = maxOf(26f, answerNumber.measureText("${sheet.exerciseCount}") + 12f)

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** [text] wrapped to [width]; a script written right to left starts from the right, unless [alignment] says otherwise. */
    private fun wrap(
        text: String,
        paint: TextPaint,
        width: Float,
        lineSpacing: Float = 1.12f,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, ceil(width).toInt())
            .setLineSpacing(0f, lineSpacing)
            .setIncludePad(false)
            .setAlignment(alignment)
            .build()

    private val StaticLayout.isRightToLeft: Boolean get() = getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT

    private fun Canvas.drawLayout(layout: StaticLayout, x: Float, top: Float) {
        save()
        translate(x, top)
        layout.draw(this)
        restore()
    }

    /** Every page as a function that draws it. */
    fun pages(): List<(Canvas) -> Unit> {
        val pages = ArrayList<MutableList<Pair<Block, Float>>>()
        var cursor = 0f

        fun newPage() {
            pages += ArrayList<Pair<Block, Float>>()
            cursor = margin
        }

        /** Whether [block] goes on a new page. A block taller than a page still gets one, rather than being pushed on forever. */
        fun opensPage(block: Block) = cursor + block.height > bottom && pages.last().isNotEmpty()

        fun place(block: Block, gapAfter: Float) {
            if (opensPage(block)) newPage()
            pages.last() += block to cursor
            cursor += block.height + gapAfter
        }

        newPage()
        place(sheetHeader(), gapAfter = 20f)
        if (sheet.isCustom) {
            val rows = customSheetLayout(sheet.exercises)
            fun block(row: CustomSheetRow) = when (row.exercise.form) {
                ExerciseForm.MultipleChoice -> multipleChoice(row)
                else -> customExercise(row)
            }
            rows.forEach { row ->
                val block = block(row)
                // An exercise at the top of a page brings its run's instruction along: the one above the run is a page back.
                place(if (opensPage(block)) block(row.openingAPage()) else block, gapAfter = 13f)
            }
            newPage()
            place(answerHeader(), gapAfter = 18f)
            rows.forEach {
                val exercise = it.exercise
                // A gap fill's key reads as the whole sentence, so the answer can be checked in its place; so does a
                // multiple-choice sentence with a gap (a question without one is left as it is).
                val gapped = exercise.form == ExerciseForm.GapFill || exercise.form == ExerciseForm.MultipleChoice
                val asked = if (gapped) filledGapFill(exercise.task, exercise.answer) else exercise.task
                place(answer(it.number, keyAnswer(exercise), asked, card = null), gapAfter = 9f)
            }
        } else {
            // Ten one-line sentences without word help, the usual sheet, fit on the first page of either paper size with
            // these gaps, and their answers, each with its card, on the next.
            sheet.sentences.forEachIndexed { index, sentence ->
                place(exercise(index + 1, sheet.question(sentence), sheet.wordHelp(sentence), sheet.answer(sentence)), gapAfter = 13f)
            }

            newPage()
            place(answerHeader(), gapAfter = 18f)
            sheet.sentences.forEachIndexed { index, sentence ->
                place(answer(index + 1, sheet.answer(sentence), sheet.question(sentence), sheet.cardLine(sentence)), gapAfter = 9f)
            }
        }

        return pages.mapIndexed { index, blocks ->
            { canvas: Canvas ->
                blocks.forEach { (block, top) -> block.draw(canvas, top) }
                drawFooter(canvas, index + 1, pages.size)
            }
        }
    }

    /** The top of the first page: the mark, the coast and the date, then what to do and the sheet's settings. */
    private fun sheetHeader(): Block {
        val custom = sheet.isCustom
        val titleText = if (custom) "Custom practice" else "Translate into ${sheet.toLanguage}"
        val title = wrap(titleText, heading, contentWidth)
        val count = sheet.exerciseCount
        val chips = if (custom) {
            listOf(sheet.options.difficulty.label, if (count == 1) "1 exercise" else "$count exercises")
        } else {
            listOf(
                "From ${sheet.fromLanguage}",
                sheet.options.difficulty.label,
                if (count == 1) "1 sentence" else "$count sentences"
            )
        }
        val chipWidths = chips.map { chipText.measureText(it) + 2 * CHIP_PADDING }
        val chipsWidth = chipWidths.sum() + CHIP_GAP * (chips.size - 1)
        // What to do, then what the sheet practises: the islands whose cards need it most, or the learner's brief.
        val helpText = if (custom) {
            val forms = sheet.exercises.map { it.form }.toSet()
            val written = forms - ExerciseForm.MultipleChoice
            val write = when {
                written.isEmpty() -> null
                written == setOf(ExerciseForm.GapFill) -> "write each answer in its gap"
                ExerciseForm.GapFill in written -> "write each answer in its gap, or in the box under its exercise"
                else -> "write each answer in the box under its exercise"
            }
            val where = when {
                ExerciseForm.MultipleChoice !in forms -> "${write!!.replaceFirstChar { it.uppercaseChar() }}."
                write == null -> "Circle the right option of each exercise."
                else -> "Circle the right option where there are three, and $write."
            }
            "Practising: “${shortened(WorksheetCardDealer.oneLine(sheet.options.brief), BRIEF_ON_SHEET)}”. $where The answers are at the end."
        } else {
            listOfNotNull("Write each sentence in ${sheet.toLanguage} on the lines under it. The answers are at the end.", sheet.focusLine)
                .joinToString(" ")
        }
        val help = wrap(helpText, instruction, contentWidth, lineSpacing = 1.25f)
        // The settings sit at the end of the title's line; with long language names they go under it instead.
        val beside = heading.measureText(titleText) + 16f + chipsWidth <= contentWidth
        val titleTop = BANNER_HEIGHT + 18f
        val chipsTop = if (beside) titleTop + (title.height - CHIP_HEIGHT) / 2f else titleTop + title.height + 8f
        val helpTop = if (beside) titleTop + title.height + 7f else chipsTop + CHIP_HEIGHT + 9f
        return Block(helpTop + help.height) { canvas, top ->
            drawBanner(canvas, top, if (custom) "CUSTOM SHEET" else "PRACTICE SHEET")
            canvas.drawLayout(title, left, top + titleTop)
            var x = if (beside) right - chipsWidth else left
            chips.forEachIndexed { index, chip ->
                val width = chipWidths[index]
                canvas.drawRoundRect(RectF(x, top + chipsTop, x + width, top + chipsTop + CHIP_HEIGHT), CHIP_HEIGHT / 2, CHIP_HEIGHT / 2, fill(CHIP))
                canvas.drawText(chip, x + CHIP_PADDING, top + chipsTop + CHIP_HEIGHT / 2 - (chipText.ascent() + chipText.descent()) / 2, chipText)
                x += width + CHIP_GAP
            }
            canvas.drawLayout(help, left, top + helpTop)
        }
    }

    /** The top of the answer key: the same banner, then who wrote the answers and how far to trust them. */
    private fun answerHeader(): Block {
        val title = wrap("Answer key", heading, contentWidth)
        val cards = if (sheet.cardCount == 1) "1 card" else "${sheet.cardCount} cards"
        val topics = if (sheet.islandCount == 1) "1 topic" else "${sheet.islandCount} topics"
        // A model that leaves out a line's number leaves that answer without its card.
        val check = if (sheet.sentences.all { it.card != null }) "check your card, shown under each answer." else "check your cards."
        val noteText = if (sheet.isCustom) {
            "Written by ${sheet.providerLabel} from what you typed, with words from your $cards in ${sheet.coastName}, on $topics. " +
                "Another answer can be right too, and AI can make mistakes: when in doubt, check a grammar book or a dictionary."
        } else {
            "Written by ${sheet.providerLabel} from your $cards in ${sheet.coastName}, on $topics. " +
                "Another wording can be right too, and AI can make mistakes: when in doubt, $check"
        }
        val note = wrap(noteText, instruction, contentWidth, lineSpacing = 1.25f)
        val titleTop = BANNER_HEIGHT + 18f
        val noteTop = titleTop + title.height + 6f
        return Block(noteTop + note.height) { canvas, top ->
            drawBanner(canvas, top, "ANSWER KEY")
            canvas.drawLayout(title, left, top + titleTop)
            canvas.drawLayout(note, left, top + noteTop)
        }
    }

    /**
     * The band both parts of the sheet open with: the longship and the language's name on the left, [kind]
     * and the date on the right, and a hairline rule under them, as the app rules its sections.
     */
    private fun drawBanner(canvas: Canvas, top: Float, kind: String) {
        val markWidth = MARK_HEIGHT * LONGSHIP_ASPECT
        drawLongship(canvas, left, top + 2f, width = markWidth, ground = MarkGround.Light)
        val textLeft = left + markWidth + 12f
        canvas.drawText("POLYGLOT FORGE", textLeft, top + 9f, label)
        // The date keeps its place; a long language name is shrunk to fit beside it rather than run into it.
        val date = sheet.date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
        val rightColumn = maxOf(dateText.measureText(date), label.measureText(kind))
        val name = TextPaint(coastTitle)
        val room = right - rightColumn - 16f - textLeft
        while (name.measureText(sheet.coastName) > room && name.textSize > 11f) name.textSize -= 0.5f
        canvas.drawText(sheet.coastName, textLeft, top + 29f, name)
        canvas.drawText(kind, right - label.measureText(kind), top + 9f, label)
        canvas.drawText(date, right - dateText.measureText(date), top + 29f, dateText)
        val ruleY = top + BANNER_HEIGHT - 3f
        canvas.drawLine(left, ruleY, right, ruleY, stroke(WRITING_LINE, 0.8f))
    }

    /**
     * A numbered sentence with lines under it to write the translation on: as many as the longer of the
     * sentence and its [answer] needs ([translationWritingLines]). A sentence written right to left has its
     * number at the right, where it starts. [help], the words the learner hasn't met, goes in small print
     * between the sentence and the lines.
     */
    private fun exercise(index: Int, question: String, help: String?, answer: String): Block {
        val text = wrap(question, sentenceText, contentWidth - numberColumn)
        val helpText = help?.let { wrap("Word help: $it", answerQuestion, contentWidth - numberColumn) }
        val helpHeight = helpText?.let { it.height + HELP_GAP } ?: 0f
        val lineCount = translationWritingLines(question, answer)
        val firstLine = text.height + helpHeight + 22f
        val line = stroke(WRITING_LINE, 0.7f)
        val mirrored = text.isRightToLeft
        return Block(firstLine + (lineCount - 1) * WRITING_LINE_GAP) { canvas, top ->
            // The badge sits on the sentence's first line.
            val middle = top + text.getLineBottom(0) / 2f
            val badge = if (mirrored) right - BADGE_RADIUS else left + BADGE_RADIUS
            val textLeft = if (mirrored) left else left + numberColumn
            canvas.drawCircle(badge, middle, BADGE_RADIUS, fill(FJORD_PALE))
            val digits = if (index < 100) number else smallNumber
            canvas.drawText("$index", badge, middle - (digits.ascent() + digits.descent()) / 2, digits)
            canvas.drawLayout(text, textLeft, top)
            helpText?.let { canvas.drawLayout(it, textLeft, top + text.height + HELP_GAP) }
            repeat(lineCount) { i ->
                val y = top + firstLine + i * WRITING_LINE_GAP
                canvas.drawLine(textLeft, y, textLeft + contentWidth - numberColumn, y, line)
            }
        }
    }

    /**
     * A custom sheet's exercise: its instruction when it is the first of a run that shares one, the numbered
     * task, word help in small print, and an empty box to write the answer in, with a line for each line the
     * key answer takes ([answerBoxLines]). The instruction is part of the block, so it never sits alone at
     * the bottom of a page. A gap fill is answered in its gap, printed as long as its answer needs
     * ([printedGapFill]), so it has no box, and the base form in brackets stays right after the gap.
     */
    private fun customExercise(row: CustomSheetRow): Block {
        val exercise = row.exercise
        val gapFill = exercise.form == ExerciseForm.GapFill
        val instructionText = row.instruction?.let { wrap(it, instruction, contentWidth, lineSpacing = 1.2f) }
        val instructionHeight = instructionText?.let { it.height + INSTRUCTION_GAP } ?: 0f
        val task = if (gapFill) printedGapFill(exercise.task, exercise.answer) else exercise.task
        // A gap fill gets more room between its lines, so the handwriting in a gap doesn't touch the line above.
        val text = wrap(task, sentenceText, contentWidth - numberColumn, lineSpacing = if (gapFill) 1.6f else 1.12f)
        val help = exercise.wordHelp.takeIf { it.isNotEmpty() }?.joinToString(" · ") { "${it.word} = ${it.meaning}" }
        val helpText = help?.let { wrap("Word help: $it", answerQuestion, contentWidth - numberColumn) }
        val helpHeight = helpText?.let { it.height + HELP_GAP } ?: 0f
        val lines = if (gapFill) 0 else answerBoxLines(exercise.answer)
        val boxTop = instructionHeight + text.height + helpHeight + if (gapFill) 0f else 8f
        val boxHeight = if (gapFill) 0f else lines * WRITING_LINE_GAP + 6f
        val mirrored = text.isRightToLeft
        val box = stroke(WRITING_LINE, 0.8f)
        // The same ink as the box and a translation's lines: a paler hairline was lost when printed.
        val line = stroke(WRITING_LINE, 0.7f)
        return Block(boxTop + boxHeight) { canvas, top ->
            instructionText?.let { canvas.drawLayout(it, left, top) }
            val taskTop = top + instructionHeight
            val middle = taskTop + text.getLineBottom(0) / 2f
            val badge = if (mirrored) right - BADGE_RADIUS else left + BADGE_RADIUS
            val textLeft = if (mirrored) left else left + numberColumn
            canvas.drawCircle(badge, middle, BADGE_RADIUS, fill(FJORD_PALE))
            val digits = if (row.number < 100) number else smallNumber
            canvas.drawText("${row.number}", badge, middle - (digits.ascent() + digits.descent()) / 2, digits)
            canvas.drawLayout(text, textLeft, taskTop)
            helpText?.let { canvas.drawLayout(it, textLeft, taskTop + text.height + HELP_GAP) }
            if (gapFill) return@Block
            val boxRect = RectF(textLeft, top + boxTop, textLeft + contentWidth - numberColumn, top + boxTop + boxHeight)
            canvas.drawRoundRect(boxRect, ANSWER_BOX_RADIUS, ANSWER_BOX_RADIUS, box)
            // A taller box gets faint lines to keep the handwriting straight.
            for (i in 1 until lines) {
                val y = boxRect.top + 3f + i * WRITING_LINE_GAP
                canvas.drawLine(boxRect.left + 8f, y, boxRect.right - 8f, y, line)
            }
        }
    }

    /**
     * A multiple-choice exercise: its instruction when it starts a run, the numbered task, and its three
     * options lettered on one line under it ([choiceLine]), to circle. There is nothing to write, so there
     * is no box, and no word help, which would point at the right option.
     */
    private fun multipleChoice(row: CustomSheetRow): Block {
        val exercise = row.exercise
        val instructionText = row.instruction?.let { wrap(it, instruction, contentWidth, lineSpacing = 1.2f) }
        val instructionHeight = instructionText?.let { it.height + INSTRUCTION_GAP } ?: 0f
        val text = wrap(printedChoiceTask(exercise.task), sentenceText, contentWidth - numberColumn)
        // Wrapped all the same, so that three long options still fit the page.
        val options = wrap(choiceLine(exercise.options), optionText, contentWidth - numberColumn)
        val optionsTop = instructionHeight + text.height + OPTIONS_GAP
        val mirrored = text.isRightToLeft
        return Block(optionsTop + options.height) { canvas, top ->
            instructionText?.let { canvas.drawLayout(it, left, top) }
            val taskTop = top + instructionHeight
            val middle = taskTop + text.getLineBottom(0) / 2f
            val badge = if (mirrored) right - BADGE_RADIUS else left + BADGE_RADIUS
            val textLeft = if (mirrored) left else left + numberColumn
            canvas.drawCircle(badge, middle, BADGE_RADIUS, fill(FJORD_PALE))
            val digits = if (row.number < 100) number else smallNumber
            canvas.drawText("${row.number}", badge, middle - (digits.ascent() + digits.descent()) / 2, digits)
            canvas.drawLayout(text, textLeft, taskTop)
            canvas.drawLayout(options, textLeft, top + optionsTop)
        }
    }

    /**
     * An answer with the sentence it belongs to in small print under it, on the side the answer starts from,
     * and under that [card], the learner's own card the sentence was built from: what they can check the
     * answer against, and what to study if they missed it.
     */
    private fun answer(index: Int, answer: String, question: String, card: String?): Block {
        val width = contentWidth - answerIndent
        val text = wrap(answer, answerText, width)
        val sameSide = wrap(question, answerQuestion, width).isRightToLeft == text.isRightToLeft
        val asked = wrap(question, answerQuestion, width, alignment = if (sameSide) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE)
        val cardText = card?.let { wrap(it, answerQuestion, width) }
        val cardTop = text.height + 2f + asked.height + 1f
        return Block(if (cardText == null) text.height + 2f + asked.height else cardTop + cardText.height) { canvas, top ->
            canvas.drawText("$index", left + answerIndent - 10f, top + text.getLineBaseline(0), answerNumber)
            canvas.drawLayout(text, left + answerIndent, top)
            canvas.drawLayout(asked, left + answerIndent, top + text.height + 2f)
            cardText?.let { canvas.drawLayout(it, left + answerIndent, top + cardTop) }
        }
    }

    private fun drawFooter(canvas: Canvas, page: Int, pageCount: Int) {
        val lineY = paper.height - margin - 6f
        canvas.drawLine(left, lineY, right, lineY, stroke(HAIRLINE, 0.7f))
        val baseline = paper.height - margin + 6f
        canvas.drawText("Polyglot Forge · ${sheet.coastName}", left, baseline, footer)
        val pages = "Page $page of $pageCount"
        canvas.drawText(pages, right - footer.measureText(pages), baseline, footer)
    }

    private companion object {
        /** The height of the band at the top of both parts, down to its rule. */
        const val BANNER_HEIGHT = 46f

        /** How tall the longship stands in the band, level with the two lines of text beside it. */
        const val MARK_HEIGHT = 27f

        /** Between a sentence and the word help under it. */
        const val HELP_GAP = 3f
        const val CHIP_HEIGHT = 17f
        const val CHIP_PADDING = 8f
        const val CHIP_GAP = 6f
        const val BADGE_RADIUS = 9.5f
        const val WRITING_LINE_GAP = 24f

        /** Between an instruction and the first exercise it is for. */
        const val INSTRUCTION_GAP = 6f

        /** Between a multiple-choice task and the line of its options. */
        const val OPTIONS_GAP = 7f

        /** The rounded corners of a custom sheet's answer box. */
        const val ANSWER_BOX_RADIUS = 6f

        /** The first page quotes this much of a custom sheet's brief; the whole of it was the learner's own to type. */
        const val BRIEF_ON_SHEET = 120
    }
}
