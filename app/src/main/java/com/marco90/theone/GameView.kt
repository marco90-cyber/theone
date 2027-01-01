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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private enum class Screen { MENU, CONFIG, CUSTOM, SETTINGS, STATS, GOALS, HELP, GAME }
private enum class Ask { NONE, COLOR, TARGET, QUIT }

private const val W = 360f
/** Quanto bisogna sollevare una carta per giocarla. */
private const val PLAY_LIFT = 70f
/** Sotto questa altezza (tablet) si rimpicciolisce tutto e si centra, invece di accavallare. */
private const val MIN_H = 700f
private val CUPS = intArrayOf(0, 200, 500)
private val SAY_HIT = listOf("Ahia!", "Ma dai!", "Me la paghi!", "Nooo!", "Che botta!")
private val SAY_SKIP = listOf("Uffa!", "Ehi!", "E io?", "Vabbè…")
private val SAY_GIVE = listOf("Tieni!", "Un regalino!", "Ops!", "Buon appetito!")
private val SAY_ONE = listOf("Ci siamo quasi!", "Attenti a me!", "Ho quasi vinto!")
private val SAY_LAUGH = listOf("Ah ah!", "Te lo sei scordato!", "Beccato!")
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
private val RULE_NAMES = listOf("Mazzo grande", "Accumulo +N", "0 e 7 speciali", "Pesca a oltranza", "Fuori a 25 carte", "Dichiara ONE", "+4 solo se serve")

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
        strictFour = prefs.getBoolean("strictFour", false),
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

    private val progress = Progress(prefs)
    private var myLook = prefs.getInt("look", 0).coerceIn(0, CardArt.looksCount - 1)
    /** Punti da raggiungere scelti dal giocatore (0 = una mano sola) e quelli della partita in corso. */
    private var goal = prefs.getInt("goal", 0)
    private var cup = 0
    private val scores = IntArray(6)
    private var round = 1
    private var matchLevel = level
    private var maxHand = 0
    private var biggestHit = 0
    private var knockouts = 0
    private var lastHitter = -1
    private var reward: Pair<Int, List<Int>>? = null
    private var saved: String? = prefs.getString("saved", null)
    private var helpFrom = Screen.SETTINGS
    private var helpPage = 0
    /** Chi ha cominciato questa mano: nella prossima tocca a quello dopo. */
    private var starter = 0
    private var wipeAsked = false
    private var oneOk = false
    private var oneSaid = false

    private val spd get() = when (speed) { 0 -> 1.5f; 2 -> .6f; else -> 1f }
    private val FLY get() = 650f * spd
    private val STEP get() = (120 * spd).toLong()
    private val POP get() = 1700f * spd
    private var dealEnd = 0L
    private var dealStart = 0L
    private class Pop(val text: String, val sub: String, val color: Int, val at: Long, val big: Boolean, val life: Float)
    private val pops = mutableListOf<Pop>()

    /** Per le prove: se falso le carte sono già distribuite. */
    var animateDeal = true

    /** Per le prove: chi comincia (-1 = a sorte). */
    var firstPlayer = -1

    private var unit = 1f
    private var h = 780f
    /** Margine ai lati quando lo schermo è largo. */
    private var ox = 0f

    // Mano: dove si trova ora ogni carta (scivolano al loro posto) e quella tenuta col dito.
    private class Spot(var x: Float, var y: Float, val born: Long)
    private val spots = HashMap<Int, Spot>()
    private val slots = mutableListOf<Pair<RectF, Card>>()
    private var handFrom: Pair<Float, Float>? = null
    private var held: Card? = null
    private var lifted = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var lastFrame = 0L
    private var noId = -1
    private var noAt = 0L

    // Effetti del tavolo.
    private var tint = CLASSIC[3]
    private var shakeAt = -10000L
    private var burstColor = GOLD
    private var burstBig = false
    private var pressed: RectF? = null
    private class Say(val player: Int, val text: String, val at: Long)
    private val says = mutableListOf<Say>()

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

    init {
        CardArt.backStyle = prefs.getInt("back", 0).let { if (it in 0..7 && progress.backOpen(it)) it else 0 }
        CardArt.marks = prefs.getBoolean("marks", false)
    }

    private fun now() = SystemClock.uptimeMillis()

    fun pause() { running = false; removeCallbacks(botTurn); removeCallbacks(graceEnd); store() }
    fun resume() { running = true; if (oneGrace) postDelayed(graceEnd, 2500) else schedule() }

    /** Tasto indietro: false se si può uscire dall'app. */
    fun back(): Boolean {
        when {
            ask != Ask.NONE -> { ask = Ask.NONE; schedule() }
            screen == Screen.CUSTOM -> screen = Screen.CONFIG
            screen == Screen.GOALS -> screen = Screen.STATS
            screen == Screen.HELP -> { screen = helpFrom; schedule() }
            screen == Screen.CONFIG || screen == Screen.SETTINGS || screen == Screen.STATS -> { wipeAsked = false; screen = Screen.MENU }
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
            "config" -> Screen.CONFIG; "custom" -> Screen.CUSTOM; "settings" -> Screen.SETTINGS; "stats" -> Screen.STATS; "goals" -> Screen.GOALS; "help", "help2" -> Screen.HELP
            else -> Screen.MENU
        }
        helpPage = if (name == "help2") 1 else 0
        invalidate()
    }

    fun debugSetup(opp: Int, lvl: Int) {
        opponents = opp.coerceIn(1, 5)
        level = lvl.coerceIn(0, 2)
    }

    fun debugCup(points: Int) { goal = points }

    fun debugHold(up: Float) {
        val (r, card) = slots.last { game?.canPlay(it.second) == true }
        held = card; lifted = true; fingerX = r.centerX() - 60f; fingerY = r.centerY() - up
    }

    fun startGame(m: Int) = start(m)

    fun debugReload() { store(); restore() }

    /** Per le prove: il giocatore gioca l'ultima carta e vince. */
    fun debugWin() {
        val g = game ?: return
        val last = Card(9999, g.top.color, Kind.NUMBER, 3)
        g.rig(List(g.players) { if (it == 0) listOf(last) else g.hands[it].toList() }, Card(9998, g.top.color, Kind.NUMBER, 5))
        act(g) { g.play(last) }
    }

    /** Per le prove: ho in mano un 7 o uno 0 più altre tre carte; con [victim] lo gioco subito. */
    fun debugSpecial(number: Int, victim: Int = -1) {
        val g = game ?: return
        val card = Card(9990, g.top.color, Kind.NUMBER, number)
        val mine = listOf(card, Card(9991, 1, Kind.NUMBER, 2), Card(9992, 3, Kind.SKIP), Card(9993, 0, Kind.NUMBER, 9))
        g.rig(List(g.players) { if (it == 0) mine else g.hands[it].toList() }, Card(9998, g.top.color, Kind.NUMBER, 5))
        if (victim < 0) choose(card) else act(g) { g.play(card, target = victim) }
    }

    fun autoplaySome(moves: Int) {
        val g = game ?: return
        repeat(moves) { if (!finished(g)) act(g) { bot.move(g) } }
    }

    fun autoplayAll() {
        val g = game ?: return
        var n = 0
        while (!finished(g) && n++ < 5000) act(g) { bot.move(g) }
    }

    // ---- partita ----

    /** Con le mani enormi di "Senza pietà" i punti volano: il traguardo del torneo è più alto. */
    private fun target(goal: Int = this.goal) = if (!rules().mercy) goal else when (goal) { 0 -> 0; 200 -> 500; else -> 1000 }

    private fun rules() = when (mode) { 0 -> Rules.CLASSIC; 1 -> Rules.NO_MERCY; else -> custom }

    private fun store() {
        val g = game ?: return
        // Una partita finita non si riprende, un torneo ancora aperto sì.
        saved = if (finished(g) && !(cup > 0 && cupWinner() < 0)) null else listOf(
            mode, matchLevel, cup, scores.joinToString(","), looks.joinToString(","), NAMES.joinToString(","),
            turns, drawnCards, maxHand, biggestHit, knockouts, if (recorded) 1 else 0, round, g.save(), starter,
        ).joinToString("|")
        prefs.edit().putString("saved", saved).apply()
    }

    private fun restore() {
        val f = saved?.split("|") ?: return
        val g = try {
            val g = Game.load(f[13])!!
            mode = f[0].toInt(); matchLevel = f[1].toInt(); cup = f[2].toInt()
            f[3].split(",").forEachIndexed { i, s -> scores[i] = s.toInt() }
            looks = f[4].split(",").map { it.toInt() }.toIntArray()
            NAMES = f[5].split(",").toTypedArray()
            turns = f[6].toInt(); drawnCards = f[7].toInt(); maxHand = f[8].toInt(); biggestHit = f[9].toInt()
            knockouts = f[10].toInt(); recorded = f[11] == "1"; round = f[12].toInt()
            starter = f.getOrNull(14)?.toInt() ?: 0
            looks[0] = myLook
            g
        } catch (_: Exception) {
            saved = null
            prefs.edit().remove("saved").apply()
            return
        }
        bot = Bot(matchLevel)
        clearTable(g)
        dealEnd = 0
        message = if (g.turn == 0) "Tocca a te!" else "Tocca a ${NAMES[g.turn]}"
        schedule()
        invalidate()
    }

    private fun cupWinner() = if (cup == 0) -1 else (0 until (game?.players ?: 0)).firstOrNull { scores[it] >= cup } ?: -1

    private fun clearTable(g: Game) {
        game = g
        screen = Screen.GAME
        ask = Ask.NONE
        said = false
        finishedAt = 0
        scroll = 0f
        flights.clear(); pops.clear(); says.clear(); spots.clear()
        held = null
        lifted = false
        handFrom = null
        reward = null
        lastHitter = -1
        shownTop = g.top
        tint = CLASSIC[g.color]
        oneGrace = false
        removeCallbacks(graceEnd)
    }

    private fun start(m: Int) {
        mode = m
        matchLevel = level
        cup = target()
        scores.fill(0)
        round = 1
        // Avversari a caso: il nome rispecchia sempre il sesso dell'avatar.
        val faces = (0 until CardArt.looksCount).filter { it != myLook }.shuffled()
        val male = MALE_NAMES.shuffled().toMutableList()
        val female = FEMALE_NAMES.shuffled().toMutableList()
        looks = IntArray(6)
        looks[0] = myLook
        val names = arrayOf("Tu", "", "", "", "", "")
        for (p in 1..opponents) {
            looks[p] = faces[p - 1]
            names[p] = if (CardArt.isFemale(looks[p])) female.removeAt(0) else male.removeAt(0)
        }
        NAMES = names
        // La prima mano comincia a sorte, le altre a turno.
        starter = if (firstPlayer >= 0) firstPlayer else (0..opponents).random()
        deal(Game(opponents + 1, rules(), first = starter))
    }

    /** Nuova mano dello stesso torneo: restano avversari e punti. */
    private fun nextRound() {
        val g = game ?: return
        round++
        starter = (starter + 1) % g.players
        deal(Game(g.players, g.rules, first = starter))
    }

    private fun deal(g: Game) {
        bot = Bot(matchLevel)
        clearTable(g)
        recorded = false
        turns = 0
        drawnCards = 0
        maxHand = HAND
        biggestHit = 0
        knockouts = 0
        message = if (g.turn == 0) "Cominci tu!" else "Comincia ${NAMES[g.turn]}"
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
        if (running && !oneGrace && screen == Screen.GAME && ask != Ask.QUIT && !finished(g) && g.turn != 0) {
            // Dopo una carta normale si va svelti; se c'è una scritta grande si lascia il tempo di leggerla.
            val read = (pops.maxOfOrNull { it.at + (it.life * .75f).toLong() } ?: 0L) - now()
            postDelayed(botTurn, max(max((1450 * spd).toLong(), read), dealEnd - now() + 900))
        }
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
        var hitter = if (g.pending > 0) lastHitter else -1
        handFrom = deckX to centerY
        g.events.clear()
        move()
        flights.clear()
        shownTop = g.top
        val t = now()
        val told = mutableListOf<String>()
        var delay = 0L
        for (e in g.events) when (e) {
            is Event.Played -> {
                val own = if (e.player == 0) spots.remove(e.card.id) else null
                val (x, y) = own?.let { it.x to it.y } ?: seat(e.player)
                if (e.card.kind.draw > 0) {
                    hitter = e.player; lastHitter = e.player
                    if (e.player != 0) say(e.player, SAY_GIVE, t + FLY.toLong(), 3)
                }
                burstColor = if (e.card.isWild) GOLD else CLASSIC[e.card.color]
                burstBig = e.card.kind != Kind.NUMBER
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
                if (e.count >= 2) {
                    fx("hit", delay + 200, if (e.player == 0) android.view.HapticFeedbackConstants.LONG_PRESS else 0)
                    if (e.player == 0) shakeAt = t + delay + 200 else if (!g.out[e.player]) say(e.player, SAY_HIT, t + delay + 500, 2)
                }
                if (hitter == 0 && e.player != 0) biggestHit = max(biggestHit, e.count)
                val (x, y) = seat(e.player)
                // Le mie carte pescate scivolano da sole dal mazzo alla mano.
                if (e.player != 0) repeat(min(e.count, 8)) { flights += Flight(null, deckX, centerY, x, y, t + delay + it * 170L, 72f, 30f) }
                if (e.count < 2) told += "${NAMES[e.player]}: +${e.count}"
                if (e.count >= 2) setPop(if (e.player == 0) "PESCHI +${e.count}" else "${NAMES[e.player].uppercase()} PESCA +${e.count}", "", 0xFFFF5252.toInt(), t, false)
                if (e.player == 0) drawnCards += e.count
            }
            is Event.Out -> {
                if (hitter == 0 && e.player != 0) knockouts++
                setPop(if (e.player == 0) "SEI FUORI!" else "${NAMES[e.player].uppercase()} È FUORI!", "", 0xFFFF5252.toInt(), t + delay + FLY.toLong(), false)
            }
            is Event.Swapped -> {
                val other = if (e.a == 0) e.b else if (e.b == 0) e.a else -1
                if (other > 0) handFrom = seat(other)
                passHand(e.a, e.b, g.hands[e.b].size, t + delay)
                passHand(e.b, e.a, g.hands[e.a].size, t + delay)
                setPop("SCAMBIO!", if (other > 0) swapText(g, other, other) else "${NAMES[e.a]} e ${NAMES[e.b]}\nsi scambiano le carte", GOLD, t + delay, false, 1.7f)
            }
            is Event.Rotated -> {
                val alive = (0 until g.players).filter { !g.out[it] }
                for (p in alive) passHand(p, g.next(p), g.hands[g.next(p)].size, t + delay)
                val giver = alive.firstOrNull { g.next(it) == 0 }
                if (giver != null && !g.out[0]) handFrom = seat(giver)
                if (giver != null && !g.out[0]) setPop("MANI IN GIRO!", swapText(g, giver, g.next(0)), GOLD, t + delay, false, 1.7f)
            }
            is Event.Forgot -> {
                if (e.player == 0) say((1 until g.players).filter { !g.out[it] }.random(), SAY_LAUGH, t + 300, 1)
                setPop(if (e.player == 0) "NON HAI DETTO ONE!" else "${NAMES[e.player].uppercase()} SI È SCORDATO ONE!", "pesca 2 carte", 0xFFFF5252.toInt(), t, false)
            }
            is Event.Skipped -> {
                fx("skip", delay + FLY.toLong() / 2)
                if (e.player != 0) say(e.player, SAY_SKIP, t + delay + FLY.toLong(), 2)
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
            if (e.player != 0) say(e.player, SAY_ONE, t + FLY.toLong() + POP.toLong(), 2)
            fx("one", FLY.toLong(), android.view.HapticFeedbackConstants.LONG_PRESS)
        }
        if (g.drawn != null && who == 0) told += "Gioca la carta pescata" + if (g.rules.drawUntil) "" else " o passa"
        message = when {
            told.isNotEmpty() -> told.takeLast(2).joinToString(" · ")
            g.turn == 0 -> "Tocca a te!"
            else -> "Tocca a ${NAMES[g.turn]}"
        }
        if (g.turn != who || g.turn != 0) said = false
        maxHand = max(maxHand, g.hands[0].size)
        if (finished(g) && !recorded) {
            if (cup > 0) {
                // In un torneo la mano si conclude anche se sono fuori: qualcuno deve prendere i punti.
                val quick = Bot(1)
                while (!g.over) quick.move(g)
                scores[g.winner] += g.roundPoints()
            }
            val done = progress.record(Result(g.winner == 0, mode, matchLevel, g.players - 1, turns, maxHand, biggestHit, knockouts, cupWinner() == 0))
            reward = done
            if (done.second.isNotEmpty()) fx("goal", 2300)
            recorded = true
            finishedAt = t
            fx(if (g.winner == 0) "win" else "lose", 900, android.view.HapticFeedbackConstants.LONG_PRESS)
            val key = if (g.winner == 0) "won$mode" else "lost$mode"
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
        store()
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
            // Il 7 e lo 0 li raccontano gli eventi, che sanno chi prende cosa.
            Kind.NUMBER -> ""
        }
        val shownText = text.ifEmpty { fallback }
        if (shownText.isEmpty()) return
        setPop(shownText, sub, if (color != -1) color else if (card.isWild) GOLD else CLASSIC[card.color], at, false)
    }

    /** Le scritte si mettono in fila, così si leggono una dopo l'altra. */
    private fun setPop(text: String, sub: String, color: Int, at: Long, big: Boolean, longer: Float = 1f) {
        val start = max(at, pops.maxOfOrNull { it.at + (it.life * .8f).toLong() } ?: 0L)
        pops += Pop(text, sub, color, start, big, POP * longer)
    }

    private fun cards(n: Int) = if (n == 1) "1 carta" else "$n carte"

    /** Chi mi ha dato la sua mano e a chi è andata la mia (le mani sono già passate). */
    private fun swapText(g: Game, giver: Int, taker: Int): String {
        val got = "Ricevi ${cards(g.hands[0].size)} da ${NAMES[giver]}"
        val n = g.hands[taker].size
        return if (giver == taker) "$got\ne gliene dai $n"
        else "$got\n" + (if (n == 1) "La tua va a " else "Le tue $n vanno a ") + NAMES[taker]
    }

    /** Una mano che cambia padrone vola da un posto all'altro (la mia nuova scivola già da sola). */
    private fun passHand(from: Int, to: Int, count: Int, at: Long) {
        if (to == 0) return
        val (fx, fy) = seat(from)
        val (tx, ty) = seat(to)
        repeat(min(count, 6)) { flights += Flight(null, fx, fy, tx, ty, at + it * 110L, if (from == 0) 80f else 30f, 30f) }
    }

    /** Una battuta di un avversario, circa una volta su [every]. */
    private fun say(p: Int, lines: List<String>, at: Long, every: Int) {
        if (!ambient || (0 until every).random() != 0) return
        says.removeAll { it.player == p }
        says += Say(p, lines.random(), at)
    }

    /** Spiega perché la carta non si può giocare. */
    private fun deny(g: Game, card: Card) {
        noId = card.id
        noAt = now()
        fx("no")
        message = when {
            g.pending > 0 && !g.rules.stacking -> "Devi pescare"
            g.pending > 0 -> "Rispondi con un + uguale o più alto"
            g.drawn != null && g.drawn?.id != card.id -> "Puoi giocare solo la carta pescata"
            card.kind == Kind.WILD4 -> "Hai ancora del ${SUIT_NAMES[g.color].lowercase()}: niente +4"
            g.top.kind == Kind.NUMBER -> "Serve ${SUIT_NAMES[g.color].lowercase()} o un ${g.top.number}"
            g.top.isWild -> "Serve una carta di colore ${SUIT_NAMES[g.color].lowercase()}"
            else -> "Serve ${SUIT_NAMES[g.color].lowercase()} o lo stesso simbolo"
        }
    }

    private fun choose(card: Card) {
        val g = game ?: return
        if (g.turn != 0 || finished(g) || now() < dealEnd || g.roulette) return
        if (!g.canPlay(card)) { deny(g, card); return }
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

    private val deckX get() = 122f
    private val discardX get() = 230f
    private val centerY get() = h * .5f

    private fun seat(p: Int): Pair<Float, Float> {
        if (p == 0) return W / 2 to h - 120f
        val n = (game?.players ?: 2) - 1
        val sy = max(h * .3f, 234f)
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
        CardArt.text(c, name, r.left + 16f, r.centerY() - 8f, 16f, WHITE, align = Paint.Align.LEFT)
        CardArt.text(c, hint, r.left + 16f, r.centerY() + 12f, 11f, GREY, align = Paint.Align.LEFT)
        val tr = RectF(r.right - 66f, r.centerY() - 14f, r.right - 14f, r.centerY() + 14f)
        if (on) CardArt.gbox(c, tr, 14f, 0xFF2FD3BE.toInt(), 0xFF139A8A.toInt()) else CardArt.box(c, tr, 14f, 0xFF264A9E.toInt(), 1.5f, EDGE)
        CardArt.dot(c, if (on) tr.right - 14f else tr.left + 14f, tr.centerY(), 10f, Color.WHITE)
        buttons += Button(r, action)
    }

    private fun header(c: Canvas, title: String) {
        CardArt.gbox(c, RectF(-ox, 0f, W + ox, 56f), 0f, PANEL_TOP, PANEL_BOT)
        CardArt.box(c, RectF(-ox, 55f, W + ox, 56f), 0f, EDGE)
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
        c.drawRect(-ox, 0f, W + ox, h, Paint().apply { shader = g })
        val rays = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x12FFFFFF }
        val mid = W / 2
        val oy = h * .18f
        // Simmetrici rispetto al centro, così nessun raggio taglia lo schermo a metà.
        for (i in 0 until 10) {
            val a = Math.toRadians(i * 36.0 + 90 - 9)
            val b = Math.toRadians(i * 36.0 + 90 + 9)
            c.drawPath(Path().apply {
                moveTo(mid, oy)
                lineTo(mid + (900 * cos(a)).toFloat(), oy + (900 * sin(a)).toFloat())
                lineTo(mid + (900 * cos(b)).toFloat(), oy + (900 * sin(b)).toFloat()); close()
            }, rays)
        }
        CardArt.glow(c, W / 2, h * .25f, 280f, 0x335C9BFF)
    }

    // ---- schermate ----

    override fun onDraw(c: Canvas) {
        unit = min(width / W, height / MIN_H)
        h = height / unit
        ox = (width / unit - W) / 2
        CardArt.density = unit
        buttons.clear()
        slots.clear()
        c.save()
        c.scale(unit, unit)
        c.translate(ox, 0f)
        background(c)
        when (screen) {
            Screen.MENU -> menu(c)
            Screen.CONFIG -> configScreen(c)
            Screen.CUSTOM -> customScreen(c)
            Screen.SETTINGS -> settingsScreen(c)
            Screen.STATS -> statsScreen(c)
            Screen.GOALS -> goalsScreen(c)
            Screen.HELP -> helpScreen(c)
            Screen.GAME -> table(c)
        }
        // Il bottone sotto il dito si illumina.
        pressed?.let { p -> if (buttons.any { it.rect == p }) CardArt.box(c, p, min(p.height() * .28f, 20f), 0x33FFFFFF) }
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

    private fun levelBar(c: Canvas, r: RectF, xp: Int) {
        CardArt.box(c, r, r.height() / 2, 0x66000000)
        val w = max(r.height(), r.width() * progress.part(xp))
        CardArt.gbox(c, RectF(r.left, r.top, r.left + w, r.bottom), r.height() / 2, YELLOW[0], YELLOW[1])
    }

    private fun menu(c: Canvas) {
        // Il giocatore: volto, livello ed esperienza.
        val who = RectF(14f, 12f, 214f, 56f)
        CardArt.box(c, who, 22f, 0x66081A55, 1.5f, EDGE)
        CardArt.dot(c, 37f, 34f, 20f, GOLD)
        CardArt.avatar(c, myLook, 37f, 34f, 18f, 1)
        CardArt.text(c, "Livello ${progress.level}", 66f, 26f, 14f, WHITE, align = Paint.Align.LEFT)
        if (progress.streak >= 2) {
            CardArt.icon(c, "bolt", 160f, 26f, 6f, GOLD)
            CardArt.text(c, "${progress.streak} di fila", 168f, 26f, 10f, GOLD, align = Paint.Align.LEFT)
        }
        levelBar(c, RectF(66f, 38f, 200f, 46f), progress.xp)
        buttons += Button(who) { screen = Screen.STATS }
        roundIcon(c, W - 32f, 34f, "gear") { screen = Screen.SETTINGS }

        val sway = if (ambient) sin(now() / 1300.0).toFloat() * 1.5f else 0f
        listOf(0 to 5, 1 to 7, 2 to 2, 3 to 9).forEachIndexed { i, (col, n) ->
            c.save()
            c.rotate((i - 1.5f) * (17f + sway), W / 2, 164f)
            CardArt.face(c, Card(9000 + i, col, Kind.NUMBER, n), RectF(W / 2 - 28f, 68f, W / 2 + 28f, 152f), false)
            c.restore()
        }
        logo(c, 172f, .8f)

        val resume = saved != null
        val bottomTop = h - if (resume) 244f else 190f
        val first = 266f
        val sp = ((bottomTop - first) / 3f).coerceIn(52f, 70f)
        var y = first + max(0f, (bottomTop - first - 3 * sp) / 2f)
        val subs = listOf("108 carte, le regole di sempre", "168 carte, +6, +10 e roulette", "Scegli tu le regole")
        val cols = listOf(BLUE, RED, GREEN)
        val icons = listOf("cards", "bolt", "gear")
        for (i in 0..2) {
            modeButton(c, RectF(24f, y, W - 24f, y + sp - 10f), MODES[i], subs[i], cols[i], icons[i], mode == i) { mode = i }
            y += sp
        }
        if (resume) gloss(c, RectF(24f, h - 238f, W - 24f, h - 192f), "Continua la partita", GREEN, 18f, "play") { restore() }
        chips(c, h - 182f)
        val play = RectF(24f, h - 130f, W - 100f, h - 72f)
        gloss(c, play, "GIOCA", YELLOW, 26f, null, false, DARK_TEXT) { start(mode) }
        CardArt.icon(c, "play", play.centerX() - 62f, play.centerY(), 11f, DARK_TEXT)
        val opp = RectF(W - 90f, h - 130f, W - 24f, h - 72f)
        gloss(c, opp, "", STEEL) { screen = Screen.CONFIG }
        CardArt.icon(c, "people", opp.centerX(), opp.top + 19f, 9f, Color.WHITE)
        CardArt.text(c, if (goal > 0) "$opponents · ${target()} pt" else "$opponents contro te", opp.centerX(), opp.bottom - 16f, 9.5f, Color.WHITE)
        gloss(c, RectF(24f, h - 60f, 175f, h - 18f), "Statistiche", STEEL, 14f, "bars") { screen = Screen.STATS }
        gloss(c, RectF(185f, h - 60f, W - 24f, h - 18f), "Traguardi ${progress.done}/${Progress.GOALS.size}", STEEL, 13f, "star") { screen = Screen.GOALS }
    }

    private fun goalsScreen(c: Canvas) {
        header(c, "Traguardi")
        val step = ((h - 78f) / Progress.GOALS.size).coerceIn(48f, 58f)
        Progress.GOALS.forEachIndexed { i, goal ->
            val on = progress.has(i)
            val r = RectF(16f, 66f + i * step, W - 16f, 66f + (i + 1) * step - 6f)
            if (on) CardArt.gbox(c, r, 13f, 0xFF3A6BE0.toInt(), 0xFF2148A8.toInt(), 2f, GOLD) else CardArt.box(c, r, 13f, 0x66081A55, 1.5f, 0x666C93F5)
            CardArt.dot(c, r.left + 27f, r.centerY(), 16f, if (on) GOLD else 0x55000000)
            CardArt.icon(c, if (on) goal.icon else "lock", r.left + 27f, r.centerY(), 8f, if (on) DARK_TEXT else GREY)
            CardArt.text(c, goal.name, r.left + 54f, r.centerY() - 8f, 14.5f, if (on) GOLD else WHITE, align = Paint.Align.LEFT)
            CardArt.text(c, goal.hint, r.left + 54f, r.centerY() + 10f, 11f, GREY, align = Paint.Align.LEFT)
        }
    }

    private class Help(val card: Card?, val name: String, val text: String)

    private val helpBase = listOf(
        Help(Card(0, 0, Kind.NUMBER, 5), "Il tuo turno", "Gioca una carta dello stesso colore, numero o simbolo di quella in tavola. Se non puoi, pesca."),
        Help(Card(0, 0, Kind.SKIP), "Salta", "Il prossimo perde il turno."),
        Help(Card(0, 2, Kind.REVERSE), "Gira", "Si cambia verso. In due vale come Salta: rigiochi tu."),
        Help(Card(0, 3, Kind.DRAW2), "+2", "Il prossimo pesca 2 carte e perde il turno."),
        Help(Card(0, WILD, Kind.WILD), "Jolly", "Si gioca sempre e scegli il colore."),
        Help(Card(0, WILD, Kind.WILD4), "Jolly +4", "Scegli il colore; il prossimo pesca 4 e salta. Nella Classica lo giochi solo se non hai il colore in tavola."),
        Help(Card(0, 1, Kind.NUMBER, 1), "THE ONE!", "Quando resti con una carta premi THE ONE!, prima o subito dopo la giocata. Se te lo scordi ne peschi 2."),
        Help(null, "Punti del torneo", "Chi vince la mano prende le carte rimaste agli altri: numeri il loro valore, simboli 20, jolly 50."),
    )
    private val helpHard = listOf(
        Help(Card(0, 2, Kind.NUMBER, 7), "7: scambio", "Scegli un avversario: lui prende tutte le carte che hai in mano e tu tutte le sue."),
        Help(Card(0, 3, Kind.NUMBER, 0), "0: mani in giro", "Ognuno passa tutte le sue carte a chi viene dopo, nel verso delle frecce sul tavolo."),
        Help(Card(0, WILD, Kind.WILD10), "+2, +4, +6, +10", "Rispondi con un + uguale o più alto e si sommano. Chi non risponde pesca tutto."),
        Help(Card(0, WILD, Kind.REVERSE4), "Gira +4", "Cambia verso e poi fa pescare 4. In due torna a te: rispondi con un + o peschi."),
        Help(Card(0, 1, Kind.DISCARD_ALL), "Scarta tutto", "Butti anche tutte le altre carte di quel colore."),
        Help(Card(0, 0, Kind.SKIP_ALL), "Salta tutti", "Saltano tutti gli altri: rigiochi subito."),
        Help(Card(0, WILD, Kind.ROULETTE), "Roulette", "Il prossimo sceglie un colore, pesca finché non esce e perde il turno."),
        Help(null, "Pesca a oltranza", "Se non puoi giocare, peschi finché esce una carta buona e la giochi."),
        Help(null, "Fuori a 25 carte", "Con 25 carte sei eliminato. Se resta uno solo, ha vinto. Nel torneo vale $OUT_POINTS punti."),
    )

    /** Spezza un testo in righe larghe al massimo [width]. */
    private fun wrap(s: String, size: Float, width: Float): List<String> {
        val out = mutableListOf("")
        for (w in s.split(" ")) {
            val line = if (out.last().isEmpty()) w else out.last() + " " + w
            if (CardArt.textWidth(line, size) <= width) out[out.size - 1] = line else out += w
        }
        return out
    }

    private fun helpScreen(c: Canvas) {
        header(c, "Come si gioca")
        segmented(c, RectF(16f, 66f, W - 16f, 102f), listOf("Le basi", "Senza pietà"), helpPage) { helpPage = it }
        val rows = if (helpPage == 0) helpBase else helpHard
        val step = ((h - 122f) / rows.size).coerceIn(58f, 76f)
        rows.forEachIndexed { i, row ->
            val y = 110f + i * step
            val r = RectF(16f, y, W - 16f, y + step - 5f)
            panel(c, r, 12f)
            val ch = min(step - 13f, 54f)
            val cr = RectF(r.left + 10f, r.centerY() - ch / 2, r.left + 10f + ch / 1.5f, r.centerY() + ch / 2)
            if (row.card != null) CardArt.face(c, row.card, cr, false) else CardArt.back(c, cr, false)
            val lines = wrap(row.text, 11.3f, r.right - 10f - (r.left + 54f))
            val top = r.centerY() - lines.size * 6.5f
            CardArt.text(c, row.name, r.left + 54f, top - 1f, 13.5f, GOLD, align = Paint.Align.LEFT)
            lines.forEachIndexed { k, s -> CardArt.text(c, s, r.left + 54f, top + 14f + k * 13f, 11.3f, WHITE, align = Paint.Align.LEFT) }
        }
    }

    /** Volto di esempio per l'avversario [i], diverso dal mio. */
    private fun face(i: Int) = (0 until CardArt.looksCount).filter { it != myLook }[i]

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
                CardArt.avatar(c, face(i), x, y, 22f, 0)
            } else {
                CardArt.dot(c, x, y, 22f, 0x33000000, 1.5f, EDGE)
                CardArt.icon(c, "plus", x, y, 7f, GREY)
            }
            CardArt.text(c, "${i + 1}", x, pr.top + 68f, 11f, if (on) GOLD else GREY)
            buttons += Button(RectF(x - 30f, pr.top + 2f, x + 30f, pr.bottom - 2f)) { opponents = i + 1; prefs.edit().putInt("opponents", opponents).apply() }
        }
        CardArt.text(c, "Difficoltà", 20f, 268f, 14f, GREY, align = Paint.Align.LEFT)
        segmented(c, RectF(16f, 280f, W - 16f, 318f), LEVELS.toList(), level) { level = it; prefs.edit().putInt("level", it).apply() }

        CardArt.text(c, "Durata", 20f, 342f, 14f, GREY, align = Paint.Align.LEFT)
        segmented(c, RectF(16f, 354f, W - 16f, 392f), CUPS.map { if (it == 0) "Una mano" else "A ${target(it)} punti" }, CUPS.indexOf(goal).coerceAtLeast(0)) { goal = CUPS[it]; prefs.edit().putInt("goal", goal).apply() }
        CardArt.text(c, if (goal > 0) "Chi vince prende i punti degli altri" + (if (rules().mercy) ", $OUT_POINTS per ogni eliminato" else "") else "Vince chi resta per primo senza carte", W / 2, 407f, 11.5f, GREY)

        val r = rules()
        val flags = listOf(r.bigDeck, r.stacking, r.sevenZero, r.drawUntil, r.mercy, r.callOne, r.strictFour)
        val rr = RectF(16f, 424f, W - 16f, 424f + 148f)
        panel(c, rr)
        CardArt.text(c, "Regole", rr.left + 16f, rr.top + 22f, 16f, WHITE, align = Paint.Align.LEFT)
        if (mode == 2) {
            val b = RectF(rr.right - 104f, rr.top + 8f, rr.right - 12f, rr.top + 36f)
            CardArt.gbox(c, b, 12f, YELLOW[0], YELLOW[1], 1.5f, Color.WHITE)
            CardArt.text(c, "Modifica", b.centerX(), b.centerY(), 13f, DARK_TEXT)
            buttons += Button(b) { screen = Screen.CUSTOM }
        }
        flags.forEachIndexed { i, on ->
            val x = rr.left + 16f + (i / 4) * 154f
            val y = rr.top + 50f + (i % 4) * 25f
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
            val bar = RectF(rr.left + 16f, y0 + 39f, rr.right - 16f, y0 + 51f)
            CardArt.box(c, bar, 7f, 0x44000000)
            if (wi + lo > 0) CardArt.gbox(c, RectF(bar.left, bar.top, bar.left + bar.width() * wi / (wi + lo), bar.bottom), 7f, GREEN[0], GREEN[1])
            CardArt.text(c, if (wi + lo == 0) "nessuna partita" else "${wi * 100 / (wi + lo)}%", rr.left + 16f, y0 + 63f, 11f, GREY, align = Paint.Align.LEFT)
        }
        val lr = RectF(16f, 466f, W - 16f, 548f)
        panel(c, lr)
        CardArt.text(c, "Livello ${progress.level}", lr.left + 16f, lr.top + 22f, 16f, GOLD, align = Paint.Align.LEFT)
        CardArt.text(c, "${progress.xp - Progress.need(progress.level)} / ${Progress.need(progress.level + 1) - Progress.need(progress.level)} esperienza", lr.right - 16f, lr.top + 22f, 12f, GREY, align = Paint.Align.RIGHT)
        levelBar(c, RectF(lr.left + 16f, lr.top + 36f, lr.right - 16f, lr.top + 48f), progress.xp)
        CardArt.text(c, "Vittorie di fila: ${progress.streak} · Record: ${progress.best}", lr.left + 16f, lr.top + 65f, 12f, WHITE, align = Paint.Align.LEFT)
        gloss(c, RectF(24f, h - 76f, W - 24f, h - 24f), "Traguardi ${progress.done}/${Progress.GOALS.size}", YELLOW, 18f, "star", true, DARK_TEXT) { screen = Screen.GOALS }
    }

    private fun customScreen(c: Canvas) {
        header(c, "Su misura")
        val rows = listOf(
            Triple("Mazzo grande", "168 carte, +6, +10 e roulette", custom.bigDeck),
            Triple("Accumulo +2/+4", "rispondi a un \"pesca\" con uno uguale o più alto", custom.stacking),
            Triple("Regola dello 0 e del 7", "7: scambi la mano con chi vuoi · 0: tutte in giro", custom.sevenZero),
            Triple("Pesca a oltranza", "peschi finché puoi giocare", custom.drawUntil),
            Triple("Eliminazione a 25 carte", "con 25 carte sei fuori", custom.mercy),
            Triple("Dichiara ONE!", "se lo scordi peschi 2", custom.callOne),
            Triple("+4 solo se serve", "mazzo piccolo: solo se non hai il colore in tavola", custom.strictFour),
        )
        var y = 72f
        rows.forEachIndexed { i, (name, hint, on) ->
            switchRow(c, RectF(16f, y, W - 16f, y + 50f), name, hint, on) { toggle(i) }
            y += 56f
        }
        val r = RectF(16f, y + 4f, W - 16f, y + 104f)
        panel(c, r)
        CardArt.text(c, "Numero avversari: $opponents", r.left + 16f, r.top + 24f, 16f, WHITE, align = Paint.Align.LEFT)
        for (i in 0 until opponents) CardArt.avatar(c, face(i), r.left + 38f + i * 46f, r.top + 66f, 18f, 0)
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
            5 -> custom.copy(callOne = !custom.callOne)
            else -> custom.copy(strictFour = !custom.strictFour)
        }
        prefs.edit()
            .putBoolean("bigDeck", custom.bigDeck).putBoolean("stacking", custom.stacking)
            .putBoolean("sevenZero", custom.sevenZero).putBoolean("drawUntil", custom.drawUntil)
            .putBoolean("mercy", custom.mercy).putBoolean("callOne", custom.callOne)
            .putBoolean("strictFour", custom.strictFour)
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
        switchRow(c, RectF(16f, 244f, W - 16f, 296f), "Simboli dei colori", "una forma diversa per ogni colore", CardArt.marks) {
            CardArt.marks = !CardArt.marks
            prefs.edit().putBoolean("marks", CardArt.marks).apply()
        }
        val sp = RectF(16f, 302f, W - 16f, 376f)
        panel(c, sp)
        CardArt.text(c, "Velocità del gioco", sp.left + 16f, sp.top + 20f, 16f, WHITE, align = Paint.Align.LEFT)
        segmented(c, RectF(sp.left + 10f, sp.top + 32f, sp.right - 10f, sp.top + 68f), listOf("Lenta", "Normale", "Veloce"), speed) {
            speed = it
            prefs.edit().putInt("speed", it).apply()
        }
        val r = RectF(16f, 382f, W - 16f, 476f)
        panel(c, r)
        CardArt.text(c, "Dorso delle carte", r.left + 16f, r.top + 18f, 15f, WHITE, align = Paint.Align.LEFT)
        for (i in 0..7) {
            val x = r.left + 13f + i * 38.6f
            val card = RectF(x, r.top + 34f, x + 32f, r.top + 82f)
            if (i == CardArt.backStyle) CardArt.box(c, RectF(card).apply { inset(-3f, -3f) }, 7f, alpha(GOLD, 70), 2.5f, GOLD)
            val old = CardArt.backStyle
            CardArt.backStyle = i
            CardArt.back(c, card)
            CardArt.backStyle = old
            if (progress.backOpen(i)) buttons += Button(RectF(card).apply { inset(-3f, -5f) }) { CardArt.backStyle = i; prefs.edit().putInt("back", i).apply() }
            else {
                CardArt.box(c, card, 5f, 0xB0081A55.toInt())
                CardArt.icon(c, "lock", card.centerX(), card.centerY() - 7f, 6f, WHITE)
                CardArt.text(c, "Liv. ${Progress.BACK_LEVEL[i]}", card.centerX(), card.centerY() + 11f, 9f, WHITE)
            }
        }
        val fr = RectF(16f, 482f, W - 16f, 552f)
        panel(c, fr)
        CardArt.text(c, "Il tuo volto", fr.left + 16f, fr.top + 17f, 15f, WHITE, align = Paint.Align.LEFT)
        for (i in 0 until CardArt.looksCount) {
            val x = fr.left + 21f + i * 31.8f
            val y = fr.top + 47f
            if (i == myLook) CardArt.dot(c, x, y, 16f, GOLD)
            CardArt.avatar(c, i, x, y, 13.5f, 0)
            buttons += Button(RectF(x - 15.9f, y - 20f, x + 15.9f, y + 20f)) { myLook = i; prefs.edit().putInt("look", i).apply() }
        }
        gloss(c, RectF(16f, 562f, W - 16f, 602f), "Come si gioca", BLUE, 16f, "help") { helpFrom = Screen.SETTINGS; helpPage = 0; screen = Screen.HELP }
        gloss(c, RectF(16f, 612f, W - 16f, 652f), if (wipeAsked) "Tocca ancora per confermare" else "Azzera statistiche", RED, 15f, null) {
            if (wipeAsked) {
                val e = prefs.edit()
                for (i in 0..2) e.putInt("won$i", 0).putInt("lost$i", 0)
                e.apply()
                progress.resetStreaks()
            }
            wipeAsked = !wipeAsked
        }
        CardArt.text(c, "TheOne è un gioco originale, non affiliato a Mattel né a UNO.", W / 2, h - 18f, 10f, GREY)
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
        val shake = (t - shakeAt).toFloat()
        val shaking = ambient && shake in 0f..450f
        c.save()
        if (shaking) c.translate(sin(shake / 18f) * 7f * (1 - shake / 450f), sin(shake / 25f) * 4f * (1 - shake / 450f))
        // Il tavolo prende un velo del colore in gioco.
        val want = if (g.roulette) Color.WHITE else CLASSIC[g.color]
        tint = if (ambient) mix(tint, want, .07f) else want
        CardArt.gbox(c, RectF(-60f, 74f, W + 60f, h - 150f), 240f, mix(0xFF2D6FEA.toInt(), tint, .2f), mix(0xFF1A45B8.toInt(), tint, .12f), 3f, mix(0xFF9DBBFA.toInt(), tint, .45f))
        CardArt.glow(c, W / 2, h * .48f, 200f, 0x30FFFFFF)

        // Barra in alto.
        roundIcon(c, 32f, 32f, if (sound) "sound" else "mute") { sound = !sound; prefs.edit().putBoolean("sound", sound).apply() }
        roundIcon(c, W - 32f, 32f, "pause") { back() }
        val pill = RectF(W / 2 - 74f, 15f, W / 2 + 74f, 49f)
        val title = if (done) "Partita finita" else if (g.turn == 0) "Tocca a te!" else "Turno: ${NAMES[g.turn]}"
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
            CardArt.avatar(c, looks[p], x, y - (if (active && ambient) abs(sin(t / 260.0)).toFloat() * 3f else 0f), 26f, mood)
            if (!g.out[p] && count == 1) {
                val bx = x + 22f
                val by2 = y - 22f
                c.drawPath(Path().apply { moveTo(bx, by2 - 11f); lineTo(bx + 11f, by2 + 9f); lineTo(bx - 11f, by2 + 9f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })
                CardArt.text(c, "!", bx, by2 + 3f, 12f, INK)
            }
            CardArt.text(c, if (cup > 0) "${NAMES[p]} ${scores[p]}" else NAMES[p], x, y + 41f, 13f, if (cup > 0 && scores[p] == scores.max() && scores[p] > 0) GOLD else WHITE)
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
        ring(c, g, t, cy)
        val since = (t - landedAt).toFloat()
        if (since in 0f..500f) {
            val k = since / 500f
            CardArt.stroke(c, alpha(Color.WHITE, ((1 - k) * 180).toInt()), 4f)
            c.drawCircle(discardX, cy, 62f + k * 60f, CardArt.pen)
        }
        if (ambient && since in 0f..700f) {
            // Schegge del colore della carta appena caduta.
            val k = since / 700f
            val e = 1 - (1 - k) * (1 - k)
            for (i in 0 until if (burstBig) 26 else 12) {
                val a = i * 2.39996
                val d = 58f + e * (if (burstBig) 95f else 50f) * (.6f + (i * .618f) % 1f * .6f)
                val px = discardX + (cos(a) * d).toFloat()
                val py = cy + (sin(a) * d).toFloat() + k * k * 30f
                CardArt.dot(c, px, py, (1 - k) * (if (burstBig) 5.5f else 4f), if (i % 3 == 0) Color.WHITE else burstColor)
            }
        }
        val shownIdx = if (g.discard.lastOrNull() === top) g.discard.size - 1 else g.discard.size - 2
        for (n in 3 downTo 1) {
            val card = g.discard.getOrNull(shownIdx - n) ?: continue
            c.save()
            c.rotate((card.id * 37) % 31 - 15f, discardX, cy)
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

        if (g.pending > 0) {
            val bx = discardX - 50f
            val by2 = cy - 62f
            CardArt.glow(c, bx, by2, 34f + pulse * 5f, 0xAAFF3B3B.toInt())
            CardArt.dot(c, bx, by2, 22f, 0xFFE24B4B.toInt(), 3f, Color.WHITE)
            CardArt.text(c, "+${g.pending}", bx, by2, 18f, Color.WHITE)
        }

        // Messaggio.
        val my = cy + 122f
        CardArt.box(c, RectF(40f, my - 17f, W - 16f, my + 17f), 17f, 0xB3081A55.toInt(), 1.5f, EDGE)
        val hint = oneGrace || mine && g.rules.callOne && !said && (g.hands[0].size == 2 || g.hands[0].any { card -> card.kind == Kind.DISCARD_ALL && g.hands[0].count { it.color == card.color } == g.hands[0].size - 1 })
        val shownMsg = if (oneGrace) "Premi THE ONE! subito!" else if (hint) "Premi THE ONE! e poi gioca"
            else if (mine && g.canTake && g.pending == 0 && t - noAt > 2500 && g.playable().isEmpty()) "Niente da giocare: pesca!" else message
        CardArt.text(c, shownMsg, (74f + W - 16f) / 2, my, if (shownMsg.length > 26) 11.5f else 14f, if (hint) GOLD else WHITE)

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
        val ease = 1f - exp(-min(t - lastFrame, 60L) / 85f)
        lastFrame = t
        val fresh = spots.isEmpty()
        var newCards = 0
        for (row in 0 until rows) {
            val first = row * perRow
            for (i in first until min(sorted.size, first + perRow)) {
                val card = sorted[i]
                val ok = mine && g.canPlay(card)
                val cx = left + (i - first) * step + cw / 2
                val dx = ((cx - W / 2) / (W / 2)).coerceIn(-1.3f, 1.3f)
                val rowUp = (rows - 1 - row) * ch * .5f
                val cyc = h - 66f - ch / 2 - rowUp - (if (ok) 16f else 0f) + dx * dx * 8f
                val slot = RectF(cx - cw / 2, cyc - ch / 2, cx + cw / 2, cyc + ch / 2)
                slots += slot to card
                buttons += Button(slot) { choose(card) }
                // Ogni carta scivola verso il suo posto; quelle nuove partono dal mazzo.
                val sp = spots.getOrPut(card.id) {
                    val from = if (dealing || fresh) (W / 2 to cyc) else handFrom ?: (deckX to cy)
                    Spot(from.first, from.second, if (dealing || fresh) t else t + (newCards++) * 110L)
                }
                if (held?.id == card.id && lifted) { sp.x = fingerX; sp.y = fingerY; continue }
                if (!ambient) { sp.x = cx; sp.y = cyc }
                if (t < sp.born) continue
                sp.x += (cx - sp.x) * ease
                sp.y += (cyc - sp.y) * ease
                val bob = if (ok && ambient) sin(t / 300.0 + i).toFloat() * 2.5f else 0f
                val no = if (card.id == noId && t - noAt < 350) sin((t - noAt) / 22.0).toFloat() * 5f * (1 - (t - noAt) / 350f) else 0f
                c.save()
                c.translate(sp.x + no, sp.y + bob)
                c.rotate(dx * 6f)
                val r = RectF(-cw / 2, -ch / 2, cw / 2, ch / 2)
                if (ok) CardArt.box(c, RectF(r).apply { inset(-4f, -4f) }, 15f, alpha(GOLD, 120 + (pulse * 100).toInt()), 2.5f, GOLD)
                CardArt.face(c, card, r)
                if (mine && !ok) CardArt.box(c, r, cw * .15f, 0x6A0C1A48)
                c.restore()
            }
        }
        spots.keys.retainAll(hand.mapTo(HashSet()) { it.id })

        // Il mio avatar, con il numero di carte.
        val ax0 = 40f
        val ay0 = my
        if (mine) CardArt.glow(c, ax0, ay0, 46f + pulse * 5f, 0xAAFFD23C.toInt())
        CardArt.dot(c, ax0, ay0, 25f, if (mine) GOLD else EDGE, 2f, Color.WHITE)
        CardArt.avatar(c, myLook, ax0, ay0, 22f, if (g.out[0]) 3 else if (hand.size <= 2) 1 else 0)
        CardArt.dot(c, ax0 + 19f, ay0 + 17f, 11f, if (hand.size == 1) GOLD else 0xFFE24B4B.toInt(), 2f, Color.WHITE)
        CardArt.text(c, "${nShown}", ax0 + 19f, ay0 + 17f, if (nShown > 9) 10f else 12f, if (hand.size == 1) DARK_TEXT else Color.WHITE)

        if (cup > 0) CardArt.text(c, "${scores[0]} punti", ax0, ay0 + 36f, 11.5f, GOLD)

        // La carta tenuta col dito sta sopra a tutto.
        held?.let { card ->
            if (lifted) {
                val go = downY - fingerY > PLAY_LIFT
                val r = RectF(fingerX - 44f, fingerY - 66f, fingerX + 44f, fingerY + 66f)
                if (g.canPlay(card)) CardArt.box(c, RectF(r).apply { inset(-4f, -4f) }, 16f, alpha(GOLD, if (go) 230 else 90), 2.5f, GOLD)
                CardArt.face(c, card, r)
            }
        }

        // Carte in volo.
        var flying = false
        for (f in flights) {
            val k = ((t - f.start) / FLY).coerceIn(0f, 1f)
            if (k >= 1f && f.card == null) continue
            // La carta giocata resta giù finché non finisce tutto il giro, senza sparire.
            if (k >= 1f) { if (shownTop !== g.top) shownTop = g.top; continue }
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
        // Battute degli avversari.
        says.removeAll { t - it.at > 1900 * spd }
        for (s in says) {
            val age = t - s.at
            if (age < 0 || done) continue
            val (sx, sy) = seat(s.player)
            val half = CardArt.textWidth(s.text, 12.5f) / 2 + 14f
            val low = sy < h * .25f
            val k = min(1f, age / 160f) * min(1f, (1900 * spd - age) / 160f)
            CardArt.bubble(c, s.text, sx.coerceIn(half + 4f, W - half - 4f), if (low) sy + 62f else sy - 52f, sx, if (low) sy + 34f else sy - 30f, k)
        }
        if (says.isNotEmpty() || shaking) postInvalidateOnAnimation()
        c.restore()

        if (flying) postInvalidateOnAnimation() else if (flights.isNotEmpty()) {
            flights.clear()
            shownTop = g.top
            postInvalidateOnAnimation()
        }

        // Scritte grandi: carte speciali, salti, colori, THE ONE!.
        pops.removeAll { t - it.at > it.life }
        for (pop in pops) {
            val age = (t - pop.at).toFloat()
            if (age < 0f || done) continue
            val k = age / pop.life
            val lines = if (pop.sub.isEmpty()) emptyList() else pop.sub.split("\n")
            val low = if (lines.isEmpty()) 0f else 36f + lines.size * 22f
            val grow = if (age < 250f) .5f + age / 500f else 1f + (age - 250f) / 8000f
            val alphaV = if (k < .75f) 255 else ((1 - k) / .25f * 255).toInt()
            c.saveLayerAlpha(0f, 0f, W, h, alphaV)
            val py = cy - 30f - k * 20f
            c.save()
            c.scale(grow, grow, W / 2, py)
            val size = if (pop.big) 56f else if (pop.text.length > 9) 30f else 42f
            if (pop.big) CardArt.box(c, RectF(18f, py - 50f, W - 18f, py + max(low + 8f, 50f)), 26f, 0xB3081A55.toInt(), 3f, GOLD)
            else {
                val wide = lines.maxOfOrNull { CardArt.textWidth(it, 19f) / 2 + 20f } ?: 0f
                val half = min(W / 2 - 12f, max(size * .36f * pop.text.length + 26f, wide))
                CardArt.box(c, RectF(W / 2 - half, py - size * .75f, W / 2 + half, py + max(low, size * .75f)), 22f, 0xC0081A55.toInt(), 2f, alpha(pop.color, 200))
            }
            CardArt.text(c, pop.text, W / 2, py, size, Color.WHITE, 0xFF081A55.toInt(), .28f, shader = CardArt.gold(py, size), glow = alpha(pop.color, 220))
            lines.forEachIndexed { i, s -> CardArt.text(c, s, W / 2, py + 42f + i * 23f, 19f, Color.WHITE, 0xFF081A55.toInt(), .2f) }
            c.restore()
            c.restore()
        }
        if (pops.isNotEmpty() && !done) postInvalidateOnAnimation()

        if (!flying) overlay(c, g, t)
        else if (ask != Ask.NONE || done) postInvalidateOnAnimation()
    }

    /** Anello intorno al centro con frecce che scorrono nel verso del giro. */
    private fun ring(c: Canvas, g: Game, t: Long, cy: Float) {
        val mx = (deckX + discardX) / 2
        val rx = 148f
        val ry = 92f
        CardArt.stroke(c, 0x2EFFFFFF, 9f)
        c.drawOval(RectF(mx - rx, cy - ry, mx + rx, cy + ry), CardArt.pen)
        val move = if (ambient) (t % 9000L) / 9000f * 360f else 0f
        for (i in 0 until 12) {
            if (i % 6 > 3) continue
            val th = Math.toRadians((i * 30.0 + move) * g.direction)
            val x = mx + (rx * cos(th)).toFloat()
            val y = cy + (ry * sin(th)).toFloat()
            val ang = Math.toDegrees(atan2(ry * cos(th) * g.direction, -rx * sin(th) * g.direction)).toFloat()
            c.save()
            c.translate(x, y)
            c.rotate(ang)
            CardArt.stroke(c, alpha(GOLD, 110 + (i % 6) * 45), 4f)
            c.drawPath(Path().apply { moveTo(-4f, -7f); lineTo(4f, 0f); lineTo(-4f, 7f) }, CardArt.pen)
            c.restore()
        }
    }

    private fun veil(c: Canvas, title: String, height: Float = 260f) {
        // Coperto il tavolo, restano attivi solo i bottoni del riquadro.
        buttons.clear()
        CardArt.box(c, RectF(-ox, 0f, W + ox, h), 0f, 0xC0041044.toInt())
        val r = RectF(24f, h * .3f, 336f, h * .3f + height)
        CardArt.gbox(c, r, 22f, PANEL_TOP, PANEL_BOT, 2.5f, EDGE)
        CardArt.text(c, title, W / 2, r.top + 34f, 21f, GOLD)
    }

    private fun overlay(c: Canvas, g: Game, t: Long) {
        val top = h * .3f
        when {
            finished(g) -> if (t - finishedAt > 900) endScreen(c, g, t) else postInvalidateOnAnimation()
            ask == Ask.QUIT -> {
                veil(c, "Pausa", 264f)
                gloss(c, RectF(52f, top + 66f, 308f, top + 116f), "Continua", GREEN, 18f, null) { ask = Ask.NONE; schedule() }
                gloss(c, RectF(52f, top + 130f, 308f, top + 180f), "Come si gioca", BLUE, 18f, null) { ask = Ask.NONE; helpFrom = Screen.GAME; helpPage = if (g.rules.sevenZero || g.rules.bigDeck) 1 else 0; screen = Screen.HELP }
                gloss(c, RectF(52f, top + 194f, 308f, top + 244f), "Salva ed esci", RED, 18f, null) { ask = Ask.NONE; store(); screen = Screen.MENU }
            }
            ask == Ask.COLOR || (g.roulette && g.turn == 0) -> {
                veil(c, if (g.roulette) "Roulette: che colore?" else "Che colore?")
                // Toccando fuori ci si ripensa.
                if (!g.roulette) buttons += Button(RectF(-ox, 0f, W + ox, h)) { ask = Ask.NONE; chosenCard = null }
                for (i in 0..3) {
                    val x = 40f + (i % 2) * 142f
                    val y = top + 66f + (i / 2) * 92f
                    gloss(c, RectF(x, y, x + 140f, y + 80f), "${SUIT_NAMES[i]} · ${g.hands[0].count { it.color == i }}", intArrayOf(lighter(CLASSIC[i], .2f), darker(CLASSIC[i], .3f)), 17f, null) {
                        if (g.roulette) act(g) { g.spin(i) }
                        else { chosenColor = i; ask = Ask.NONE; commit(-1) }
                    }
                }
            }
            ask == Ask.TARGET -> {
                val others = (1 until g.players).filter { !g.out[it] }
                veil(c, "Con chi scambi?", 104f + others.size * 46f)
                val mine = g.hands[0].size - 1
                CardArt.text(c, (if (mine == 1) "Dai la tua carta" else "Dai le tue $mine carte") + " e prendi tutte le sue", W / 2, top + 62f, 13.5f, WHITE)
                buttons += Button(RectF(-ox, 0f, W + ox, h)) { ask = Ask.NONE; chosenCard = null }
                others.forEachIndexed { i, p ->
                    val y = top + 82f + i * 46f
                    gloss(c, RectF(48f, y, 312f, y + 38f), "${NAMES[p]} · ${cards(g.hands[p].size)}", BLUE, 15f, null) { commit(p) }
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
        val cy = 104f
        val cupWho = cupWinner()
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
            CardArt.trophy(c, cx, cy + 2f, 100f * s)
        } else {
            CardArt.avatar(c, looks[if (g.winner > 0) g.winner else 1], cx, cy, 52f, 1)
        }
        val title = when {
            cupWho == 0 -> "CAMPIONE!"
            cupWho > 0 -> "TORNEO PERSO"
            win -> if (cup > 0) "MANO VINTA!" else "VITTORIA!"
            out -> "SEI FUORI!"
            else -> if (cup > 0) "MANO PERSA" else "SCONFITTA"
        }
        val ty = 208f
        val size = if (title.length > 10) 36f else 42f
        CardArt.text(c, title, cx, ty, size, if (win) Color.WHITE else 0xFFFF7A86.toInt(), if (win) 0xFF7A1F10.toInt() else 0xFF3A0A12.toInt(), .2f, shader = if (win) CardArt.gold(ty, size) else null, glow = if (win) 0xAAFF9A00.toInt() else 0)
        val sub = when {
            cup > 0 -> (if (win) "Prendi" else "${NAMES[g.winner]} prende") + " ${g.roundPoints()} punti"
            win -> if (progress.streak >= 2) "${progress.streak} vittorie di fila!" else ""
            g.winner > 0 -> "Vince ${NAMES[g.winner]}"
            else -> "Hai raggiunto $MERCY_LIMIT carte"
        }
        CardArt.text(c, sub, cx, ty + 33f, 15f, WHITE)

        val top = ty + 52f
        var y = top
        if (cup > 0) {
            // Classifica del torneo.
            val order = (0 until g.players).sortedByDescending { scores[it] }
            val pr = RectF(24f, top, W - 24f, top + 28f + order.size * 26f)
            panel(c, pr, 16f)
            CardArt.text(c, "Mano $round · si vince a $cup", cx, pr.top + 16f, 12f, GREY)
            order.forEachIndexed { i, p ->
                val ry = pr.top + 40f + i * 26f
                CardArt.avatar(c, looks[p], pr.left + 26f, ry, 11f, if (i == 0) 1 else 0)
                CardArt.text(c, NAMES[p], pr.left + 46f, ry, 14f, if (p == 0) GOLD else WHITE, align = Paint.Align.LEFT)
                val bar = RectF(pr.left + 116f, ry - 5f, pr.right - 56f, ry + 5f)
                CardArt.box(c, bar, 5f, 0x55000000)
                val w = bar.width() * min(1f, scores[p].toFloat() / cup)
                if (w > 0) CardArt.box(c, RectF(bar.left, bar.top, bar.left + max(10f, w), bar.bottom), 5f, if (p == 0) GOLD else EDGE)
                CardArt.text(c, "${scores[p]}", pr.right - 14f, ry, 14f, WHITE, align = Paint.Align.RIGHT)
            }
            y = pr.bottom
        } else {
            val pr = RectF(24f, top, W - 24f, top + 4 * 32f + 10f)
            panel(c, pr, 16f)
            val rows = listOf(
                Triple("cards", "Turni giocati", "$turns"),
                Triple("plus", "Carte pescate", "$drawnCards"),
                Triple("bolt", "Colpo più grosso", if (biggestHit > 0) "+$biggestHit" else "–"),
                Triple("people", "Avversari", "${g.players - 1} · ${LEVELS[matchLevel]}"),
            )
            rows.forEachIndexed { i, (icon, name, value) ->
                val ry = pr.top + 21f + i * 32f
                CardArt.icon(c, icon, pr.left + 24f, ry, 8f, 0xFF6FB4FF.toInt())
                CardArt.text(c, name, pr.left + 46f, ry, 14.5f, WHITE, align = Paint.Align.LEFT)
                CardArt.text(c, value, pr.right - 18f, ry, 15f, GOLD, align = Paint.Align.RIGHT)
                if (i < 3) CardArt.box(c, RectF(pr.left + 16f, ry + 16f, pr.right - 16f, ry + 17f), 0f, 0x666C93F5)
            }
            y = pr.bottom
        }

        // Esperienza presa: la barra si riempie da sola.
        reward?.let { (gain, fresh) ->
            val k = if (ambient) ((t - finishedAt - 1300) / 1100f).coerceIn(0f, 1f) else 1f
            val xp = progress.xp - gain + (gain * k).toInt()
            val r = RectF(24f, y + 10f, W - 24f, y + 60f)
            panel(c, r)
            val up = progress.levelOf(xp) > progress.levelOf(progress.xp - gain)
            CardArt.text(c, "Livello ${progress.levelOf(xp)}" + if (up) " · nuovo livello!" else "", r.left + 16f, r.top + 17f, 14f, if (up) GOLD else WHITE, align = Paint.Align.LEFT)
            CardArt.text(c, "+$gain esperienza", r.right - 16f, r.top + 17f, 13f, GOLD, align = Paint.Align.RIGHT)
            levelBar(c, RectF(r.left + 16f, r.top + 31f, r.right - 16f, r.top + 41f), xp)
            y = r.bottom
            if (fresh.isNotEmpty()) {
                val b = RectF(24f, y + 8f, W - 24f, y + 48f)
                CardArt.gbox(c, b, 14f, YELLOW[0], YELLOW[1], 2f, Color.WHITE)
                CardArt.icon(c, "star", b.left + 24f, b.centerY(), 10f, DARK_TEXT)
                val names = fresh.take(2).joinToString(" · ") { Progress.GOALS[it].name } + if (fresh.size > 2) " e altri ${fresh.size - 2}" else ""
                CardArt.text(c, if (fresh.size == 1) "Traguardo sbloccato!" else "${fresh.size} traguardi sbloccati!", b.left + 44f, b.top + 13f, 11f, DARK_TEXT, align = Paint.Align.LEFT)
                CardArt.text(c, names, b.left + 44f, b.top + 28f, 13f, DARK_TEXT, align = Paint.Align.LEFT)
            }
        }
        val by = h - 126f
        if (cup > 0 && cupWho < 0) gloss(c, RectF(24f, by, W - 24f, by + 50f), "Prossima mano", GREEN, 19f, "play") { nextRound() }
        else gloss(c, RectF(24f, by, W - 24f, by + 50f), if (cup > 0) "Nuovo torneo" else "Rivincita", YELLOW, 19f, "play", false, DARK_TEXT) { start(mode) }
        gloss(c, RectF(24f, by + 60f, W - 24f, by + 106f), "Menu principale", STEEL, 16f, null) { screen = Screen.MENU }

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
        val x = e.x / unit - ox
        val y = e.y / unit
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastX = x; dragging = false; lifted = false
                val g = game
                held = if (screen == Screen.GAME && ask == Ask.NONE && g != null && !finished(g) && !oneGrace && g.turn == 0 && now() >= dealEnd)
                    slots.lastOrNull { it.first.contains(x, y) }?.second else null
                pressed = if (held == null) buttons.lastOrNull { it.rect.contains(x, y) }?.rect?.takeIf { it.width() < W && it.height() < 90f } else null
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                fingerX = x
                fingerY = y
                if (held != null && !dragging && !lifted && downY - y > 14f && downY - y > abs(x - downX)) lifted = true
                if (!lifted && screen == Screen.GAME && ask == Ask.NONE && maxScroll > 0 && downY > h - 200f && abs(x - downX) > 10f) dragging = true
                if (dragging) scroll = (scroll - (x - lastX)).coerceIn(0f, maxScroll)
                if (dragging || abs(x - downX) > 16f || abs(y - downY) > 16f) pressed = null
                if (dragging || lifted) invalidate()
                lastX = x
            }
            MotionEvent.ACTION_CANCEL -> { held = null; lifted = false; pressed = null; invalidate() }
            MotionEvent.ACTION_UP -> {
                val card = held
                val up = lifted
                held = null
                lifted = false
                pressed = null
                if (up && card != null) {
                    // Trascinata abbastanza in alto: si gioca, altrimenti torna in mano.
                    if (downY - y > PLAY_LIFT) choose(card)
                } else if (!dragging && abs(x - downX) < 16f && abs(y - downY) < 16f) {
                    // L'ultimo disegnato sta sopra.
                    val hit = buttons.lastOrNull { it.rect.contains(x, y) }
                    if (hit != null) {
                        fx("tap", 0, android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                        performClick()
                        hit.action()
                    }
                }
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
