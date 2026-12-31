package com.marco90.theone

import android.graphics.Bitmap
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
val CLASSIC = intArrayOf(0xFFE8281E.toInt(), 0xFFF5D800.toInt(), 0xFF2EA52E.toInt(), 0xFF1F5FD0.toInt())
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
    val BACK_NAMES = arrayOf("Rosso", "Blu", "Verde", "Viola", "Oro", "Notte", "Fuoco", "Arcobaleno")

    /** Forme agli angoli per distinguere i colori anche senza vederli bene. */
    var marks = false

    /** Pixel per unità: se è zero le carte si disegnano sempre da capo. */
    var density = 0f
        set(v) { if (v != field) { field = v; cache.clear() } }

    // Le carte costano tanto da disegnare: ognuna si prepara una volta e poi si riusa.
    private val cache = object : LinkedHashMap<Int, Bitmap>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>) = size > 60
    }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private const val PAD = .1f

    private inline fun cached(c: Canvas, key: Int, r: RectF, base: Float, draw: (Canvas, RectF) -> Unit) {
        val b = cache[key] ?: run {
            val s = base * density
            val pad = s * PAD
            val bmp = Bitmap.createBitmap((s + 2 * pad).toInt() + 1, (s * 1.5f + 2 * pad).toInt() + 1, Bitmap.Config.ARGB_8888)
            draw(Canvas(bmp), RectF(pad, pad, pad + s, pad + s * 1.5f))
            cache[key] = bmp
            bmp
        }
        val k = r.width() / (base * density)
        val pad = r.width() * PAD
        c.drawBitmap(b, null, RectF(r.left - pad, r.top - pad, r.left - pad + b.width * k, r.top - pad + b.height * k), soft)
    }
    private val BACKS = arrayOf(
        intArrayOf(0xFFF0505A.toInt(), 0xFF8A1830.toInt()), intArrayOf(0xFF4A9BE8.toInt(), 0xFF1B3F86.toInt()),
        intArrayOf(0xFF2FCB86.toInt(), 0xFF0F6B49.toInt()), intArrayOf(0xFF9B6BFF.toInt(), 0xFF4A2A9E.toInt()),
        intArrayOf(0xFFFFE27A.toInt(), 0xFFB06A00.toInt()), intArrayOf(0xFF34489C.toInt(), 0xFF070B26.toInt()),
        intArrayOf(0xFFFFB52E.toInt(), 0xFFB3130B.toInt()), intArrayOf(0xFF8A5BFF.toInt(), 0xFF20B0C8.toInt()),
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

    /** Dorso nero con ovale pieno del colore scelto e scritta The One dorata. */
    fun back(c: Canvas, r: RectF, shadow: Boolean = true) {
        val small = r.width() < 44f
        if (density <= 0f || r.width() > 100f) return drawBack(c, r, shadow, small)
        val key = 100000 + backStyle * 4 + (if (shadow) 2 else 0) + (if (small) 1 else 0)
        cached(c, key, r, if (small) 34f else 80f) { cv, q -> drawBack(cv, q, shadow, small) }
    }

    /** Disegni dentro l'ovale dei dorsi speciali. */
    private fun backPattern(c: Canvas, oval: RectF, w: Float) {
        if (backStyle < 4) return
        val cx = oval.centerX()
        val cy = oval.centerY()
        c.save()
        c.clipPath(Path().apply { addRoundRect(oval, oval.width() / 2f, oval.width() / 2f, Path.Direction.CW) })
        when (backStyle) {
            4 -> { // raggi d'oro
                fill.color = 0x40FFFFFF
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val b = Math.toRadians(i * 30.0 + 13)
                    c.drawPath(Path().apply { moveTo(cx, cy); lineTo(cx + (w * cos(a)).toFloat(), cy + (w * sin(a)).toFloat()); lineTo(cx + (w * cos(b)).toFloat(), cy + (w * sin(b)).toFloat()); close() }, fill)
                }
            }
            5 -> { // cielo stellato con luna
                for (i in 0 until 22) dot(c, oval.left + oval.width() * ((i * .618f) % 1f), oval.top + oval.height() * ((i * .377f + .05f) % 1f), w * (if (i % 4 == 0) .017f else .009f), 0xDDFFFFFF.toInt())
                dot(c, cx + w * .13f, cy - w * .36f, w * .085f, 0xFFFFF0B8.toInt())
                dot(c, cx + w * .165f, cy - w * .385f, w * .075f, 0xFF27377D.toInt())
            }
            6 -> for ((n, col) in listOf(0xAAFF5A1E.toInt(), 0xBBFF8A1E.toInt(), 0xCCFFD23C.toInt()).withIndex()) { // fiamme
                fill.color = col
                val top = cy + w * (.06f + n * .14f)
                c.drawPath(Path().apply {
                    moveTo(oval.left, oval.bottom)
                    for (i in 0..4) {
                        val x = oval.left + oval.width() * i / 4f
                        lineTo(x, top + w * .2f)
                        if (i < 4) quadTo(x + oval.width() * .02f, top - w * (.1f + (i % 2) * .12f), x + oval.width() * .2f, top - w * (.16f + (i + n) % 2 * .14f))
                    }
                    lineTo(oval.right, oval.bottom); close()
                }, fill)
            }
            else -> { // arcobaleno
                val cols = intArrayOf(0xFFE8281E.toInt(), 0xFFFF8A1E.toInt(), 0xFFF5D800.toInt(), 0xFF2EA52E.toInt(), 0xFF1F8FE0.toInt(), 0xFF7A3FD0.toInt())
                c.rotate(-24f, cx, cy)
                val s = w * .24f
                for (i in cols.indices) { fill.color = cols[i]; c.drawRect(cx - w, cy + (i - 3) * s, cx + w, cy + (i - 2) * s + 1f, fill) }
            }
        }
        c.restore()
    }

    private fun drawBack(c: Canvas, r: RectF, shadow: Boolean, small: Boolean) {
        val w = r.width()
        val h = r.height()
        val rad = w * .15f
        if (shadow) softShadow(c, r, rad)
        box(c, r, rad, Color.WHITE, w * .03f)
        val inner = RectF(r).apply { inset(w * .06f, w * .06f) }
        gbox(c, inner, w * .1f, 0xFF25252B.toInt(), 0xFF030304.toInt())
        c.save()
        c.clipPath(Path().apply { addRoundRect(inner, w * .1f, w * .1f, Path.Direction.CW) })
        fill.color = 0x14FFFFFF
        c.drawPath(Path().apply { moveTo(inner.left, inner.top); lineTo(inner.right, inner.top); lineTo(inner.left, inner.top + h * .38f); close() }, fill)
        c.restore()
        val cx = r.centerX()
        val cy = r.centerY()
        val oval = RectF(cx - w * .41f, cy - h * .38f, cx + w * .41f, cy + h * .38f)
        gbox(c, oval, oval.width() / 2f, lighter(BACKS[backStyle][0], .1f), BACKS[backStyle][1])
        backPattern(c, oval, w)
        stroke(c, 0x55FFFFFF, w * .02f)
        c.drawOval(RectF(oval).apply { inset(w * .03f, w * .03f) }, line)
        if (!small) {
            val gold = 0xFFFFD23C.toInt()
            text(c, "The", cx, cy - w * .14f, w * .2f, gold, 0xFF3A1200.toInt(), .24f, shader = gold(cy - w * .14f, w * .2f))
            text(c, "One", cx, cy + w * .1f, w * .3f, gold, 0xFF3A1200.toInt(), .24f, shader = gold(cy + w * .1f, w * .3f))
        } else text(c, "1", cx, cy, w * .36f, 0xFFFFE27A.toInt(), INK, .2f)
    }

    private val WHITE_INK = Color.WHITE

    private fun symbol(c: Canvas, card: Card, cx: Float, cy: Float, w: Float) {
        when (card.kind) {
            Kind.NUMBER -> bigText(c, card.number.toString(), cx, cy, w * .62f)
            Kind.SKIP -> ban(c, cx, cy, w * .24f, w * .09f)
            Kind.SKIP_ALL -> { ban(c, cx - w * .1f, cy - w * .08f, w * .17f, w * .07f); ban(c, cx + w * .1f, cy + w * .1f, w * .17f, w * .07f) }
            Kind.REVERSE -> arrows(c, cx, cy, w * .24f, w * .085f)
            Kind.DISCARD_ALL -> {
                for (i in -1..1) {
                    c.save(); c.rotate(i * 20f, cx, cy + w * .3f)
                    box(c, RectF(cx - w * .12f, cy - w * .22f, cx + w * .12f, cy + w * .14f), w * .035f, Color.WHITE, w * .03f)
                    c.restore()
                }
            }
            Kind.WILD -> wheel(c, cx, cy, w * .3f)
            Kind.ROULETTE -> { wheel(c, cx, cy, w * .3f); bigText(c, "?", cx, cy, w * .4f) }
            else -> {
                if (card.isWild) wheel(c, cx, cy, w * .3f)
                bigText(c, "+${card.kind.draw}", cx, cy, if (card.kind.draw >= 10) w * .32f else w * .4f)
            }
        }
    }

    private fun bigText(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        text(c, s, x + size * .04f, y + size * .05f, size, 0x66000000, 0x66000000, .16f)
        text(c, s, x, y, size, Color.WHITE, INK, .16f)
    }

    private fun index(c: Canvas, card: Card, x: Float, y: Float, w: Float) {
        when (card.kind) {
            Kind.NUMBER -> text(c, card.number.toString(), x, y, w * .26f, Color.WHITE, INK, .18f)
            Kind.SKIP -> ban(c, x, y, w * .09f, w * .035f)
            Kind.SKIP_ALL -> ban(c, x, y, w * .09f, w * .035f)
            Kind.REVERSE -> arrows(c, x, y, w * .1f, w * .035f)
            Kind.DISCARD_ALL -> box(c, RectF(x - w * .06f, y - w * .09f, x + w * .06f, y + w * .09f), w * .02f, Color.WHITE, w * .02f)
            Kind.WILD, Kind.ROULETTE -> wheel(c, x, y, w * .09f)
            else -> text(c, "+${card.kind.draw}", x, y, w * if (card.kind.draw >= 10) .17f else .2f, Color.WHITE, INK, .18f)
        }
    }

    fun face(c: Canvas, card: Card, r: RectF, shadow: Boolean = true) {
        if (density <= 0f || r.width() > 100f) return drawFace(c, card, r, shadow)
        val key = ((card.color + 1) * 20 + card.kind.ordinal) * 48 + (card.number + 1) * 4 + (if (shadow) 2 else 0) + (if (marks) 1 else 0)
        cached(c, key, r, 88f) { cv, q -> drawFace(cv, card, q, shadow) }
    }

    private fun drawFace(c: Canvas, card: Card, r: RectF, shadow: Boolean) {
        val w = r.width()
        val h = r.height()
        val rad = w * .15f
        if (shadow) softShadow(c, r, rad)
        val main = if (card.isWild) 0xFF2A2540.toInt() else CLASSIC[card.color]
        box(c, r, rad, Color.WHITE, w * .03f)
        val inner = RectF(r).apply { inset(w * .06f, w * .06f) }
        gbox(c, inner, w * .1f, 0xFF1C1C20.toInt(), 0xFF050507.toInt())
        c.save()
        c.clipPath(Path().apply { addRoundRect(inner, w * .1f, w * .1f, Path.Direction.CW) })
        fill.color = 0x16FFFFFF
        c.drawPath(Path().apply {
            moveTo(inner.left, inner.top); lineTo(inner.right, inner.top); lineTo(inner.left, inner.top + h * .4f); close()
        }, fill)
        c.restore()
        val cx = r.centerX()
        val cy = r.centerY()
        // Ovale pieno del colore (palette scura): anello dritto, mio.
        val oval = RectF(inner.left + w * .1f, inner.top + h * .1f, inner.right - w * .1f, inner.bottom - h * .1f)
        if (!card.isWild) {
            gbox(c, oval, oval.width() / 2f, lighter(main, .12f), darker(main, .12f))
            stroke(c, 0x66FFFFFF, w * .02f)
            c.drawOval(RectF(oval).apply { inset(w * .03f, w * .03f) }, line)
        }
        if (marks && !card.isWild) for (turn in 0..1) {
            c.save()
            c.rotate(turn * 180f, cx, cy)
            shape(c, card.color, r.right - w * .19f, r.top + w * .19f, w * .075f, lighter(main, .25f))
            c.restore()
        }
        symbol(c, card, cx, cy, w)
        index(c, card, r.left + w * .2f, r.top + w * .21f, w)
        c.save()
        c.rotate(180f, cx, cy)
        index(c, card, r.left + w * .2f, r.top + w * .21f, w)
        c.restore()
    }

    private fun ban(c: Canvas, x: Float, y: Float, r: Float, strokeW: Float) {
        for (pass in 0..1) {
            stroke(c, if (pass == 0) INK else Color.WHITE, if (pass == 0) strokeW * 1.7f else strokeW)
            c.drawCircle(x, y, r, line)
            c.drawLine(x - r * .7f, y + r * .7f, x + r * .7f, y - r * .7f, line)
        }
    }

    private fun arrows(c: Canvas, x: Float, y: Float, s: Float, strokeW: Float) {
        for (pass in 0..1) {
            stroke(c, if (pass == 0) INK else Color.WHITE, if (pass == 0) strokeW * 1.7f else strokeW)
            for (d in intArrayOf(1, -1)) {
                val yy = y - d * s * .45f
                c.drawLine(x - d * s, yy, x + d * s, yy, line)
                c.drawLine(x + d * s, yy, x + d * s * .45f, yy - s * .4f, line)
                c.drawLine(x + d * s, yy, x + d * s * .45f, yy + s * .4f, line)
            }
        }
    }

    private fun wheel(c: Canvas, x: Float, y: Float, r: Float) {
        val oval = RectF(x - r, y - r, x + r, y + r)
        for (i in 0..3) { fill.color = CLASSIC[i]; c.drawArc(oval, i * 90f - 90f, 90f, true, fill) }
        stroke(c, Color.WHITE, r * .16f)
        c.drawCircle(x, y, r, line)
        stroke(c, INK, r * .07f)
        c.drawCircle(x, y, r + r * .1f, line)
    }

    private class Look(
        val female: Boolean, val skin: Int, val hair: Int, val style: Int, val acc: Int, val bg: Int, val shirt: Int, val iris: Int = 0xFF3B2A20.toInt(),
    )

    private fun k(v: Long) = v.toInt()
    private val LOOKS = listOf(
        Look(false, k(0xFFEFBE98), k(0xFF2B2B33), 0, 5, k(0xFFFF7A59), k(0xFF1D8FE0)), // 0 tu: occhiali da sole
        Look(false, k(0xFFF3C7A0), k(0xFF3A2A20), 0, 8, k(0xFF2FB5A0), k(0xFF2E5BA8)), // 1 cuffie
        Look(true, k(0xFF8D5A3C), k(0xFF141414), 2, 1, k(0xFF9B5BD6), k(0xFFF2B33D)), // 2 occhiali, capelli lunghi
        Look(true, k(0xFFE0A87C), k(0xFFB5601D), 3, 2, k(0xFFE8913A), k(0xFFD94F5C), k(0xFF2F6B3A)), // 3 chignon, orecchini
        Look(true, k(0xFFFAD8BC), k(0xFFE5BF63), 4, 0, k(0xFF3F8EE8), k(0xFF3C8F68), k(0xFF3A78C8)), // 4 caschetto biondo
        Look(false, k(0xFFB87A52), k(0xFF6D3A9C), 1, 4, k(0xFF59B84A), k(0xFF5A5FCC)), // 5 ciuffi e bandana
        Look(false, k(0xFFFAD8BC), k(0xFF8A4B1E), 0, 3, k(0xFF3FA7D6), k(0xFFE24B4B), k(0xFF2F6B3A)), // 6 cappellino
        Look(true, k(0xFFF3C7A0), k(0xFF6B3E1E), 7, 6, k(0xFFE05C8A), k(0xFF5A5FCC)), // 7 mossi con fiocco
        Look(false, k(0xFF8D5A3C), k(0xFF141414), 8, 0, k(0xFF8A6BD6), k(0xFF3C8F68)), // 8 barba
        Look(false, k(0xFFF6D3B5), k(0xFFC4541A), 0, 7, k(0xFFF2B33D), k(0xFF2E5BA8), k(0xFF2F6B3A)), // 9 rosso con lentiggini
    )

    fun isFemale(look: Int) = LOOKS[look.coerceIn(0, LOOKS.size - 1)].female
    val looksCount get() = LOOKS.size

    /** Volto cartoon: [mood] 0 tranquillo, 1 contento, 2 nei guai, 3 fuori. */
    fun avatar(c: Canvas, look: Int, x: Float, y: Float, r: Float, mood: Int) {
        val l = LOOKS[look.coerceIn(0, LOOKS.size - 1)]
        val gray = mood == 3
        fun tone(col: Int) = if (gray) mix(col, Color.GRAY, .8f) else col
        val skin = tone(l.skin)
        val hair = tone(l.hair)
        c.save()
        c.clipPath(Path().apply { addCircle(x, y, r, Path.Direction.CW) })
        fill.color = Color.WHITE
        fill.shader = LinearGradient(x, y - r, x, y + r, lighter(tone(l.bg), .25f), darker(tone(l.bg), .1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
        // Spalle e maglietta.
        fill.color = tone(l.shirt)
        c.drawOval(RectF(x - r * .92f, y + r * .5f, x + r * .92f, y + r * 1.6f), fill)
        // Capelli dietro.
        fill.color = hair
        when (l.style) {
            2, 7 -> c.drawRoundRect(RectF(x - r * .68f, y - r * .68f, x + r * .68f, y + r * .98f), r * .36f, r * .36f, fill)
            4 -> c.drawRoundRect(RectF(x - r * .64f, y - r * .64f, x + r * .64f, y + r * .48f), r * .3f, r * .3f, fill)
        }
        // Collo e colletto.
        fill.color = darker(skin, .14f)
        c.drawRect(x - r * .2f, y + r * .22f, x + r * .2f, y + r * .7f, fill)
        fill.color = skin
        c.drawPath(Path().apply { moveTo(x - r * .24f, y + r * .58f); lineTo(x, y + r * .84f); lineTo(x + r * .24f, y + r * .58f); close() }, fill)
        // Orecchie.
        for (d in intArrayOf(-1, 1)) c.drawOval(RectF(x + d * r * .5f - r * .09f, y - r * .12f, x + d * r * .5f + r * .09f, y + r * .14f), fill)
        // Testa con ombra morbida.
        val head = RectF(x - r * .5f, y - r * .64f, x + r * .5f, y + r * .52f)
        fill.color = Color.WHITE
        fill.shader = RadialGradient(x - r * .15f, y - r * .25f, r * .85f, lighter(skin, .12f), darker(skin, .1f), Shader.TileMode.CLAMP)
        c.drawOval(head, fill)
        fill.shader = null
        // Capelli davanti.
        fill.color = hair
        when (l.style) {
            0, 8 -> {
                c.drawArc(RectF(x - r * .56f, y - r * .76f, x + r * .56f, y + r * .0f), 180f, 180f, true, fill)
                c.drawPath(Path().apply { moveTo(x - r * .52f, y - r * .22f); quadTo(x - r * .05f, y - r * .5f, x + r * .52f, y - r * .24f); lineTo(x + r * .52f, y - r * .4f); lineTo(x - r * .52f, y - r * .4f); close() }, fill)
            }
            1 -> for (i in -2..2) c.drawPath(Path().apply { moveTo(x + i * r * .2f - r * .13f, y - r * .46f); lineTo(x + i * r * .2f, y - r * .92f); lineTo(x + i * r * .2f + r * .13f, y - r * .46f); close() }, fill)
            2, 7 -> {
                c.drawArc(RectF(x - r * .58f, y - r * .78f, x + r * .58f, y + r * .0f), 180f, 180f, true, fill)
                c.drawPath(Path().apply { moveTo(x, y - r * .66f); quadTo(x - r * .42f, y - r * .38f, x - r * .52f, y + r * .1f); lineTo(x - r * .46f, y - r * .5f); close() }, fill)
                c.drawPath(Path().apply { moveTo(x, y - r * .66f); quadTo(x + r * .42f, y - r * .38f, x + r * .52f, y + r * .1f); lineTo(x + r * .46f, y - r * .5f); close() }, fill)
                if (l.style == 7) { dot(c, x - r * .64f, y + r * .72f, r * .17f, hair); dot(c, x + r * .64f, y + r * .72f, r * .17f, hair) }
            }
            3 -> {
                c.drawArc(RectF(x - r * .56f, y - r * .76f, x + r * .56f, y + r * .0f), 180f, 180f, true, fill)
                dot(c, x, y - r * .86f, r * .22f, hair)
            }
            4 -> {
                c.drawArc(RectF(x - r * .56f, y - r * .76f, x + r * .56f, y + r * .0f), 180f, 180f, true, fill)
                c.drawRoundRect(RectF(x - r * .52f, y - r * .5f, x + r * .52f, y - r * .26f), r * .1f, r * .1f, fill)
            }
            else -> {}
        }
        // Riflesso sui capelli.
        fill.color = 0x30FFFFFF
        c.drawArc(RectF(x - r * .36f, y - r * .7f, x + r * .1f, y - r * .42f), 190f, 120f, false, fill)
        // Occhi.
        stroke(c, INK, r * .06f)
        for (d in intArrayOf(-1, 1)) {
            val ex = x + d * r * .22f
            val ey = y - r * .04f
            if (gray) {
                c.drawLine(ex - r * .08f, ey - r * .08f, ex + r * .08f, ey + r * .08f, line)
                c.drawLine(ex - r * .08f, ey + r * .08f, ex + r * .08f, ey - r * .08f, line)
            } else {
                fill.color = Color.WHITE
                c.drawOval(RectF(ex - r * .11f, ey - r * .13f, ex + r * .11f, ey + r * .13f), fill)
                dot(c, ex, ey + r * .01f, r * .08f, l.iris)
                dot(c, ex, ey + r * .01f, r * .045f, INK)
                dot(c, ex - r * .03f, ey - r * .04f, r * .025f, Color.WHITE)
                if (l.female) {
                    c.drawLine(ex + d * r * .1f, ey - r * .1f, ex + d * r * .17f, ey - r * .17f, line)
                    c.drawLine(ex + d * r * .05f, ey - r * .13f, ex + d * r * .1f, ey - r * .21f, line)
                }
                // Sopracciglia.
                stroke(c, hair, r * .075f)
                val tilt = if (mood == 2) -d * r * .07f else 0f
                c.drawLine(ex - r * .12f, ey - r * .22f - tilt, ex + r * .12f, ey - r * .24f + tilt, line)
                stroke(c, INK, r * .06f)
                fill.color = 0x44FF5A6E
                c.drawCircle(x + d * r * .36f, y + r * .18f, r * .09f, fill)
            }
        }
        // Naso.
        stroke(c, darker(skin, .22f), r * .05f)
        c.drawLine(x - r * .01f, y + r * .0f, x - r * .05f, y + r * .15f, line)
        c.drawLine(x - r * .05f, y + r * .15f, x + r * .04f, y + r * .16f, line)
        // Barba.
        if (l.style == 8) {
            fill.color = hair
            c.drawArc(RectF(x - r * .5f, y - r * .08f, x + r * .5f, y + r * .54f), 0f, 180f, true, fill)
        }
        accessory(c, l.acc, x, y, r)
        val mouthColor = if (l.style == 8) Color.WHITE else if (l.female) 0xFFC2334D.toInt() else INK
        stroke(c, mouthColor, r * .07f)
        val mouth = RectF(x - r * .17f, y + r * .12f, x + r * .17f, y + r * .34f)
        when (mood) {
            1 -> { fill.color = 0xFF7A1F1F.toInt(); c.drawArc(RectF(x - r * .2f, y + r * .1f, x + r * .2f, y + r * .38f), 0f, 180f, true, fill) }
            2 -> { mouth.offset(0f, r * .12f); c.drawArc(mouth, 200f, 140f, false, line) }
            3 -> c.drawLine(x - r * .12f, y + r * .26f, x + r * .12f, y + r * .26f, line)
            else -> c.drawArc(mouth, 20f, 140f, false, line)
        }
        c.restore()
    }

    private fun accessory(c: Canvas, acc: Int, x: Float, y: Float, r: Float) {
        when (acc) {
            1 -> { // occhiali tondi
                stroke(c, 0xFF22232B.toInt(), r * .06f)
                for (d in intArrayOf(-1, 1)) c.drawCircle(x + d * r * .22f, y - r * .04f, r * .17f, line)
                c.drawLine(x - r * .05f, y - r * .05f, x + r * .05f, y - r * .05f, line)
            }
            2 -> { // orecchini
                dot(c, x - r * .5f, y + r * .2f, r * .07f, 0xFFFFD23C.toInt())
                dot(c, x + r * .5f, y + r * .2f, r * .07f, 0xFFFFD23C.toInt())
            }
            3 -> { // cappellino
                fill.color = 0xFF2F8FFF.toInt()
                c.drawArc(RectF(x - r * .58f, y - r * .78f, x + r * .58f, y + r * .0f), 180f, 180f, true, fill)
                box(c, RectF(x - r * .2f, y - r * .3f, x + r * .78f, y - r * .16f), r * .06f, 0xFF1B5FC8.toInt())
            }
            4 -> { // bandana
                box(c, RectF(x - r * .53f, y - r * .5f, x + r * .53f, y - r * .34f), r * .05f, 0xFFE24B4B.toInt())
                dot(c, x + r * .54f, y - r * .42f, r * .1f, 0xFFE24B4B.toInt())
            }
            5 -> { // occhiali da sole
                box(c, RectF(x - r * .42f, y - r * .18f, x - r * .03f, y + r * .06f), r * .08f, 0xFF15151C.toInt())
                box(c, RectF(x + r * .03f, y - r * .18f, x + r * .42f, y + r * .06f), r * .08f, 0xFF15151C.toInt())
                stroke(c, 0xFF15151C.toInt(), r * .05f)
                c.drawLine(x - r * .03f, y - r * .12f, x + r * .03f, y - r * .12f, line)
            }
            6 -> { // fiocco
                dot(c, x + r * .34f, y - r * .6f, r * .1f, 0xFFFF5A8A.toInt())
                dot(c, x + r * .52f, y - r * .52f, r * .1f, 0xFFFF5A8A.toInt())
                dot(c, x + r * .43f, y - r * .56f, r * .06f, 0xFFFFD23C.toInt())
            }
            7 -> { // lentiggini
                fill.color = 0x88A5521B.toInt()
                for (d in intArrayOf(-1, 1)) for (i in 0..2) c.drawCircle(x + d * r * (.28f + i * .06f), y + r * (.1f + (i % 2) * .06f), r * .025f, fill)
            }
            8 -> { // cuffie
                stroke(c, 0xFF22232B.toInt(), r * .1f)
                c.drawArc(RectF(x - r * .66f, y - r * .82f, x + r * .66f, y + r * .3f), 190f, 160f, false, line)
                box(c, RectF(x - r * .74f, y - r * .2f, x - r * .46f, y + r * .24f), r * .09f, 0xFFE24B4B.toInt())
                box(c, RectF(x + r * .46f, y - r * .2f, x + r * .74f, y + r * .24f), r * .09f, 0xFFE24B4B.toInt())
            }
        }
    }

    /** Fumetto con una battuta; la punta guarda [tipX], [tipY]. */
    fun bubble(c: Canvas, s: String, x: Float, y: Float, tipX: Float, tipY: Float, k: Float) {
        font.textSize = 12.5f
        val half = font.measureText(s) / 2 + 11f
        c.save()
        c.scale(k, k, tipX, tipY)
        val up = if (tipY < y) -1f else 1f
        for (pass in 0..1) {
            fill.color = if (pass == 0) INK else Color.WHITE
            val g = if (pass == 0) 2f else 0f
            c.drawPath(Path().apply { moveTo(tipX, tipY + up * g * 1.5f); lineTo(tipX - 7f - g, y + up * 9f); lineTo(tipX + 7f + g, y + up * 9f); close() }, fill)
            c.drawRoundRect(RectF(x - half - g, y - 13f - g, x + half + g, y + 13f + g), 13f + g, 13f + g, fill)
        }
        fill.color = Color.WHITE
        c.drawPath(Path().apply { moveTo(tipX, tipY); lineTo(tipX - 7f, y + up * 9f); lineTo(tipX + 7f, y + up * 9f); close() }, fill)
        text(c, s, x, y, 12.5f, INK)
        c.restore()
    }

    fun textWidth(s: String, size: Float): Float { font.textSize = size; return font.measureText(s) }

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
            "pause" -> { c.drawLine(x - s * .38f, y - s * .7f, x - s * .38f, y + s * .7f, line); c.drawLine(x + s * .38f, y - s * .7f, x + s * .38f, y + s * .7f, line) }
            "play" -> c.drawPath(Path().apply { moveTo(x - s * .5f, y - s * .8f); lineTo(x + s * .8f, y); lineTo(x - s * .5f, y + s * .8f); close() }, fill)
            "star" -> { val st = Path(); star(st, x, y, s, s * .45f, 5); c.drawPath(st, fill) }
            "sound", "mute" -> {
                c.drawPath(Path().apply {
                    moveTo(x - s * .9f, y - s * .32f); lineTo(x - s * .5f, y - s * .32f); lineTo(x, y - s * .8f)
                    lineTo(x, y + s * .8f); lineTo(x - s * .5f, y + s * .32f); lineTo(x - s * .9f, y + s * .32f); close()
                }, fill)
                if (kind == "mute") { c.drawLine(x + s * .35f, y - s * .3f, x + s * .95f, y + s * .3f, line); c.drawLine(x + s * .35f, y + s * .3f, x + s * .95f, y - s * .3f, line) }
                else for (i in 1..2) c.drawArc(RectF(x - s * .35f * i, y - s * .42f * i, x + s * .47f * i, y + s * .42f * i), -50f, 100f, false, line)
            }
            "help" -> text(c, "?", x, y, s * 2.1f, color)
            "lock" -> {
                c.drawArc(RectF(x - s * .45f, y - s * .95f, x + s * .45f, y + s * .15f), 180f, 180f, false, line)
                box(c, RectF(x - s * .7f, y - s * .4f, x + s * .7f, y + s * .8f), s * .18f, color)
            }
            "cross" -> { c.drawLine(x - s * .6f, y - s * .6f, x + s * .6f, y + s * .6f, line); c.drawLine(x - s * .6f, y + s * .6f, x + s * .6f, y - s * .6f, line) }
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
