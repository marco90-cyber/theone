package com.marco90.theone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private enum class Screen { MENU, CONFIG, CUSTOM, SETTINGS, STATS, GAME }
private enum class Ask { NONE, COLOR, TARGET, QUIT }

private const val W = 360f
private var NAMES = arrayOf("Tu", "Pino", "Lulù", "Gigi", "Mimì", "Rocco")
private val MALE_NAMES = listOf("Pino", "Rocco", "Luca", "Dario", "Enzo", "Nico", "Teo", "Gino", "Paolo", "Sandro")
private val FEMALE_NAMES = listOf("Lulù", "Mimì", "Sofia", "Giada", "Carla", "Elena", "Nina", "Bea", "Ilaria", "Marta")
private val MODES = arrayOf("Classica", "Senza pietà", "Su misura")
private val LEVELS = arrayOf("Facile", "Normale", "Difficile")
private val GOLD = 0xFFFFD23C.toInt()
private val WHITE = 0xFFF4F8FF.toInt()
private val GREY = 0xFFB4C6F0.toInt()
private val PANEL_TOP = 0xFF2350C8.toInt()
private val PANEL_BOT = 0xFF17398F.toInt()
private val EDGE = 0xFF6C93F5.toInt()
private val BLUE = intArrayOf(0xFF3C8DFF.toInt(), 0xFF1646C8.toInt())
private val RED = intArrayOf(0xFFFF5252.toInt(), 0xFFC21820.toInt())
private val STEEL = intArrayOf(0xFF4C6FB8.toInt(), 0xFF2A478E.toInt())
private val GREEN = intArrayOf(0xFF5CD13C.toInt(), 0xFF2A8A14.toInt())
private val YELLOW = intArrayOf(0xFFFFD84A.toInt(), 0xFFF29A00.toInt())
private val DARK_TEXT = 0xFF3A2400.toInt()
private val RULE_NAMES = listOf("Mazzo grande", "Accumulo +N", "0 e 7 speciali", "Pesca a oltranza", "Fuori a 25 carte", "Dichiara ONE")

/** Tutta l'app in una sola vista disegnata. */
class GameView(context: Context) : View(context) {
    private val prefs = context.getSharedPreferences("theone", Context.MODE_PRIVATE)
    private var opponents = prefs.getInt("opponents", 3)
    private var level = prefs.getInt("level", 1)
    private var custom = Rules(
        bigDeck = prefs.getBoolean("bigDeck", false),
        stacking = prefs.getBoolean("stacking", true),
        sevenZero = prefs.getBoolean("sevenZero", true),
        drawUntil = prefs.getBoolean("drawUntil", false),
        mercy = prefs.getBoolean("mercy", false),
        callOne = prefs.getBoolean("callOne", true),
    )

    /** Effetti che si muovono da soli (pulsazioni, coriandoli): spenti nei test. */
    var ambient = prefs.getBoolean("ambient", true)

    private var screen = Screen.MENU
    private var ask = Ask.NONE
    private var mode = 0
    private var game: Game? = null
    private var bot = Bot(level)
    private var said = false
    private var chosenCard: Card? = null
    private var chosenColor = -1
    private var message = ""
    private var recorded = false
    private var running = true
    private var finishedAt = 0L
    private var landedAt = -1000L
    private var turns = 0
    private var drawnCards = 0
    private var speed = prefs.getInt("speed", 1)
    private var sound = prefs.getBoolean("sound", true)
    private var vibe = prefs.getBoolean("vibe", true)
    private var oneGrace = false
    private var looks = IntArray(6) { it }
    private var oneOk = false
    private var oneSaid = false

    private val spd get() = when (speed) { 0 -> 1.5f; 2 -> .6f; else -> 1f }
    private val FLY get() = 650f * spd
    private val STEP get() = (120 * spd).toLong()
    private val POP get() = 1700f * spd
    private var dealEnd = 0L
    private var dealStart = 0L
    private class Pop(val text: String, val sub: String, val color: Int, val at: Long, val big: Boolean)
    private val pops = mutableListOf<Pop>()

    /** Per le prove: se falso le carte sono già distribuite. */
    var animateDeal = true

    private var unit = 1f
    private var h = 780f

    private class Button(val rect: RectF, val action: () -> Unit)
    private val buttons = mutableListOf<Button>()

    private class Flight(val card: Card?, val fx: Float, val fy: Float, val tx: Float, val ty: Float, val start: Long, val sw: Float, val tw: Float)
    private val flights = mutableListOf<Flight>()
    private var shownTop: Card? = null

    private var scroll = 0f
    private var maxScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false

    private val botTurn = Runnable { playBot() }
    private val graceEnd = Runnable { endGrace(false) }

    private fun fx(name: String, delay: Long = 0L, haptic: Int = 0) {
        postDelayed({
            if (sound) Sfx.play(name)
            if (vibe && haptic != 0) performHapticFeedback(haptic)
        }, delay)
    }

    /** Dopo aver giocato la penultima carta c'è un attimo per premere THE ONE!. */
    private fun endGrace(pressed: Boolean) {
        val g = game ?: return
        removeCallbacks(graceEnd)
        if (!oneGrace) return
        oneGrace = false
        if (pressed) {
            setPop("THE ONE!", "Tu", GOLD, now(), true)
            fx("one", 0, android.view.HapticFeedbackConstants.LONG_PRESS)
            schedule()
        } else act(g) { g.forgetOne(0) }
        invalidate()
    }

    init { CardArt.backStyle = prefs.getInt("back", 0) }

    private fun now() = SystemClock.uptimeMillis()

    fun pause() { running = false; removeCallbacks(botTurn); removeCallbacks(graceEnd) }
    fun resume() { running = true; if (oneGrace) postDelayed(graceEnd, 2500) else schedule() }

    /** Tasto indietro: false se si può uscire dall'app. */
    fun back(): Boolean {
        when {
            ask != Ask.NONE -> { ask = Ask.NONE; schedule() }
            screen == Screen.CUSTOM -> screen = Screen.CONFIG
            screen == Screen.CONFIG || screen == Screen.SETTINGS || screen == Screen.STATS -> screen = Screen.MENU
            screen == Screen.GAME -> if (game?.let { finished(it) } == true) screen = Screen.MENU else {
                ask = Ask.QUIT
                removeCallbacks(botTurn)
            }
            else -> return false
        }
        invalidate()
        return true
    }

    // ---- per le prove ----

    fun show(name: String) {
        screen = when (name) {
            "config" -> Screen.CONFIG; "custom" -> Screen.CUSTOM; "settings" -> Screen.SETTINGS; "stats" -> Screen.STATS
            else -> Screen.MENU
        }
        invalidate()
    }

    fun debugSetup(opp: Int, lvl: Int) {
        opponents = opp.coerceIn(1, 5)
        level = lvl.coerceIn(0, 2)
    }

    fun startGame(m: Int) = start(m)

    /** Per le prove: il giocatore gioca l'ultima carta e vince. */
    fun debugWin() {
        val g = game ?: return
        val last = Card(9999, g.top.color, Kind.NUMBER, 3)
        g.rig(List(g.players) { if (it == 0) listOf(last) else g.hands[it].toList() }, Card(9998, g.top.color, Kind.NUMBER, 5))
        act(g) { g.play(last) }
    }

    fun autoplayAll() {
        val g = game ?: return
        var n = 0
        while (!finished(g) && n++ < 5000) act(g) { bot.move(g) }
    }

    // ---- partita ----

    private fun rules() = when (mode) { 0 -> Rules.CLASSIC; 1 -> Rules.NO_MERCY; else -> custom }

