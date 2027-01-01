package com.example.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Generates and caches Material-styled BitmapDrawables for osmdroid Markers:
 * - Teardrop temple / wishlist / search / dropped pins anchored bottom-center
 * - Circular cluster bubbles with primary background and bold white counts
 * - Subtle grey discover markers for Overpass results
 */
object OsmMarkerIcons {

    private val bitmapCache = object : LruCache<String, Bitmap>(64) {}

    fun createClusterDrawable(
        context: Context,
        count: Int,
        fillColor: Int
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val key = "cluster_${count}_${fillColor}_${density}"
        val bitmap = bitmapCache.get(key) ?: run {
            val sizePx = (44f * density).toInt().coerceAtLeast(1)
            val created = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(created)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val radius = (sizePx / 2f) - (2.5f * density)

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(60, 0, 0, 0)
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy + (1.2f * density), radius, shadowPaint)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, radius, fillPaint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2.2f * density
            }
            canvas.drawCircle(cx, cy, radius, borderPaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = if (count >= 100) 12f * density else 14f * density
            }
            val textBounds = Rect()
            val label = count.toString()
            textPaint.getTextBounds(label, 0, label.length, textBounds)
            val textY = cy + textBounds.height() / 2f
            canvas.drawText(label, cx, textY, textPaint)

            bitmapCache.put(key, created)
            created
        }

        return BitmapDrawable(context.resources, bitmap)
    }

    fun createPinDrawable(
        context: Context,
        fillColor: Int,
        isStar: Boolean = false
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val key = "pin_${fillColor}_${isStar}_${density}"
        val bitmap = bitmapCache.get(key) ?: run {
            val widthPx = (36f * density).toInt().coerceAtLeast(1)
            val heightPx = (46f * density).toInt().coerceAtLeast(1)
            val created = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(created)

            val cx = widthPx / 2f
            val circleRadius = 13.5f * density
            val circleCy = 15.5f * density
            val tipY = heightPx - (2f * density)

            val path = Path().apply {
                addCircle(cx, circleCy, circleRadius, Path.Direction.CW)
                moveTo(cx - circleRadius * 0.88f, circleCy + circleRadius * 0.45f)
                lineTo(cx, tipY)
                lineTo(cx + circleRadius * 0.88f, circleCy + circleRadius * 0.45f)
                close()
            }

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, 0, 0, 0)
                style = Paint.Style.FILL
            }
            canvas.save()
            canvas.translate(0f, 1.5f * density)
            canvas.drawPath(path, shadowPaint)
            canvas.restore()

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            canvas.drawPath(path, fillPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2f * density
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, strokePaint)

            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            if (isStar) {
                val starPath = createStarPath(cx, circleCy, 6.5f * density, 2.8f * density)
                canvas.drawPath(starPath, innerPaint)
            } else {
                canvas.drawCircle(cx, circleCy, 4.5f * density, innerPaint)
            }

            bitmapCache.put(key, created)
            created
        }

        return BitmapDrawable(context.resources, bitmap)
    }

    fun createDiscoverDrawable(
        context: Context,
        fillColor: Int,
        borderColor: Int,
        dotColor: Int
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val key = "discover_${fillColor}_${borderColor}_${dotColor}_${density}"
        val bitmap = bitmapCache.get(key) ?: run {
            val sizePx = (24f * density).toInt().coerceAtLeast(1)
            val created = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(created)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val radius = (sizePx / 2f) - (2f * density)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, radius, fillPaint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = borderColor
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * density
            }
            canvas.drawCircle(cx, cy, radius, borderPaint)

            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dotColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, 3.2f * density, innerPaint)

            bitmapCache.put(key, created)
            created
        }

        return BitmapDrawable(context.resources, bitmap)
    }

    private fun createStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
        val path = Path()
        val angleStep = Math.PI / 5.0
        var angle = -Math.PI / 2.0
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val x = (cx + Math.cos(angle) * r).toFloat()
            val y = (cy + Math.sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            angle += angleStep
        }
        path.close()
        return path
    }
}
