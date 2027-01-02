package com.dinamicisland.app

import java.text.Normalizer

/** De qué habla una frase, según sus palabras. Es una lista en español e inglés: sin internet y sin IA. */
enum class LyricTheme { LOVE, TEARS, RAIN, NIGHT, FIRE, SUN, SEA, SNOW, MUSIC, BROKEN, FLOWERS, WIND, CITY, CLOCK, PARTY, GUN, CAR, HORSE, WATCH, SMOKE, FLAG, MONEY, DISCO, DRINK, CHAMPAGNE, HEAVEN, PHOTO, DEVIL, DIAMOND }

object LyricThemes {
    private fun w(s: String) = s.split(" ").toHashSet()

    private val words = mapOf(
        LyricTheme.LOVE to w("amor amores amo ama amas amar amarte amaba amada amado amante quererte querer cora corazon corazones beso besos besar besarte besame enamorado enamorada enamore cariño labios abrazo abrazame " +
            "love loved loves lover lovers loving lovin heart hearts kiss kissed kisses kissing lips darling sweetheart valentine romance"),
        LyricTheme.TEARS to w("llorar lloro llora lloras llorando llore llorado llanto lagrima lagrimas triste tristeza pena penas dolor duele dolia " +
            "cry cried cries crying cryin tear tears sad sadness sorrow weep weeping hurt hurts pain"),
        LyricTheme.RAIN to w("lluvia llueve llover lloviendo llovia tormenta tormentas relampago trueno charco paraguas aguacero " +
            "rain rains raining rainy storm storms thunder lightning umbrella"),
        LyricTheme.NIGHT to w("noche noches luna estrella estrellas medianoche madrugada anochece oscuridad cielo dormir sueño sueños soñar soñando soñe " +
            "night nights tonight midnight moon moonlight star stars starlight dark darkness sky dream dreams dreaming sleep"),
        LyricTheme.FIRE to w("fuego arde arder ardiendo quema quemar quemando quemas incendio ceniza cenizas chispa candela " +
            "fire fires burn burns burning burned flame flames ashes spark sparks"),
        LyricTheme.SUN to w("sol verano amanecer amanece luz calor brilla brillar brillas " +
            "sun sunshine sunlight sunny summer morning sunrise daylight shine shining bright light lights"),
        LyricTheme.SEA to w("mar mares oceano ola olas playa playas arena barco marea nadar costa orilla rio " +
            "ocean oceans wave waves beach sand shore river sail sailing swim tide"),
        LyricTheme.SNOW to w("nieve nevar invierno frio fria hielo helado congelado navidad " +
            "snow snowing winter cold ice icy freeze freezing frozen christmas"),
        LyricTheme.MUSIC to w("bailar baila bailo bailas bailando baile cancion canciones cantar canta canto musica ritmo guitarra " +
            "dance dances dancing dancin danced song songs sing singing sang music rhythm beat guitar melody"),
        LyricTheme.BROKEN to w("roto rota rotos rompe rompes rompio romper rompiste adios olvidar olvidarte olvido olvide olvidaste " +
            "broken break breaks breaking breakup goodbye bye"),
        LyricTheme.FLOWERS to w("flor flores rosa rosas primavera jardin petalo petalos " +
            "flower flowers rose roses spring garden petals bloom"),
        LyricTheme.WIND to w("viento vientos aire volar vuela vuelo vuelas volando alas otoño hojas " +
            "wind winds fly flying flies wings autumn breeze"),
        LyricTheme.CITY to w("ciudad ciudades calle calles barrio avenida " +
            "city cities street streets downtown town"),
        LyricTheme.CLOCK to w("tiempo hora horas reloj minuto minutos segundos siempre " +
            "time clock hour hours minute minutes seconds forever always"),
        LyricTheme.PARTY to w("fiesta fiestas celebrar celebra celebramos celebrando confeti " +
            "party parties partying celebrate celebration confetti"),
        LyricTheme.GUN to w("pistola pistolas revolver glock gatillo bala balas balazo balazos disparo disparos disparar dispara tiroteo " +
            "gun guns pistol bullet bullets trigger gunshot gunshots shoot shooting"),
        LyricTheme.CAR to w("coche coches carro carros auto autos volante acelero acelerador gasolina car cars driving highway " +
            "ferrari lambo lamborghini porsche mercedes benz bmw audi bugatti maserati mustang bentley bentleys bently maybach royce mclaren corvette tesla cybertruck urus aventador huracan jeep lexus"),
        LyricTheme.HORSE to w("caballo caballos yegua yeguas potro potros jinete galope galopando cabalgar cabalgando " +
            "horse horses pony cowboy cowboys cowgirl gallop"),
        LyricTheme.WATCH to w("rolex rolly rollie daytona patek audemars cartier hublot"),
        LyricTheme.SMOKE to w("cigarro cigarros cigarrillo cigarrillos tabaco nicotina cenicero fumar fumo fumas fuma fumando humo porro porros " +
            "vape cigarette cigarettes cigar cigars tobacco smoke smoking blunt"),
        LyricTheme.MONEY to w("dinero plata billete billetes chavos efectivo dolar dolares euros pesos ticket tickets millonario millonaria " +
            "money cash dollar dollars racks rich bucks bills bankroll wealthy millionaire millionaires billionaire"),
        LyricTheme.DISCO to w("disco discos discoteca discotecas antro perrear perreo perreando perrea vip club clubs clubbing rave nightclub nightlife dancefloor discotheque"),
        LyricTheme.DRINK to w("alcohol botella botellas trago tragos copa copas beber bebo bebiendo bebida bebidas borracho borracha borrachos emborracharme vino ron tequila vodka whisky whiskey ginebra brandy mezcal coñac cerveza cervezas cubata cubatas chupito chupitos " +
            "drink drinks drinking drank liquor booze wine rum gin beer beers cocktail cocktails martini margarita mojito cognac bourbon drunk drunken tipsy hangover bottle bottles hennessy henny buchanan buchanans bacardi smirnoff absolut jagermeister jager hibiki macallan chivas beefeater casamigos ballantines larios"),
        LyricTheme.CHAMPAGNE to w("champan champaña champagne bubbly cava prosecco moet chandon perignon clicquot bollinger"),
        LyricTheme.HEAVEN to w("dios jesus jesucristo cristo amen bendicion bendiciones bendecido bendecida rezar rezo rezando oracion god gods lord bless blessed blessing blessings pray prayed praying prayer prayers heaven heavens heavenly holy hallelujah church angel angels"),
        LyricTheme.PHOTO to w("foto fotos fotografia camara camaras flash selfie selfies video videos photo photos photograph photographs picture pictures pic pics polaroid snapshot kodak camera cameras paparazzi"),
        LyricTheme.DEVIL to w("diablo diablos diabla diablas diablita diablito demonio demonios satanas infierno devil devils demon demons hell satan lucifer"),
        LyricTheme.DIAMOND to w("diamante diamantes joya joyas joyeria cadena cadenas oro diamond diamonds jewel jewels jewelry jewellery necklace chain chains bling gold golden"),
    )
    /** Palabras con varios sentidos: solo cuentan si justo antes va una de estas. */
    private val after = mapOf(
        "quiero" to (w("te") to LyricTheme.LOVE),
        "mañana" to (w("la") to LyricTheme.SUN),
        "dia" to (w("de") to LyricTheme.SUN),
        "llama" to (w("la una") to LyricTheme.FIRE),
        "llamas" to (w("las en") to LyricTheme.FIRE),
        // «o sea», «lo que sea», «no seas»: en español no es el mar
        "sea" to (w("the deep open by my") to LyricTheme.SEA),
        "tiro" to (w("un de") to LyricTheme.GUN),
        "tiros" to (w("a los") to LyricTheme.GUN),
        "arma" to (w("un el mi") to LyricTheme.GUN),
        "armas" to (w("las de") to LyricTheme.GUN),
        "drive" to (w("to i we") to LyricTheme.CAR),
        "range" to (w("un el la the") to LyricTheme.CAR),
        "mille" to (w("richard") to LyricTheme.WATCH),
        "ap" to (w("un el mi my the") to LyricTheme.WATCH),
        // «shot» es tiro o trago: solo cuenta como trago si va claro
        "shots" to (w("unos some more tequila take taking doing") to LyricTheme.DRINK),
        "shot" to (w("un otro tequila") to LyricTheme.DRINK),
        "julio" to (w("don") to LyricTheme.DRINK),
        "label" to (w("black blue red") to LyricTheme.DRINK),
        "goose" to (w("grey") to LyricTheme.DRINK),
        "daniels" to (w("jack") to LyricTheme.DRINK),
        "puro" to (w("un") to LyricTheme.SMOKE),
        "seas" to (w("the seven high") to LyricTheme.SEA),
    )
    /** Sin mayúsculas ni tildes, pero con la ñ: «soñar» no es «sonar». */
    fun norm(word: String): String =
        Normalizer.normalize(Normalizer.normalize(word.lowercase(), Normalizer.Form.NFC).replace('ñ', '\u0001'), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace('\u0001', 'ñ')
            .replace('’', '\'').trim { !it.isLetterOrDigit() }.removeSuffix("'s")

    /** Se busca igual en todas las canciones: muchas mezclan español e inglés. */
    fun of(word: String, before: String? = null, next: String? = null): LyricTheme? {
        if (LyricFlags.of(word, before, next) != null) return LyricTheme.FLAG      // antes que nada: «Costa Rica» no es la costa
        val n = norm(word)
        after[n]?.let { (prev, theme) -> return theme.takeIf { before != null && norm(before) in prev } }
        return words.entries.firstOrNull { n in it.value }?.key
    }
}

/** Formas de enseñar la letra. [whole]: se ve la frase entera, así que sirve también si se canta muy deprisa. */
enum class Scene(val label: String, val whole: Boolean = false) {
    VINYL("Disco"), GLOW("Luces"), SPLIT("Diagonal"), DOTS("Puntos"), HORIZON("Horizonte"), BOKEH("Burbujas", true),
    TYPER("Máquina", true), TUNNEL("Túnel"), RING("Carrusel"), NEON("Neón"), POSTER("Cartel"), FLAPS("Aeropuerto"),
    LIQUID("Líquido"), SHARDS("Piezas"), SPOT("Foco", true);