    private fun start(m: Int) {
        mode = m
        val g = Game(opponents + 1, rules())
        // Avversari a caso: il nome rispecchia sempre il sesso dell'avatar.
        val faces = (1 until CardArt.looksCount).shuffled()
        val male = MALE_NAMES.shuffled().toMutableList()
        val female = FEMALE_NAMES.shuffled().toMutableList()
        looks = IntArray(6)
        val names = arrayOf("Tu", "", "", "", "", "")
        for (p in 1..opponents) {
            looks[p] = faces[p - 1]
            names[p] = if (CardArt.isFemale(looks[p])) female.removeAt(0) else male.removeAt(0)
        }
        NAMES = names
        game = g
        bot = Bot(level)
        screen = Screen.GAME
        ask = Ask.NONE
        said = false
        recorded = false
        finishedAt = 0
        turns = 0
        drawnCards = 0
        scroll = 0f
        flights.clear()
        shownTop = g.top
        message = "Tocca a te!"
        pops.clear()
        oneGrace = false
        removeCallbacks(graceEnd)
        val t0 = now()
        dealStart = t0
        val total = g.players * HAND
        if (animateDeal) {
            dealEnd = t0 + total * STEP + FLY.toLong() + 400
            for (k in 0 until total) {
                val p = k % g.players
                val (x, y) = seat(p)
                flights += Flight(null, deckX, centerY, x, y, t0 + k * STEP, 72f, if (p == 0) 80f else 30f)
            }
        } else dealEnd = 0
        schedule()
        invalidate()
    }

    /** Carte già arrivate al giocatore [p] mentre si distribuisce. */
    private fun shown(g: Game, p: Int, t: Long): Int =
        if (t >= dealEnd) g.hands[p].size
        else min(g.hands[p].size, (0 until HAND).count { dealStart + (it * g.players + p) * STEP + FLY.toLong() <= t })

    private fun finished(g: Game) = g.over || g.out[0]

    private fun schedule() {
        removeCallbacks(botTurn)
        val g = game ?: return
        if (running && !oneGrace && screen == Screen.GAME && ask != Ask.QUIT && !finished(g) && g.turn != 0) postDelayed(botTurn, max((2300 * spd).toLong(), dealEnd - now() + 900))
    }

    private fun playBot() {
        val g = game ?: return
        if (finished(g) || g.turn == 0) return
        act(g) { bot.move(g) }
    }

