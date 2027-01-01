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

    /** Quanto vale se resta in mano a chi perde. */
    val value get() = if (isWild) 50 else if (kind == Kind.NUMBER) number else 20
}

data class Rules(
    val bigDeck: Boolean = false,
    val stacking: Boolean = false,
    val sevenZero: Boolean = false,
    val drawUntil: Boolean = false,
    val mercy: Boolean = false,
    val callOne: Boolean = true,
    /** Il jolly +4 si gioca solo senza carte del colore in tavola (regola ufficiale classica). */
    val strictFour: Boolean = false,
) {
    companion object {
        val CLASSIC = Rules(strictFour = true)
        val NO_MERCY = Rules(bigDeck = true, stacking = true, sevenZero = true, drawUntil = true, mercy = true)
    }
}

const val MERCY_LIMIT = 25
const val HAND = 7
/** Punti per ogni avversario finito fuori, come nelle regole ufficiali. */
const val OUT_POINTS = 250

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

/** [first] è chi comincia. */
class Game(val players: Int, val rules: Rules, private val rnd: Random = Random.Default, empty: Boolean = false, first: Int = 0) {
    val hands = List(players) { mutableListOf<Card>() }
    val out = BooleanArray(players)
    private val pile = ArrayDeque<Card>()
    val discard = mutableListOf<Card>()
    var turn = first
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

    /** Colore su cui ognuno ha dovuto pescare per ultimo: lo hanno visto tutti. */
    val weak = IntArray(players) { -1 }

    val top get() = discard.last()
    val pileSize get() = pile.size
    val over get() = winner >= 0

    init {
        require(players in 2..6)
        if (!empty) {
            pile.addAll(buildDeck(rules.bigDeck).shuffled(rnd))
            repeat(HAND) { for (p in 0 until players) hands[p] += pile.removeFirst() }
            var start = pile.removeFirst()
            while (start.kind != Kind.NUMBER) { pile.addLast(start); start = pile.removeFirst() }
            discard += start
            color = start.color
        }
    }

    /** Solo per i test: stato su misura. */
    fun rig(hand: List<List<Card>>, onTop: Card, deck: List<Card> = emptyList()) {
        hand.forEachIndexed { i, h -> hands[i].clear(); hands[i] += h }
        discard.clear(); discard += onTop; color = onTop.color
        if (deck.isNotEmpty()) { pile.clear(); pile.addAll(deck) }
    }

    /** Punti del giro: le carte rimaste agli altri, più un premio per chi è finito fuori. */
    fun roundPoints(): Int = if (!over) 0 else
        (0 until players).filter { it != winner }.sumOf { p -> if (out[p]) OUT_POINTS else hands[p].sumOf { it.value } }

    /** Tutta la partita in una riga di testo, per riprenderla più tardi. */
    fun save(): String {
        fun ids(l: Collection<Card>) = l.joinToString(".") { it.id.toString() }
        val r = rules
        val bits = listOf(r.bigDeck, r.stacking, r.sevenZero, r.drawUntil, r.mercy, r.callOne, r.strictFour).joinToString("") { if (it) "1" else "0" }
        val n = listOf(turn, direction, color, pending, pendingMin, if (roulette) 1 else 0, drawn?.id ?: -1, winner, idle).joinToString(".")
        return listOf(players.toString(), bits, n, hands.joinToString("/") { ids(it) }, out.joinToString("") { if (it) "1" else "0" }, ids(pile), ids(discard), weak.joinToString(".")).joinToString(";")
    }

    /**
     * Una partita possibile vista da [me]: le sue carte sono vere, quelle nascoste
     * (mani altrui e mazzo) sono rimescolate a caso, così il computer non sbircia.
     */
    fun imagine(me: Int, r: Random): Game {
        val g = Game(players, rules, r, empty = true)
        val hidden = ArrayList<Card>(pile)
        for (p in 0 until players) if (p != me) hidden += hands[p]
        hidden.shuffle(r)
        var at = 0
        for (p in 0 until players) {
            if (p == me) g.hands[p] += hands[p] else { g.hands[p] += hidden.subList(at, at + hands[p].size); at += hands[p].size }
            g.out[p] = out[p]
            g.weak[p] = weak[p]
        }
        g.pile.addAll(hidden.subList(at, hidden.size))
        g.discard += discard
        g.turn = turn; g.direction = direction; g.color = color; g.pending = pending; g.pendingMin = pendingMin
        g.roulette = roulette; g.drawn = drawn; g.winner = winner; g.idle = idle
        return g
    }

    companion object {
        /** Null se il testo è rovinato: meglio una partita persa che un'app che cade. */
        fun load(s: String, rnd: Random = Random.Default): Game? = try {
            val f = s.split(";")
            val b = f[1].map { it == '1' }
            val g = Game(f[0].toInt(), Rules(b[0], b[1], b[2], b[3], b[4], b[5], b.getOrElse(6) { false }), rnd, empty = true)
            val deck = buildDeck(b[0])
            fun cards(t: String) = if (t.isEmpty()) emptyList() else t.split(".").map { deck[it.toInt()] }
            val n = f[2].split(".").map { it.toInt() }
            f[3].split("/").forEachIndexed { i, t -> g.hands[i].clear(); g.hands[i] += cards(t) }
            f[4].forEachIndexed { i, ch -> g.out[i] = ch == '1' }
            g.pile.clear(); g.pile.addAll(cards(f[5]))
            g.discard.clear(); g.discard += cards(f[6])
            f[7].split(".").forEachIndexed { i, t -> g.weak[i] = t.toInt() }
            g.turn = n[0]; g.direction = n[1]; g.color = n[2]; g.pending = n[3]; g.pendingMin = n[4]
            g.roulette = n[5] == 1; g.drawn = if (n[6] < 0) null else deck[n[6]]; g.winner = n[7]; g.idle = n[8]
            val all = g.hands.flatten() + g.pile + g.discard
            check(all.size == deck.size && all.distinct().size == deck.size)
            check(g.turn in 0 until g.players && g.color in 0..3 && (g.over || !g.out[g.turn]))
            g
        } catch (_: Exception) {
            null
        }
    }

    fun canPlay(card: Card): Boolean {
        if (over || roulette) return false
        drawn?.let { if (it.id != card.id) return false }
        if (pending > 0) return rules.stacking && card.kind.draw >= pendingMin
        if (rules.strictFour && card.kind == Kind.WILD4) return hands[turn].none { it.color == color }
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
        if (hands[me].isEmpty()) { lastDraw(me, card); if (!over) win(me); return }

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
                    val w = weak[me]; weak[me] = weak[target]; weak[target] = w
                    events += Event.Swapped(me, target)
                } else if (card.number == 0) {
                    val old = alive().associateWith { hands[it].toList() }
                    old.forEach { (p, h) -> val q = next(p); hands[q].clear(); hands[q] += h }
                    weak.fill(-1)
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

    /**
     * Regola classica: se l'ultima carta è un "pesca", chi viene dopo pesca lo stesso
     * e quelle carte contano nei punti. Con l'accumulo la mano finisce e basta.
     */
    private fun lastDraw(me: Int, card: Card) {
        if (card.kind.draw == 0 || rules.stacking) return
        if (card.kind == Kind.REVERSE4) {
            // In due il "gira" ricadrebbe su chi ha appena chiuso.
            if (alive().size == 2) return
            direction = -direction
        }
        give(next(me), card.kind.draw)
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
        weak[p] = color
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
        if (got > 0 && !out[p]) weak[p] = -1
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
