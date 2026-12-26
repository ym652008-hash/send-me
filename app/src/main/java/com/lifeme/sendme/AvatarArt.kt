package com.lifeme.sendme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

object AvatarArt {
    data class Preset(val bg: Int, val skin: Int, val hair: Int, val style: Int)

    val presets: List<Preset> = listOf(
        Preset(0xFF5B4BFF.toInt(), 0xFFF2C9A0.toInt(), 0xFF2B1B12.toInt(), 0),
        Preset(0xFF00C2A8.toInt(), 0xFFE8B98C.toInt(), 0xFF1B1B24.toInt(), 1),
        Preset(0xFFFF7A45.toInt(), 0xFFD9A06B.toInt(), 0xFF3A2418.toInt(), 2),
        Preset(0xFFFF4D8D.toInt(), 0xFFF7D2B0.toInt(), 0xFF5A3A1E.toInt(), 3),
        Preset(0xFF2E86FF.toInt(), 0xFFC98A5B.toInt(), 0xFF12121A.toInt(), 4),
        Preset(0xFF8E6BFF.toInt(), 0xFFF2C9A0.toInt(), 0xFF6B4A2A.toInt(), 5),
        Preset(0xFFFFB020.toInt(), 0xFFB87A4A.toInt(), 0xFF1B1B24.toInt(), 3),
        Preset(0xFF12B886.toInt(), 0xFFE8B98C.toInt(), 0xFF2B1B12.toInt(), 2),
        Preset(0xFFE8455A.toInt(), 0xFFF7D2B0.toInt(), 0xFF3A2418.toInt(), 0),
        Preset(0xFF3B4B7A.toInt(), 0xFFC98A5B.toInt(), 0xFF0E0E16.toInt(), 1),
        Preset(0xFF9C6BFF.toInt(), 0xFFF2C9A0.toInt(), 0xFF1B1B24.toInt(), 4),
        Preset(0xFF00A8B5.toInt(), 0xFFD9A06B.toInt(), 0xFF2B1B12.toInt(), 5),
        Preset(0xFFF06292.toInt(), 0xFFF7D2B0.toInt(), 0xFF5A3A1E.toInt(), 1),
        Preset(0xFF4CAF50.toInt(), 0xFFB87A4A.toInt(), 0xFF12121A.toInt(), 0),
        Preset(0xFFFF6F61.toInt(), 0xFFE8B98C.toInt(), 0xFF6B4A2A.toInt(), 2),
        Preset(0xFF6C5CE7.toInt(), 0xFFF2C9A0.toInt(), 0xFF3A2418.toInt(), 3)
    )

    fun render(presetId: Int, sizePx: Int): Bitmap {
        val p = presets[((presetId % presets.size) + presets.size) % presets.size]
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = sizePx.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = p.bg
        c.drawCircle(s / 2, s / 2, s / 2, paint)

        // shoulders
        paint.color = blend(p.skin, Color.BLACK, 0.18f)
        val body = RectF(s * 0.14f, s * 0.70f, s * 0.86f, s * 1.05f)
        c.drawRoundRect(body, s * 0.22f, s * 0.22f, paint)

        // neck
        paint.color = p.skin
        c.drawRect(s * 0.44f, s * 0.58f, s * 0.56f, s * 0.74f, paint)

        // head
        paint.color = p.skin
        c.drawCircle(s / 2, s * 0.44f, s * 0.21f, paint)

        // hair / style
        paint.color = p.hair
        when (p.style) {
            0, 2, 4 -> {
                val hair = RectF(s * 0.28f, s * 0.20f, s * 0.72f, s * 0.52f)
                c.drawArc(hair, 180f, 180f, true, paint)
            }
            1 -> {
                val hair = RectF(s * 0.26f, s * 0.18f, s * 0.74f, s * 0.60f)
                c.drawArc(hair, 180f, 180f, true, paint)
                val side = RectF(s * 0.26f, s * 0.36f, s * 0.34f, s * 0.66f)
                c.drawRoundRect(side, s * 0.04f, s * 0.04f, paint)
                val side2 = RectF(s * 0.66f, s * 0.36f, s * 0.74f, s * 0.66f)
                c.drawRoundRect(side2, s * 0.04f, s * 0.04f, paint)
            }
            3 -> {
                val hair = RectF(s * 0.27f, s * 0.19f, s * 0.73f, s * 0.55f)
                c.drawArc(hair, 180f, 180f, true, paint)
                // beard
                paint.color = p.hair
                val beard = RectF(s * 0.32f, s * 0.44f, s * 0.68f, s * 0.70f)
                c.drawArc(beard, 0f, 180f, true, paint)
            }
            5 -> {
                // cap
                paint.color = blend(p.bg, Color.WHITE, 0.35f)
                val cap = RectF(s * 0.27f, s * 0.22f, s * 0.73f, s * 0.50f)
                c.drawArc(cap, 180f, 180f, true, paint)
                c.drawRect(s * 0.27f, s * 0.34f, s * 0.73f, s * 0.38f, paint)
                c.drawRect(s * 0.55f, s * 0.35f, s * 0.86f, s * 0.395f, paint)
            }
        }

        // eyes
        paint.color = 0xFF22222C.toInt()
        c.drawCircle(s * 0.435f, s * 0.44f, s * 0.022f, paint)
        c.drawCircle(s * 0.565f, s * 0.44f, s * 0.022f, paint)

        // smile
        paint.color = 0xFF8A4B3A.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.018f
        paint.strokeCap = Paint.Cap.ROUND
        val smile = RectF(s * 0.44f, s * 0.47f, s * 0.56f, s * 0.56f)
        c.drawArc(smile, 20f, 140f, false, paint)
        paint.style = Paint.Style.FILL

        // glasses for style 3
        if (p.style == 3) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s * 0.016f
            paint.color = 0xFF1B1B24.toInt()
            c.drawCircle(s * 0.435f, s * 0.44f, s * 0.052f, paint)
            c.drawCircle(s * 0.565f, s * 0.44f, s * 0.052f, paint)
            val bridge = Path()
            bridge.moveTo(s * 0.487f, s * 0.44f)
            bridge.lineTo(s * 0.513f, s * 0.44f)
            c.drawPath(bridge, paint)
            paint.style = Paint.Style.FILL
        }

        return bmp
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        val br = Color.red(b); val bg = Color.green(b); val bb = Color.blue(b)
        return Color.rgb(
            (ar + (br - ar) * t).toInt(),
            (ag + (bg - ag) * t).toInt(),
            (ab + (bb - ab) * t).toInt()
        )
    }
}