    /** Esegue una mossa e ne racconta gli effetti. */
    private fun act(g: Game, move: () -> Unit) {
        val before = g.top
        val who = g.turn
        val wasRoulette = g.roulette
        g.events.clear()
        move()
        flights.clear()
        shownTop = g.top
        val t = now()
        val told = mutableListOf<String>()
        var delay = 0L
        for (e in g.events) when (e) {
            is Event.Played -> {
                val (x, y) = seat(e.player)
                flights += Flight(e.card, x, y, discardX, centerY, t, if (e.player == 0) 80f else 30f, 88f)
                shownTop = before
                landedAt = t + FLY.toLong()
                delay = FLY.toLong()
                if (e.player == 0) turns++
                val wildColor = e.card.isWild && e.card.kind != Kind.ROULETTE
                if (wildColor) {
                    val who2 = if (e.player == 0) "scegli" else "${NAMES[e.player]} sceglie"
                    popFor(g, e.card, t + FLY.toLong(), "$who2 ${SUIT_NAMES[g.color].lowercase()}", CLASSIC[g.color], "COLORE: ${SUIT_NAMES[g.color].uppercase()}")
                    fx("color", FLY.toLong() + 400)
                } else popFor(g, e.card, t + FLY.toLong())
                fx(if (e.card.kind == Kind.NUMBER) "play" else "special", FLY.toLong(), if (e.player == 0) android.view.HapticFeedbackConstants.KEYBOARD_TAP else 0)
            }
            is Event.Drew -> {
                fx("draw", delay)
                val (x, y) = seat(e.player)
                repeat(min(e.count, 8)) { flights += Flight(null, deckX, centerY, x, y, t + delay + it * 170L, 72f, if (e.player == 0) 80f else 30f) }
                told += "${NAMES[e.player]}: +${e.count}"
                if (e.count >= 2) setPop(if (e.player == 0) "PESCHI +${e.count}" else "${NAMES[e.player].uppercase()} PESCA +${e.count}", "", 0xFFFF5252.toInt(), t, false)
                if (e.player == 0) drawnCards += e.count
            }
            is Event.Out -> {
                told += if (e.player == 0) "Sei fuori!" else "${NAMES[e.player]} è fuori!"
                setPop(if (e.player == 0) "SEI FUORI!" else "${NAMES[e.player].uppercase()} È FUORI!", "", 0xFFFF5252.toInt(), t + delay + FLY.toLong(), false)
            }
            is Event.Swapped -> {
                told += "${NAMES[e.a]} scambia la mano con ${NAMES[e.b]}"
                setPop("SCAMBIO!", "${NAMES[e.a]} ↔ ${NAMES[e.b]}", GOLD, t + delay + FLY.toLong(), false)
            }
            is Event.Rotated -> told += "Le mani girano!"
            is Event.Forgot -> {
                told += if (e.player == 0) "Non hai detto ONE!" else "${NAMES[e.player]} si è scordato ONE!"
                setPop(if (e.player == 0) "NON HAI DETTO ONE!" else "${NAMES[e.player].uppercase()} SI È SCORDATO ONE!", "pesca 2 carte", 0xFFFF5252.toInt(), t, false)
            }
            is Event.Skipped -> {
                told += if (e.player == 0) "Salti il turno" else "${NAMES[e.player]} salta"
                fx("skip", delay + FLY.toLong() / 2)
                setPop(if (e.player == 0) "SALTI!" else "${NAMES[e.player].uppercase()} SALTA!", "", GOLD, t + delay + FLY.toLong() / 2, false)
            }
            is Event.Won -> {}
        }
        if (wasRoulette && !g.roulette) {
            setPop("COLORE: ${SUIT_NAMES[g.color].uppercase()}", (if (who == 0) "Scegli " else NAMES[who] + " sceglie ") + SUIT_NAMES[g.color].lowercase(), CLASSIC[g.color], t + 200L, false)
        }
        for (e in g.events) if (e is Event.Played && g.rules.callOne && !g.out[e.player] && g.hands[e.player].size == 1 &&
            g.events.none { it is Event.Forgot && it.player == e.player } && (e.player != 0 || oneOk)) {
            setPop("THE ONE!", if (e.player == 0) "Tu" else NAMES[e.player], GOLD, t + FLY.toLong(), true)
            fx("one", FLY.toLong(), android.view.HapticFeedbackConstants.LONG_PRESS)
        }
        if (g.drawn != null && who == 0) told += "Gioca la carta pescata" + if (g.rules.drawUntil) "" else " o passa"
        message = when {
            told.isNotEmpty() -> told.takeLast(2).joinToString(" · ")
            g.turn == 0 -> "Tocca a te!"
            else -> "Tocca a ${NAMES[g.turn]}"
        }
        if (g.turn != who || g.turn != 0) said = false
        if (finished(g) && !recorded) {
            recorded = true
            finishedAt = t
            fx(if (g.winner == 0) "win" else "lose", 900, android.view.HapticFeedbackConstants.LONG_PRESS)
            val key = if (g.winner == 0) "won$mode" else "lost$mode"
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
        invalidate()
        schedule()
    }

    private fun popFor(g: Game, card: Card, at: Long, sub: String = "", color: Int = -1, fallback: String = "") {
        val text = when (card.kind) {
            Kind.SKIP -> ""
            Kind.REVERSE -> "GIRA!"
            Kind.DRAW2 -> "+2"
            Kind.DRAW4, Kind.WILD4 -> "+4"
            Kind.REVERSE4 -> "GIRA +4!"
            Kind.WILD6 -> "+6"
            Kind.WILD10 -> "+10"
            Kind.WILD -> ""
            Kind.DISCARD_ALL -> "SCARTA!"
            Kind.SKIP_ALL -> "SALTA TUTTI!"
            Kind.ROULETTE -> "ROULETTE!"
            Kind.NUMBER -> if (g.rules.sevenZero && card.number == 7) "SCAMBIO!" else if (g.rules.sevenZero && card.number == 0) "MANI IN GIRO!" else ""
        }
        val shownText = text.ifEmpty { fallback }
        if (shownText.isEmpty()) return
        setPop(shownText, sub, if (color != -1) color else if (card.isWild) GOLD else CLASSIC[card.color], at, false)
    }

    /** Le scritte si mettono in fila, così si leggono una dopo l'altra. */
    private fun setPop(text: String, sub: String, color: Int, at: Long, big: Boolean) {
        val start = max(at, (pops.maxOfOrNull { it.at } ?: 0L) + (POP * .8f).toLong())
        pops += Pop(text, sub, color, start, big)
    }

    private fun choose(card: Card) {
        val g = game ?: return
        if (g.turn != 0 || now() < dealEnd || !g.canPlay(card)) return
        chosenCard = card
        chosenColor = -1
        if (card.isWild && card.kind != Kind.ROULETTE && g.hands[0].size > 1) ask = Ask.COLOR
        else if (g.rules.sevenZero && card.kind == Kind.NUMBER && card.number == 7 && g.hands[0].size > 1) ask = Ask.TARGET
        else commit(-1)
        invalidate()
    }

    private fun commit(target: Int) {
        val g = game ?: return
        val card = chosenCard ?: return
        ask = Ask.NONE
        chosenCard = null
        val color = if (chosenColor >= 0) chosenColor else 0
        val victim = if (target >= 0) target else (1 until g.players).first { !g.out[it] }
        val declared = said
        oneOk = declared
        val moved = g.rules.sevenZero && card.kind == Kind.NUMBER && (card.number == 0 || card.number == 7)
        act(g) { g.play(card, color, victim, true) }
        if (g.rules.callOne && !declared && !moved && !finished(g) && g.hands[0].size == 1) {
            oneGrace = true
            removeCallbacks(botTurn)
            postDelayed(graceEnd, (3200 * spd).toLong())
            message = "Premi THE ONE! subito!"
        }
    }

    private fun wins() = (0..2).sumOf { prefs.getInt("won$it", 0) }
    private fun losses() = (0..2).sumOf { prefs.getInt("lost$it", 0) }

    // ---- pezzi di interfaccia ----

    private val deckX get() = 108f
    private val discardX get() = 216f
    private val centerY get() = h * .5f

    private fun seat(p: Int): Pair<Float, Float> {
        if (p == 0) return W / 2 to h - 120f
        val n = (game?.players ?: 2) - 1
        val sy = h * .3f
        val spots = when (n) {
            1 -> listOf(W / 2 to 104f)
            2 -> listOf(96f to 112f, W - 96f to 112f)
            3 -> listOf(44f to sy, W / 2 to 104f, W - 44f to sy)
            4 -> listOf(44f to sy, 126f to 104f, 234f to 104f, W - 44f to sy)
            else -> listOf(44f to sy, 84f to 104f, 180f to 104f, 276f to 104f, W - 44f to sy)
        }
        return spots[(p - 1).coerceIn(0, spots.size - 1)]
    }

    private fun panel(c: Canvas, r: RectF, radius: Float = 14f) = CardArt.gbox(c, r, radius, PANEL_TOP, PANEL_BOT, 1.5f, EDGE)

    private fun gloss(
        c: Canvas, r: RectF, label: String, col: IntArray, size: Float = 17f, icon: String? = null,
        chevron: Boolean = false, textColor: Int = Color.WHITE, action: () -> Unit,
    ) {
        val rad = r.height() * .28f
        CardArt.box(c, RectF(r).apply { offset(0f, 3f) }, rad, 0x66000000)
        CardArt.gbox(c, r, rad, col[0], col[1], 1.5f, darker(col[1], .45f))
        CardArt.box(c, RectF(r.left + 3f, r.top + 3f, r.right - 3f, r.top + r.height() * .4f), rad * .7f, 0x1AFFFFFF)
        val iconX = r.left + r.height() * .55f
        if (icon != null) CardArt.icon(c, icon, iconX, r.centerY(), r.height() * .2f, textColor)
        if (icon != null) CardArt.text(c, label, iconX + r.height() * .45f, r.centerY(), size, textColor, align = Paint.Align.LEFT)
        else CardArt.text(c, label, r.centerX(), r.centerY(), size, textColor)
        if (chevron) CardArt.icon(c, "next", r.right - r.height() * .5f, r.centerY(), r.height() * .17f, 0xCCFFFFFF.toInt())
        buttons += Button(RectF(r), action)
    }

    private fun segmented(c: Canvas, r: RectF, labels: List<String>, selected: Int, pick: (Int) -> Unit) {
        CardArt.gbox(c, r, r.height() * .3f, 0xFF0B1F63.toInt(), 0xFF102A7A.toInt(), 1.5f, EDGE)
        val w = r.width() / labels.size
        labels.forEachIndexed { i, s ->
            val seg = RectF(r.left + i * w + 3f, r.top + 3f, r.left + (i + 1) * w - 3f, r.bottom - 3f)
            if (i == selected) {
                CardArt.gbox(c, seg, seg.height() * .3f, BLUE[0], BLUE[1])
                CardArt.box(c, RectF(seg.left + 2f, seg.top + 2f, seg.right - 2f, seg.top + seg.height() * .4f), seg.height() * .2f, 0x1AFFFFFF)
            }
            CardArt.text(c, s, seg.centerX(), seg.centerY(), 14f, if (i == selected) Color.WHITE else GREY)
            buttons += Button(seg) { pick(i) }
        }
    }

    private fun switchRow(c: Canvas, r: RectF, name: String, hint: String, on: Boolean, action: () -> Unit) {
        panel(c, r)
        CardArt.text(c, name, r.left + 16f, r.top + 22f, 16f, WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, hint, r.left + 16f, r.top + 43f, 11f, GREY, align = Paint.Align.LEFT)
        val tr = RectF(r.right - 66f, r.centerY() - 14f, r.right - 14f, r.centerY() + 14f)
        if (on) CardArt.gbox(c, tr, 14f, 0xFF2FD3BE.toInt(), 0xFF139A8A.toInt()) else CardArt.box(c, tr, 14f, 0xFF264A9E.toInt(), 1.5f, EDGE)
        CardArt.dot(c, if (on) tr.right - 14f else tr.left + 14f, tr.centerY(), 10f, Color.WHITE)
        buttons += Button(r, action)
    }

    private fun header(c: Canvas, title: String) {
        CardArt.gbox(c, RectF(0f, 0f, W, 56f), 0f, PANEL_TOP, PANEL_BOT)
        CardArt.box(c, RectF(0f, 55f, W, 56f), 0f, EDGE)
        CardArt.icon(c, "back", 28f, 28f, 10f, WHITE)
        buttons += Button(RectF(0f, 0f, 64f, 56f)) { back() }
        CardArt.text(c, title, W / 2, 28f, 19f, WHITE)
    }

    private fun logo(c: Canvas, y: Float, scale: Float = 1f) {
        val bob = if (ambient) sin(now() / 900.0).toFloat() * 3f else 0f
        c.save()
        c.translate(0f, bob)
        val big = 84f * scale
        val small = 40f * scale
        val outline = 0xFF7A1F10.toInt()
        CardArt.text(c, "THE", W / 2, y, small, Color.WHITE, outline, .3f, shader = CardArt.gold(y, small), glow = 0xAAFF9A00.toInt())
        CardArt.text(c, "ONE", W / 2, y + big * .78f, big, Color.WHITE, outline, .24f, shader = CardArt.gold(y + big * .78f, big), glow = 0xAAFF9A00.toInt())
        c.restore()
    }

    private fun background(c: Canvas) {
        val g = android.graphics.LinearGradient(0f, 0f, 0f, h, 0xFF1B55E0.toInt(), 0xFF071A5C.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, h, Paint().apply { shader = g })
        val rays = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x12FFFFFF }
        val ox = W / 2
        val oy = h * .18f
        for (i in 0 until 9) {
            val a = Math.toRadians(i * 40.0 + 10)
            val b = Math.toRadians(i * 40.0 + 28)
            c.drawPath(Path().apply {
                moveTo(ox, oy)
                lineTo(ox + (900 * cos(a)).toFloat(), oy + (900 * sin(a)).toFloat())
                lineTo(ox + (900 * cos(b)).toFloat(), oy + (900 * sin(b)).toFloat()); close()
            }, rays)
        }
        CardArt.glow(c, W / 2, h * .25f, 280f, 0x335C9BFF)
    }

