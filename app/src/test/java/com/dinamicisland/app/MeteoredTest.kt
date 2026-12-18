package com.dinamicisland.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MeteoredTest {
    private fun res(n: String) = javaClass.classLoader!!.getResource("wx/$n")!!.readText()
    private val chamberi = Place("Chamberí", "Madrid, Comunidad de Madrid", 40.4345, -3.7038)

    @Test fun parsesSearch() {
        val l = Meteored.parseSearch(res("mr_search.json"))
        assertTrue(l.size >= 3)
        assertEquals("15b48672add0d541fec04de3b5b8d8ef", l[0].hash)
        assertEquals("Chamberí", l[0].name)
        assertEquals("Madrid, España", l[0].label)
        assertEquals(l.size, l.map { it.hash }.distinct().size)
    }

    @Test fun picksTheRightPlace() {
        val l = Meteored.parseSearch(res("mr_search.json"))
        assertEquals("15b48672add0d541fec04de3b5b8d8ef", Meteored.best(chamberi, l)!!.hash)
        val sal = listOf(
            MrLoc("chile", "Salamanca", "Coquimbo", "Chile"),
            MrLoc("es", "Salamanca", "Salamanca, Castilla y León", "España"),
            MrLoc("barrio", "Barrio de Salamanca", "Madrid", "España"),
        )
        assertEquals("es", Meteored.best(Place("Salamanca", "Castilla y León, España", 40.96, -5.66), sal)!!.hash)
        assertEquals("barrio", Meteored.best(Place("Barrio de Salamanca", "Madrid, Comunidad de Madrid", 40.43, -3.68), sal)!!.hash)
        assertNull(Meteored.best(Place("Vigo", "Galicia, España", 42.2, -8.7), sal))
    }

    @Test fun meteoredRainReplacesOpenMeteo() {
        val f = Weather.parse(res("fc.json"), chamberi)
        val m = Meteored.parseHourly(res("mr_h0.json"))
        assertEquals(24, m.hours.size)
        val g = Weather.withMeteored(f, m)
        assertEquals("Meteored", g.rainSrc)
        val r = g.rain!!
        assertEquals(listOf(22 to 23), r.windows)
        assertEquals(90, r.maxProb)
        assertEquals(2.4, r.mm, 0.001)
        assertEquals(90, g.dayProbMax)
        assertEquals(2.4, g.dayMm, 0.001)
        // la tira de horas lleva la probabilidad de Meteored solo en las horas de hoy
        assertEquals(80, g.hours.first { it.hour == 22 }.prob)
        assertEquals(f.hours.last().prob, g.hours.last().prob)
        assertEquals(f.temp, g.temp, 0.0)
        assertTrue(Weather.rainText(g), Weather.rainText(g).startsWith("Lluvia de 22:00 a 00:00 · 90 % · 2,4 mm"))
    }

    @Test fun ignoresAnotherDay() {
        val f = Weather.parse(res("fc.json"), chamberi)
        val m = Meteored.parseHourly(res("mr_h0.json"))
        val yesterday = m.copy(startMs = m.startMs - 86_400_000L)
        assertSame(f, Weather.withMeteored(f, yesterday))
    }

    @Test fun dryDayFromMeteored() {
        val f = Weather.parse(res("fc.json"), chamberi)
        val m = Meteored.parseHourly(res("mr_h0.json"))
        val dry = m.copy(hours = m.hours.map { it.copy(prob = 5, precip = 0.0) })
        val g = Weather.withMeteored(f, dry)
        assertNull(g.rain)
        assertEquals("Hoy no va a llover", Weather.rainText(g))
    }
}
