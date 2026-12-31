package com.marco90.theone

import android.content.SharedPreferences

/** Un traguardo da sbloccare. */
class Goal(val name: String, val hint: String, val icon: String)

/** Com'è andata una mano, per assegnare esperienza e traguardi. */
class Result(
    val win: Boolean, val mode: Int, val level: Int, val opponents: Int,
    val turns: Int, val maxHand: Int, val biggestHit: Int, val knockouts: Int, val cup: Boolean,
)

/** Livelli, serie di vittorie e traguardi del giocatore. */
class Progress(private val prefs: SharedPreferences) {
    companion object {
        val GOALS = listOf(
            Goal("Prima vittoria", "vinci una partita", "star"),
            Goal("Tris", "3 vittorie di fila", "bolt"),
            Goal("Inarrestabile", "5 vittorie di fila", "bolt"),
            Goal("Spietato", "vinci in Senza pietà", "cards"),
            Goal("Uno contro tutti", "vinci contro 5 avversari", "people"),
            Goal("Mente fredda", "vinci a Difficile", "star"),
            Goal("Lampo", "vinci in 10 turni o meno", "play"),
            Goal("Rimonta", "vinci dopo aver avuto 12 carte", "cards"),
            Goal("Colpo grosso", "fai pescare 10 carte in un colpo", "plus"),
            Goal("Giustiziere", "manda fuori un avversario", "cross"),
            Goal("Veterano", "gioca 25 partite", "bars"),
            Goal("Campione", "vinci un torneo a punti", "star"),
        )

        /** Esperienza totale che serve per arrivare a [level]. */
        fun need(level: Int): Int = (level - 1) * 100 + (level - 1) * (level - 2) / 2 * 40

        /** Livello a cui si sblocca ogni dorso. */
        val BACK_LEVEL = intArrayOf(1, 1, 1, 1, 3, 5, 8, 12)
    }

    init {
        // Chi giocava già non riparte da zero.
        if (!prefs.contains("xp")) {
            val w = (0..2).sumOf { prefs.getInt("won$it", 0) }
            val l = (0..2).sumOf { prefs.getInt("lost$it", 0) }
            prefs.edit().putInt("xp", w * 60 + l * 15).putInt("played", w + l).apply()
        }
    }

    val xp get() = prefs.getInt("xp", 0)
    val streak get() = prefs.getInt("streak", 0)
    val best get() = prefs.getInt("bestStreak", 0)
    private val mask get() = prefs.getInt("goals", 0)
    val level get() = levelOf(xp)
    val done get() = Integer.bitCount(mask)

    fun levelOf(xp: Int): Int { var l = 1; while (need(l + 1) <= xp) l++; return l }
    fun part(xp: Int): Float { val l = levelOf(xp); return (xp - need(l)).toFloat() / (need(l + 1) - need(l)) }
    fun has(i: Int) = mask shr i and 1 == 1
    fun backOpen(i: Int) = level >= BACK_LEVEL[i]
    fun resetStreaks() = prefs.edit().putInt("streak", 0).putInt("bestStreak", 0).apply()

    /** Registra la mano: restituisce l'esperienza presa e i traguardi appena sbloccati. */
    fun record(r: Result): Pair<Int, List<Int>> {
        val now = if (r.win) streak + 1 else 0
        val played = prefs.getInt("played", 0) + 1
        val gain = if (!r.win) 15 else 50 + r.level * 20 + (r.opponents - 1) * 8 + (if (r.mode == 1) 20 else 0) + minOf(now - 1, 5) * 5 + (if (r.cup) 100 else 0)
        val ok = booleanArrayOf(
            r.win, now >= 3, now >= 5, r.win && r.mode == 1, r.win && r.opponents == 5, r.win && r.level == 2,
            r.win && r.turns <= 10, r.win && r.maxHand >= 12, r.biggestHit >= 10, r.knockouts > 0, played >= 25, r.cup,
        )
        val fresh = ok.indices.filter { ok[it] && !has(it) }
        prefs.edit().putInt("xp", xp + gain).putInt("streak", now).putInt("bestStreak", maxOf(best, now)).putInt("played", played)
            .putInt("goals", fresh.fold(mask) { m, i -> m or (1 shl i) }).apply()
        return gain to fresh
    }
}
