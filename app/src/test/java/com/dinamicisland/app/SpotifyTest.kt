package com.dinamicisland.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpotifyTest {
    @Test fun playlistIdFromLinks() {
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", Spotify.playlistId("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123"))
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", Spotify.playlistId("Mira esta: https://open.spotify.com/intl-es/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", Spotify.playlistId("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(Spotify.playlistId("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"))
    }

    @Test fun parsesEmbedPage() {
        val html = """<html><body><script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"state":{"data":{"entity":{"type":"playlist","name":"Mi lista","trackList":[
              {"uri":"spotify:track:1","title":"Canción Uno","subtitle":"Artista A, Artista B","duration":215000},
              {"uri":"spotify:track:2","title":"Canción Dos","subtitle":"Artista C","duration":180500}
            ]}}}}}}</script></body></html>"""
        val (name, tracks) = SpotifyEmbed.parse(html)!!
        assertEquals("Mi lista", name)
        assertEquals(2, tracks.size)
        assertEquals("Canción Uno", tracks[0].title)
        assertEquals("Artista A, Artista B", tracks[0].artists)
        assertEquals(215000L, tracks[0].durationMs)
    }

    @Test fun embedWithoutDataIsNull() {
        assertNull(SpotifyEmbed.parse("<html>nada</html>"))
    }
}
