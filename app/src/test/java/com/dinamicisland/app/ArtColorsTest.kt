package com.dinamicisland.app

import org.junit.Assert.assertTrue
import org.junit.Test

class ArtColorsTest {
    private fun hue(c: Int) = ArtColors.rgbToHsl(c)[0]
    private fun light(c: Int) = ArtColors.rgbToHsl(c)[2]

    @Test fun redCoverGivesRedDarkBackground() {
        val px = IntArray(1024) { if (it % 5 == 0) 0xFF101010.toInt() else 0xFFE0301E.toInt() }
        val s = ArtColors.fromPixels(px)
        val h = hue(s.bg)
        assertTrue("hue $h", h < 15 || h > 345)
        assertTrue(light(s.bg) in 0.15f..0.25f)
        assertTrue(light(s.accent) > 0.5f)
    }

    @Test fun blueCover() {
        val px = IntArray(1024) { 0xFF1E5AE0.toInt() }
        val h = hue(ArtColors.fromPixels(px).bg)
        assertTrue("hue $h", h in 210f..235f)
    }

    @Test fun grayCoverStaysNeutral() {
        val px = IntArray(1024) { 0xFF808080.toInt() }
        assertTrue(ArtColors.rgbToHsl(ArtColors.fromPixels(px).bg)[1] < 0.15f)
    }
}
