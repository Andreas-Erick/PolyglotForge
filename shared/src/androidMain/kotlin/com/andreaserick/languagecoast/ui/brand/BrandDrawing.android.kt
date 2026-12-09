package com.andreaserick.languagecoast.ui.brand

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.os.Build
import com.andreaserick.languagecoast.data.logError
import com.andreaserick.languagecoast.resources.Res
import java.io.File
import kotlinx.coroutines.CancellationException

/*
 * The brand as the app draws it outside Compose: on a printed practice sheet and on the shared recap picture.
 * Both are drawn on an android.graphics.Canvas, so they can't use the composable logo or the theme's FontFamily.
 */

/** Which of the logo's two versions to draw: the fjord-blue hull for paper and light grounds, the steel one for dark grounds. */
internal enum class MarkGround { Light, Dark }

/** The width of the longship over its height, as the mark spans its canvas (x 192–832, y 184–728 in its 1024 grid). */
internal const val LONGSHIP_ASPECT = 640f / 544f

/**
 * The app's mark, the ten-panel-sail longship, [width] wide with its top left corner at ([x], [top]). The shapes
 * and colours follow `logo_mark.xml` and `logo_mark_light.xml`, which docs/brand/make_brand.py generates: a change
 * to the logo belongs there first, then here.
 */
internal fun drawLongship(canvas: Canvas, x: Float, top: Float, width: Float, ground: MarkGround) {
    val scale = width / 640f
    canvas.save()
    canvas.translate(x - 192f * scale, top - 184f * scale)
    canvas.scale(scale, scale)

    val hullTop: Int
    val hullBottom: Int
    val waterlineAlpha: Int
    when (ground) {
        MarkGround.Light -> { hullTop = 0xFF2F6E92.toInt(); hullBottom = 0xFF173E57.toInt(); waterlineAlpha = (0.22f * 255).toInt() }
        MarkGround.Dark -> { hullTop = 0xFFDDE7EB.toInt(); hullBottom = 0xFF8EA4B0.toInt(); waterlineAlpha = (0.35f * 255).toInt() }
    }
    fun gradient(from: Float, to: Float, start: Int, end: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, from, 0f, to, start, end, Shader.TileMode.CLAMP)
    }

    val hull = Path().apply {
        moveTo(192f, 432f)
        cubicTo(232f, 480f, 248f, 560f, 288f, 600f)
        lineTo(736f, 600f)
        cubicTo(776f, 560f, 792f, 480f, 832f, 432f)
        cubicTo(848f, 560f, 800f, 728f, 640f, 728f)
        lineTo(384f, 728f)
        cubicTo(224f, 728f, 176f, 560f, 192f, 432f)
        close()
        // The mast above the sail.
        addRect(500f, 184f, 524f, 232f, Path.Direction.CW)
    }
    canvas.drawPath(hull, gradient(432f, 728f, hullTop, hullBottom))

    val sail = Path().apply {
        moveTo(336f, 232f)
        lineTo(688f, 232f)
        cubicTo(704f, 336f, 704f, 448f, 688f, 552f)
        lineTo(336f, 552f)
        cubicTo(320f, 448f, 320f, 336f, 336f, 232f)
        close()
    }
    canvas.drawPath(sail, gradient(232f, 552f, 0xFFFFF6E2.toInt(), 0xFFEED7A6.toInt()))

    // The red panels of the sail, in a checker of two rows, clipped to its shape.
    canvas.save()
    canvas.clipPath(sail)
    val panels = Path().apply {
        addRect(300f, 220f, 406.4f, 392f, Path.Direction.CW)
        addRect(406.4f, 392f, 476.8f, 564f, Path.Direction.CW)
        addRect(476.8f, 220f, 547.2f, 392f, Path.Direction.CW)
        addRect(547.2f, 392f, 617.6f, 564f, Path.Direction.CW)
        addRect(617.6f, 220f, 724f, 392f, Path.Direction.CW)
    }
    canvas.drawPath(panels, gradient(232f, 552f, 0xFFC23A4F.toInt(), 0xFF8E1F33.toInt()))
    canvas.restore()

    canvas.drawLine(296f, 612f, 728f, 612f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFFFFFFF.toInt()
        alpha = waterlineAlpha
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    })
    canvas.restore()
}

/**
 * Onest, the app's typeface, in any weight. It is one variable font file among the shared resources, and Android
 * wants a file to read it from, so it is copied to the cache once. Scripts Onest doesn't cover (Greek, Arabic,
 * Chinese, ...) fall back to the phone's own typeface; where Android lets an app say so (10 and later), that
 * fallback is the phone's sans-serif in the same weight, so those letters match the rest.
 */
internal class OnestFaces private constructor(private val file: File?) {
    private val faces = HashMap<Int, Typeface>()

    /** Onest at [value] on the 100–900 scale; the phone's sans-serif when the font couldn't be read. */
    fun weight(value: Int): Typeface = faces.getOrPut(value) {
        val fallback = if (value >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val file = file ?: return@getOrPut fallback
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val font = Font.Builder(file).setFontVariationSettings("'wght' $value").setWeight(value).build()
                Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build())
                    .setStyle(FontStyle(value, FontStyle.FONT_SLANT_UPRIGHT))
                    .setSystemFallback("sans-serif")
                    .build()
            } else {
                Typeface.Builder(file).setFontVariationSettings("'wght' $value").build()
            }
        }.getOrNull() ?: fallback
    }

    companion object {
        private const val TAG = "OnestFaces"

        suspend fun load(context: Context): OnestFaces {
            val file = File(context.cacheDir, "onest.ttf")
            val readable = try {
                if (!file.exists() || file.length() == 0L) file.writeBytes(Res.readBytes("font/onest.ttf"))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(TAG, "Couldn't read the app's font", e)
                false
            }
            return OnestFaces(file.takeIf { readable })
        }
    }
}
