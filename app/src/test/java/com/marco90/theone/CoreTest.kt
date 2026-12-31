package com.marco90.theone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private var id = 1000
    private fun n(c: Int, v: Int) = Card(id++, c, Kind.NUMBER, v)
    private fun k(c: Int, kind: Kind) = Card(id++, c, kind)
    private fun all(g: Game) = g.hands.sumOf { it.size } + g.discard.size + g.pileSize

    @Test
    fun mazzi() {
        assertEquals(108, buildDeck(false).size)
        assertEquals(168, buildDeck(true).size)
    }

    @Test
    fun accumuloSoloUgualeOPiuAlto() {
        val g = Game(3, Rules.NO_MERCY, Random(1))
        val four = k(0, Kind.DRAW4)
        val two = k(0, Kind.DRAW2)
        val six = k(WILD, Kind.WILD6)
        g.rig(listOf(listOf(four, n(0, 1)), listOf(two, six, n(1, 1)), listOf(n(2, 2))), n(0, 3))
        g.play(four)
        assertTrue(!g.canPlay(two))
        g.play(six, chosen = 2)
        assertEquals(10, g.pending)
        g.take()
        assertEquals(11, g.hands[2].size)
        assertEquals(0, g.turn)
    }

    @Test
    fun setteScambiaEZeroGira() {
        val g = Game(3, Rules.NO_MERCY, Random(2))
        val seven = n(0, 7)
        val a = n(1, 1)
        val b = n(2, 2)
        val zero = n(0, 0)
        g.rig(listOf(listOf(seven, a), listOf(zero, b, b.copy(id = 5000)), listOf(n(3, 3))), n(0, 5))
        g.play(seven, target = 2)
        assertEquals(listOf(a), g.hands[2].toList())
        assertEquals(1, g.turn)
        g.play(zero)
        assertEquals(listOf(a), g.hands[0].toList())
    }

    @Test
    fun fuoriAVenticinque() {
        val g = Game(2, Rules.NO_MERCY, Random(3))
        val ten = k(WILD, Kind.WILD10)
        g.rig(listOf(listOf(ten, n(0, 1)), List(20) { n(1, 1) }), n(0, 3))
        g.play(ten, chosen = 0)
        g.take()
        assertTrue(g.out[1])
        assertEquals(0, g.winner)
    }

    @Test
    fun chiDimenticaPescaDue() {
        val g = Game(2, Rules.CLASSIC, Random(4))
        val c = n(0, 1)
        g.rig(listOf(listOf(c, n(0, 2)), listOf(n(1, 1))), n(0, 3))
        g.play(c, said = false)
        assertEquals(3, g.hands[0].size)
    }

    @Test
    fun salvaERiprende() {
        for (seed in 0 until 200) {
            val rnd = Random(seed)
            var g = Game(2 + seed % 5, if (seed % 2 == 0) Rules.NO_MERCY else Rules.CLASSIC, rnd)
            val bot = Bot(1, rnd)
            var n = 0
            while (!g.over) {
                bot.move(g)
                if (n++ % 7 == 0) { val t = g.save(); g = Game.load(t, rnd)!!; assertEquals(t, g.save()) }
            }
            assertTrue(g.roundPoints() >= 0)
        }
        assertEquals(null, Game.load("rovinato;1"))
    }

    @Test
    fun puntiDelGiro() {
        val g = Game(3, Rules.CLASSIC, Random(5))
        val last = n(0, 4)
        g.rig(listOf(listOf(last), listOf(n(1, 9), k(2, Kind.SKIP)), listOf(k(WILD, Kind.WILD))), n(0, 3))
        g.play(last)
        assertEquals(9 + 20 + 50, g.roundPoints())
    }

    /** Chi immagina la partita non deve vedere né perdere carte. */
    @Test
    fun immaginaSenzaSbirciare() {
        val g = Game(4, Rules.NO_MERCY, Random(6))
        val s = g.imagine(0, Random(1))
        assertEquals(all(g), all(s))
        assertEquals(g.hands[0].toList(), s.hands[0].toList())
        assertTrue(g.hands[1].toList() != s.hands[1].toList())
    }

    /** Tante partite intere tra computer: devono finire senza mosse non valide né carte perse. */
    @Test
    fun partiteIntere() {
        val custom = Rules(stacking = true, sevenZero = true, mercy = true)
        var mosse = 0
        for (rules in listOf(Rules.CLASSIC, Rules.NO_MERCY, custom, Rules(bigDeck = true))) {
            for (seed in 0 until 150) {
                val rnd = Random(seed)
                val g = Game(2 + seed % 5, rules, rnd)
                val total = all(g)
                val bots = List(g.players) { Bot(it % 3, rnd) }
                var steps = 0
                while (!g.over) {
                    bots[g.turn].move(g)
                    assertTrue(g.over || !g.out[g.turn])
                    assertEquals(total, all(g))
                    assertTrue("partita infinita $rules seed $seed", ++steps < 6000)
                }
                mosse += steps
            }
        }
        println("mosse totali $mosse")
    }
}
