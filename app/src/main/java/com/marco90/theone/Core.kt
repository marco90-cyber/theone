package com.marco90.theone

import kotlin.random.Random

/** Colore delle carte jolly (senza colore). */
const val WILD = -1

enum class Kind(val draw: Int = 0) {
    NUMBER, SKIP, REVERSE, DRAW2(2), DRAW4(4), DISCARD_ALL, SKIP_ALL,
    WILD, WILD4(4), REVERSE4(4), WILD6(6), WILD10(10), ROULETTE
}

data class Card(val id: Int, val color: Int, val kind: Kind, val number: Int = -1) {
    val isWild get() = color == com.marco90.theone.WILD
}

data class Rules(
    val bigDeck: Boolean = false,
    val stacking: Boolean = false,
    val sevenZero: Boolean = false,
    val drawUntil: Boolean = false,
    val mercy: Boolean = false,
    val callOne: Boolean = true,
) {
    companion object {
        val CLASSIC = Rules()
        val NO_MERCY = Rules(bigDeck = true, stacking = true, sevenZero = true, drawUntil = true, mercy = true)
    }
}

const val MERCY_LIMIT = 25
const val HAND = 7

fun buildDeck(big: Boolean): List<Card> {
    val out = ArrayList<Card>()
    fun add(n: Int, color: Int, kind: Kind, number: Int = -1) = repeat(n) { out += Card(out.size, color, kind, number) }
    for (c in 0..3) {
        if (big) {
            for (v in 0..9) add(2, c, Kind.NUMBER, v)
            add(3, c, Kind.SKIP); add(3, c, Kind.REVERSE); add(3, c, Kind.DRAW2)
            add(2, c, Kind.DRAW4); add(3, c, Kind.DISCARD_ALL); add(2, c, Kind.SKIP_ALL)
        } else {
            add(1, c, Kind.NUMBER, 0)
            for (v in 1..9) add(2, c, Kind.NUMBER, v)
            add(2, c, Kind.SKIP); add(2, c, Kind.REVERSE); add(2, c, Kind.DRAW2)
        }
    }
    if (big) {
        add(8, WILD, Kind.REVERSE4); add(4, WILD, Kind.WILD6); add(4, WILD, Kind.WILD10); add(8, WILD, Kind.ROULETTE)
    } else {
        add(4, WILD, Kind.WILD); add(4, WILD, Kind.WILD4)
    }
    return out
}

/** Quello che è successo, per le animazioni e i messaggi. */
sealed class Event {
    data class Played(val player: Int, val card: Card) : Event()
    data class Drew(val player: Int, val count: Int) : Event()
    data class Out(val player: Int) : Event()
    data class Swapped(val a: Int, val b: Int) : Event()
    data class Rotated(val direction: Int) : Event()
    data class Forgot(val player: Int) : Event()
    data class Skipped(val player: Int) : Event()
    data class Won(val player: Int) : Event()
}

class Game(val players: Int, val rules: Rules, private val rnd: Random = Random.Default) {
    val hands = List(players) { mutableListOf<Card>() }
    val out = BooleanArray(players)
    private val pile = ArrayDeque<Card>()
    val discard = mutableListOf<Card>()
    var turn = 0
        private set
    var direction = 1
        private set
    var color = 0
        private set
    /** Carte da pescare accumulate contro chi è di turno. */
    var pending = 0
        private set
    private var pendingMin = 0
    /** Chi è di turno deve scegliere il colore della roulette. */
    var roulette = false
        private set
    /** Carta appena pescata: si può giocare solo quella. */
    var drawn: Card? = null
        private set
    var winner = -1
        private set
    val events = mutableListOf<Event>()
    private var idle = 0

    val top get() = discard.last()
    val pileSize get() = pile.size
    val over get() = winner >= 0

    init {
        require(players in 2..6)
        pile.addAll(buildDeck(rules.bigDeck).shuffled(rnd))
        repeat(HAND) { for (p in 0 until players) hands[p] += pile.removeFirst() }
        var first = pile.removeFirst()
        while (first.kind != Kind.NUMBER) { pile.addLast(first); first = pile.removeFirst() }
        discard += first
        color = first.color
    }

    /** Solo per i test: stato su misura. */
    fun rig(hand: List<List<Card>>, onTop: Card, deck: List<Card> = emptyList()) {
        hand.forEachIndexed { i, h -> hands[i].clear(); hands[i] += h }
        discard.clear(); discard += onTop; color = onTop.color
        if (deck.isNotEmpty()) { pile.clear(); pile.addAll(deck) }
    }

    fun canPlay(card: Card): Boolean {
        if (over || roulette) return false
        drawn?.let { if (it.id != card.id) return false }
        if (pending > 0) return rules.stacking && card.kind.draw >= pendingMin
        if (card.isWild) return true
        if (card.color == color) return true
        val t = top
        return if (card.kind == Kind.NUMBER) t.kind == Kind.NUMBER && t.number == card.number else t.kind == card.kind
    }

    fun playable(p: Int = turn): List<Card> = hands[p].filter { canPlay(it) }

    fun next(from: Int = turn, steps: Int = 1): Int {
        var p = from
        repeat(steps) { do { p = (p + direction + players) % players } while (out[p]) }
        return p
    }

    private fun alive() = (0 until players).filter { !out[it] }

