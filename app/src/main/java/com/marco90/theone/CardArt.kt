package com.marco90.theone

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

val INK = 0xFF141022.toInt()
val SUITS = intArrayOf(0xFFF2545B.toInt(), 0xFFFFB81F.toInt(), 0xFF22B573.toInt(), 0xFF2F8FFF.toInt())
val SUIT_NAMES = arrayOf("ROSSO", "GIALLO", "VERDE", "BLU")

fun mix(a: Int, b: Int, t: Float): Int {
    fun m(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
    return Color.argb(Color.alpha(a), m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
}
fun lighter(c: Int, t: Float) = mix(c, Color.WHITE, t)
fun darker(c: Int, t: Float) = mix(c, Color.BLACK, t)
fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/** Carte e pezzi di interfaccia, tutti disegnati a mano libera. */
object CardArt {
    var backStyle = 0
    val BACK_NAMES = arrayOf("Rosso", "Blu", "Verde", "Viola")
    private val BACKS = arrayOf(
        intArrayOf(0xFFF0505A.toInt(), 0xFF8A1830.toInt()), intArrayOf(0xFF4A9BE8.toInt(), 0xFF1B3F86.toInt()),
        intArrayOf(0xFF2FCB86.toInt(), 0xFF0F6B49.toInt()), intArrayOf(0xFF9B6BFF.toInt(), 0xFF4A2A9E.toInt()),
    )
    fun backColor(i: Int) = BACKS[i][0]

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val font = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

    fun vgrad(r: RectF, top: Int, bottom: Int) = LinearGradient(r.left, r.top, r.left, r.bottom, top, bottom, Shader.TileMode.CLAMP)

    /** Testo con bordo da fumetto, riempimento sfumato e alone opzionali. */
    fun text(
        c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, outline: Int = INK, weight: Float = 0f,
        align: Paint.Align = Paint.Align.CENTER, shader: Shader? = null, glow: Int = 0,
    ) {
        font.textSize = size
        font.textAlign = align
        val base = y - (font.ascent() + font.descent()) / 2
        if (weight > 0) {
            font.style = Paint.Style.STROKE
            font.strokeJoin = Paint.Join.ROUND
            font.strokeWidth = size * weight
            font.color = outline
            if (glow != 0) font.setShadowLayer(size * .35f, 0f, 0f, glow)
            c.drawText(s, x, base, font)
            font.clearShadowLayer()
        }
        font.style = Paint.Style.FILL
        font.color = color
        font.shader = shader
        c.drawText(s, x, base, font)
        font.shader = null
    }

    fun gold(y: Float, size: Float) = LinearGradient(0f, y - size * .5f, 0f, y + size * .5f, 0xFFFFF1A8.toInt(), 0xFFF29A00.toInt(), Shader.TileMode.CLAMP)

    fun box(c: Canvas, r: RectF, radius: Float, color: Int, stroke: Float = 0f, strokeColor: Int = INK) {
        fill.color = color
        c.drawRoundRect(r, radius, radius, fill)
        if (stroke > 0) {
            line.color = strokeColor
            line.strokeWidth = stroke
            c.drawRoundRect(r, radius, radius, line)
        }
    }

    fun gbox(c: Canvas, r: RectF, radius: Float, top: Int, bottom: Int, stroke: Float = 0f, strokeColor: Int = INK) {
        fill.color = Color.WHITE
        fill.shader = vgrad(r, top, bottom)
        c.drawRoundRect(r, radius, radius, fill)
        fill.shader = null
        if (stroke > 0) {
            line.color = strokeColor
            line.strokeWidth = stroke
            c.drawRoundRect(r, radius, radius, line)
        }
    }

    fun dot(c: Canvas, x: Float, y: Float, radius: Float, color: Int, stroke: Float = 0f, strokeColor: Int = INK) {
        fill.color = color
        c.drawCircle(x, y, radius, fill)
        if (stroke > 0) {
            line.color = strokeColor
            line.strokeWidth = stroke
            c.drawCircle(x, y, radius, line)
        }
    }

    fun glow(c: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        fill.color = Color.WHITE
        fill.shader = RadialGradient(x, y, radius, color, alpha(color, 0), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, radius, fill)
        fill.shader = null
    }

    fun stroke(c: Canvas, color: Int, w: Float) { line.color = color; line.strokeWidth = w }
    val pen get() = line

    fun shape(c: Canvas, suit: Int, x: Float, y: Float, s: Float, color: Int) {
        val p = Path()
        when (suit) {
            0 -> {
                p.moveTo(x, y + s)
                p.cubicTo(x - s * 1.6f, y, x - s * .8f, y - s * 1.3f, x, y - s * .4f)
                p.cubicTo(x + s * .8f, y - s * 1.3f, x + s * 1.6f, y, x, y + s)
            }
            1 -> star(p, x, y, s * 1.2f, s * .55f, 5)
            2 -> { p.moveTo(x, y - s); p.lineTo(x + s * 1.1f, y + s * .85f); p.lineTo(x - s * 1.1f, y + s * .85f) }
            else -> { p.moveTo(x, y - s * 1.2f); p.lineTo(x + s * .9f, y); p.lineTo(x, y + s * 1.2f); p.lineTo(x - s * .9f, y) }
        }
        p.close()
        fill.color = color
        c.drawPath(p, fill)
    }

    fun star(p: Path, x: Float, y: Float, outer: Float, inner: Float, points: Int) {
        for (i in 0 until points * 2) {
            val a = Math.PI * i / points - Math.PI / 2
            val r = if (i % 2 == 0) outer else inner
            val px = x + (r * cos(a)).toFloat()
            val py = y + (r * sin(a)).toFloat()
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
    }

    fun burst(c: Canvas, x: Float, y: Float, outer: Float, inner: Float, points: Int, top: Int, bottom: Int) {
        val p = Path()
        star(p, x, y, outer, inner, points)
        fill.color = Color.WHITE
        fill.shader = LinearGradient(x, y - outer, x, y + outer, top, bottom, Shader.TileMode.CLAMP)
        c.drawPath(p, fill)
        fill.shader = null
    }

    private fun softShadow(c: Canvas, r: RectF, radius: Float) {
        val s = RectF(r).apply { offset(0f, r.width() * .045f) }
        box(c, s, radius, 0x44000000)
    }

    fun back(c: Canvas, r: RectF, shadow: Boolean = true) {
        val w = r.width()
        if (shadow) softShadow(c, r, w * .14f)
        box(c, r, w * .14f, Color.WHITE, w * .03f)
        val inner = RectF(r).apply { inset(w * .07f, w * .07f) }
        gbox(c, inner, w * .1f, BACKS[backStyle][0], BACKS[backStyle][1])
        val rim = RectF(inner).apply { inset(w * .05f, w * .05f) }
        stroke(c, 0x55FFFFFF, w * .02f)
        c.drawRoundRect(rim, w * .07f, w * .07f, line)
        burst(c, r.centerX(), r.centerY(), w * .36f, w * .23f, 10, 0xFFFFE27A.toInt(), 0xFFF29A00.toInt())
        text(c, "1", r.centerX(), r.centerY(), w * .38f, Color.WHITE, INK, .12f)
    }

    fun face(c: Canvas, card: Card, r: RectF, shadow: Boolean = true) {
        val w = r.width()
        val h = r.height()
        val rad = w * .14f
        if (shadow) softShadow(c, r, rad)
        val main = if (card.isWild) 0xFF2B2358.toInt() else SUITS[card.color]
        box(c, r, rad, Color.WHITE, w * .03f)
        val inner = RectF(r).apply { inset(w * .07f, w * .07f) }
        gbox(c, inner, w * .1f, if (card.isWild) 0xFF3D3380.toInt() else lighter(main, .25f), if (card.isWild) 0xFF161034.toInt() else darker(main, .22f))
        // Riflesso diagonale.
        c.save()
        val clip = Path().apply { addRoundRect(inner, w * .1f, w * .1f, Path.Direction.CW) }
        c.clipPath(clip)
        val gl = Path().apply {
            moveTo(inner.left, inner.top); lineTo(inner.right, inner.top)
            lineTo(inner.left, inner.top + h * .5f); close()
        }
        fill.color = 0x2AFFFFFF
        c.drawPath(gl, fill)
        c.restore()
        if (card.isWild) for (i in 1..3) {
            val x = if (i % 2 == 0) inner.left + w * .13f else inner.right - w * .13f
            val y = if (i < 2) inner.top + w * .13f else inner.bottom - w * .13f
            shape(c, i, x, y, w * .07f, SUITS[i])
        }
        val cx = r.centerX()
        val cy = r.centerY()
        dot(c, cx, cy, w * .33f, Color.WHITE, w * .03f, darker(main, .45f))
        val ink = if (card.isWild) INK else darker(main, .08f)
        val small = when (card.kind) {
            Kind.NUMBER -> card.number.toString()
            Kind.SKIP -> "Ø"
            Kind.REVERSE -> "⇄"
            Kind.DISCARD_ALL -> "✕"
            Kind.SKIP_ALL -> "ØØ"
            Kind.WILD -> "★"
            Kind.ROULETTE -> "?"
            else -> "+${card.kind.draw}"
        }
        var caption = ""
        when (card.kind) {
            Kind.NUMBER -> {
                text(c, small, cx, cy, w * .52f, ink, weight = .1f)
                if (card.number == 6 || card.number == 9) box(c, RectF(cx - w * .12f, cy + w * .21f, cx + w * .12f, cy + w * .25f), 2f, INK)
            }
            Kind.SKIP -> { ban(c, cx, cy, w * .2f, ink, w * .08f); caption = "SALTA" }
            Kind.SKIP_ALL -> {
                ban(c, cx - w * .08f, cy - w * .06f, w * .14f, ink, w * .055f)
                ban(c, cx + w * .08f, cy + w * .08f, w * .14f, ink, w * .055f)
                caption = "TUTTI"
            }
            Kind.REVERSE -> { arrows(c, cx, cy, w * .2f, ink, w * .075f); caption = "GIRA" }
            Kind.DISCARD_ALL -> {
                for (i in -1..1) {
                    c.save()
                    c.rotate(i * 18f, cx, cy + w * .3f)
                    box(c, RectF(cx - w * .1f, cy - w * .17f, cx + w * .1f, cy + w * .13f), w * .03f, ink, w * .025f)
                    c.restore()
                }
                caption = "SCARTA"
            }
            Kind.WILD -> { wheel(c, cx, cy, w * .25f); caption = "COLORE" }
            Kind.ROULETTE -> {
                wheel(c, cx, cy, w * .25f)
                text(c, "?", cx, cy, w * .36f, Color.WHITE, INK, .16f)
                caption = "ROULETTE"
            }
            else -> {
                text(c, small, cx, cy, w * if (card.kind.draw >= 10) .34f else .42f, ink, weight = if (card.isWild) 0f else .1f)
                if (card.kind == Kind.REVERSE4) caption = "GIRA"
            }
        }
        if (caption.isNotEmpty()) text(c, caption, cx, cy + h * .29f, w * .14f, Color.WHITE, INK, .16f)
        val tx = r.left + w * .2f
        val ty = r.top + w * .24f
        text(c, small, tx, ty, w * if (small.length > 2) .17f else .23f, Color.WHITE, INK, .16f)
        if (!card.isWild) shape(c, card.color, tx, ty + w * .24f, w * .07f, Color.WHITE)
    }

    private fun ban(c: Canvas, x: Float, y: Float, r: Float, color: Int, strokeW: Float) {
        stroke(c, color, strokeW)
        c.drawCircle(x, y, r, line)
        c.drawLine(x - r * .7f, y + r * .7f, x + r * .7f, y - r * .7f, line)
    }

    fun arrows(c: Canvas, x: Float, y: Float, s: Float, color: Int, strokeW: Float) {
        stroke(c, color, strokeW)
        for (d in intArrayOf(1, -1)) {
            val yy = y - d * s * .45f
            c.drawLine(x - d * s, yy, x + d * s, yy, line)
            c.drawLine(x + d * s, yy, x + d * s * .45f, yy - s * .4f, line)
            c.drawLine(x + d * s, yy, x + d * s * .45f, yy + s * .4f, line)
        }
    }

    private fun wheel(c: Canvas, x: Float, y: Float, r: Float) {
        val oval = RectF(x - r, y - r, x + r, y + r)
        for (i in 0..3) { fill.color = SUITS[i]; c.drawArc(oval, i * 90f, 90f, true, fill) }
        stroke(c, INK, r * .12f)
        c.drawCircle(x, y, r, line)
    }

    /** Faccina: [mood] 0 tranquillo, 1 contento, 2 nei guai, 3 fuori. */
    fun avatar(c: Canvas, who: Int, x: Float, y: Float, r: Float, mood: Int) {
        val skins = intArrayOf(0xFF8FE3CF.toInt(), 0xFFFFA8C5.toInt(), 0xFFFFD166.toInt(), 0xFF9DB4FF.toInt(), 0xFFC6F27A.toInt())
        val skin = if (mood == 3) Color.GRAY else skins[(who - 1).coerceAtLeast(0) % 5]
        fill.color = Color.WHITE
        fill.shader = RadialGradient(x - r * .3f, y - r * .4f, r * 1.4f, lighter(skin, .45f), skin, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
        stroke(c, INK, 2.5f)
        c.drawCircle(x, y, r, line)
        stroke(c, INK, r * .1f)
        for (d in intArrayOf(-1, 1)) {
            val ex = x + d * r * .36f
            val ey = y - r * .15f
            if (mood == 3) {
                c.drawLine(ex - r * .14f, ey - r * .14f, ex + r * .14f, ey + r * .14f, line)
                c.drawLine(ex - r * .14f, ey + r * .14f, ex + r * .14f, ey - r * .14f, line)
            } else {
                dot(c, ex, ey, r * .2f, Color.WHITE, r * .07f)
                dot(c, ex, ey + r * .03f, r * .09f, INK)
            }
        }
        stroke(c, INK, r * .11f)
        val mouth = RectF(x - r * .4f, y, x + r * .4f, y + r * .55f)
        when (mood) {
            1 -> c.drawArc(mouth, 20f, 140f, false, line)
            2 -> { mouth.offset(0f, r * .32f); c.drawArc(mouth, 200f, 140f, false, line) }
            else -> c.drawLine(x - r * .25f, y + r * .42f, x + r * .25f, y + r * .42f, line)
        }
    }

    // ---- icone ----

    fun icon(c: Canvas, kind: String, x: Float, y: Float, s: Float, color: Int) {
        fill.color = color
        stroke(c, color, s * .2f)
        when (kind) {
            "cards" -> {
                c.save(); c.rotate(-14f, x, y)
                box(c, RectF(x - s * .75f, y - s * .7f, x + s * .2f, y + s * .7f), s * .18f, alpha(color, 150))
                c.restore()
                c.save(); c.rotate(10f, x, y)
                box(c, RectF(x - s * .25f, y - s * .7f, x + s * .7f, y + s * .7f), s * .18f, color)
                c.restore()
            }
            "bolt" -> {
                val p = Path()
                p.moveTo(x + s * .2f, y - s); p.lineTo(x - s * .6f, y + s * .15f); p.lineTo(x - s * .05f, y + s * .15f)
                p.lineTo(x - s * .25f, y + s); p.lineTo(x + s * .6f, y - s * .25f); p.lineTo(x + s * .05f, y - s * .25f); p.close()
                c.drawPath(p, fill)
            }
            "gear" -> {
                val p = Path()
                star(p, x, y, s, s * .78f, 8)
                c.drawPath(p, fill)
                dot(c, x, y, s * .36f, 0x88000000.toInt())
            }
            "back" -> { c.drawLine(x + s * .35f, y - s * .7f, x - s * .35f, y, line); c.drawLine(x - s * .35f, y, x + s * .35f, y + s * .7f, line) }
            "next" -> { c.drawLine(x - s * .35f, y - s * .7f, x + s * .35f, y, line); c.drawLine(x + s * .35f, y, x - s * .35f, y + s * .7f, line) }
            "menu" -> for (i in -1..1) c.drawLine(x - s * .8f, y + i * s * .6f, x + s * .8f, y + i * s * .6f, line)
            "people" -> {
                dot(c, x, y - s * .4f, s * .38f, color)
                val b = RectF(x - s * .7f, y + s * .1f, x + s * .7f, y + s * 1.2f)
                c.drawArc(b, 180f, 180f, true, fill)
            }
            "bars" -> {
                box(c, RectF(x - s * .8f, y + s * .1f, x - s * .35f, y + s * .8f), 2f, color)
                box(c, RectF(x - s * .22f, y - s * .35f, x + s * .23f, y + s * .8f), 2f, color)
                box(c, RectF(x + s * .35f, y - s * .8f, x + s * .8f, y + s * .8f), 2f, color)
            }
            "check" -> { c.drawLine(x - s * .7f, y, x - s * .15f, y + s * .55f, line); c.drawLine(x - s * .15f, y + s * .55f, x + s * .75f, y - s * .5f, line) }
            "plus" -> { c.drawLine(x - s * .6f, y, x + s * .6f, y, line); c.drawLine(x, y - s * .6f, x, y + s * .6f, line) }
            "minus" -> c.drawLine(x - s * .6f, y, x + s * .6f, y, line)
        }
    }

    fun trophy(c: Canvas, x: Float, y: Float, s: Float) {
        val g1 = 0xFFFFE27A.toInt()
        val g2 = 0xFFE08A00.toInt()
        val edge = 0xFF9A5200.toInt()
        // Alloro.
        fill.color = 0xFFE9B63A.toInt()
        for (side in intArrayOf(-1, 1)) for (i in 0..6) {
            val ang = Math.toRadians(112.0 + i * 20.0)
            val px = x + side * (s * .78f * cos(ang)).toFloat()
            val py = y + s * .12f + (s * .78f * sin(ang)).toFloat()
            c.save()
            c.rotate((side * (112f + i * 20f + 90f)), px, py)
            c.drawOval(RectF(px - s * .1f, py - s * .035f, px + s * .1f, py + s * .035f), fill)
            c.restore()
        }
        stroke(c, 0xFFE9A21B.toInt(), s * .06f)
        c.drawArc(RectF(x - s * .56f, y - s * .32f, x - s * .22f, y + s * .12f), 90f, 180f, false, line)
        c.drawArc(RectF(x + s * .22f, y - s * .32f, x + s * .56f, y + s * .12f), -90f, 180f, false, line)
        gbox(c, RectF(x - s * .34f, y + s * .62f, x + s * .34f, y + s * .78f), s * .04f, g1, g2, s * .02f, edge)
        gbox(c, RectF(x - s * .2f, y + s * .5f, x + s * .2f, y + s * .64f), s * .03f, g1, g2, s * .02f, edge)
        gbox(c, RectF(x - s * .07f, y + s * .25f, x + s * .07f, y + s * .52f), s * .02f, g1, g2, s * .02f, edge)
        val bowl = Path().apply {
            moveTo(x - s * .4f, y - s * .45f); lineTo(x + s * .4f, y - s * .45f)
            cubicTo(x + s * .4f, y + s * .1f, x + s * .2f, y + s * .3f, x, y + s * .3f)
            cubicTo(x - s * .2f, y + s * .3f, x - s * .4f, y + s * .1f, x - s * .4f, y - s * .45f); close()
        }
        fill.color = Color.WHITE
        fill.shader = LinearGradient(x, y - s * .45f, x, y + s * .3f, g1, g2, Shader.TileMode.CLAMP)
        c.drawPath(bowl, fill)
        fill.shader = null
        stroke(c, edge, s * .02f)
        c.drawPath(bowl, line)
        burst(c, x, y - s * .1f, s * .17f, s * .08f, 5, Color.WHITE, 0xFFFFE9A0.toInt())
    }
}