    // ---- schermate ----

    override fun onDraw(c: Canvas) {
        unit = width / W
        h = height / unit
        buttons.clear()
        c.save()
        c.scale(unit, unit)
        background(c)
        when (screen) {
            Screen.MENU -> menu(c)
            Screen.CONFIG -> configScreen(c)
            Screen.CUSTOM -> customScreen(c)
            Screen.SETTINGS -> settingsScreen(c)
            Screen.STATS -> statsScreen(c)
            Screen.GAME -> table(c)
        }
        c.restore()
        if (ambient && (screen == Screen.MENU || screen == Screen.GAME)) postInvalidateOnAnimation()
    }

    private fun roundIcon(c: Canvas, x: Float, y: Float, icon: String, action: () -> Unit) {
        CardArt.dot(c, x, y + 2.5f, 19f, 0x66000000)
        CardArt.dot(c, x, y, 19f, 0xFF2C58C8.toInt(), 1.5f, EDGE)
        CardArt.icon(c, icon, x, y, 8.5f, Color.WHITE)
        buttons += Button(RectF(x - 24f, y - 24f, x + 24f, y + 24f), action)
    }

    private fun modeButton(c: Canvas, r: RectF, name: String, sub: String, col: IntArray, icon: String, selected: Boolean, action: () -> Unit) {
        val rad = r.height() * .28f
        if (selected) CardArt.glow(c, r.centerX(), r.centerY(), r.width() * .55f, 0x44FFD23C)
        CardArt.box(c, RectF(r).apply { offset(0f, 3f) }, rad, 0x66000000)
        CardArt.gbox(c, r, rad, col[0], col[1], if (selected) 3f else 1.5f, if (selected) GOLD else darker(col[1], .45f))
        CardArt.box(c, RectF(r.left + 3f, r.top + 3f, r.right - 3f, r.top + r.height() * .4f), rad * .7f, 0x1AFFFFFF)
        CardArt.icon(c, icon, r.left + 30f, r.centerY(), 12f, Color.WHITE)
        CardArt.text(c, name, r.left + 60f, r.centerY() - 9f, 18f, Color.WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, sub, r.left + 60f, r.centerY() + 12f, 11.5f, 0xFFDCE8FF.toInt(), align = Paint.Align.LEFT)
        if (selected) {
            CardArt.dot(c, r.right - 26f, r.centerY(), 12f, GOLD)
            CardArt.icon(c, "check", r.right - 26f, r.centerY(), 6f, DARK_TEXT)
        } else CardArt.icon(c, "next", r.right - 26f, r.centerY(), 7f, 0xCCFFFFFF.toInt())
        buttons += Button(RectF(r), action)
    }

    private fun chips(c: Canvas, top: Float) {
        val cw = (W - 48f - 16f) / 3
        for (i in 0..2) {
            val x = 24f + i * (cw + 8f)
            val r = RectF(x, top, x + cw, top + 42f)
            val on = i == level
            if (on) CardArt.gbox(c, r, 14f, YELLOW[0], YELLOW[1], 2f, Color.WHITE) else CardArt.gbox(c, r, 14f, 0xFF2350C8.toInt(), 0xFF17398F.toInt(), 1.5f, EDGE)
            CardArt.text(c, LEVELS[i], r.centerX(), r.top + 15f, 13f, if (on) DARK_TEXT else WHITE)
            for (k in 0..i) CardArt.icon(c, "star", r.centerX() + (k - i / 2f) * 13f, r.top + 31f, 5f, if (on) DARK_TEXT else GOLD)
            buttons += Button(r) { level = i; prefs.edit().putInt("level", i).apply() }
        }
    }

    private fun menu(c: Canvas) {
        roundIcon(c, 32f, 32f, "bars") { screen = Screen.STATS }
        roundIcon(c, W - 32f, 32f, "gear") { screen = Screen.SETTINGS }
        val fan = listOf(0 to 5, 1 to 7, 2 to 2, 3 to 9)
        fan.forEachIndexed { i, (col, n) ->
            c.save()
            c.rotate((i - 1.5f) * 17f, W / 2, 140f)
            CardArt.face(c, Card(9000 + i, col, Kind.NUMBER, n), RectF(W / 2 - 28f, 46f, W / 2 + 28f, 130f), false)
            c.restore()
        }
        logo(c, 154f, .8f)

        val bottomTop = h - 214f
        val first = 248f
        val sp = ((bottomTop - first) / 3f).coerceIn(52f, 68f)
        var y = first + max(0f, (bottomTop - first - 3 * sp) / 2f)
        val subs = listOf("108 carte", "168 carte • Regole extra", "Personalizza le regole")
        val cols = listOf(BLUE, RED, GREEN)
        val icons = listOf("cards", "bolt", "gear")
        for (i in 0..2) {
            modeButton(c, RectF(24f, y, W - 24f, y + sp - 10f), MODES[i], subs[i], cols[i], icons[i], mode == i) { mode = i }
            y += sp
        }
        CardArt.text(c, "Difficoltà", 24f, h - 202f, 13f, GREY, align = Paint.Align.LEFT)
        chips(c, h - 190f)
        val play = RectF(24f, h - 134f, W - 24f, h - 74f)
        gloss(c, play, "GIOCA", YELLOW, 26f, null, false, DARK_TEXT) { screen = Screen.CONFIG }
        CardArt.icon(c, "play", play.centerX() - 62f, play.centerY(), 11f, DARK_TEXT)
        gloss(c, RectF(18f, h - 62f, 174f, h - 18f), "Statistiche", STEEL, 14f, "bars") { screen = Screen.STATS }
        gloss(c, RectF(186f, h - 62f, 342f, h - 18f), "Impostazioni", STEEL, 14f, "gear") { screen = Screen.SETTINGS }
    }

    private fun configScreen(c: Canvas) {
        header(c, "Nuova partita")
        CardArt.text(c, "Modalità", 20f, 78f, 14f, GREY, align = Paint.Align.LEFT)
        segmented(c, RectF(16f, 90f, W - 16f, 128f), MODES.toList(), mode) { mode = it }
        CardArt.text(c, "Avversari", 20f, 152f, 14f, GREY, align = Paint.Align.LEFT)
        val pr = RectF(16f, 164f, W - 16f, 244f)
        panel(c, pr)
        for (i in 0 until 5) {
            val x = pr.left + 32.8f + i * 65.6f
            val y = pr.top + 33f
            val on = i < opponents
            if (on) {
                CardArt.dot(c, x, y, 25f, GOLD)
                CardArt.avatar(c, i + 1, x, y, 22f, 0)
            } else {
                CardArt.dot(c, x, y, 22f, 0x33000000, 1.5f, EDGE)
                CardArt.icon(c, "plus", x, y, 7f, GREY)
            }
            CardArt.text(c, "${i + 1}", x, pr.top + 68f, 11f, if (on) GOLD else GREY)
            buttons += Button(RectF(x - 30f, pr.top + 2f, x + 30f, pr.bottom - 2f)) { opponents = i + 1; prefs.edit().putInt("opponents", opponents).apply() }
        }
        CardArt.text(c, "Difficoltà", 20f, 268f, 14f, GREY, align = Paint.Align.LEFT)
        segmented(c, RectF(16f, 280f, W - 16f, 318f), LEVELS.toList(), level) { level = it; prefs.edit().putInt("level", it).apply() }

        val r = rules()
        val flags = listOf(r.bigDeck, r.stacking, r.sevenZero, r.drawUntil, r.mercy, r.callOne)
        val rr = RectF(16f, 338f, W - 16f, 338f + 128f)
        panel(c, rr)
        CardArt.text(c, "Regole", rr.left + 16f, rr.top + 22f, 16f, WHITE, align = Paint.Align.LEFT)
        if (mode == 2) {
            val b = RectF(rr.right - 104f, rr.top + 8f, rr.right - 12f, rr.top + 36f)
            CardArt.gbox(c, b, 12f, YELLOW[0], YELLOW[1], 1.5f, Color.WHITE)
            CardArt.text(c, "Modifica", b.centerX(), b.centerY(), 13f, DARK_TEXT)
            buttons += Button(b) { screen = Screen.CUSTOM }
        }
        flags.forEachIndexed { i, on ->
            val x = rr.left + 16f + (i / 3) * 154f
            val y = rr.top + 54f + (i % 3) * 25f
            CardArt.icon(c, if (on) "check" else "cross", x + 6f, y, 5.5f, if (on) 0xFF6BE04A.toInt() else 0xFFFF6F7D.toInt())
            CardArt.text(c, RULE_NAMES[i], x + 22f, y, 12.5f, if (on) WHITE else GREY, align = Paint.Align.LEFT)
        }
        gloss(c, RectF(24f, h - 84f, W - 24f, h - 24f), "Inizia partita", YELLOW, 22f, null, false, DARK_TEXT) { start(mode) }
    }

