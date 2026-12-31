package com.marco90.theone

import kotlin.random.Random

private const val ROUNDS = 40
private const val DEPTH = 40
private const val BUDGET = 45_000_000L

/** Il computer: guarda solo la sua mano e quante carte hanno gli altri. */
class Bot(private val level: Int, private val rnd: Random = Random.Default) {

    fun move(g: Game) {
        val me = g.turn
        if (level >= 2) think(g)?.let {
            if (it.card == null) g.spin(it.color) else g.play(it.card, it.color, it.target)
            return
        }
        if (g.roulette) { g.spin(bestColor(g.hands[me])); return }
        val options = g.playable()
        if (options.isEmpty()) {
            if (g.drawn != null) g.pass() else g.take()
            return
        }
        val card = if (level == 0) options.random(rnd) else options.maxBy { score(g, it) + rnd.nextDouble() * (if (level == 1) 12 else 2) }
        val rest = g.hands[me] - card
        val others = (0 until g.players).filter { it != me && !g.out[it] }
        g.play(
            card,
            chosen = if (level == 0) rnd.nextInt(4) else bestColor(rest),
            target = if (level == 0) others.random(rnd) else others.minBy { g.hands[it].size },
            // Il principiante a volte se lo dimentica.
            said = level > 0 || rnd.nextInt(4) > 0,
        )
    }

    fun bestColor(hand: List<Card>): Int =
        (0..3).maxBy { c -> hand.count { it.color == c } * 10 + rnd.nextInt(10) }

    private class Plan(val card: Card?, val color: Int, val target: Int) { var sum = 0.0 }

    /**
     * A Difficile prova ogni mossa in tante partite immaginate (mani altrui a caso) e
     * tiene quella che va meglio. Il tempo è limitato, così il gioco resta fluido.
     */
    private fun think(g: Game): Plan? {
        val me = g.turn
        val others = (0 until g.players).filter { it != me && !g.out[it] }
        val plans = ArrayList<Plan>()
        if (g.roulette) for (c in 0..3) plans += Plan(null, c, -1)
        else for (card in g.playable().distinctBy { Triple(it.color, it.kind, it.number) }) {
            val swap = g.rules.sevenZero && card.kind == Kind.NUMBER && card.number == 7
            when {
                card.isWild && card.kind != Kind.ROULETTE -> {
                    val cols = g.hands[me].filter { !it.isWild }.map { it.color }.distinct().ifEmpty { listOf(rnd.nextInt(4)) }
                    for (c in cols) plans += Plan(card, c, -1)
                }
                swap -> for (o in others.sortedBy { g.hands[it].size }.take(2)) plans += Plan(card, -1, o)
                else -> plans += Plan(card, -1, others[0])
            }
        }
        if (plans.isEmpty()) return null
        if (plans.size == 1) return plans[0]
        val stop = System.nanoTime() + BUDGET
        val fast = Bot(1, rnd)
        for (round in 0 until ROUNDS) {
            val seed = rnd.nextInt()
            for (p in plans) {
                val s = g.imagine(me, Random(seed))
                if (p.card == null) s.spin(p.color) else s.play(p.card, p.color, p.target)
                var n = 0
                while (!s.over && !s.out[me] && n++ < DEPTH) fast.move(s)
                p.sum += when {
                    s.winner == me -> 1.0
                    s.over || s.out[me] -> 0.0
                    else -> {
                        val best = (0 until s.players).filter { it != me && !s.out[it] }.minOf { s.hands[it].size }
                        (best + 1.0) / (best + s.hands[me].size + 2.0) * .8
                    }
                }
            }
            if (System.nanoTime() > stop) break
        }
        return plans.maxBy { it.sum }
    }

    private fun score(g: Game, c: Card): Double {
        val me = g.turn
        val hand = g.hands[me]
        val nextCount = g.hands[g.next()].size
        val danger = nextCount <= 2
        var s = 10.0
        // I jolly si tengono per quando servono.
        if (c.isWild) s -= 8.0
        if (c.kind.draw > 0) s += if (danger) 30.0 else 1.0
        if (c.kind == Kind.SKIP || c.kind == Kind.SKIP_ALL) s += if (danger) 20.0 else 4.0
        if (c.kind == Kind.ROULETTE && danger) s += 18.0
        if (c.kind == Kind.DISCARD_ALL) s += hand.count { it.color == c.color } * 6.0 - 4.0
        if (!c.isWild) s += hand.count { it.color == c.color } * 1.5
        if (c.kind == Kind.NUMBER) {
            s += c.number * 0.2
            if (g.rules.sevenZero && c.number == 7) {
                val smallest = (0 until g.players).filter { it != me && !g.out[it] }.minOf { g.hands[it].size }
                s += (hand.size - 1 - smallest) * 6.0
            }
            if (g.rules.sevenZero && c.number == 0) {
                val prev = (0 until g.players).filter { !g.out[it] && g.next(it) == me }.first()
                s += (hand.size - 1 - g.hands[prev].size) * 6.0
            }
        }
        return s
    }
}
