package com.mantra.kmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

object Marks {

    fun crosshair(context: Context, courseDeg: Double, mapTurn: Double, stale: Boolean): Bitmap {
        val d = context.resources.displayMetrics.density
        var side = (64 * d).toInt(); if (side % 2 == 0) side += 1
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = side / 2f
        val ink = if (stale) Color.rgb(150, 154, 162) else Color.rgb(59, 130, 246)
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f * d; color = Color.argb(210, 0, 0, 0); strokeCap = Paint.Cap.ROUND }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * d; color = ink; strokeCap = Paint.Cap.ROUND }
        val ring = 11f * d
        val t0 = 6f * d; val t1 = 19f * d     // ticks run from inside the ring to outside it, with a gap at the very middle
        for (p in listOf(dark, line)) {
            canvas.drawCircle(c, c, ring, p)
            canvas.drawLine(c, c - t1, c, c - t0, p); canvas.drawLine(c, c + t0, c, c + t1, p)
            canvas.drawLine(c - t1, c, c - t0, c, p); canvas.drawLine(c + t0, c, c + t1, c, p)
        }
        canvas.drawCircle(c, c, 3.2f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 0, 0, 0) })
        canvas.drawCircle(c, c, 2f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink })
        if (!courseDeg.isNaN()) {
            canvas.save()
            canvas.rotate((courseDeg + mapTurn).toFloat(), c, c)
            val tip = android.graphics.Path().apply {
                moveTo(c, c - 29f * d); lineTo(c - 5f * d, c - 21.5f * d); lineTo(c + 5f * d, c - 21.5f * d); close()
            }
            canvas.drawPath(tip, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = Color.argb(210, 0, 0, 0); strokeJoin = Paint.Join.ROUND })
            canvas.drawPath(tip, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink })
            canvas.restore()
        }
        return bitmap
    }

    fun position(context: Context, heading: Double, mapTurn: Double): Bitmap {
        val scale = context.resources.displayMetrics.density
        val side = (72 * scale).toInt()
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = side / 2f
        val dot = 7f * scale

        if (!heading.isNaN()) {
            val reach = c - 1f
            val sweep = 62f
            val start = (heading + mapTurn - 90.0 - sweep / 2).toFloat()
            val cone = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    c,
                    c,
                    reach,
                    intArrayOf(
                        Color.argb(150, 59, 130, 246),
                        Color.argb(70, 59, 130, 246),
                        Color.argb(0, 59, 130, 246),
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawArc(RectF(c - reach, c - reach, c + reach, c + reach), start, sweep, true, cone)
        }

        canvas.drawCircle(
            c,
            c + 0.5f * scale,
            dot + 2.5f * scale,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 0, 0, 0) },
        )
        canvas.drawCircle(
            c,
            c,
            dot + 2f * scale,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE },
        )
        canvas.drawCircle(
            c,
            c,
            dot,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(255, 59, 130, 246) },
        )
        return bitmap
    }

    fun searchPin(context: Context): Bitmap {
        val scale = context.resources.displayMetrics.density
        val w = (30 * scale).toInt()
        val h = (42 * scale).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val r = w / 2f - 1.5f * scale
        val cx = w / 2f
        val cy = r + 1.5f * scale
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(255, 34, 211, 238) }
        val path = android.graphics.Path().apply {
            addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
            moveTo(cx - r * 0.62f, cy + r * 0.78f)
            lineTo(cx, h.toFloat() - 1f)
            lineTo(cx + r * 0.62f, cy + r * 0.78f)
            close()
        }
        canvas.drawPath(path, body)
        canvas.drawCircle(cx, cy, r * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(255, 11, 13, 16) })
        return bitmap
    }

    private val RED = Color.argb(255, 229, 57, 53)
}
