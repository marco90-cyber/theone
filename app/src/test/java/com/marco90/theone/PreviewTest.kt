package com.marco90.theone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Disegna le schermate in immagini, per controllarle senza telefono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewTest {
    private fun save(b: Bitmap, name: String) {
        File("build").mkdirs()
        File("build/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        save(b, name)
    }

    /** Tocco in coordinate della griglia larga 360, alta come lo schermo. */
    private fun tap(v: View, x: Float, y: Float) {
        val u = v.width / 360f
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val t = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(t, t, action, x * u, y * u, 0)
            v.dispatchTouchEvent(e)
            e.recycle()
        }
    }

    @Test
    fun carte() {
        CardArt.backStyle = 0
        CardArt.density = 0f
        val cards = buildDeck(true).distinctBy { it.kind to (it.color == 0) } + buildDeck(false).filter { it.isWild }.distinctBy { it.kind }
        val sheet = Bitmap.createBitmap(6 * 190 + 10, (cards.size + 5) / 6 * 280 + 10, Bitmap.Config.ARGB_8888)
        val cv = Canvas(sheet)
        cv.drawColor(0xFF3B2A78.toInt())
        cards.forEachIndexed { i, card ->
            val x = 10f + i % 6 * 190
            val y = 10f + i / 6 * 280
            CardArt.face(cv, card, RectF(x, y, x + 180, y + 270))
        }
        save(sheet, "carte")
    }

    /** Tanti tocchi a caso, con più spesso mazzo, mano e riquadri: l'app non deve mai cadere. */
    @Test
    fun tocchiACaso() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(100))
        val v = (activity.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as GameView
        val h = v.height / (v.width / 360f)
        v.ambient = false
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        val rnd = kotlin.random.Random(7)
        repeat(3000) { n ->
            // Ogni tanto una partita nuova, con avversari, difficoltà e modalità diversi.
            if (n % 300 == 150) { v.debugSetup(rnd.nextInt(1, 6), rnd.nextInt(0, 3)); v.debugCup(listOf(0, 200, 500).random(rnd)); v.startGame(rnd.nextInt(0, 3)) }
            // I bottoni nascono quando si disegna.
            v.draw(canvas)
            val (x, y) = when (rnd.nextInt(10)) {
                0, 1, 2, 3 -> rnd.nextInt(10, 350).toFloat() to h - rnd.nextInt(60, 190)
                4 -> 108f to h * .5f
                5 -> rnd.nextInt(12, 348).toFloat() to h - 29f
                6 -> rnd.nextInt(50, 320).toFloat() to h * .3f + rnd.nextInt(60, 260)
                7 -> rnd.nextInt(20, 340).toFloat() to h - 190f
                else -> rnd.nextInt(0, 360).toFloat() to rnd.nextInt(30, h.toInt()).toFloat()
            }
            tap(v, x, y)
            main.idleFor(Duration.ofMillis(rnd.nextLong(100, 1500)))
        }
    }

    @Test
    fun schermate() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(100))
        val v = (activity.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as GameView
        val h = v.height / (v.width / 360f)
        shot(v, "menu")
        v.show("config"); main.idleFor(Duration.ofMillis(50)); shot(v, "config")
        v.show("custom"); main.idleFor(Duration.ofMillis(50)); shot(v, "sumisura")
        v.show("settings"); main.idleFor(Duration.ofMillis(50)); shot(v, "impostazioni")
        v.show("stats"); main.idleFor(Duration.ofMillis(50)); shot(v, "statistiche")
        v.show("goals"); main.idleFor(Duration.ofMillis(50)); shot(v, "traguardi")
        v.show("help"); main.idleFor(Duration.ofMillis(50)); shot(v, "comesigioca")
        v.show("help2"); main.idleFor(Duration.ofMillis(50)); shot(v, "comesigioca-senzapieta")
        v.firstPlayer = 0
        v.show("menu")
        v.debugSetup(5, 1)
        v.startGame(1)
        main.idleFor(Duration.ofMillis(700))
        shot(v, "distribuzione")
        main.idleFor(Duration.ofMillis(5000))
        shot(v, "partita")
        tap(v, 108f, h * .5f)
        repeat(8) { main.idleFor(Duration.ofMillis(1200)) }
        shot(v, "partita-dopo")
        v.debugSetup(2, 1)
        v.startGame(0)
        main.idleFor(Duration.ofMillis(4000))
        shot(v, "partita-2")
        v.autoplayAll()
        main.idleFor(Duration.ofMillis(1500))
        shot(v, "fine")
        v.startGame(0)
        v.debugWin()
        main.idleFor(Duration.ofMillis(1800))
        shot(v, "vittoria")
        v.debugCup(500)
        v.debugSetup(4, 2)
        v.startGame(0)
        v.debugWin()
        main.idleFor(Duration.ofMillis(3500))
        shot(v, "torneo")
        // Scambio con il 7 e mani in giro con lo 0.
        v.debugCup(0)
        v.debugSetup(3, 1)
        v.startGame(1)
        main.idleFor(Duration.ofMillis(5000))
        v.debugSpecial(7); main.idleFor(Duration.ofMillis(50)); shot(v, "scambio-scelta")
        v.startGame(1)
        main.idleFor(Duration.ofMillis(5000))
        v.debugSpecial(7, 2); main.idleFor(Duration.ofMillis(900)); shot(v, "scambio-volo")
        main.idleFor(Duration.ofMillis(900)); shot(v, "scambio")
        v.startGame(1)
        main.idleFor(Duration.ofMillis(5000))
        v.debugSpecial(0, 1); main.idleFor(Duration.ofMillis(1800)); shot(v, "mani-in-giro")
    }
}
