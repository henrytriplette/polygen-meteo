package it.meteoudine.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import kotlin.math.roundToInt

/**
 * triplet·design (henrytriplette/antigrav-style) tokens for Android: same names and values as
 * src/tokens.css. Pure black or white ground, flat panels with 1px hairlines, one red accent,
 * mono type everywhere and the Doto dot-matrix face for numeric read-outs.
 */
object Ui {
    data class Tokens(
        val dark: Boolean,
        val bg: Int, val panel: Int, val panel2: Int, val panel3: Int, val well: Int,
        val line: Int, val lineStrong: Int,
        val text: Int, val textBright: Int, val textDim: Int, val textMute: Int, val textGhost: Int,
        val accent: Int, val accentSoft: Int, val dot: Int,
        // Product extension hues (tokens.css "optional extension palette"), only for AQI/UV status.
        val ok: Int, val warn: Int,
    )

    private val DARK = Tokens(
        dark = true,
        bg = 0xFF000000.toInt(), panel = 0xFF0C0C0C.toInt(), panel2 = 0xFF141414.toInt(), panel3 = 0xFF1E1E1E.toInt(), well = 0xFF0A0A0A.toInt(),
        line = 0xFF232323.toInt(), lineStrong = 0xFF383838.toInt(),
        text = 0xFFF4F4F4.toInt(), textBright = 0xFFFFFFFF.toInt(), textDim = 0xFF9A9A9A.toInt(), textMute = 0xFF7D7D7D.toInt(), textGhost = 0xFF4C4C4C.toInt(),
        accent = 0xFFFF2B32.toInt(), accentSoft = 0x24FF2B32, dot = 0x0DF4F4F4,
        ok = 0xFF34D399.toInt(), warn = 0xFFE0A83E.toInt(),
    )

    private val LIGHT = Tokens(
        dark = false,
        bg = 0xFFFFFFFF.toInt(), panel = 0xFFFFFFFF.toInt(), panel2 = 0xFFF2F2F2.toInt(), panel3 = 0xFFE6E6E6.toInt(), well = 0xFFF4F4F4.toInt(),
        line = 0xFFE2E2E2.toInt(), lineStrong = 0xFFCFCFCF.toInt(),
        text = 0xFF0A0A0A.toInt(), textBright = 0xFF000000.toInt(), textDim = 0xFF616161.toInt(), textMute = 0xFF767676.toInt(), textGhost = 0xFFC4C4C4.toInt(),
        accent = 0xFFD71921.toInt(), accentSoft = 0x1AD71921, dot = 0x0D0A0A0A,
        ok = 0xFF1A9C4A.toInt(), warn = 0xFFB7791F.toInt(),
    )

    /** Dark is the default; "system" follows the phone's dark mode. */
    fun isDark(context: Context) = when (WeatherPrefs.theme(context)) {
        "light" -> false
        "system" -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        else -> true
    }

    fun tokens(context: Context) = if (isDark(context)) DARK else LIGHT

    /** Doto dot-matrix display face (bundled, SIL OFL 1.1) — numeric read-outs only. */
    fun doto(context: Context): Typeface = context.resources.getFont(R.font.doto)

    val mono: Typeface = Typeface.MONOSPACE
    val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    // Geometry, in dp.
    const val RADIUS_SM = 8
    const val RADIUS = 14
    const val RADIUS_LG = 20
    const val DOT_SIZE = 22

    private fun dp(context: Context, v: Number) = (v.toFloat() * context.resources.displayMetrics.density).roundToInt()

    /** Flat surface separated by a 1px hairline, never by shadow. */
    fun panel(context: Context, fill: Int, radiusDp: Int = RADIUS, stroke: Int = tokens(context).line) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(context, radiusDp).toFloat()
        setStroke(maxOf(1, dp(context, 1)), stroke)
    }

    /** Pill outline button; [primary] owns the red. */
    fun pill(context: Context, primary: Boolean = false): Drawable {
        val t = tokens(context)
        return panel(context, 0x00000000, 999, if (primary) t.accent else t.line)
    }

    /** The faint 22dp dot grid that shows through the gaps between surfaces. */
    fun dotGround(context: Context): Drawable {
        val t = tokens(context)
        val size = dp(context, DOT_SIZE)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(t.bg)
        canvas.drawCircle(0f, 0f, dp(context, 1).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.dot })
        canvas.drawCircle(size.toFloat(), 0f, dp(context, 1).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.dot })
        canvas.drawCircle(0f, size.toFloat(), dp(context, 1).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.dot })
        canvas.drawCircle(size.toFloat(), size.toFloat(), dp(context, 1).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.dot })
        return BitmapDrawable(context.resources, bitmap).apply { setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }
}
