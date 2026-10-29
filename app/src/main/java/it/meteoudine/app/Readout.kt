package it.meteoudine.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import kotlin.math.ceil

/**
 * Doto read-outs for the widget. Launchers inflate widgets without the app's bundled fonts,
 * so the dot-matrix numbers are drawn here and shown through ImageViews.
 */
object Readout {
    private val NUMBER_UNIT = Regex("^([−-]?[0-9.,]+°?F?)\\s*(.*)$")

    /** Splits "0,0 mm" into "0,0" and "mm"; values without a leading number stay whole. */
    fun split(value: String): Pair<String, String> =
        NUMBER_UNIT.find(value)?.let { it.groupValues[1] to it.groupValues[2] } ?: (value to "")

    /**
     * [number] in Doto at [sizeSp], then an optional smaller mono [unit] and a status [dot],
     * on a transparent bitmap cropped to the text.
     */
    fun bitmap(context: Context, number: String, sizeSp: Float, color: Int, unit: String = "", unitColor: Int = color, dot: Int? = null): Bitmap {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, context.resources.displayMetrics)
        val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.doto(context); textSize = px; this.color = color }
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.mono; textSize = px * 0.5f; this.color = unitColor }
        val gap = px * 0.14f
        val dotRadius = px * 0.13f
        val numberWidth = numberPaint.measureText(number)
        val unitWidth = if (unit.isEmpty()) 0f else gap + unitPaint.measureText(unit)
        val dotWidth = if (dot == null) 0f else gap + 2 * dotRadius
        val metrics = numberPaint.fontMetrics
        val width = ceil(numberWidth + unitWidth + dotWidth).toInt().coerceAtLeast(1)
        val height = ceil(metrics.descent - metrics.ascent).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val baseline = -metrics.ascent
        canvas.drawText(number, 0f, baseline, numberPaint)
        if (unit.isNotEmpty()) canvas.drawText(unit, numberWidth + gap, baseline, unitPaint)
        if (dot != null) {
            canvas.drawCircle(numberWidth + unitWidth + gap + dotRadius, baseline - px * 0.33f, dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = dot })
        }
        return bitmap
    }
}
