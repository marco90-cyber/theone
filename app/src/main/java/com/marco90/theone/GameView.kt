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

private enum class Screen { MENU, CUSTOM, SETTINGS, GAME }
private enum class Ask { NONE, COLOR, TARGET, QUIT }

private const val W = 360f
private val NAMES = arrayOf("Tu", "Pino", "Lulù", "Gigi", "Mimì", "Rocco")
private val MODES = arrayOf("Classica", "Senza pietà", "Su misura")
private val LEVELS = arrayOf("Facile", "Normale", "Difficile")
private val GOLD = 0xFFFFC93C.toInt()
private val WHITE = 0xFFF1F5FB.toInt()
private val GREY = 0xFF8FA3C0.toInt()
private val PANEL_TOP = 0xFF1F3354.toInt()
private val PANEL_BOT = 0xFF172845.toInt()
private val EDGE = 0xFF2F4A72.toInt()
private val BLUE = intArrayOf(0xFF4A9BE8.toInt(), 0xFF2160AE.toInt())
private val RED = intArrayOf(0xFFE24B4B.toInt(), 0xFF8E1F2A.toInt())
private val STEEL = intArrayOf(0xFF566377.toInt(), 0xFF333D4E.toInt())
private val GREEN = intArrayOf(0xFF37CC83.toInt(), 0xFF148555.toInt())
private val YELLOW = intArrayOf(0xFFFFD866.toInt(), 0xFFF0A000.toInt())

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

    init { CardArt.backStyle = prefs.getInt("back", 0) }

    private fun now() = SystemClock.uptimeMillis()

    fun pause() { running = false; removeCallbacks(botTurn) }
    fun resume() { running = true; schedule() }

    /** Tasto indietro: false se si può uscire dall'app. */
    fun back(): Boolean {
        when {
            ask != Ask.NONE -> { ask = Ask.NONE; schedule() }
            screen == Screen.CUSTOM || screen == Screen.SETTINGS -> screen = Screen.MENU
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
        screen = when (name) { "custom" -> Screen.CUSTOM; "settings" -> Screen.SETTINGS; else -> Screen.MENU }
        invalidate()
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
        schedule()
        invalidate()
    }

    private fun finished(g: Game) = g.over || g.out[0]

    private fun schedule() {
        removeCallbacks(botTurn)
        val g = game ?: return
        if (running && screen == Screen.GAME && ask != Ask.QUIT && !finished(g) && g.turn != 0) postDelayed(botTurn, 1100)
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
                landedAt = t + 340
                delay = 300
                if (e.player == 0) turns++
            }
            is Event.Drew -> {
                val (x, y) = seat(e.player)
                repeat(min(e.count, 8)) { flights += Flight(null, deckX, centerY, x, y, t + delay + it * 80L, 72f, if (e.player == 0) 80f else 30f) }
                told += "${NAMES[e.player]}: +${e.count}"
                if (e.player == 0) drawnCards += e.count
            }
            is Event.Out -> told += if (e.player == 0) "Sei fuori!" else "${NAMES[e.player]} è fuori!"
            is Event.Swapped -> told += "${NAMES[e.a]} scambia la mano con ${NAMES[e.b]}"
            is Event.Rotated -> told += "Le mani girano!"
            is Event.Forgot -> told += if (e.player == 0) "Non hai detto ONE!" else "${NAMES[e.player]} si è scordato ONE!"
            is Event.Skipped -> told += if (e.player == 0) "Salti il turno" else "${NAMES[e.player]} salta"
            is Event.Won -> {}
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
            val key = if (g.winner == 0) "won$mode" else "lost$mode"
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
        invalidate()
        schedule()
    }

    private fun choose(card: Card) {
        val g = game ?: return
        if (g.turn != 0 || !g.canPlay(card)) return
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
        act(g) { g.play(card, color, victim, declared) }
    }

    private fun wins() = (0..2).sumOf { prefs.getInt("won$it", 0) }
    private fun losses() = (0..2).sumOf { prefs.getInt("lost$it", 0) }

    // ---- pezzi di interfaccia ----

    private val deckX get() = 254f
    private val discardX get() = 150f
    private val centerY get() = h * .5f

    private fun seat(p: Int): Pair<Float, Float> {
        if (p == 0) return W / 2 to h - 70f
        val n = (game?.players ?: 2) - 1
        val sy = h * .3f
        val spots = when (n) {
            1 -> listOf(W / 2 to 104f)
            2 -> listOf(44f to sy, W - 44f to sy)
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
        CardArt.gbox(c, r, r.height() * .3f, 0xFF0E182B.toInt(), 0xFF111E34.toInt(), 1.5f, EDGE)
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
        if (on) CardArt.gbox(c, tr, 14f, 0xFF2FD3BE.toInt(), 0xFF139A8A.toInt()) else CardArt.box(c, tr, 14f, 0xFF2A3850.toInt(), 1.5f, EDGE)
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
        val g = android.graphics.LinearGradient(0f, 0f, 0f, h, 0xFF0C1729.toInt(), 0xFF162B4C.toInt(), Shader.TileMode.CLAMP)
        val p = Paint().apply { shader = g }
        c.drawRect(0f, 0f, W, h, p)
        CardArt.glow(c, W / 2, h * .3f, 260f, 0x2A4A9BE8)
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
            Screen.CUSTOM -> customScreen(c)
            Screen.SETTINGS -> settingsScreen(c)
            Screen.GAME -> table(c)
        }
        c.restore()
        if (ambient && screen != Screen.CUSTOM && screen != Screen.SETTINGS) postInvalidateOnAnimation()
    }

    private fun menu(c: Canvas) {
        logo(c, 62f)
        var y = max(210f, h * .27f)
        gloss(c, RectF(28f, y, 332f, y + 54f), MODES[0], BLUE, 19f, "cards", true) { start(0) }
        y += 66f
        gloss(c, RectF(28f, y, 332f, y + 54f), MODES[1], RED, 19f, "bolt", true) { start(1) }
        y += 66f
        gloss(c, RectF(28f, y, 332f, y + 54f), MODES[2], BLUE, 19f, "gear", true) { screen = Screen.CUSTOM }
        y += 66f
        gloss(c, RectF(28f, y, 332f, y + 54f), "Impostazioni", STEEL, 19f, "gear", false) { screen = Screen.SETTINGS }

        val top = h - 232f
        CardArt.gbox(c, RectF(0f, top, W, h), 0f, 0xFF132240.toInt(), 0xFF0E1A31.toInt())
        CardArt.box(c, RectF(0f, top, W, top + 1.5f), 0f, EDGE)
        CardArt.text(c, "Difficoltà:", 22f, top + 24f, 15f, WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, LEVELS[level], 112f, top + 24f, 15f, GOLD, align = Paint.Align.LEFT)
        segmented(c, RectF(18f, top + 40f, W - 18f, top + 78f), LEVELS.toList(), level) { level = it; prefs.edit().putInt("level", it).apply() }
        CardArt.text(c, "Avversari:", 22f, top + 102f, 15f, WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, "$opponents", 108f, top + 102f, 15f, GOLD, align = Paint.Align.LEFT)
        segmented(c, RectF(18f, top + 118f, W - 18f, top + 156f), (1..5).map { "$it" }, opponents - 1) { opponents = it + 1; prefs.edit().putInt("opponents", it + 1).apply() }

        // Profilo.
        val fy = h - 38f
        CardArt.box(c, RectF(0f, h - 52f, W, h), 0f, 0xFF0A1424.toInt())
        CardArt.avatar(c, 3, 34f, fy + 9f, 17f, 1)
        CardArt.text(c, "Ospite", 60f, fy + 2f, 15f, WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, "Giocatore", 60f, fy + 20f, 11f, GREY, align = Paint.Align.LEFT)
        val w = wins()
        val l = losses()
        CardArt.icon(c, "people", 208f, fy + 6f, 8f, 0xFF4A9BE8.toInt())
        CardArt.text(c, "$opponents", 224f, fy + 9f, 14f, WHITE, align = Paint.Align.LEFT)
        CardArt.trophy(c, 262f, fy + 5f, 15f)
        CardArt.text(c, "$w", 279f, fy + 9f, 14f, WHITE, align = Paint.Align.LEFT)
        CardArt.icon(c, "bars", 314f, fy + 8f, 8f, 0xFFFFB81F.toInt())
        CardArt.text(c, if (w + l == 0) "–" else "${w * 100 / (w + l)}%", 326f, fy + 9f, 14f, WHITE, align = Paint.Align.LEFT)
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
        gloss(c, RectF(16f, h - 74f, W - 16f, h - 20f), "Gioca", GREEN, 20f, null) { start(2) }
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
        switchRow(c, RectF(16f, 72f, W - 16f, 128f), "Animazioni vivaci", "pulsazioni, coriandoli e carte che fluttuano", ambient) {
            ambient = !ambient
            prefs.edit().putBoolean("ambient", ambient).apply()
        }
        val r = RectF(16f, 140f, W - 16f, 270f)
        panel(c, r)
        CardArt.text(c, "Dorso delle carte", r.left + 16f, r.top + 24f, 16f, WHITE, align = Paint.Align.LEFT)
        for (i in 0..3) {
            val x = r.left + 30f + i * 76f
            val card = RectF(x, r.top + 44f, x + 50f, r.top + 119f)
            if (i == CardArt.backStyle) CardArt.box(c, RectF(card).apply { inset(-5f, -5f) }, 12f, alpha(GOLD, 70), 2.5f, GOLD)
            val old = CardArt.backStyle
            CardArt.backStyle = i
            CardArt.back(c, card)
            CardArt.backStyle = old
            buttons += Button(RectF(card).apply { inset(-5f, -5f) }) { CardArt.backStyle = i; prefs.edit().putInt("back", i).apply() }
        }
        gloss(c, RectF(16f, 286f, W - 16f, 338f), "Azzera statistiche", RED, 16f, null) {
            val e = prefs.edit()
            for (i in 0..2) e.putInt("won$i", 0).putInt("lost$i", 0)
            e.apply()
        }
        CardArt.text(c, "Vinte ${wins()} · Perse ${losses()}", W / 2, 362f, 13f, GREY)
        CardArt.text(c, "TheOne è un gioco originale, non affiliato a Mattel né a UNO.", W / 2, h - 24f, 10f, GREY)
    }

    private fun table(c: Canvas) {
        val g = game ?: return
        val t = now()
        val done = finished(g)
        if (done && finishedAt == 0L) finishedAt = t
        val mine = g.turn == 0 && !done
        val pulse = if (ambient) .5f + .5f * sin(t / 230.0).toFloat() else .5f

        // Tavolo.
        CardArt.gbox(c, RectF(-60f, 70f, W + 60f, h - 170f), 240f, 0xFF1D3D6A.toInt(), 0xFF132A4D.toInt(), 2.5f, 0x44FFFFFF)

        // Barra in alto.
        CardArt.icon(c, "menu", 28f, 26f, 9f, WHITE)
        buttons += Button(RectF(0f, 0f, 64f, 56f)) { back() }
        val title = if (done) "Partita finita" else if (mine) "Tuo turno" else "Turno di ${NAMES[g.turn]}"
        CardArt.text(c, title, W / 2, 24f, 19f, if (mine) GOLD else WHITE)
        CardArt.text(c, MODES[mode], W / 2, 44f, 11f, GREY)

        // Avversari: ai lati e in alto.
        for (p in 1 until g.players) {
            val (x, y) = seat(p)
            val count = g.hands[p].size
            val active = g.turn == p && !done
            if (active) CardArt.glow(c, x, y, 48f + pulse * 6f, 0xAAFFC93C.toInt())
            val mood = when { g.out[p] -> 3; count <= 2 -> 1; count >= 15 -> 2; else -> 0 }
            CardArt.dot(c, x, y, 29f, if (active) GOLD else 0xFF4A6A9C.toInt())
            CardArt.avatar(c, p, x, y, 26f, mood)
            if (!g.out[p] && count == 1) {
                val bx = x + 22f
                val by2 = y - 22f
                c.drawPath(Path().apply { moveTo(bx, by2 - 11f); lineTo(bx + 11f, by2 + 9f); lineTo(bx - 11f, by2 + 9f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })
                CardArt.text(c, "!", bx, by2 + 3f, 12f, INK)
            }
            CardArt.text(c, NAMES[p], x, y + 41f, 13f, WHITE)
            if (g.out[p]) {
                CardArt.text(c, "FUORI", x, y + 66f, 14f, 0xFFFF6F7D.toInt())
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
                CardArt.icon(c, "cards", x - 12f, y + 108f, 7f, if (count == 1) GOLD else 0xFF9DB8E0.toInt())
                CardArt.text(c, "$count", x + 6f, y + 108f, 15f, if (count == 1) GOLD else WHITE, align = Paint.Align.LEFT)
            }
        }

        // Centro: scarti al centro, mazzo a destra.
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
        // Le carte già giocate restano sotto, un po' storte.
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
            CardArt.glow(c, deckX, cy, 70f + pulse * 8f, 0x66FFC93C)
            buttons += Button(deck) { act(g) { g.take() } }
        }
        CardArt.back(c, RectF(deck).apply { if (canTake) inset(-pulse * 2f, -pulse * 3f) })
        if (canTake) CardArt.text(c, if (g.pending > 0) "Prendi +${g.pending}" else "Pesca", deckX, cy + 84f, 14f, GOLD)
        else {
            CardArt.icon(c, "cards", deckX - 14f, cy + 84f, 7f, 0xFF9DB8E0.toInt())
            CardArt.text(c, "${g.pileSize}", deckX + 4f, cy + 84f, 15f, WHITE, align = Paint.Align.LEFT)
        }
        CardArt.face(c, top, RectF(discardX - 44f, cy - 66f, discardX + 44f, cy + 66f))
        val chip = RectF(discardX - 44f, cy + 78f, discardX + 44f, cy + 100f)
        CardArt.box(c, chip, 11f, 0xAA0A1424.toInt(), 1.5f, CLASSIC[g.color])
        CardArt.dot(c, chip.left + 16f, chip.centerY(), 6f, CLASSIC[g.color], 1.5f, Color.WHITE)
        CardArt.text(c, SUIT_NAMES[g.color], chip.left + 30f, chip.centerY(), 12f, WHITE, align = Paint.Align.LEFT)

        // Freccia del giro, sopra le carte.
        val rx = (deckX - discardX) / 2 + 6f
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
        val my = cy + 128f
        CardArt.box(c, RectF(30f, my - 16f, W - 30f, my + 16f), 16f, 0xB30A1424.toInt(), 1.5f, EDGE)
        CardArt.text(c, message, W / 2, my, if (message.length > 34) 12f else 14.5f, WHITE)

        // Bottoni sopra la mano.
        val by = h - 224f
        val hand = g.hands[0]
        val nearOne = hand.size == 2 || hand.any { card -> card.kind == Kind.DISCARD_ALL && hand.count { it.color == card.color } == hand.size - 1 }
        if (mine && g.rules.callOne && nearOne) {
            gloss(c, RectF(110f, by, 250f, by + 44f), if (said) "THE ONE! ✓" else "THE ONE!", if (said) GREEN else YELLOW, 17f, null, false, if (said) Color.WHITE else 0xFF3A2400.toInt()) { said = !said }
        }
        if (mine && g.drawn != null && !g.rules.drawUntil) {
            gloss(c, RectF(18f, by, 98f, by + 44f), "Passa", STEEL, 15f, null) { act(g) { g.pass() } }
        }

        // La mia mano a ventaglio; si scorre col dito quando è lunga.
        val cw = 84f
        val ch = 126f
        val step = if (hand.size > 1) max(30f, min(62f, (W - 24f - cw) / (hand.size - 1))) else 0f
        val span = cw + step * max(0, hand.size - 1)
        maxScroll = max(0f, span - (W - 24f))
        scroll = scroll.coerceIn(0f, maxScroll)
        val left = if (maxScroll > 0) 12f - scroll else (W - span) / 2
        val sorted = hand.sortedWith(compareBy({ if (it.isWild) 4 else it.color }, { it.kind.ordinal }, { it.number }))
        sorted.forEachIndexed { i, card ->
            val ok = mine && g.canPlay(card)
            val cx = left + i * step + cw / 2
            val dx = ((cx - W / 2) / (W / 2)).coerceIn(-1.3f, 1.3f)
            val bob = if (ok && ambient) sin(t / 300.0 + i).toFloat() * 2.5f else 0f
            val cyc = h - ch / 2 - 18f - (if (ok) 20f else 0f) + dx * dx * 16f + bob
            c.save()
            c.rotate(dx * 7f, cx, cyc)
            val r = RectF(cx - cw / 2, cyc - ch / 2, cx + cw / 2, cyc + ch / 2)
            if (ok) CardArt.box(c, RectF(r).apply { inset(-4f, -4f) }, 15f, alpha(GOLD, 120 + (pulse * 100).toInt()), 2.5f, GOLD)
            CardArt.face(c, card, r)
            if (mine && !ok) CardArt.box(c, r, cw * .15f, 0x88101830.toInt())
            c.restore()
            buttons += Button(RectF(cx - cw / 2, cyc - ch / 2, cx + cw / 2, cyc + ch / 2)) { choose(card) }
        }
        CardArt.text(c, "${hand.size} carte", W / 2, h - 9f, 12f, if (mine) GOLD else GREY)

        // Carte in volo.
        var flying = false
        for (f in flights) {
            val k = ((t - f.start) / 320f).coerceIn(0f, 1f)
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

        if (!flying) overlay(c, g, t)
        else if (ask != Ask.NONE || done) postInvalidateOnAnimation()
    }

    private fun veil(c: Canvas, title: String, height: Float = 260f) {
        // Coperto il tavolo, restano attivi solo i bottoni del riquadro.
        buttons.clear()
        CardArt.box(c, RectF(0f, 0f, W, h), 0f, 0xC0070D1A.toInt())
        val r = RectF(24f, h * .3f, 336f, h * .3f + height)
        CardArt.gbox(c, r, 22f, PANEL_TOP, PANEL_BOT, 2.5f, EDGE)
        CardArt.text(c, title, W / 2, r.top + 34f, 21f, GOLD)
    }

    private fun overlay(c: Canvas, g: Game, t: Long) {
        val top = h * .3f
        when {
            finished(g) -> if (t - finishedAt > 900) endScreen(c, g, t) else postInvalidateOnAnimation()
            ask == Ask.QUIT -> {
                veil(c, "Lasci la partita?", 200f)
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
            CardArt.avatar(c, if (g.winner > 0) g.winner else 3, cx, cy, 58f, if (out) 3 else 1)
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
        gloss(c, RectF(24f, by, W - 24f, by + 50f), "Gioca ancora", BLUE, 18f, null) { start(mode) }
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
                if (screen == Screen.GAME && ask == Ask.NONE && downY > h - 165f && abs(x - downX) > 10f) dragging = true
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
