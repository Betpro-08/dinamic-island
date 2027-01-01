package com.dinamicisland.app

/** Qué bandera sale con cada palabra: el país en español o inglés, o su gentilicio. */
object LyricFlags {
    private class Land(val art: Int, words: String) { val words = words.split(" ").toHashSet() }

    private val lands = mapOf(
        "es" to Land(R.drawable.flag_es, "españa español española españoles españolas spain spanish"),
        "pr" to Land(R.drawable.flag_pr, "pr p.r boricua boricuas puertorriqueño puertorriqueña puertorriqueños puertorriqueñas"),
        "co" to Land(R.drawable.flag_co, "colombia colombiano colombiana colombianos colombianas colombian"),
        "mx" to Land(R.drawable.flag_mx, "mexico mejico mexicano mexicana mexicanos mexicanas mexican"),
        "ar" to Land(R.drawable.flag_ar, "argentina argentino argentinos argentinas"),
        "do" to Land(R.drawable.flag_do, "dominicana dominicano dominicanos dominicanas dominican"),
        "cu" to Land(R.drawable.flag_cu, "cuba cubano cubana cubanos cubanas"),
        "ve" to Land(R.drawable.flag_ve, "venezuela venezolano venezolana venezolanos venezolanas venezuelan"),
        "us" to Land(R.drawable.flag_us, "gringo gringa gringos gringas u.s.a"),
        "cl" to Land(R.drawable.flag_cl, "chile chileno chilena chilenos chilenas chilean"),
        "pe" to Land(R.drawable.flag_pe, "peru peruano peruana peruanos peruanas peruvian"),
        "ec" to Land(R.drawable.flag_ec, "ecuador ecuatoriano ecuatoriana ecuatorianos ecuatorianas"),
        "uy" to Land(R.drawable.flag_uy, "uruguay uruguayo uruguaya uruguayos uruguayas"),
        "pa" to Land(R.drawable.flag_pa, "panama panameño panameña panameños panameñas"),
        "cr" to Land(R.drawable.flag_cr, "costarricense costarricenses"),
        "br" to Land(R.drawable.flag_br, "brasil brazil brasileño brasileña brasileños brasileñas brazilian"),
        "it" to Land(R.drawable.flag_it, "italia italy italiano italiana italianos italianas italian"),
        "fr" to Land(R.drawable.flag_fr, "francia france frances francesa franceses francesas french"),
        "pt" to Land(R.drawable.flag_pt, "portugal portugues portuguesa portugueses portuguesas portuguese"),
        "de" to Land(R.drawable.flag_de, "alemania germany aleman alemana alemanes alemanas german"),
        "en" to Land(R.drawable.flag_en, "inglaterra england ingles inglesa ingleses inglesas english"),
        "jp" to Land(R.drawable.flag_jp, "japon japan japones japonesa japoneses japonesas japanese"),
        "ma" to Land(R.drawable.flag_ma, "marruecos morocco marroqui marroquies moroccan"),
        "jm" to Land(R.drawable.flag_jm, "jamaica jamaicano jamaicana jamaicanos jamaicanas jamaican"),
        "kr" to Land(R.drawable.flag_kr, "corea korea coreano coreana coreanos coreanas korean"),
    )
    private val pairs = mapOf("puerto rico" to "pr", "costa rica" to "cr", "estados unidos" to "us", "united states" to "us")

    val codes get() = lands.keys
    fun art(code: String) = lands.getValue(code).art

    fun of(word: String, before: String?, next: String?): String? {
        val n = LyricThemes.norm(word)
        // «ella usa» no es un país: las siglas, solo en mayúsculas
        if (n == "usa") return if (word.contains("USA")) "us" else null
        if (next != null) pairs["$n ${LyricThemes.norm(next)}"]?.let { return it }
        if (before != null) pairs["${LyricThemes.norm(before)} $n"]?.let { return it }
        return lands.entries.firstOrNull { n in it.value.words }?.key
    }
}
