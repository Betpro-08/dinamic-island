package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class FotmobTest {
    private val none: (String, String) -> Pair<Int, Int>? = { _, _ -> null }

    @Test fun goalSpanishBrackets() {
        val e = FotmobParser.parse("¡Gol! Real Madrid [2] - 1 Barcelona", "Vinícius Júnior 78'", none)!!
        assertEquals(FotKind.GOAL, e.kind)
        assertEquals("Real Madrid", e.home); assertEquals("Barcelona", e.away)
        assertEquals(2, e.homeScore); assertEquals(1, e.awayScore)
        assertEquals(true, e.scoringHome)
        assertEquals("Vinícius Júnior  78'", e.player)
    }

    @Test fun goalEnglishPrevScore() {
        val e = FotmobParser.parse("Goal! Arsenal 1 - 2 Chelsea", "Cole Palmer (54')") { _, _ -> 1 to 1 }!!
        assertEquals(FotKind.GOAL, e.kind)
        assertEquals(false, e.scoringHome)
        assertEquals("Cole Palmer  54'", e.player)
    }

    @Test fun goalScoreInText() {
        val e = FotmobParser.parse("⚽ Gol de Atlético de Madrid", "Atlético de Madrid 1 - 0 Sevilla\nJulián Álvarez 12'", none)!!
        assertEquals(FotKind.GOAL, e.kind)
        assertEquals("Atlético de Madrid", e.home); assertEquals("Sevilla", e.away)
        assertEquals(true, e.scoringHome)
    }

    @Test fun redCard() {
        val e = FotmobParser.parse("Tarjeta roja", "Ronald Araújo (Barcelona) 64'", none)!!
        assertEquals(FotKind.RED_CARD, e.kind)
        assertEquals("Ronald Araújo  64'", e.player)
    }

    @Test fun halfTimeAndKickoff() {
        val h = FotmobParser.parse("Descanso", "Real Madrid 1 - 1 Barcelona", none)!!
        assertEquals(FotKind.HALF_TIME, h.kind); assertEquals(1, h.homeScore)
        val k = FotmobParser.parse("Comienza el partido", "Real Madrid - Barcelona", none)!!
        assertEquals(FotKind.KICK_OFF, k.kind); assertEquals("Real Madrid", k.home); assertEquals("Barcelona", k.away); assertEquals(0, k.homeScore)
    }

    @Test fun penaltyMissed() {
        val e = FotmobParser.parse("Penalti fallado", "Robert Lewandowski 81'", none)!!
        assertEquals(FotKind.PENALTY_MISSED, e.kind)
    }

    @Test fun ignoresOtherAndPlayerNames() {
        assertNull(FotmobParser.parse("Alineaciones confirmadas", "Real Madrid - Barcelona", none))
        assertNull(FotmobParser.parse("Gol anulado", "Real Madrid 1 - 0 Barcelona", none))
        assertNull(FotmobParser.parse("Cambio", "Entra Golovin", none))
    }

    // notificaciones reales de FotMob (en español)
    @Test fun realFotmobSpanish() {
        val g1 = FotmobParser.parse("¡Villarreal ha marcado!", "Antequera 1 - [1] Villarreal\nGerard Moreno, tanda de penaltis", none)!!
        assertEquals(FotKind.GOAL, g1.kind)
        assertEquals("Antequera", g1.home); assertEquals("Villarreal", g1.away)
        assertEquals(1, g1.homeScore); assertEquals(1, g1.awayScore)
        assertEquals(false, g1.scoringHome)
        assertEquals("Gerard Moreno", g1.player); assertEquals("tanda de penaltis", g1.detail)

        val g2 = FotmobParser.parse("¡Antequera ha marcado!", "Antequera [2] - 1 Villarreal\nAlberto Quintana, tanda de penaltis", none)!!
        assertEquals(FotKind.GOAL, g2.kind); assertEquals(true, g2.scoringHome); assertEquals("Alberto Quintana", g2.player)

        // sin corchetes: lo dice el título
        val g3 = FotmobParser.parse("¡Villarreal ha marcado!", "Antequera 0 - 1 Villarreal\nGerard Moreno, 23'", none)!!
        assertEquals(false, g3.scoringHome); assertEquals("Gerard Moreno  23'", g3.player)

        val p = FotmobParser.parse("Penaltis", "Antequera 2 - 1 Villarreal", none)!!
        assertEquals(FotKind.PENALTIES, p.kind); assertEquals(2, p.homeScore)
        val hp = FotmobParser.parse("Habrá penales", "Antequera 1 - 1 Villarreal", none)!!
        assertEquals(FotKind.PENALTIES, hp.kind); assertEquals("Villarreal", hp.away)

        assertNull(FotmobParser.parse("Antequera - Villarreal", "\nAntequera 1 - 1 Villarreal", none))
        val miss = FotmobParser.parse("¡Villarreal ha fallado!", "Antequera 2 - 1 Villarreal\nGerard Moreno, tanda de penaltis", none)!!
        assertEquals(FotKind.PENALTY_MISSED, miss.kind); assertEquals("Gerard Moreno", miss.player)
    }

    @Test fun teamIdFormats() {
        assertEquals("8633", Crests.teamId("""[{"title":{"key":"teams"},"suggestions":[{"type":"team","id":"8633","name":"Real Madrid"}]}]"""))
        assertEquals("8633", Crests.teamId("""{"teamSuggest":[{"options":[{"text":"Real Madrid|8633","payload":{"id":"8633"}}]}]}"""))
    }

    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    @Test fun cards() {
        val ctx = RuntimeEnvironment.getApplication()
        val out = File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }
        val w = ctx.resources.displayMetrics.widthPixels
        val shots = listOf(
            "goal" to FotEvent(FotKind.GOAL, "Real Madrid", "FC Barcelona", 2, 1, "Vinícius Júnior  78'", true),
            "red" to FotEvent(FotKind.RED_CARD, "Real Madrid", "FC Barcelona", 2, 1, "Ronald Araújo  64'", null),
            "penalty" to FotEvent(FotKind.PENALTY_MISSED, "Real Madrid", "FC Barcelona", 2, 1, "Robert Lewandowski  81'", null),
            "halftime" to FotEvent(FotKind.HALF_TIME, "Real Madrid", "FC Barcelona", 1, 1, null, null),
            "kickoff" to FotEvent(FotKind.KICK_OFF, "Atlético de Madrid", "Sevilla", 0, 0, null, null),
            "shootout_goal" to FotmobParser.parse("¡Villarreal ha marcado!", "Antequera 1 - [1] Villarreal\nGerard Moreno, tanda de penaltis", none)!!,
            "penalties" to FotmobParser.parse("Habrá penales", "Antequera 1 - 1 Villarreal", none)!!,
        )
        val h = ctx.dpi(150)
        val sheet = Bitmap.createBitmap(w, h * shots.size, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet)
        shots.forEachIndexed { i, (name, ev) ->
            val card = FotCards.build(ctx, ev, network = false)
            val v = IslandView(ctx, noop)
            v.setScheme(Crests.scheme(card.color), animate = false)
            v.showNotif(IslandNotif("k$i", "x", "FotMob", "t", "", null, null, card), animate = false)
            val host = FrameLayout(ctx).apply { addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(12) }) }
            ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            host.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(0xFF101018.toInt()); host.draw(this) }
            sc.drawBitmap(b, 0f, (i * h).toFloat(), null)
        }
        File(out, "fotmob_cards.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
