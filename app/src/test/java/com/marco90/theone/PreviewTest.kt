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

    @Test
    fun schermate() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(100))
        val v = (activity.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0)
        shot(v, "menu")
        val h = v.height / (v.width / 360f)
        // "Senza pietà": terzo blocco sotto le carte del menu (vedi menu()).
        tap(v, 180f, h * .2f + 140 + 16 + 62 + 16 + 64 + 68 + 27)
        main.idleFor(Duration.ofMillis(100))
        shot(v, "partita")
        // Pesca, poi lascia giocare il computer.
        tap(v, 128f, h * .42f)
        repeat(12) {
            shot(v, "partita-dopo")
            main.idleFor(Duration.ofMillis(1200))
        }
        shot(v, "partita-dopo")
    }
}
