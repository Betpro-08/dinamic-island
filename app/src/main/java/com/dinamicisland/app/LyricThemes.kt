package com.dinamicisland.app

import java.text.Normalizer

/** De qué habla una frase, según sus palabras. Es una lista en español e inglés: sin internet y sin IA. */
enum class LyricTheme { LOVE, TEARS, RAIN, NIGHT, FIRE, SUN, SEA, SNOW, MUSIC }

object LyricThemes {
    private fun w(s: String) = s.split(" ").toHashSet()

    private val es = mapOf(
        LyricTheme.LOVE to w("amor amores amo ama amas amar amarte amaba amada amado amante quererte querer corazon corazones beso besos besar besarte besame enamorado enamorada enamore cariño labios abrazo abrazame"),
        LyricTheme.TEARS to w("llorar lloro llora lloras llorando llore llorado llanto lagrima lagrimas triste tristeza pena penas dolor duele dolia"),
        LyricTheme.RAIN to w("lluvia llueve llover lloviendo llovia tormenta tormentas relampago trueno charco paraguas aguacero"),
        LyricTheme.NIGHT to w("noche noches luna estrella estrellas medianoche madrugada anochece oscuridad cielo dormir sueño sueños soñar soñando soñe"),
        LyricTheme.FIRE to w("fuego arde arder ardiendo quema quemar quemando quemas incendio ceniza cenizas infierno chispa candela"),
        LyricTheme.SUN to w("sol verano amanecer amanece luz calor brilla brillar brillas"),
        LyricTheme.SEA to w("mar mares oceano ola olas playa playas arena barco marea nadar costa orilla rio"),
        LyricTheme.SNOW to w("nieve nevar invierno frio fria hielo helado congelado navidad"),
        LyricTheme.MUSIC to w("bailar baila bailo bailas bailando baile cancion canciones cantar canta canto musica ritmo guitarra discoteca"),
    )
    private val en = mapOf(
        LyricTheme.LOVE to w("love loved loves lover lovers loving lovin heart hearts kiss kissed kisses kissing lips darling sweetheart valentine romance"),
        LyricTheme.TEARS to w("cry cried cries crying cryin tear tears sad sadness sorrow weep weeping hurt hurts pain"),
        LyricTheme.RAIN to w("rain rains raining rainy storm storms thunder lightning umbrella"),
        LyricTheme.NIGHT to w("night nights tonight midnight moon moonlight star stars starlight dark darkness sky dream dreams dreaming sleep"),
        LyricTheme.FIRE to w("fire fires burn burns burning burned flame flames ashes hell spark sparks"),
        LyricTheme.SUN to w("sun sunshine sunlight sunny summer morning sunrise daylight shine shining bright light lights"),
        LyricTheme.SEA to w("sea seas ocean oceans wave waves beach sand shore river sail sailing swim tide"),
        LyricTheme.SNOW to w("snow snowing winter cold ice icy freeze freezing frozen christmas"),
        LyricTheme.MUSIC to w("dance dances dancing dancin danced song songs sing singing sang music rhythm beat guitar melody"),
    )
    /** Palabras con varios sentidos: solo cuentan si justo antes va una de estas. */
    private val esAfter = mapOf(
        "quiero" to (w("te") to LyricTheme.LOVE),
        "mañana" to (w("la") to LyricTheme.SUN),
        "dia" to (w("de") to LyricTheme.SUN),
        "llama" to (w("la una") to LyricTheme.FIRE),
        "llamas" to (w("las en") to LyricTheme.FIRE),
    )
    private val esCommon = w("que de la el y tu es mi en un una lo se te con por si los las para como yo")
    private val enCommon = w("the and you i to my it of in that is for on be your but with we all don't i'm")