    /**
     * Gioca una carta. [chosen] serve per i jolly, [target] per il 7,
     * [said] dice se chi resta con una carta l'ha dichiarato.
     */
    fun play(card: Card, chosen: Int = -1, target: Int = -1, said: Boolean = true) {
        check(canPlay(card) && card in hands[turn]) { "mossa non valida: $card" }
        require(!card.isWild || card.kind == Kind.ROULETTE || chosen in 0..3) { "manca il colore" }
        val me = turn
        hands[me].remove(card)
        discard += card
        drawn = null
        idle = 0
        color = if (card.isWild) (if (card.kind == Kind.ROULETTE) color else chosen) else card.color
        events += Event.Played(me, card)

        if (card.kind == Kind.DISCARD_ALL) {
            val same = hands[me].filter { it.color == card.color }
            hands[me].removeAll(same)
            discard.addAll(discard.size - 1, same)
        }
        if (hands[me].isEmpty()) { win(me); return }

        var steps = 1
        when (card.kind) {
            Kind.SKIP -> { events += Event.Skipped(next(me)); steps = 2 }
            Kind.REVERSE -> { direction = -direction; if (alive().size == 2) steps = 0 }
            Kind.SKIP_ALL -> steps = 0
            Kind.REVERSE4 -> {
                direction = -direction
                // In due il "gira" fa ricadere il +4 su chi l'ha giocato.
                if (alive().size == 2) steps = 0
            }
            Kind.NUMBER -> if (rules.sevenZero) {
                if (card.number == 7) {
                    require(target in alive() && target != me) { "manca l'avversario" }
                    val mine = hands[me].toList()
                    hands[me].clear(); hands[me] += hands[target]
                    hands[target].clear(); hands[target] += mine
                    events += Event.Swapped(me, target)
                } else if (card.number == 0) {
                    val old = alive().associateWith { hands[it].toList() }
                    old.forEach { (p, h) -> val q = next(p); hands[q].clear(); hands[q] += h }
                    events += Event.Rotated(direction)
                }
            }
            else -> {}
        }

        val moved = rules.sevenZero && card.kind == Kind.NUMBER && (card.number == 0 || card.number == 7)
        if (rules.callOne && !said && !moved && hands[me].size == 1) {
            events += Event.Forgot(me)
            give(me, 2)
            if (over) return
        }

        if (card.kind.draw > 0) {
            pending += card.kind.draw
            pendingMin = card.kind.draw
        }
        turn = if (out[me] || steps > 0) next(me, maxOf(steps, 1)) else me
        if (card.kind == Kind.ROULETTE) roulette = true
        // Senza accumulo la penalità si paga subito.
        if (pending > 0 && !rules.stacking) takePending()
    }

    /** Colore scelto da chi subisce la roulette: pesca finché non lo trova. */
    fun spin(chosen: Int) {
        check(roulette && chosen in 0..3)
        roulette = false
        color = chosen
        val p = turn
        var n = 0
        while (!out[p]) {
            val c = draw1() ?: break
            hands[p] += c; n++
            checkMercy(p)
            if (c.color == chosen) break
        }
        events += Event.Drew(p, n)
        if (!over) turn = next(p)
    }

    /** Con la pesca a oltranza si pesca solo se non si ha nulla da giocare. */
    val canTake get() = !over && !roulette && drawn == null && (!rules.drawUntil || pending > 0 || playable().isEmpty())

    /** Pesca (o incassa le carte accumulate). */
    fun take() {
        check(canTake)
        if (pending > 0) { takePending(); return }
        val p = turn
        var n = 0
        var found: Card? = null
        while (true) {
            val c = draw1() ?: break
            hands[p] += c; n++
            checkMercy(p)
            if (out[p] || over) break
            if (canPlay(c)) { found = c; break }
            if (!rules.drawUntil) break
        }
        if (n > 0) events += Event.Drew(p, n)
        if (over) return
        if (found != null) { drawn = found; return }
        // Mazzo finito e nessuno che possa giocare: vince chi ha meno carte.
        idle = if (n == 0) idle + 1 else 0
        if (idle >= alive().size) { win(alive().minBy { hands[it].size }); return }
        turn = next(p)
    }

    /** Tiene la carta pescata e passa (solo se non si pesca fino a giocare). */
    fun pass() {
        check(drawn != null && !rules.drawUntil)
        drawn = null
        turn = next()
    }

    private fun takePending() {
        val p = turn
        val n = pending
        pending = 0; pendingMin = 0
        give(p, n)
        if (!over) turn = next(p)
    }

    /** Chi ha una carta sola e non ha detto ONE pesca 2 (usata dopo il tempo concesso per dichiararlo). */
    fun forgetOne(p: Int) {
        if (over || out[p] || hands[p].size != 1) return
        events += Event.Forgot(p)
        give(p, 2)
    }

    private fun give(p: Int, n: Int) {
        var got = 0
        while (got < n && !out[p]) {
            val c = draw1() ?: break
            hands[p] += c; got++
            checkMercy(p)
        }
        events += Event.Drew(p, got)
    }

    private fun draw1(): Card? {
        if (pile.isEmpty()) {
            if (discard.size <= 1) return null
            val keep = discard.removeAt(discard.lastIndex)
            pile.addAll(discard.shuffled(rnd))
            discard.clear(); discard += keep
        }
        return pile.removeFirst()
    }

    private fun checkMercy(p: Int) {
        if (!rules.mercy || out[p] || hands[p].size < MERCY_LIMIT) return
        out[p] = true
        discard.addAll(0, hands[p])
        hands[p].clear()
        events += Event.Out(p)
        if (alive().size == 1) win(alive()[0])
    }

    private fun win(p: Int) {
        winner = p
        pending = 0
        roulette = false
        events += Event.Won(p)
    }
}
