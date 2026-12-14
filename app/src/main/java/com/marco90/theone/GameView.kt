package com.marco90.theone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class Screen { MENU, CUSTOM, GAME }
private enum class Ask { NONE, COLOR, TARGET, QUIT }

private const val W = 360f
private val NAMES = arrayOf("Tu", "Pino", "Lulù", "Gigi", "Mimì", "Rocco")
private val MODES = arrayOf("Classica", "Senza pietà", "Su misura")
private val LEVELS = arrayOf("Facile", "Normale", "Tosto")
private val YELLOW = 0xFFFFC93C.toInt()
private val PINK = 0xFFFF6FA5.toInt()
private val MINT = 0xFF3DDC97.toInt()
private val CREAM = 0xFFFFF6E3.toInt()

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

    private var unit = 1f
    private var h = 780f

    private class Button(val rect: RectF, val action: () -> Unit)
    private val buttons = mutableListOf<Button>()

    private class Flight(val card: Card?, val fx: Float, val fy: Float, val tx: Float, val ty: Float, val start: Long)
    private val flights = mutableListOf<Flight>()
    private var shownTop: Card? = null

    private var scroll = 0f
    private var maxScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false

    private val botTurn = Runnable { playBot() }

    private fun now() = SystemClock.uptimeMillis()

    fun pause() { running = false; removeCallbacks(botTurn) }
    fun resume() { running = true; schedule() }

    /** Tasto indietro: false se si può uscire dall'app. */
    fun back(): Boolean {
        when {
            ask != Ask.NONE -> { ask = Ask.NONE; schedule() }
            screen == Screen.CUSTOM -> screen = Screen.MENU
            screen == Screen.GAME -> if (game?.over == true || game?.out?.get(0) == true) screen = Screen.MENU else {
                ask = Ask.QUIT
                removeCallbacks(botTurn)
            }
            else -> return false
        }
        invalidate()
        return true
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
        scroll = 0f
        flights.clear()
        shownTop = g.top
        message = "Tocca a te!"
        schedule()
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
                flights += Flight(e.card, x, y, discardX, centerY, t)
                shownTop = before
                delay = 260
            }
            is Event.Drew -> {
                val (x, y) = seat(e.player)
                repeat(min(e.count, 8)) { flights += Flight(null, deckX, centerY, x, y, t + delay + it * 70L) }
                told += "${NAMES[e.player]}: +${e.count}"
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
        // All'ultima carta colore e avversario non contano più.
        val color = if (chosenColor >= 0) chosenColor else 0
        val victim = if (target >= 0) target else (1 until g.players).first { !g.out[it] }
        val declared = said
        act(g) { g.play(card, color, victim, declared) }
    }

    // ---- disegno ----

    private val deckX get() = 128f
    private val discardX get() = 232f
    private val centerY get() = h * .42f

    private fun seat(p: Int): Pair<Float, Float> {
        if (p == 0) return W / 2 to h - 70f
        val n = (game?.players ?: 2) - 1
        return W / n * (p - .5f) to 92f
    }

    private fun button(c: Canvas, r: RectF, label: String, color: Int, size: Float = 18f, action: () -> Unit) {
        val shadow = RectF(r).apply { offset(0f, 4f) }
        CardArt.box(c, shadow, r.height() * .35f, INK, 0f)
        CardArt.box(c, r, r.height() * .35f, color)
        CardArt.text(c, label, r.centerX(), r.centerY(), size, Color.WHITE)
        buttons += Button(RectF(r), action)
    }

    private fun logo(c: Canvas, y: Float) {
        c.save()
        c.rotate(-5f, W / 2, y)
        CardArt.text(c, "The", W / 2 - 62f, y - 8f, 42f, Color.WHITE, weight = .22f)
        CardArt.text(c, "One", W / 2 + 36f, y + 6f, 66f, YELLOW, weight = .2f)
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        unit = width / W
        h = height / unit
        buttons.clear()
        c.save()
        c.scale(unit, unit)
        c.drawColor(0xFF3B2A78.toInt())
        // Pois di sfondo.
        var row = 0
        var y = 20f
        while (y < h) {
            var x = if (row % 2 == 0) 20f else 50f
            while (x < W) { CardArt.dot(c, x, y, 5f, 0x14FFFFFF); x += 60f }
            y += 40f
            row++
        }
        when (screen) {
            Screen.MENU -> menu(c)
            Screen.CUSTOM -> customScreen(c)
            Screen.GAME -> table(c)
        }
        c.restore()
    }

    private fun menu(c: Canvas) {
        logo(c, h * .11f)
        val top = h * .2f
        for (i in 0..2) {
            val card = listOf(Card(0, 0, Kind.NUMBER, 7), Card(1, WILD, Kind.WILD10), Card(2, 3, Kind.REVERSE))[i]
            c.save()
            c.rotate((i - 1) * 16f, W / 2, top + 190f)
            CardArt.face(c, card, RectF(W / 2 - 34f + (i - 1) * 16f, top, W / 2 + 34f + (i - 1) * 16f, top + 104f))
            c.restore()
        }
        var y = top + 140f
        CardArt.text(c, "Avversari", W / 2, y, 15f, CREAM)
        y += 16f
        for (n in 1..5) {
            val x = 40f + (n - 1) * 58f
            button(c, RectF(x, y, x + 48f, y + 38f), "$n", if (n == opponents) PINK else 0xFF5B47A8.toInt()) {
                opponents = n
                prefs.edit().putInt("opponents", n).apply()
            }
        }
        y += 62f
        CardArt.text(c, "Difficoltà", W / 2, y, 15f, CREAM)
        y += 16f
        for (i in 0..2) {
            val x = 22f + i * 108f
            button(c, RectF(x, y, x + 100f, y + 38f), LEVELS[i], if (i == level) PINK else 0xFF5B47A8.toInt(), 15f) {
                level = i
                prefs.edit().putInt("level", i).apply()
            }
        }
        y += 64f
        button(c, RectF(40f, y, 320f, y + 54f), MODES[0], 0xFF2F8FFF.toInt(), 22f) { start(0) }
        y += 68f
        button(c, RectF(40f, y, 320f, y + 54f), MODES[1], 0xFFFF5A5F.toInt(), 22f) { start(1) }
        y += 68f
        button(c, RectF(40f, y, 320f, y + 54f), MODES[2], 0xFF22B573.toInt(), 22f) { screen = Screen.CUSTOM }
        val won = (0..2).sumOf { prefs.getInt("won$it", 0) }
        val lost = (0..2).sumOf { prefs.getInt("lost$it", 0) }
        CardArt.text(c, "Vinte $won · Perse $lost", W / 2, min(y + 84f, h - 16f), 14f, CREAM)
    }

    private fun customScreen(c: Canvas) {
        logo(c, 60f)
        CardArt.text(c, "Le tue regole", W / 2, 122f, 22f, CREAM)
        val rows = listOf(
            Triple("Mazzo grande", "168 carte, +6, +10 e roulette", custom.bigDeck),
            Triple("Accumulo", "rispondi a un \"pesca\" con uno uguale o più alto", custom.stacking),
            Triple("7 e 0", "7 scambia la mano, 0 le fa girare", custom.sevenZero),
            Triple("Pesca a oltranza", "peschi finché puoi giocare", custom.drawUntil),
            Triple("Fuori a 25", "con 25 carte sei eliminato", custom.mercy),
            Triple("Dichiara ONE!", "se lo scordi peschi 2", custom.callOne),
        )
        var y = 150f
        rows.forEachIndexed { i, (name, hint, on) ->
            val r = RectF(20f, y, 340f, y + 64f)
            CardArt.box(c, r, 18f, 0xFF4C3894.toInt())
            CardArt.text(c, name, 140f, y + 23f, 18f, Color.WHITE)
            CardArt.text(c, hint, 140f, y + 47f, 10.5f, CREAM, weight = 0f)
            CardArt.box(c, RectF(270f, y + 18f, 324f, y + 46f), 14f, if (on) MINT else 0xFF2A1F55.toInt())
            CardArt.dot(c, if (on) 310f else 284f, y + 32f, 11f, Color.WHITE, 2.5f)
            buttons += Button(r) { toggle(i) }
            y += 74f
        }
        y = min(y + 8f, h - 66f)
        button(c, RectF(20f, y, 112f, y + 50f), "Indietro", 0xFF5B47A8.toInt(), 15f) { screen = Screen.MENU }
        button(c, RectF(126f, y, 340f, y + 50f), "Gioca", 0xFF22B573.toInt(), 22f) { start(2) }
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

    private fun table(c: Canvas) {
        val g = game ?: return
        val t = now()
        val mine = g.turn == 0 && !finished(g)
        button(c, RectF(12f, 8f, 52f, 40f), "‹", 0xFF5B47A8.toInt(), 24f) { back() }
        CardArt.text(c, MODES[mode], W / 2, 24f, 16f, CREAM)

        // Avversari.
        val n = g.players - 1
        val slot = W / n
        for (p in 1 until g.players) {
            val x = seat(p).first
            val count = g.hands[p].size
            if (g.turn == p && !finished(g)) CardArt.box(c, RectF(x - min(slot / 2 - 3f, 46f), 48f, x + min(slot / 2 - 3f, 46f), 170f), 18f, 0x55FFC93C)
            val mood = when { g.out[p] -> 3; count <= 2 -> 1; count >= 15 -> 2; else -> 0 }
            CardArt.avatar(c, p, x, 84f, 26f, mood)
            CardArt.text(c, NAMES[p], x, 123f, 14f, Color.WHITE)
            if (g.out[p]) CardArt.text(c, "FUORI", x, 150f, 14f, PINK)
            else {
                val card = RectF(x - 13f, 135f, x + 9f, 166f)
                c.save(); c.rotate(14f, x, 160f); CardArt.back(c, card); c.restore()
                CardArt.back(c, card)
                CardArt.text(c, "$count", x + 20f, 154f, 17f, if (count == 1) YELLOW else Color.WHITE)
            }
        }

        // Centro: mazzo e scarti.
        val cy = centerY
        val halo = if (g.roulette) 0x66FFFFFF else (SUITS[g.color] and 0x00FFFFFF) or (0x66 shl 24)
        CardArt.dot(c, discardX, cy, 74f, halo)
        val deck = RectF(deckX - 40f, cy - 60f, deckX + 40f, cy + 60f)
        CardArt.back(c, RectF(deck).apply { offset(-5f, -5f) })
        CardArt.back(c, deck)
        if (mine && !g.roulette && g.drawn == null) {
            buttons += Button(deck) { act(g) { g.take() } }
            CardArt.text(c, if (g.pending > 0) "Prendi +${g.pending}" else "Pesca", deckX, cy + 78f, 15f, YELLOW)
        }
        CardArt.face(c, shownTop ?: g.top, RectF(discardX - 40f, cy - 60f, discardX + 40f, cy + 60f))
        CardArt.shape(c, g.color, discardX - 30f, cy + 82f, 8f, SUITS[g.color])
        CardArt.text(c, SUIT_NAMES[g.color], discardX + 8f, cy + 82f, 15f, SUITS[g.color])
        CardArt.text(c, if (g.direction == 1) "Giro ↻" else "Giro ↺", 46f, cy, 13f, CREAM)
        if (g.pending > 0) {
            CardArt.dot(c, 316f, cy, 30f, 0xFFFF5A5F.toInt(), 3f)
            CardArt.text(c, "+${g.pending}", 316f, cy, 22f, Color.WHITE)
        }
        CardArt.text(c, message, W / 2, cy + 112f, if (message.length > 34) 13f else 16f, Color.WHITE)

        // Bottoni sopra la mano.
        val by = h - 214f
        val hand = g.hands[0]
        val nearOne = hand.size == 2 || hand.any { card -> card.kind == Kind.DISCARD_ALL && hand.count { it.color == card.color } == hand.size - 1 }
        if (mine && g.rules.callOne && nearOne) {
            button(c, RectF(220f, by, 340f, by + 46f), if (said) "ONE! ✓" else "ONE!", if (said) 0xFF22B573.toInt() else PINK, 20f) { said = !said }
        }
        if (mine && g.drawn != null && !g.rules.drawUntil) {
            button(c, RectF(20f, by, 140f, by + 46f), "Passa", 0xFF5B47A8.toInt()) { act(g) { g.pass() } }
        }

        // La mia mano: si scorre con il dito quando è lunga.
        val cw = 72f
        val ch = 108f
        val step = if (hand.size > 1) max(30f, min(60f, (W - 24f - cw) / (hand.size - 1))) else 0f
        val span = cw + step * max(0, hand.size - 1)
        maxScroll = max(0f, span - (W - 24f))
        scroll = scroll.coerceIn(0f, maxScroll)
        val left = if (maxScroll > 0) 12f - scroll else (W - span) / 2
        val sorted = hand.sortedWith(compareBy({ if (it.isWild) 4 else it.color }, { it.kind.ordinal }, { it.number }))
        sorted.forEachIndexed { i, card ->
            val ok = mine && g.canPlay(card)
            val x = left + i * step
            val y = h - ch - 26f - if (ok) 18f else 0f
            val r = RectF(x, y, x + cw, y + ch)
            CardArt.face(c, card, r)
            if (mine && !ok) CardArt.box(c, r, cw * .14f, 0x77190F35, 0f)
            val hit = RectF(r)
            buttons += Button(hit) { choose(card) }
        }
        if (mine) CardArt.text(c, "${hand.size} carte", W / 2, h - 12f, 13f, YELLOW)
        else CardArt.text(c, "${hand.size} carte", W / 2, h - 12f, 13f, CREAM)

        // Carte in volo.
        var flying = false
        for (f in flights) {
            val k = ((t - f.start) / 260f).coerceIn(0f, 1f)
            if (k >= 1f) continue
            flying = true
            if (t < f.start) continue
            val e = 1 - (1 - k) * (1 - k)
            val x = f.fx + (f.tx - f.fx) * e
            val y = f.fy + (f.ty - f.fy) * e
            val r = RectF(x - 32f, y - 48f, x + 32f, y + 48f)
            if (f.card == null) CardArt.back(c, r) else CardArt.face(c, f.card, r)
        }
        if (flying) postInvalidateOnAnimation() else if (flights.isNotEmpty()) {
            flights.clear()
            shownTop = g.top
            postInvalidateOnAnimation()
        }

        if (!flying) overlay(c, g)
        else if (ask != Ask.NONE || finished(g)) postInvalidateOnAnimation()
    }

    private fun veil(c: Canvas, title: String) {
        // Coperto il tavolo, restano attivi solo i bottoni del riquadro.
        buttons.clear()
        CardArt.box(c, RectF(0f, 0f, W, h), 0f, 0xB0140C2E.toInt(), 0f)
        CardArt.box(c, RectF(24f, h * .3f, 336f, h * .3f + 260f), 26f, 0xFF4C3894.toInt(), 4f)
        CardArt.text(c, title, W / 2, h * .3f + 38f, 22f, YELLOW)
    }

    private fun overlay(c: Canvas, g: Game) {
        val top = h * .3f
        when {
            finished(g) -> {
                veil(c, if (g.winner == 0) "Hai vinto! 🎉" else if (g.out[0]) "Sei fuori!" else "Vince ${NAMES[g.winner]}")
                CardArt.avatar(c, if (g.winner > 0) g.winner else 3, W / 2, top + 100f, 36f, if (g.winner == 0) 2 else 1)
                button(c, RectF(60f, top + 152f, 300f, top + 196f), "Rivincita", 0xFF22B573.toInt()) { start(mode) }
                button(c, RectF(60f, top + 208f, 300f, top + 248f), "Menu", 0xFF5B47A8.toInt()) { screen = Screen.MENU }
            }
            ask == Ask.QUIT -> {
                veil(c, "Lasci la partita?")
                button(c, RectF(60f, top + 90f, 300f, top + 138f), "Continua", 0xFF22B573.toInt()) { ask = Ask.NONE; schedule() }
                button(c, RectF(60f, top + 160f, 300f, top + 208f), "Esci", 0xFFFF5A5F.toInt()) { ask = Ask.NONE; screen = Screen.MENU }
            }
            ask == Ask.COLOR || (g.roulette && g.turn == 0) -> {
                veil(c, if (g.roulette) "Roulette: che colore?" else "Che colore?")
                for (i in 0..3) {
                    val x = 46f + (i % 2) * 140f
                    val y = top + 68f + (i / 2) * 88f
                    button(c, RectF(x, y, x + 128f, y + 74f), SUIT_NAMES[i], SUITS[i], 18f) {
                        if (g.roulette) act(g) { g.spin(i) }
                        else {
                            chosenColor = i
                            ask = Ask.NONE
                            commit(-1)
                        }
                    }
                }
            }
            ask == Ask.TARGET -> {
                veil(c, "Con chi scambi?")
                val others = (1 until g.players).filter { !g.out[it] }
                others.forEachIndexed { i, p ->
                    val y = top + 66f + i * 38f
                    button(c, RectF(60f, y, 300f, y + 32f), "${NAMES[p]} · ${g.hands[p].size} carte", 0xFF2F8FFF.toInt(), 15f) { commit(p) }
                }
            }
        }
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
