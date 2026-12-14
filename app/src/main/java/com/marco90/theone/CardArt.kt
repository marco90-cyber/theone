package com.marco90.theone

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

val INK = Color.parseColor("#1D1433")
val SUITS = intArrayOf(
    Color.parseColor("#FF5A5F"), Color.parseColor("#FFB81F"),
    Color.parseColor("#22B573"), Color.parseColor("#2F8FFF"),
)
val SUIT_NAMES = arrayOf("ROSSO", "GIALLO", "VERDE", "BLU")

/** Carte disegnate a mano libera: ogni colore ha anche la sua forma. */
object CardArt {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val font = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    /** Testo centrato con il bordo da fumetto. */
    fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, outline: Int = INK, weight: Float = 0.18f) {
        font.textSize = size
        val base = y - (font.ascent() + font.descent()) / 2
        if (weight > 0) {
            font.style = Paint.Style.STROKE
            font.strokeJoin = Paint.Join.ROUND
            font.strokeWidth = size * weight
            font.color = outline
            c.drawText(s, x, base, font)
        }
        font.style = Paint.Style.FILL
        font.color = color
        c.drawText(s, x, base, font)
    }

    fun box(c: Canvas, r: RectF, radius: Float, color: Int, stroke: Float = 3f) {
        fill.color = color
        c.drawRoundRect(r, radius, radius, fill)
        if (stroke > 0) {
            line.color = INK
            line.strokeWidth = stroke
            c.drawRoundRect(r, radius, radius, line)
        }
    }

    fun dot(c: Canvas, x: Float, y: Float, radius: Float, color: Int, stroke: Float = 0f) {
        fill.color = color
        c.drawCircle(x, y, radius, fill)
        if (stroke > 0) {
            line.color = INK
            line.strokeWidth = stroke
            c.drawCircle(x, y, radius, line)
        }
    }

    fun shape(c: Canvas, suit: Int, x: Float, y: Float, s: Float, color: Int) {
        val p = Path()
        when (suit) {
            0 -> { // cuore
                p.moveTo(x, y + s)
                p.cubicTo(x - s * 1.6f, y, x - s * .8f, y - s * 1.3f, x, y - s * .4f)
                p.cubicTo(x + s * .8f, y - s * 1.3f, x + s * 1.6f, y, x, y + s)
            }
            1 -> star(p, x, y, s * 1.2f, s * .55f, 5)
            2 -> { // triangolo
                p.moveTo(x, y - s); p.lineTo(x + s * 1.1f, y + s * .85f); p.lineTo(x - s * 1.1f, y + s * .85f)
            }
            else -> { // rombo
                p.moveTo(x, y - s * 1.2f); p.lineTo(x + s * .9f, y); p.lineTo(x, y + s * 1.2f); p.lineTo(x - s * .9f, y)
            }
        }
        p.close()
        fill.color = color
        c.drawPath(p, fill)
    }

    private fun star(p: Path, x: Float, y: Float, outer: Float, inner: Float, points: Int) {
        for (i in 0 until points * 2) {
            val a = Math.PI * i / points - Math.PI / 2
            val r = if (i % 2 == 0) outer else inner
            val px = x + (r * cos(a)).toFloat()
            val py = y + (r * sin(a)).toFloat()
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
    }

    fun back(c: Canvas, r: RectF) {
        val w = r.width()
        box(c, r, w * .14f, Color.WHITE, w * .04f)
        val inner = RectF(r).apply { inset(w * .08f, w * .08f) }
        box(c, inner, w * .09f, Color.parseColor("#6C47D9"), 0f)
        val p = Path()
        star(p, r.centerX(), r.centerY(), w * .38f, w * .24f, 10)
        p.close()
        fill.color = Color.parseColor("#FFC93C")
        c.drawPath(p, fill)
        text(c, "1", r.centerX(), r.centerY(), w * .42f, Color.WHITE)
    }

    fun face(c: Canvas, card: Card, r: RectF) {
        val w = r.width()
        val h = r.height()
        val main = if (card.isWild) Color.parseColor("#33264F") else SUITS[card.color]
        box(c, r, w * .14f, Color.WHITE, w * .04f)
        val inner = RectF(r).apply { inset(w * .08f, w * .08f) }
        box(c, inner, w * .09f, main, 0f)
        if (card.isWild) for (i in 0..3) {
            // Quattro angoli colorati: è un jolly.
            val x = if (i % 2 == 0) inner.left + w * .13f else inner.right - w * .13f
            val y = if (i < 2) inner.top + w * .13f else inner.bottom - w * .13f
            if (i > 0) shape(c, i, x, y, w * .07f, SUITS[i])
        }
        val cx = r.centerX()
        val cy = r.centerY()
        dot(c, cx, cy, w * .33f, Color.WHITE, w * .03f)
        val ink = if (card.isWild) INK else main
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
                if (card.number == 6 || card.number == 9) box(c, RectF(cx - w * .12f, cy + w * .21f, cx + w * .12f, cy + w * .25f), 2f, INK, 0f)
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
                text(c, "?", cx, cy, w * .36f, Color.WHITE)
                caption = "ROULETTE"
            }
            else -> {
                text(c, small, cx, cy, w * if (card.kind.draw >= 10) .34f else .42f, ink, weight = if (card.isWild) 0f else .1f)
                if (card.kind == Kind.REVERSE4) caption = "GIRA"
            }
        }
        if (caption.isNotEmpty()) text(c, caption, cx, cy + h * .29f, w * .14f, Color.WHITE)
        val tx = r.left + w * .2f
        val ty = r.top + w * .24f
        text(c, small, tx, ty, w * if (small.length > 2) .17f else .23f, Color.WHITE)
        if (!card.isWild) shape(c, card.color, tx, ty + w * .24f, w * .07f, Color.WHITE)
    }

    private fun ban(c: Canvas, x: Float, y: Float, r: Float, color: Int, stroke: Float) {
        line.color = color
        line.strokeWidth = stroke
        c.drawCircle(x, y, r, line)
        c.drawLine(x - r * .7f, y + r * .7f, x + r * .7f, y - r * .7f, line)
    }

    fun arrows(c: Canvas, x: Float, y: Float, s: Float, color: Int, stroke: Float) {
        line.color = color
        line.strokeWidth = stroke
        for (d in intArrayOf(1, -1)) {
            val yy = y - d * s * .45f
            c.drawLine(x - d * s, yy, x + d * s, yy, line)
            c.drawLine(x + d * s, yy, x + d * s * .45f, yy - s * .4f, line)
            c.drawLine(x + d * s, yy, x + d * s * .45f, yy + s * .4f, line)
        }
    }

    private fun wheel(c: Canvas, x: Float, y: Float, r: Float) {
        val oval = RectF(x - r, y - r, x + r, y + r)
        for (i in 0..3) {
            fill.color = SUITS[i]
            c.drawArc(oval, i * 90f, 90f, true, fill)
        }
        line.color = INK
        line.strokeWidth = r * .12f
        c.drawCircle(x, y, r, line)
    }

    /** Faccina dell'avversario: [mood] 0 tranquillo, 1 contento (poche carte), 2 nei guai, 3 fuori. */
    fun avatar(c: Canvas, who: Int, x: Float, y: Float, r: Float, mood: Int) {
        val skins = intArrayOf(0xFF8FE3CF.toInt(), 0xFFFFA8C5.toInt(), 0xFFFFD166.toInt(), 0xFF9DB4FF.toInt(), 0xFFC6F27A.toInt())
        dot(c, x, y, r, if (mood == 3) Color.GRAY else skins[(who - 1) % 5], 3f)
        line.color = INK
        line.strokeWidth = r * .1f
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
        line.color = INK
        line.strokeWidth = r * .11f
        val mouth = RectF(x - r * .4f, y, x + r * .4f, y + r * .55f)
        when (mood) {
            1 -> c.drawArc(mouth, 20f, 140f, false, line)
            2 -> { mouth.offset(0f, r * .32f); c.drawArc(mouth, 200f, 140f, false, line) }
            else -> c.drawLine(x - r * .25f, y + r * .42f, x + r * .25f, y + r * .42f, line)
        }
    }
}
