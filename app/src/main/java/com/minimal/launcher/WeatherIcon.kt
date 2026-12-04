package com.minimal.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Scalable monochrome weather symbols, drawn locally without fonts or downloaded images. */
internal class WeatherIcon(context: Context, private val code: Int, private val isDay: Boolean = true) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.8f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        val size = minOf(width, height).toFloat()
        canvas.translate((width - size) / 2, (height - size) / 2)
        canvas.scale(size / 100f, size / 100f)
        paint.color = Theme.fg; paint.style = Paint.Style.STROKE
        fun sun(x: Float, y: Float, radius: Float) {
            canvas.drawCircle(x, y, radius, paint)
            repeat(8) { n ->
                val angle = n * Math.PI / 4
                canvas.drawLine(x + cos(angle).toFloat() * (radius + 6), y + sin(angle).toFloat() * (radius + 6),
                    x + cos(angle).toFloat() * (radius + 12), y + sin(angle).toFloat() * (radius + 12), paint)
            }
        }
        if (code == 0) {
            if (isDay) sun(50f, 47f, 21f) else {
                val moon = Path().apply { addCircle(48f, 48f, 27f, Path.Direction.CW) }
                moon.op(Path().apply { addCircle(61f, 35f, 26f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                canvas.drawPath(moon, paint)
            }
        } else if (code in setOf(1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)) {
            if (code == 1 || code == 2) sun(35f, 31f, 12f)
            val cloud = Path().apply {
                moveTo(27f, 65f); cubicTo(8f, 65f, 8f, 42f, 28f, 42f)
                cubicTo(28f, 17f, 65f, 14f, 70f, 38f); cubicTo(93f, 36f, 98f, 65f, 78f, 65f); close()
            }
            paint.style = Paint.Style.FILL; paint.color = Theme.bg; canvas.drawPath(cloud, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.fg; canvas.drawPath(cloud, paint)
            when (code) {
                45, 48 -> repeat(2) { n -> canvas.drawLine(25f, 76f + n * 9f, 77f, 76f + n * 9f, paint) }
                71, 73, 75, 77, 85, 86 -> repeat(3) { n ->
                    val x = 32f + n * 19f
                    canvas.drawLine(x - 4, 80f, x + 4, 80f, paint)
                    canvas.drawLine(x, 76f, x, 84f, paint)
                }
                95, 96, 99 -> canvas.drawPath(Path().apply {
                    moveTo(55f, 68f); lineTo(42f, 81f); lineTo(54f, 81f); lineTo(45f, 94f)
                }, paint)
                in 51..67, in 80..82 -> repeat(3) { n ->
                    val x = 33f + n * 19f
                    canvas.drawLine(x, 75f, x - 4, 86f, paint)
                }
            }
        } else {
            paint.style = Paint.Style.FILL; paint.textSize = 55f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText("?", 50f, 68f, paint)
        }
        canvas.restore()
    }
}
