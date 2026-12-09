package com.andreaserick.languagecoast.ui.recap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.andreaserick.languagecoast.ui.brand.LONGSHIP_ASPECT
import com.andreaserick.languagecoast.ui.brand.MarkGround
import com.andreaserick.languagecoast.ui.brand.OnestFaces
import com.andreaserick.languagecoast.ui.brand.drawLongship
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Draws the recap as a 1080×1350 card in the Polar night look and opens the share sheet with it. Drawing and
 * compressing the picture takes a few hundred milliseconds and writing it can fail (a full disk), so both
 * happen off the main thread, and a failure is said in a message instead of ending the app.
 */
@Composable
actual fun rememberRecapSharer(): ((RecapShare) -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalUndoMessenger.current
    return remember(context, scope, messenger) {
        // One picture at a time: a second tap while the first is still being drawn does nothing.
        var drawing: Job? = null
        val share: (RecapShare) -> Unit = { recap ->
            if (drawing?.isActive != true) {
                drawing = scope.launch {
                    val picture = withContext(Dispatchers.IO) { runCatching { drawRecap(context, recap) }.getOrNull() }
                    if (picture == null) messenger.showMessage("The picture couldn't be made. Check that your device has storage left.")
                    else openShareSheet(context, recap, picture)
                }
            }
        }
        share
    }
}

private const val WIDTH = 1080
private const val HEIGHT = 1350

// Polar night, the app's look after dark, which a shared picture keeps whatever the time.
private const val GROUND = 0xFF070D12.toInt()
private const val SKY = 0xFF0E2333.toInt()
private const val AURORA_GLOW = 0x405FE0B0
private const val SURFACE_CARD = 0xFF111A21.toInt()
private const val CARD_EDGE = 0x1ABEE6E1
private const val AURORA = 0xFF8BE9C6.toInt()
private const val TEXT_PRIMARY = 0xFFE6EEF0.toInt()
private const val TEXT_SECONDARY = 0xFF9AAEB4.toInt()
private const val RULE = 0x1FFFFFFF

/** Draws [recap] and saves it as a PNG in the cache folder other apps are let into. Throws if the picture can't be made or written. */
private suspend fun drawRecap(context: Context, recap: RecapShare): Uri {
    val onest = OnestFaces.load(context)
    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT * 0.7f, SKY, GROUND, Shader.TileMode.CLAMP)
        })
        // The aurora's glow in the top corner, as behind the app's screens at night.
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT * 0.6f, Paint().apply {
            shader = RadialGradient(WIDTH * 0.82f, 0f, WIDTH * 0.75f, AURORA_GLOW, 0x005FE0B0, Shader.TileMode.CLAMP)
        })

        fun text(color: Int, size: Float, weight: Int, spacing: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = onest.weight(weight)
            letterSpacing = spacing
        }
        val label = text(TEXT_SECONDARY, 30f, 600, spacing = 0.16f)
        val title = text(TEXT_PRIMARY, 76f, 500, spacing = -0.025f)
        val headline = text(TEXT_SECONDARY, 42f, 400)
        val big = text(TEXT_PRIMARY, 100f, 500, spacing = -0.02f).apply { textAlign = Paint.Align.CENTER }
        val small = text(TEXT_SECONDARY, 32f, 500).apply { textAlign = Paint.Align.CENTER }
        val coastText = text(TEXT_PRIMARY, 38f, 400)
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SURFACE_CARD }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = CARD_EDGE; strokeWidth = 2f }
        val rule = Paint().apply { color = RULE; strokeWidth = 2f }

        val margin = 72f
        val markHeight = 56f
        val markWidth = markHeight * LONGSHIP_ASPECT
        drawLongship(canvas, margin, margin, markWidth, MarkGround.Dark)
        canvas.drawText("POLYGLOT FORGE", margin + markWidth + 24f, margin + markHeight / 2 + 11f, label)
        canvas.drawText(recap.title, margin, margin + 190f, title)
        drawWrapped(canvas, recap.headline, margin, margin + 262f, WIDTH - 2 * margin, headline, 56f)

        // Four stat tiles in a 2×2 grid; only the first figure takes the accent, the app's one spot of green.
        val top = margin + 400f
        val gap = 24f
        val tileWidth = (WIDTH - 2 * margin - gap) / 2
        val tileHeight = 250f
        recap.stats.take(4).forEachIndexed { index, (value, text) ->
            val left = margin + (index % 2) * (tileWidth + gap)
            val tileTop = top + (index / 2) * (tileHeight + gap)
            val tile = RectF(left, tileTop, left + tileWidth, tileTop + tileHeight)
            canvas.drawRoundRect(tile, 40f, 40f, card)
            canvas.drawRoundRect(tile, 40f, 40f, edge)
            big.color = if (index == 0) AURORA else TEXT_PRIMARY
            canvas.drawText(value, left + tileWidth / 2, tileTop + 138f, big)
            canvas.drawText(text, left + tileWidth / 2, tileTop + 196f, small)
        }

        // The languages as flat rows ruled with hairlines, as the app lists them.
        var y = top + 2 * tileHeight + gap + 40f
        recap.coasts.take(4).forEach { line ->
            canvas.drawLine(margin, y, WIDTH - margin, y, rule)
            canvas.drawText(line, margin, y + 52f, coastText)
            y += 74f
        }

        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        val slug = recap.title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "recap" }
        val file = File(folder, "polyglot-forge-$slug.png")
        val written = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(written) { "The recap picture couldn't be compressed" }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } finally {
        bitmap.recycle()
    }
}

/** Hands the saved [picture] of [recap] to the app the user picks. */
private fun openShareSheet(context: Context, recap: RecapShare, picture: Uri) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, picture)
        putExtra(Intent.EXTRA_TEXT, "${recap.title} on Polyglot Forge: ${recap.headline}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, "Share your month").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

/** Draws [text] from ([x], [y]) wrapping at [width], one line every [lineHeight]. */
private fun drawWrapped(canvas: Canvas, text: String, x: Float, y: Float, width: Float, paint: Paint, lineHeight: Float) {
    var line = ""
    var currentY = y
    for (word in text.split(" ")) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (paint.measureText(candidate) > width && line.isNotEmpty()) {
            canvas.drawText(line, x, currentY, paint)
            currentY += lineHeight
            line = word
        } else {
            line = candidate
        }
    }
    if (line.isNotEmpty()) canvas.drawText(line, x, currentY, paint)
}
