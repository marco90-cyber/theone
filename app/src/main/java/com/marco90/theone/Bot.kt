package com.marco90.theone

import kotlin.random.Random

/** Il computer: guarda solo la sua mano e quante carte hanno gli altri. */
class Bot(private val level: Int, private val rnd: Random = Random.Default) {

    fun move(g: Game) {
        val me = g.turn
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