    companion object {
        /** Las que llevan letra; el disco es para cuando no la hay. */
        val lyric = entries - VINYL
    }
}

/** Una frase con el momento de cada palabra, o de cada grupo si van muy seguidas. */
class StageLine(val words: List<String>, val starts: LongArray, val end: Long, val theme: LyricTheme?, val themeAt: Long, val keys: BooleanArray, val flags: Array<String?> = arrayOfNulls(words.size)) {
    fun wordAt(t: Long): Int { var k = 0; while (k + 1 < starts.size && starts[k + 1] <= t) k++; return k }
}

/** Tramo de la canción: una escena con su frase, o el disco girando ([line] nulo) si no hay letra. */
class Segment(val start: Long, val end: Long, val scene: Scene, val line: StageLine?)

object StagePlan {
    private const val HOLD = 3500L          // lo que se queda la última palabra antes de volver al disco
    private const val FAST = 230L           // por debajo, palabra a palabra no se podría leer

    fun build(lines: List<LrcLine>, durMs: Long, seed: Long, only: Scene? = null): List<Segment> {
        val rnd = java.util.Random(seed)
        val out = ArrayList<Segment>()
        val whole = Scene.lyric.filter { it.whole }
        val deck = ArrayList<Scene>()
        var scene = only ?: Scene.VINYL
        var left = 0                            // frases que le quedan a la escena
        fun vinyl(a: Long, b: Long) { if (b > a) out.add(Segment(a, b, Scene.VINYL, null)) }
        val first = lines.firstOrNull() ?: return out
        vinyl(0, first.timeMs)
        for ((i, l) in lines.withIndex()) {
            val end = lines.getOrNull(i + 1)?.timeMs ?: maxOf(l.timeMs + 6000, durMs)
            if (end <= l.timeMs) continue
            val all = l.text.split(Regex("\\s+"))
            val valid = all.indices.filter { all[it].any(Char::isLetterOrDigit) }
            val words = valid.map { all[it] }
            if (words.isEmpty()) { vinyl(l.timeMs, end); continue }
            val starts = LongArray(words.size) { l.starts[valid[it]] }
            val dur = minOf(end, starts.last() + maxOf(300L, words.last().length * 110L)) - l.timeMs
            val themes = words.mapIndexed { k, x -> LyricThemes.of(x, words.getOrNull(k - 1), words.getOrNull(k + 1)) }
            val at = themes.indexOfFirst { it != null }
            val longest = words.indices.maxBy { words[it].length }
            val keys = BooleanArray(words.size) { themes[it] != null || (at < 0 && it == longest && words.size > 2) }
            val long = end - l.timeMs > dur + HOLD + 2500
            val stop = if (long) l.timeMs + dur + HOLD else end
            // como una baraja: no se repite ninguna hasta que han salido todas. Las frases cortas van de dos en dos
            if (left == 0) {
                if (deck.isEmpty()) { deck.addAll(Scene.lyric.shuffled(rnd)); if (deck[0] == scene) deck.add(deck.removeAt(0)) }
                scene = only ?: deck.removeAt(0)
                left = if (end - l.timeMs >= 3500) 1 else 2
            }
            left--
            val sc = if (only == null && dur / words.size < FAST && !scene.whole) whole[out.size % whole.size] else scene
            // si no se ve la frase entera, lo muy seguido va junto para que dé tiempo a leerlo
            val g = if (sc.whole) words.indices.map { listOf(it) } else groups(words, starts, if (l.real) 200L else 450L)
            out.add(Segment(l.timeMs, stop, sc, StageLine(g.map { q -> q.joinToString(" ") { words[it] } }, LongArray(g.size) { starts[g[it][0]] }, stop, if (themes.getOrNull(at) == LyricTheme.DRINK && LyricTheme.CHAMPAGNE in themes) LyricTheme.CHAMPAGNE else themes.getOrNull(at), if (at < 0) 0 else starts[at], BooleanArray(g.size) { q -> g[q].any { keys[it] } },
                Array(g.size) { q -> g[q].firstNotNullOfOrNull { LyricFlags.of(words[it], words.getOrNull(it - 1), words.getOrNull(it + 1)) } })))
            if (long) { vinyl(stop, end); left = 0 }
        }
        return out
    }

    /** Junta palabras seguidas (hasta 3) hasta que el grupo dure [min]. Con tiempos calculados disimula el error. */
    private fun groups(words: List<String>, starts: LongArray, min: Long): List<List<Int>> {
        val out = ArrayList<MutableList<Int>>()
        for (k in words.indices) {
            val g = out.lastOrNull()
            if (g != null && starts[k] - starts[g[0]] < min && g.size < 3 && g.sumOf { words[it].length + 1 } + words[k].length <= 16) g.add(k)
            else out.add(mutableListOf(k))
        }
        return out
    }
}
