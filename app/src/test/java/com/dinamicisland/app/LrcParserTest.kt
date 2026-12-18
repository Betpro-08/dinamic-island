package com.dinamicisland.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {
    private val lrc = """
        [ar:Someone]
        [00:01.50] Primera línea
        [00:05.00]Segunda línea
        [00:09.123][01:00.00]Repetida
        [00:12.00]
    """.trimIndent()

    @Test fun parsesAndSorts() {
        val l = LrcParser.parse(lrc)
        assertEquals(5, l.size)
        assertEquals(LrcLine(1500, "Primera línea"), l[0])
        assertEquals(LrcLine(9123, "Repetida"), l[2])
        assertEquals("", l[3].text)
        assertEquals(60000L, l[4].timeMs)
    }

    @Test fun indexAt() {
        val l = LrcParser.parse(lrc)
        assertEquals(-1, LrcParser.indexAt(l, 1000))
        assertEquals(0, LrcParser.indexAt(l, 1500))
        assertEquals(1, LrcParser.indexAt(l, 8000))
        assertEquals(4, LrcParser.indexAt(l, 99999))
    }

    @Test fun progress() {
        val l = LrcParser.parse(lrc)
        assertEquals(0f, LrcParser.progressAt(l, 0, 1500), 0.001f)
        assertEquals(1f, LrcParser.progressAt(l, 0, 4999), 0.001f)
    }

    @Test fun cleanTitle() {
        assertEquals("Help!", LrcLib.cleanTitle("Help! - Remastered 2009"))
        assertEquals("Song", LrcLib.cleanTitle("Song (feat. X)"))
    }
}
