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

    /** In due lo 0 è uno scambio; il 7 giocato come ultima carta fa vincere e basta. */
    @Test
    fun setteEZeroCasiParticolari() {
        val g = Game(2, Rules.NO_MERCY, Random(2))
        val zero = n(0, 0)
        val a = n(1, 1)
        val b = n(2, 2)
        val c = n(3, 3)
        g.rig(listOf(listOf(zero, a), listOf(b, c)), n(0, 5))
        g.play(zero)
        assertEquals(listOf(b, c), g.hands[0].toList())
        assertEquals(listOf(a), g.hands[1].toList())
        val h = Game(2, Rules.NO_MERCY, Random(2))
        val seven = n(0, 7)
        h.rig(listOf(listOf(seven), listOf(b, c)), n(0, 5))
        h.play(seven, target = 1)
        assertEquals(0, h.winner)
        assertTrue(h.events.none { it is Event.Swapped })
    }

    /** Classica: il +4 si gioca solo senza carte del colore in tavola. */
    @Test
    fun jollyPiuQuattroSoloSeServe() {
        val four = k(WILD, Kind.WILD4)
        val g = Game(2, Rules.CLASSIC, Random(1))
        g.rig(listOf(listOf(four, n(0, 1)), listOf(n(1, 1))), n(0, 3))
        assertTrue(!g.canPlay(four))
        // Stesso numero ma altro colore: si può.
        g.rig(listOf(listOf(four, n(1, 3)), listOf(n(1, 1))), n(0, 3))
        assertTrue(g.canPlay(four))
        val free = Game(2, Rules(), Random(1))
        free.rig(listOf(listOf(four, n(0, 1)), listOf(n(1, 1))), n(0, 3))
        assertTrue(free.canPlay(four))
    }

    /** Classica: chiudendo con un "pesca" il prossimo pesca e quelle carte contano. */
    @Test
    fun ultimaCartaPesca() {
        val two = k(0, Kind.DRAW2)
        val g = Game(3, Rules.CLASSIC, Random(1))
        g.rig(listOf(listOf(two), listOf(n(1, 1)), listOf(n(2, 2))), n(0, 3), listOf(n(1, 5), n(1, 6), n(1, 7)))
        g.play(two)
        assertEquals(0, g.winner)
        assertEquals(3, g.hands[1].size)
        assertEquals(1 + 5 + 6 + 2, g.roundPoints())
        // Con l'accumulo la mano finisce subito.
        val h = Game(3, Rules.NO_MERCY, Random(1))
        h.rig(listOf(listOf(two), listOf(n(1, 1)), listOf(n(2, 2))), n(0, 3))
        h.play(two)
        assertEquals(1, h.hands[1].size)
        // In due il "gira +4" non ricade su chi ha chiuso.
        val rev = k(WILD, Kind.REVERSE4)
        val r = Game(2, Rules(bigDeck = true), Random(1))
        r.rig(listOf(listOf(rev), listOf(n(1, 1))), n(0, 3))
        r.play(rev, chosen = 1)
        assertEquals(0, r.winner)
        assertEquals(0, r.hands[0].size)
    }

    @Test
    fun cominciaChiTocca() {
        val g = Game(4, Rules.CLASSIC, Random(1), first = 2)
        assertEquals(2, g.turn)
        assertEquals(2, Game.load(g.save())!!.turn)
        // Una partita salvata con la versione prima (sei regole) si riapre.
        val old = Game(3, Rules(), Random(1)).save().split(";").toMutableList()
        old[1] = old[1].dropLast(1)
        assertEquals(Rules(), Game.load(old.joinToString(";"))!!.rules)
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
        assertEquals(250, g.roundPoints())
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
        for (rules in listOf(Rules.CLASSIC, Rules.NO_MERCY, custom, Rules(bigDeck = true), Rules(bigDeck = true, mercy = true), Rules(stacking = true, strictFour = true, drawUntil = true))) {
            for (seed in 0 until 150) {
                val rnd = Random(seed)
                val g = Game(2 + seed % 5, rules, rnd, first = seed % 2)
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