    /** Sin mayúsculas ni tildes, pero con la ñ: «soñar» no es «sonar». */
    fun norm(word: String): String =
        Normalizer.normalize(Normalizer.normalize(word.lowercase(), Normalizer.Form.NFC).replace('ñ', '\u0001'), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace('\u0001', 'ñ')
            .replace('’', '\'').trim { !it.isLetterOrDigit() }.removeSuffix("'s")

    /**
     * El idioma se mira frase a frase, para las canciones que mezclan los dos; si no está claro, vale
     * [fallback], el de la canción. Hace falta porque «sea» es mar en inglés y no lo es en español.
     */
    fun isSpanish(lines: List<LrcLine>, fallback: Boolean = false): Boolean {
        var a = 0; var b = 0
        for (l in lines) for (x in l.text.split(' ')) { val n = norm(x); if (n in esCommon) a++; if (n in enCommon) b++ }
        return if (a == b) fallback else a > b
    }

    fun of(word: String, spanish: Boolean, before: String? = null): LyricTheme? {
        val n = norm(word)
        if (spanish) esAfter[n]?.let { (prev, theme) -> return theme.takeIf { before != null && norm(before) in prev } }
        return (if (spanish) es else en).entries.firstOrNull { n in it.value }?.key
    }
}

enum class Scene { VINYL, GLOW, SPLIT, DOTS, HORIZON, BOKEH }

/** Una frase con el momento aproximado de cada palabra (LRCLIB solo da el de la frase). */
class StageLine(val words: List<String>, val starts: LongArray, val end: Long, val theme: LyricTheme?, val themeAt: Long, val keys: BooleanArray) {
    fun wordAt(t: Long): Int { var k = 0; while (k + 1 < starts.size && starts[k + 1] <= t) k++; return k }
}

/** Tramo de la canción: una escena con su frase, o el disco girando ([line] nulo) si no hay letra. */
class Segment(val start: Long, val end: Long, val scene: Scene, val line: StageLine?)

object StagePlan {
    private const val HOLD = 3500L          // lo que se queda la última palabra antes de volver al disco
    private const val FAST = 230L           // por debajo, palabra a palabra no se podría leer

    fun build(lines: List<LrcLine>, durMs: Long, seed: Long): List<Segment> {
        val rnd = java.util.Random(seed)
        val spanish = LyricThemes.isSpanish(lines)
        val out = ArrayList<Segment>()
        val bag = listOf(Scene.GLOW, Scene.SPLIT, Scene.DOTS, Scene.HORIZON, Scene.BOKEH)
        var scene = bag[rnd.nextInt(bag.size)]
        var used = 0
        fun vinyl(a: Long, b: Long) { if (b > a) out.add(Segment(a, b, Scene.VINYL, null)) }
        val first = lines.firstOrNull() ?: return out
        vinyl(0, first.timeMs)
        for ((i, l) in lines.withIndex()) {
            val end = lines.getOrNull(i + 1)?.timeMs ?: maxOf(l.timeMs + 6000, durMs)
            if (end <= l.timeMs) continue
            val words = l.text.split(' ').filter { it.any(Char::isLetterOrDigit) }
            if (words.isEmpty()) { vinyl(l.timeMs, end); continue }
            val dur = minOf(end - l.timeMs, maxOf(1500L, l.text.length * 110L))
            val total = words.sumOf { it.length + 2 }.toLong()
            val starts = LongArray(words.size)
            var cum = 0L
            for (k in words.indices) { starts[k] = l.timeMs + dur * cum / total; cum += words[k].length + 2 }
            val themes = LyricThemes.isSpanish(listOf(l), spanish).let { es -> words.mapIndexed { k, x -> LyricThemes.of(x, es, words.getOrNull(k - 1)) } }
            val at = themes.indexOfFirst { it != null }
            val longest = words.indices.maxBy { words[it].length }
            val keys = BooleanArray(words.size) { themes[it] != null || (at < 0 && it == longest && words.size > 2) }
            val long = end - l.timeMs > dur + HOLD + 2500
            val stop = if (long) l.timeMs + dur + HOLD else end
            // la escena cambia cada dos frases, sin repetir la anterior
            if (used == 2) { val prev = scene; scene = bag.filter { it != prev }.let { it[rnd.nextInt(it.size)] }; used = 0 }
            used++
            val sc = if (dur / words.size < FAST) Scene.BOKEH else scene
            out.add(Segment(l.timeMs, stop, sc, StageLine(words, starts, stop, themes.getOrNull(at), if (at < 0) 0 else starts[at], keys)))
            if (long) { vinyl(stop, end); used = 2 }
        }
        return out
    }
}