    private fun statsScreen(c: Canvas) {
        header(c, "Statistiche")
        val w = wins()
        val l = losses()
        val pr = RectF(16f, 72f, W - 16f, 190f)
        panel(c, pr, 16f)
        CardArt.trophy(c, 62f, 126f, 56f)
        val cols = listOf(Triple(142f, "$w", "Vinte"), Triple(216f, "$l", "Perse"), Triple(292f, if (w + l == 0) "–" else "${w * 100 / (w + l)}%", "Vittorie"))
        for ((x, v, label) in cols) {
            CardArt.text(c, v, x, 122f, 28f, GOLD)
            CardArt.text(c, label, x, 150f, 12f, GREY)
        }
        for (i in 0..2) {
            val y0 = 206f + i * 86f
            val rr = RectF(16f, y0, W - 16f, y0 + 76f)
            panel(c, rr)
            val wi = prefs.getInt("won$i", 0)
            val lo = prefs.getInt("lost$i", 0)
            CardArt.text(c, MODES[i], rr.left + 16f, y0 + 24f, 16f, WHITE, align = Paint.Align.LEFT)
            CardArt.text(c, "Vinte $wi · Perse $lo", rr.right - 16f, y0 + 24f, 12.5f, GREY, align = Paint.Align.RIGHT)
            val bar = RectF(rr.left + 16f, y0 + 44f, rr.right - 16f, y0 + 58f)
            CardArt.box(c, bar, 7f, 0x44000000)
            if (wi + lo > 0) CardArt.gbox(c, RectF(bar.left, bar.top, bar.left + bar.width() * wi / (wi + lo), bar.bottom), 7f, GREEN[0], GREEN[1])
            CardArt.text(c, if (wi + lo == 0) "nessuna partita" else "${wi * 100 / (wi + lo)}%", rr.left + 16f, y0 + 68f, 11f, GREY, align = Paint.Align.LEFT)
        }
    }

    private fun customScreen(c: Canvas) {
        header(c, "Su misura")
        val rows = listOf(
            Triple("Mazzo grande", "168 carte, +6, +10 e roulette", custom.bigDeck),
            Triple("Accumulo +2/+4", "rispondi a un \"pesca\" con uno uguale o più alto", custom.stacking),
            Triple("Regola dello 0 e del 7", "7 scambia la mano, 0 le fa girare", custom.sevenZero),
            Triple("Pesca a oltranza", "peschi finché puoi giocare", custom.drawUntil),
            Triple("Eliminazione a 25 carte", "con 25 carte sei fuori", custom.mercy),
            Triple("Dichiara ONE!", "se lo scordi peschi 2", custom.callOne),
        )
        var y = 72f
        rows.forEachIndexed { i, (name, hint, on) ->
            switchRow(c, RectF(16f, y, W - 16f, y + 56f), name, hint, on) { toggle(i) }
            y += 64f
        }
        val r = RectF(16f, y + 4f, W - 16f, y + 104f)
        panel(c, r)
        CardArt.text(c, "Numero avversari: $opponents", r.left + 16f, r.top + 24f, 16f, WHITE, align = Paint.Align.LEFT)
        for (i in 0 until opponents) CardArt.avatar(c, i + 1, r.left + 38f + i * 46f, r.top + 66f, 18f, 0)
        val px = r.right - 40f
        CardArt.dot(c, px, r.top + 66f, 17f, 0xFF2A3F63.toInt(), 1.5f, EDGE)
        CardArt.icon(c, "plus", px, r.top + 66f, 8f, WHITE)
        buttons += Button(RectF(px - 20f, r.top + 44f, px + 20f, r.top + 88f)) { if (opponents < 5) { opponents++; prefs.edit().putInt("opponents", opponents).apply() } }
        val mx = r.right - 86f
        CardArt.dot(c, mx, r.top + 66f, 17f, 0xFF2A3F63.toInt(), 1.5f, EDGE)
        CardArt.icon(c, "minus", mx, r.top + 66f, 8f, WHITE)
        buttons += Button(RectF(mx - 20f, r.top + 44f, mx + 20f, r.top + 88f)) { if (opponents > 1) { opponents--; prefs.edit().putInt("opponents", opponents).apply() } }
        gloss(c, RectF(16f, h - 74f, W - 16f, h - 20f), "Fatto", GREEN, 20f, null) { screen = Screen.CONFIG }
    }

    private fun toggle(i: Int) {
        custom = when (i) {
            0 -> custom.copy(bigDeck = !custom.bigDeck)
            1 -> custom.copy(stacking = !custom.stacking)
            2 -> custom.copy(sevenZero = !custom.sevenZero)
            3 -> custom.copy(drawUntil = !custom.drawUntil)
            4 -> custom.copy(mercy = !custom.mercy)
            else -> custom.copy(callOne = !custom.callOne)
        }
        prefs.edit()
            .putBoolean("bigDeck", custom.bigDeck).putBoolean("stacking", custom.stacking)
            .putBoolean("sevenZero", custom.sevenZero).putBoolean("drawUntil", custom.drawUntil)
            .putBoolean("mercy", custom.mercy).putBoolean("callOne", custom.callOne)
            .apply()
    }

    private fun settingsScreen(c: Canvas) {
        header(c, "Impostazioni")
        switchRow(c, RectF(16f, 70f, W - 16f, 122f), "Animazioni vivaci", "pulsazioni, coriandoli e carte che fluttuano", ambient) {
            ambient = !ambient
            prefs.edit().putBoolean("ambient", ambient).apply()
        }
        switchRow(c, RectF(16f, 128f, W - 16f, 180f), "Suoni", "effetti per carte, pesca e vittoria", sound) {
            sound = !sound
            prefs.edit().putBoolean("sound", sound).apply()
            if (sound) Sfx.play("play")
        }
        switchRow(c, RectF(16f, 186f, W - 16f, 238f), "Vibrazione", "un piccolo tocco quando giochi", vibe) {
            vibe = !vibe
            prefs.edit().putBoolean("vibe", vibe).apply()
        }
        val sp = RectF(16f, 246f, W - 16f, 322f)
        panel(c, sp)
        CardArt.text(c, "Velocità del gioco", sp.left + 16f, sp.top + 20f, 16f, WHITE, align = Paint.Align.LEFT)
        segmented(c, RectF(sp.left + 10f, sp.top + 32f, sp.right - 10f, sp.top + 68f), listOf("Lenta", "Normale", "Veloce"), speed) {
            speed = it
            prefs.edit().putInt("speed", it).apply()
        }
        val r = RectF(16f, 332f, W - 16f, 454f)
        panel(c, r)
        CardArt.text(c, "Dorso delle carte", r.left + 16f, r.top + 22f, 16f, WHITE, align = Paint.Align.LEFT)
        for (i in 0..3) {
            val x = r.left + 30f + i * 76f
            val card = RectF(x, r.top + 38f, x + 50f, r.top + 113f)
            if (i == CardArt.backStyle) CardArt.box(c, RectF(card).apply { inset(-5f, -5f) }, 12f, alpha(GOLD, 70), 2.5f, GOLD)
            val old = CardArt.backStyle
            CardArt.backStyle = i
            CardArt.back(c, card)
            CardArt.backStyle = old
            buttons += Button(RectF(card).apply { inset(-5f, -5f) }) { CardArt.backStyle = i; prefs.edit().putInt("back", i).apply() }
        }
        gloss(c, RectF(16f, 470f, W - 16f, 518f), "Azzera statistiche", RED, 16f, null) {
            val e = prefs.edit()
            for (i in 0..2) e.putInt("won$i", 0).putInt("lost$i", 0)
            e.apply()
        }
        CardArt.text(c, "Vinte ${wins()} · Perse ${losses()}", W / 2, 540f, 13f, GREY)
        CardArt.text(c, "TheOne è un gioco originale, non affiliato a Mattel né a UNO.", W / 2, h - 24f, 10f, GREY)
    }

