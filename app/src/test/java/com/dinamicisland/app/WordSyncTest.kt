package com.dinamicisland.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WordSyncTest {
    // letra inventada, con el formato real de LRCLIB
    private val yaml = """
        version: '1.0'
        metadata:
          title: Prueba
          duration_ms: 30000
        lines:
        - text: Hola, mundo azul
          start_ms: 1000
          end_ms: 4000
          words:
          - text: 'Hola, '
            start_ms: 1200
          - text: 'mun'
            start_ms: 1900
          - text: 'do '
            start_ms: 2100
          - text: azul
            start_ms: 3300
        - text: 'it''s: una frase larga
            que sigue'
          start_ms: 9000
          end_ms: 12000
        - text: "¡Sí!"
          start_ms: 12000
          words:
          - text: "¡Sí!"
            start_ms: 12100
        plain: |-
          Hola, mundo azul
    """.trimIndent()

    @Test fun readsWordTimes() {
        val l = LrcParser.parse(LyricsFile.toLrc(yaml)!!)
        assertEquals(listOf("Hola, mundo azul", "", "it's: una frase larga que sigue", "¡Sí!"), l.map { it.text })
        assertTrue(l[0].real); assertArrayEquals(longArrayOf(1200, 1900, 3300), l[0].starts)
        assertFalse(l[2].real); assertEquals(6, l[2].starts.size)
        assertNull("sin palabras no sirve", LyricsFile.toLrc("lines:\n- text: Hola\n  start_ms: 5\nplain: x"))
    }

    @Test fun signGluedToPreviousWord() {
        val y = "lines:\n- text: Ven hoy (¡eso!)\n  start_ms: 100\n  words:\n  - text: 'Ven '\n    start_ms: 100\n  - text: 'hoy (¡'\n    start_ms: 500\n  - text: eso!)\n    start_ms: 900\nplain: x"
        val l = LrcParser.parse(LyricsFile.toLrc(y)!!)
        assertArrayEquals(longArrayOf(100, 500, 900), l[0].starts)
    }

    @Test fun karaokeWaitsForLongWords() {
        val l = LrcParser.parse("[00:01.000]<00:01.000>uno <00:05.000>dos\n[00:07.00]tres")
        assertEquals("la primera se llena y espera", 4f / 7, LrcParser.progressAt(l, 0, 4500), 0.01f)
        assertTrue(LrcParser.progressAt(l, 0, 5150) > 4f / 7); assertEquals(1f, LrcParser.progressAt(l, 0, 6900), 0f)
        var p = 0f; for (t in 1000L..6999L step 16) { val q = LrcParser.progressAt(l, 0, t); assertTrue(q >= p); p = q }
    }

    @Test fun stageUsesRealTimesAndGroupsFastWords() {
        val l = LrcParser.parse("[00:01.000]<00:01.000>de <00:01.080>la <00:01.300>noche <00:03.900>larga")
        val s = (1L..20L).map { StagePlan.build(l, 9000, it).first { it.line != null } }.first { it.scene != Scene.BOKEH }.line!!
        assertEquals(listOf("de la", "noche", "larga"), s.words); assertArrayEquals(longArrayOf(1000, 1300, 3900), s.starts)
    }

    @Test fun savedLyricsAreCheckedOnce() {
        val c = RuntimeEnvironment.getApplication()
        val dir = java.io.File(c.filesDir, "lyrics").apply { mkdirs() }
        java.io.File(dir, LyricsStore.key("Vieja", "A") + ".lrc").writeText("[00:01.00]hola")
        assertTrue("guardada por una versión anterior", LyricsStore.stale(c, "Vieja", "A")); assertEquals(1, LyricsStore.load(c, "Vieja", "A")!!.size)
        LyricsStore.save(c, "Vieja", "A", "[00:01.00]hola"); assertFalse(LyricsStore.stale(c, "Vieja", "A"))
        LyricsStore.save(c, "Nueva", "A", LyricsFile.toLrc(yaml)!!); assertTrue(LyricsStore.load(c, "Nueva", "A")!![0].real)
    }
}