    private fun table(c: Canvas) {
        val g = game ?: return
        val t = now()
        val done = finished(g)
        if (done && finishedAt == 0L) finishedAt = t
        val dealing = t < dealEnd
        val mine = g.turn == 0 && !done && !dealing
        val pulse = if (ambient) .5f + .5f * sin(t / 230.0).toFloat() else .5f

        // Tavolo.
        CardArt.gbox(c, RectF(-60f, 74f, W + 60f, h - 150f), 240f, 0xFF2D6FEA.toInt(), 0xFF1A45B8.toInt(), 3f, 0x66FFFFFF)
        CardArt.glow(c, W / 2, h * .48f, 200f, 0x30FFFFFF)

        // Barra in alto.
        roundIcon(c, 32f, 32f, "back") { back() }
        roundIcon(c, W - 32f, 32f, "pause") { back() }
        val pill = RectF(W / 2 - 74f, 15f, W / 2 + 74f, 49f)
        val title = if (done) "Partita finita" else "Turno: ${NAMES[g.turn]}"
        if (mine) CardArt.gbox(c, pill, 17f, YELLOW[0], YELLOW[1], 2f, Color.WHITE) else CardArt.gbox(c, pill, 17f, PANEL_TOP, PANEL_BOT, 2f, EDGE)
        CardArt.text(c, title, W / 2, pill.centerY(), 16f, if (mine) DARK_TEXT else WHITE)

        // Avversari: ai lati e in alto.
        for (p in 1 until g.players) {
            val (x, y) = seat(p)
            val count = shown(g, p, t)
            val active = g.turn == p && !done && !dealing
            if (active) CardArt.glow(c, x, y, 48f + pulse * 6f, 0xAAFFD23C.toInt())
            val mood = when { g.out[p] -> 3; count <= 2 -> 1; count >= 15 -> 2; else -> 0 }
            CardArt.dot(c, x, y, 29f, if (active) GOLD else EDGE, 2f, Color.WHITE)
            CardArt.avatar(c, looks[p], x, y, 26f, mood)
            if (!g.out[p] && count == 1) {
                val bx = x + 22f
                val by2 = y - 22f
                c.drawPath(Path().apply { moveTo(bx, by2 - 11f); lineTo(bx + 11f, by2 + 9f); lineTo(bx - 11f, by2 + 9f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })
                CardArt.text(c, "!", bx, by2 + 3f, 12f, INK)
            }
            CardArt.text(c, NAMES[p], x, y + 41f, 13f, WHITE)
            if (g.out[p]) {
                CardArt.text(c, "FUORI", x, y + 66f, 14f, 0xFFFF8A96.toInt())
            } else {
                val side = if (x < 60f) 1 else if (x > W - 60f) -1 else 0
                val m = min(count, 5)
                c.save()
                if (side != 0) c.rotate(side * 90f, x, y + 78f)
                for (i in 0 until m) {
                    c.save()
                    c.rotate((i - (m - 1) / 2f) * 9f, x, y + 96f)
                    CardArt.back(c, RectF(x - 12f, y + 58f, x + 12f, y + 94f), false)
                    c.restore()
                }
                c.restore()
                // Numero di carte nel pallino.
                CardArt.dot(c, x + 23f, y + 21f, 11f, if (count == 1) GOLD else 0xFFE24B4B.toInt(), 2f, Color.WHITE)
                CardArt.text(c, "$count", x + 23f, y + 21f, if (count > 9) 10f else 12f, if (count == 1) DARK_TEXT else Color.WHITE)
            }
        }

        // Centro: mazzo a sinistra, scarti a destra.
        val cy = centerY
        val top = shownTop ?: g.top
        val halo = if (g.roulette) 0xFFFFFFFF.toInt() else CLASSIC[g.color]
        CardArt.glow(c, discardX, cy, 115f, alpha(halo, 0xB0))
        val since = (t - landedAt).toFloat()
        if (since in 0f..500f) {
            val k = since / 500f
            CardArt.stroke(c, alpha(Color.WHITE, ((1 - k) * 180).toInt()), 4f)
            c.drawCircle(discardX, cy, 62f + k * 60f, CardArt.pen)
        }
        val shownIdx = if (g.discard.lastOrNull() === top) g.discard.size - 1 else g.discard.size - 2
        for ((n, ang) in listOf(2 to 13f, 1 to -9f)) {
            val card = g.discard.getOrNull(shownIdx - n) ?: continue
            c.save()
            c.rotate(ang, discardX, cy)
            val r = RectF(discardX - 44f, cy - 66f, discardX + 44f, cy + 66f)
            CardArt.face(c, card, r, false)
            CardArt.box(c, r, 13f, 0x55081224)
            c.restore()
        }
        val deck = RectF(deckX - 36f, cy - 54f, deckX + 36f, cy + 54f)
        val canTake = mine && g.canTake
        CardArt.gbox(c, RectF(deckX - 40f, cy + 42f, deckX + 40f, cy + 64f), 8f, 0xFFD9DEE8.toInt(), 0xFF8E97A8.toInt(), 1.5f, INK)
        for (i in 2 downTo 1) CardArt.back(c, RectF(deck).apply { offset(0f, -i * 3f) })
        if (canTake) {
            CardArt.glow(c, deckX, cy, 70f + pulse * 8f, 0x66FFD23C)
            buttons += Button(deck) { act(g) { g.take() } }
        }
        CardArt.back(c, RectF(deck).apply { if (canTake) inset(-pulse * 2f, -pulse * 3f) })
        CardArt.icon(c, "cards", deckX - 14f, cy + 84f, 7f, 0xFFC8DAFF.toInt())
        CardArt.text(c, "${g.pileSize}", deckX + 4f, cy + 84f, 15f, WHITE, align = Paint.Align.LEFT)
        CardArt.face(c, top, RectF(discardX - 44f, cy - 66f, discardX + 44f, cy + 66f))
        val chip = RectF(discardX - 44f, cy + 78f, discardX + 44f, cy + 100f)
        CardArt.box(c, chip, 11f, 0xAA081A55.toInt(), 1.5f, CLASSIC[g.color])
        CardArt.dot(c, chip.left + 16f, chip.centerY(), 6f, CLASSIC[g.color], 1.5f, Color.WHITE)
        CardArt.text(c, SUIT_NAMES[g.color], chip.left + 30f, chip.centerY(), 12f, WHITE, align = Paint.Align.LEFT)

        // Freccia del giro, sopra le carte.
        val rx = abs(deckX - discardX) / 2 + 6f
        val ry = 30f
        val ax = (deckX + discardX) / 2
        val ay = cy - 78f
        val dir = g.direction
        CardArt.stroke(c, alpha(GOLD, 140 + (pulse * 100).toInt()), 4f)
        c.drawArc(RectF(ax - rx, ay - ry, ax + rx, ay + ry), 200f, 140f, false, CardArt.pen)
        val th = Math.toRadians(if (dir == 1) 340.0 else 200.0)
        var tx = (-rx * sin(th)).toFloat()
        var ty = (ry * cos(th)).toFloat()
        if (dir == -1) { tx = -tx; ty = -ty }
        c.save()
        c.translate(ax + (rx * cos(th)).toFloat(), ay + (ry * sin(th)).toFloat())
        c.rotate(Math.toDegrees(atan2(ty, tx).toDouble()).toFloat())
        c.drawPath(Path().apply { moveTo(8f, 0f); lineTo(-5f, -7f); lineTo(-5f, 7f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })
        c.restore()

        if (g.pending > 0) {
            val bx = discardX - 50f
            val by2 = cy - 62f
            CardArt.glow(c, bx, by2, 34f + pulse * 5f, 0xAAFF3B3B.toInt())
            CardArt.dot(c, bx, by2, 22f, 0xFFE24B4B.toInt(), 3f, Color.WHITE)
            CardArt.text(c, "+${g.pending}", bx, by2, 18f, Color.WHITE)
        }

        // Messaggio.
        val my = cy + 122f
        CardArt.box(c, RectF(92f, my - 16f, W - 20f, my + 16f), 16f, 0xB3081A55.toInt(), 1.5f, EDGE)
        val hint = oneGrace || mine && g.rules.callOne && !said && (g.hands[0].size == 2 || g.hands[0].any { card -> card.kind == Kind.DISCARD_ALL && g.hands[0].count { it.color == card.color } == g.hands[0].size - 1 })
        val shownMsg = if (oneGrace) "Premi THE ONE! subito!" else if (hint) "Premi THE ONE! e poi gioca" else message
        CardArt.text(c, shownMsg, (92f + W - 20f) / 2, my, if (shownMsg.length > 26) 11.5f else 14f, if (hint) GOLD else WHITE)

        // Bottoni sotto la mano.
        val hand = g.hands[0]
        val nearOne = hand.size == 2 || hand.any { card -> card.kind == Kind.DISCARD_ALL && hand.count { it.color == card.color } == hand.size - 1 }
        val canPass = mine && g.drawn != null && !g.rules.drawUntil
        val canOne = oneGrace || (mine && g.rules.callOne && nearOne)
        val by = h - 48f
        fun slot(r: RectF, label: String, col: IntArray, on: Boolean, tc: Int, a: () -> Unit) {
            val n = buttons.size
            gloss(c, r, label, col, 15f, null, false, tc, a)
            if (!on) {
                while (buttons.size > n) buttons.removeAt(buttons.size - 1)
                CardArt.box(c, r, r.height() * .28f, 0x99103070.toInt())
            }
        }
        slot(RectF(12f, by, 122f, by + 38f), if (g.pending > 0) "Prendi +${g.pending}" else "Pesca", BLUE, canTake, Color.WHITE) { act(g) { g.take() } }
        slot(RectF(130f, by, 230f, by + 38f), "Passa", STEEL, canPass, Color.WHITE) { act(g) { g.pass() } }
        if (canOne && (!said || oneGrace)) CardArt.glow(c, 293f, by + 19f, 62f + pulse * 10f, 0xAAFFD23C.toInt())
        slot(RectF(238f, by, 348f, by + 38f), if (said) "THE ONE! ✓" else "THE ONE!", if (said) GREEN else YELLOW, canOne, if (said) Color.WHITE else DARK_TEXT) { if (oneGrace) endGrace(true) else said = !said }

        // La mia mano a ventaglio; si scorre col dito quando è lunga.
        val nShown = shown(g, 0, t)
        val sorted = hand.sortedWith(compareBy({ if (it.isWild) 4 else it.color }, { it.kind.ordinal }, { it.number })).take(nShown)
        // Fino a 9 carte una fila; oltre, due file più piccole così si vedono tutte.
        val rows = if (sorted.size > 9) 2 else 1
        val cw = if (rows == 2) 60f else 76f
        val ch = cw * 1.5f
        val perRow = (sorted.size + rows - 1) / rows
        val step = if (perRow > 1) max(22f, min(56f, (W - 24f - cw) / (perRow - 1))) else 0f
        val span = cw + step * max(0, perRow - 1)
        maxScroll = max(0f, span - (W - 24f))
        scroll = scroll.coerceIn(0f, maxScroll)
        val left = if (maxScroll > 0) 12f - scroll else (W - span) / 2
        for (row in 0 until rows) {
            val first = row * perRow
            for (i in first until min(sorted.size, first + perRow)) {
                val card = sorted[i]
                val ok = mine && g.canPlay(card)
                val cx = left + (i - first) * step + cw / 2
                val dx = ((cx - W / 2) / (W / 2)).coerceIn(-1.3f, 1.3f)
                val bob = if (ok && ambient) sin(t / 300.0 + i).toFloat() * 2.5f else 0f
                val rowUp = (rows - 1 - row) * ch * .5f
                val cyc = h - 66f - ch / 2 - rowUp - (if (ok) 16f else 0f) + dx * dx * 8f + bob
                c.save()
                c.rotate(dx * 6f, cx, cyc)
                val r = RectF(cx - cw / 2, cyc - ch / 2, cx + cw / 2, cyc + ch / 2)
                if (ok) CardArt.box(c, RectF(r).apply { inset(-4f, -4f) }, 15f, alpha(GOLD, 120 + (pulse * 100).toInt()), 2.5f, GOLD)
                CardArt.face(c, card, r)
                if (mine && !ok) CardArt.box(c, r, cw * .15f, 0x88101830.toInt())
                c.restore()
                buttons += Button(RectF(cx - cw / 2, cyc - ch / 2, cx + cw / 2, cyc + ch / 2)) { choose(card) }
            }
        }

        // Il mio avatar, con il numero di carte.
        val ax0 = 40f
        val ay0 = h - 238f
        if (mine) CardArt.glow(c, ax0, ay0, 46f + pulse * 5f, 0xAAFFD23C.toInt())
        CardArt.dot(c, ax0, ay0, 25f, if (mine) GOLD else EDGE, 2f, Color.WHITE)
        CardArt.avatar(c, 0, ax0, ay0, 22f, if (g.out[0]) 3 else if (hand.size <= 2) 1 else 0)
        CardArt.dot(c, ax0 + 19f, ay0 + 17f, 11f, if (hand.size == 1) GOLD else 0xFFE24B4B.toInt(), 2f, Color.WHITE)
        CardArt.text(c, "${nShown}", ax0 + 19f, ay0 + 17f, if (nShown > 9) 10f else 12f, if (hand.size == 1) DARK_TEXT else Color.WHITE)

        // Carte in volo.
        var flying = false
        for (f in flights) {
            val k = ((t - f.start) / FLY).coerceIn(0f, 1f)
            if (k >= 1f) continue
            flying = true
            if (t < f.start) continue
            val e = 1 - (1 - k) * (1 - k) * (1 - k)
            val x = f.fx + (f.tx - f.fx) * e
            val y = f.fy + (f.ty - f.fy) * e - sin(PI * k).toFloat() * 34f
            val w = f.sw + (f.tw - f.sw) * e
            c.save()
            c.rotate((1 - e) * (if (f.tx > f.fx) 18f else -18f), x, y)
            val r = RectF(x - w / 2, y - w * .75f, x + w / 2, y + w * .75f)
            if (f.card == null) CardArt.back(c, r) else CardArt.face(c, f.card, r)
            c.restore()
        }
        if (flying) postInvalidateOnAnimation() else if (flights.isNotEmpty()) {
            flights.clear()
            shownTop = g.top
            postInvalidateOnAnimation()
        }

        // Scritte grandi: carte speciali, salti, colori, THE ONE!.
        pops.removeAll { t - it.at > POP }
        for (pop in pops) {
            val age = (t - pop.at).toFloat()
            if (age < 0f || done) continue
            val k = age / POP
            val grow = if (age < 250f) .5f + age / 500f else 1f + (age - 250f) / 8000f
            val alphaV = if (k < .75f) 255 else ((1 - k) / .25f * 255).toInt()
            c.saveLayerAlpha(0f, 0f, W, h, alphaV)
            val py = cy - 30f - k * 20f
            c.save()
            c.scale(grow, grow, W / 2, py)
            val size = if (pop.big) 56f else if (pop.text.length > 9) 30f else 42f
            if (pop.big) CardArt.box(c, RectF(18f, py - 50f, W - 18f, py + (if (pop.sub.isNotEmpty()) 66f else 50f)), 26f, 0xB3081A55.toInt(), 3f, GOLD)
            else {
                val half = min(W / 2 - 12f, size * .36f * pop.text.length + 26f)
                CardArt.box(c, RectF(W / 2 - half, py - size * .75f, W / 2 + half, py + (if (pop.sub.isNotEmpty()) 58f else size * .75f)), 22f, 0xC0081A55.toInt(), 2f, alpha(pop.color, 200))
            }
            CardArt.text(c, pop.text, W / 2, py, size, Color.WHITE, 0xFF081A55.toInt(), .28f, shader = CardArt.gold(py, size), glow = alpha(pop.color, 220))
            if (pop.sub.isNotEmpty()) CardArt.text(c, pop.sub, W / 2, py + 44f, 19f, Color.WHITE, 0xFF081A55.toInt(), .2f)
            c.restore()
            c.restore()
        }
        if (pops.isNotEmpty() && !done) postInvalidateOnAnimation()

        if (!flying) overlay(c, g, t)
        else if (ask != Ask.NONE || done) postInvalidateOnAnimation()
    }

    private fun veil(c: Canvas, title: String, height: Float = 260f) {
        // Coperto il tavolo, restano attivi solo i bottoni del riquadro.
        buttons.clear()
        CardArt.box(c, RectF(0f, 0f, W, h), 0f, 0xC0041044.toInt())
        val r = RectF(24f, h * .3f, 336f, h * .3f + height)
        CardArt.gbox(c, r, 22f, PANEL_TOP, PANEL_BOT, 2.5f, EDGE)
        CardArt.text(c, title, W / 2, r.top + 34f, 21f, GOLD)
    }

    private fun overlay(c: Canvas, g: Game, t: Long) {
        val top = h * .3f
        when {
            finished(g) -> if (t - finishedAt > 900) endScreen(c, g, t) else postInvalidateOnAnimation()
            ask == Ask.QUIT -> {
                veil(c, "Pausa", 200f)
                gloss(c, RectF(52f, top + 66f, 308f, top + 116f), "Continua", GREEN, 18f, null) { ask = Ask.NONE; schedule() }
                gloss(c, RectF(52f, top + 130f, 308f, top + 180f), "Esci", RED, 18f, null) { ask = Ask.NONE; screen = Screen.MENU }
            }
            ask == Ask.COLOR || (g.roulette && g.turn == 0) -> {
                veil(c, if (g.roulette) "Roulette: che colore?" else "Che colore?")
                for (i in 0..3) {
                    val x = 40f + (i % 2) * 142f
                    val y = top + 66f + (i / 2) * 92f
                    gloss(c, RectF(x, y, x + 140f, y + 80f), SUIT_NAMES[i], intArrayOf(lighter(CLASSIC[i], .2f), darker(CLASSIC[i], .3f)), 17f, null) {
                        if (g.roulette) act(g) { g.spin(i) }
                        else { chosenColor = i; ask = Ask.NONE; commit(-1) }
                    }
                }
            }
            ask == Ask.TARGET -> {
                val others = (1 until g.players).filter { !g.out[it] }
                veil(c, "Con chi scambi?", 80f + others.size * 46f)
                others.forEachIndexed { i, p ->
                    val y = top + 58f + i * 46f
                    gloss(c, RectF(48f, y, 312f, y + 38f), "${NAMES[p]} · ${g.hands[p].size} carte", BLUE, 15f, null) { commit(p) }
                }
            }
        }
    }

    private fun endScreen(c: Canvas, g: Game, t: Long) {
        buttons.clear()
        val win = g.winner == 0
        val out = g.out[0]
        background(c)
        val cx = W / 2
        val cy = 135f
        // Raggi e alone.
        if (win) {
            c.save()
            c.rotate((t / 40f) % 360f, cx, cy)
            val rays = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FFFD866 }
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val b = Math.toRadians(i * 30.0 + 11)
                val p = Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx + (330 * cos(a)).toFloat(), cy + (330 * sin(a)).toFloat())
                    lineTo(cx + (330 * cos(b)).toFloat(), cy + (330 * sin(b)).toFloat()); close()
                }
                c.drawPath(p, rays)
            }
            c.restore()
        }
        CardArt.glow(c, cx, cy, 170f, if (win) 0x88FFC93C.toInt() else 0x55E24B4B)
        if (win) {
            val s = 1f + if (ambient) sin(t / 400.0).toFloat() * .02f else 0f
            CardArt.trophy(c, cx, cy + 6f, 135f * s)
        } else {
            CardArt.avatar(c, looks[if (g.winner > 0) g.winner else 1], cx, cy, 58f, if (out) 3 else 1)
        }
        val title = if (win) "VITTORIA!" else if (out) "SEI FUORI!" else "SCONFITTA"
        val ty = 290f
        val shader = if (win) CardArt.gold(ty, 46f) else null
        CardArt.text(c, title, cx, ty, if (win) 46f else 40f, if (win) Color.WHITE else 0xFFFF7A86.toInt(), if (win) 0xFF7A1F10.toInt() else 0xFF3A0A12.toInt(), .2f, shader = shader, glow = if (win) 0xAAFF9A00.toInt() else 0)
        if (!win && !out) CardArt.text(c, "Vince ${NAMES[g.winner]}", cx, ty + 36f, 16f, WHITE)

        val pr = RectF(24f, ty + 50f, W - 24f, ty + 50f + 4 * 40f + 12f)
        panel(c, pr, 16f)
        val rows = listOf(
            Triple("cards", "Turni giocati", "$turns"),
            Triple("plus", "Carte pescate", "$drawnCards"),
            Triple("people", "Avversari", "$opponents"),
            Triple("bars", "Difficoltà", LEVELS[level]),
        )
        rows.forEachIndexed { i, (icon, name, value) ->
            val y = pr.top + 26f + i * 40f
            CardArt.icon(c, icon, pr.left + 24f, y, 8f, 0xFF4A9BE8.toInt())
            CardArt.text(c, name, pr.left + 46f, y, 15f, WHITE, align = Paint.Align.LEFT)
            if (i == 3) {
                CardArt.box(c, RectF(pr.right - 100f, y - 12f, pr.right - 14f, y + 12f), 12f, alpha(GOLD, 40), 1.5f, GOLD)
                CardArt.text(c, value, pr.right - 57f, y, 13f, GOLD)
            } else CardArt.text(c, value, pr.right - 18f, y, 17f, if (i == 0) GOLD else WHITE, align = Paint.Align.RIGHT)
            if (i < 3) CardArt.box(c, RectF(pr.left + 16f, y + 20f, pr.right - 16f, y + 21f), 0f, EDGE)
        }
        val by = pr.bottom + 18f
        gloss(c, RectF(24f, by, W - 24f, by + 50f), "Rivincita", BLUE, 18f, null) { start(mode) }
        gloss(c, RectF(24f, by + 62f, W - 24f, by + 112f), "Menu principale", STEEL, 17f, null) { screen = Screen.MENU }

        if (win && ambient) for (i in 0 until 46) {
            val x = ((i * 0.6180339f) % 1f) * W + sin(t / 700.0 + i).toFloat() * 14f
            val speed = 40f + (i * 37 % 60)
            val y = ((t / 1000f * speed + i * 53f) % (h + 40f)) - 20f
            c.save()
            c.rotate(t / 6f + i * 40f, x, y)
            CardArt.box(c, RectF(x - 4f, y - 6f, x + 4f, y + 6f), 2f, SUITS[i % 4])
            c.restore()
        }
        if (ambient) postInvalidateOnAnimation()
    }

    // ---- tocco ----

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / unit
        val y = e.y / unit
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = x; downY = y; lastX = x; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (screen == Screen.GAME && ask == Ask.NONE && downY > h - 200f && abs(x - downX) > 10f) dragging = true
                if (dragging) {
                    scroll = (scroll - (x - lastX)).coerceIn(0f, maxScroll)
                    invalidate()
                }
                lastX = x
            }
            MotionEvent.ACTION_UP -> if (!dragging && abs(x - downX) < 16f && abs(y - downY) < 16f) {
                // L'ultimo disegnato sta sopra.
                val hit = buttons.lastOrNull { it.rect.contains(x, y) }
                if (hit != null) {
                    fx("tap", 0, android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    performClick()
                    hit.action()
                    invalidate()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
