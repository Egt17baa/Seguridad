// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.icu.lang.UCharacter
import android.icu.util.VersionInfo
import app.seguridad.imports.searchHost
import app.seguridad.vault.collator
import app.seguridad.vault.nameCollator
import app.seguridad.vault.plainTitle
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.text.CollationKey
import java.text.Collator

/**
 * 3.0, parte 3, tarea 3.6, paso 1 (I-3): cómo ordena hoy Android los títulos y qué host lee la búsqueda en cada enlace. De aquí salen
 * `app/src/test/resources/orden/`, que son la vara del orden y la búsqueda del núcleo (3.14); este archivo se borra en la 3.16. Lo abre
 * `scripts/emulador/listas.sh` en un proceso con ART y nada más, como [PilaDelPuente], porque el orden depende del ICU de cada Android.
 * Los títulos y los hosts son inventados y siempre los mismos.
 */
internal object ListasDeOrden {
    @JvmStatic
    fun main(args: Array<String>) {
        val lineas = try {
            listOf("# ICU ${VersionInfo.ICU_VERSION}, Unicode ${UCharacter.getUnicodeVersion()}") + todas() + ACABA
        } catch (e: Throwable) {
            listOf("FALLO ${e.javaClass.simpleName}")
        }
        FileOutputStream(FileDescriptor.out).write(lineas.joinToString("\n", postfix = "\n").toByteArray())
    }

    private fun todas(): List<String> {
        val titulos = titulos()
        return listOf(DE_LA_LISTA) + enOrden(titulos, nameCollator(), ::plainTitle) +
            listOf(DE_LOS_CONTACTOS) + enOrden(titulos, collator()) { it } +
            listOf(DE_LOS_HOSTS) + hosts().map { "${hex(it)}\t${searchHost(it)?.let(::hex) ?: "-"}" }
    }
}

/** Las tres partes de lo que sale, detrás de la versión de las tablas. Las dos primeras se quedan en el archivo del orden, porque son dos listas. */
internal const val DE_LA_LISTA = "# plainTitle"
internal const val DE_LOS_CONTACTOS = "# titulo"
internal const val DE_LOS_HOSTS = "# hosts"

/** [texto] en UTF-16BE y hexadecimal, también con un sustituto suelto. */
internal fun hex(texto: String): String = buildString(texto.length * 4) {
    for (c in texto) append(c.code.toString(16).padStart(4, '0'))
}

/**
 * Los [titulos] en el orden de [con] sobre lo que da [como]: una línea por grupo de empatados y, dentro, por su valor en
 * hexadecimal. La lista compara claves y los contactos comparan textos: si no dijeran lo mismo entre vecinos, falla.
 */
internal fun enOrden(titulos: List<String>, con: Collator, como: (String) -> String): List<String> {
    val claves = titulos.map { t -> como(t).let { Triple(t, it, con.getCollationKey(it)) } }.sortedBy<Triple<String, String, CollationKey>, CollationKey> { it.third }
    val grupos = mutableListOf<MutableList<String>>()
    claves.forEachIndexed { i, (titulo, visto, clave) ->
        val antes = claves.getOrNull(i - 1)
        val relacion = antes?.third?.compareTo(clave) ?: -1
        if (antes != null) check(Integer.signum(con.compare(antes.second, visto)) == Integer.signum(relacion)) { "la clave y la comparación no dicen lo mismo" }
        if (relacion < 0) grupos += mutableListOf<String>()
        grupos.last() += hex(titulo)
    }
    return grupos.map { it.sorted().joinToString(" ") }
}

private fun puntos(vararg de: IntRange): List<String> = de.flatMap { it }.map { String(Character.toChars(it)) }

/** El latín que hay hasta Unicode 14, el de Android 13: escrito a mano, para que las dos versiones ordenen lo mismo. */
private val LATIN = puntos(
    0x41..0x5A, 0x61..0x7A, 0xAA..0xAA, 0xBA..0xBA, 0xC0..0xD6, 0xD8..0xF6, 0xF8..0x2AF, 0x1D00..0x1D25, 0x1D62..0x1D65, 0x1D6B..0x1D77, 0x1D79..0x1D9A,
    0x1E00..0x1EFF, 0x2C60..0x2C7F, 0xA722..0xA787, 0xA78B..0xA7CA, 0xAB30..0xAB5A, 0xFB00..0xFB06, 0xFF21..0xFF3A, 0xFF41..0xFF5A,
)
private val OTROS_ALFABETOS = puntos(
    // Griego y cirílico.
    0x370..0x377, 0x37A..0x37F, 0x384..0x38A, 0x38C..0x38C, 0x38E..0x3A1, 0x3A3..0x3FF, 0x1F00..0x1F15, 0x1F18..0x1F1D, 0x1F20..0x1F45, 0x1F48..0x1F4D,
    0x400..0x52F,
    // Unas muestras de los demás: hebreo, árabe, devanagari, tailandés, kana, hangul y han.
    0x5D0..0x5EA, 0x621..0x64A, 0x905..0x914, 0xE01..0xE10, 0x3041..0x304A, 0x30A1..0x30AA, 0xAC00..0xAC08, 0x4E00..0x4E10,
)
private val SIGNOS = puntos(
    // Controles y lo que no se ve, espacios, puntuación y símbolos.
    0x01..0x40, 0x5B..0x60, 0x7B..0xA9, 0xAB..0xB9, 0xBB..0xBF, 0xD7..0xD7, 0xF7..0xF7, 0x2B0..0x2FF, 0x1680..0x1680, 0x2000..0x2064, 0x2066..0x2071, 0x2074..0x208E,
    0x20A0..0x20C0, 0x2100..0x218B, 0x2190..0x2211, 0x2460..0x24EA, 0x2500..0x2510, 0x25A0..0x25CF, 0x2600..0x2650, 0x2700..0x2767, 0x2800..0x2802, 0x3000..0x3011, 0x3164..0x3164,
    0xFE00..0xFE0F, 0xFEFF..0xFEFF, 0xFF01..0xFF20, 0xFFFC..0xFFFD,
    // Cifras de otras escrituras, y sustitutos sueltos.
    0x660..0x669, 0x966..0x96F, 0xD800..0xD800, 0xDC00..0xDC00, 0xDFFF..0xDFFF,
)
private val EMOJI = puntos(0x1F300..0x1F32C, 0x1F400..0x1F42F, 0x1F511..0x1F513, 0x1F600..0x1F64F, 0x1F680..0x1F6A0, 0x1F900..0x1F90F) + listOf(
    "❤️", "❤", "☎️", "☎", "1️⃣", "👍🏽", "👍", "👩‍💻", "👨‍👩‍👧", "🇪🇸", "🇫🇷", "🏴‍☠️", "🔑 Llave", "🔑Llave", "Llave 🔑", "Llave",
)

/** Las palabras donde una letra cuenta por su vecina: ch, ll, l·l, ñ, æ, ß, cifras, espacios, mayúsculas, marcas y guiones. */
private val PALABRAS = """
    a|aa|ab|a b|a-b|a_b|a.b|a'b|a’b|a/b|az|á|à|ä|â|ã|å|A|Á|ÁB|áb|âb|az|æ|Æ|ae|AE|aé|af|œ|oe|of|ø|o|ö|ő|đ|d|ð|e|ł|l|m|ı|i|I|İ|i̇|j|ȷ|þ|th|ti|ß|ss|SS|ẞ|st|ſ
    c|ca|cz|ch|cha|chz|ci|CH|Ch|cH|c h|c-h|cíe|cha cha|chico|cielo|chocolate|cuna|coche|cocha|cocina|cocido|czar|d
    l|la|lz|ll|lla|llz|lm|LL|Ll|l l|l-l|l·l|l·la|l·lz|ŀl|ŀla|L·L|ĿL|l.l|l•l|col·legi|coŀlegi|collegi|colegi|coleg|collage|colmo|llama|lluvia|luz|lana|Lérida|Lleida|ley
    n|na|nz|ñ|ña|ñz|Ñ|ñ|ñu|o|nn|ny|nh|n~|ñandú|nandú|nandu|año|ano|anón|aña|anz|ao|España|espana|Espana|espanto|espía|caña|cana|canto|cañón|canon|cao|pingüino|pinguino|pinguo
    1|2|3|9|01|02|09|10|11|19|20|21|99|100|101|1000|1.000|1,000|1 000|-1|+1|1a|1 a|a1|a2|a10|a01|a 1|a 2|a 10|v1|v2|v10|1º|1ª|1er|½|¼|²|2²|x2|x²|①|Ⅳ|IV|ⅳ|№|No
    Correo|correo|CORREO|Correo |Correo 2|Correo  2|Correo2|Correo-2|Correo_2|Correo (2)|Correo (personal)|Correo personal|Correo: personal|Correo, personal|Correo.|Correo…|Correo!|¡Correo!|«Correo»|"Correo"|'Correo'|“Correo”|[Correo]|#correo|@correo|*Correo*|~correo|Córreo|Correó|Corréo
    Banco|banco|Banco de ejemplo|Banco  de  ejemplo|Banco de Ejemplo|Banco del ejemplo|Banco ejemplo|Bancó|Bánco|Bａnco|Ｂａｎｃｏ|𝐁anco|ﬁn|fin|ﬂor|flor|Бanco|Βanco|Bаnco
    Foro|Foro de ejemplo|Foro-ejemplo|foro.example|www.foro.example|https://foro.example|Tienda|tienda|Tiendas|Tienda online|Tienda on-line|Tienda (vieja)|Tienda [vieja]|Tienda vieja
    Wifi|WiFi|Wi-Fi|wi fi|Wifi casa|Wifi de casa|Wifi de la casa|Red|red|Réd|Router|router 5GHz|router 2,4GHz|Teléfono|telefono|TELÉFONO|Tel.|Tel|Año 2025|Año 2026|Ano 2026
    Straße|Strasse|STRASSE|Straßen|strasz|Œuvre|oeuvre|œuf|cœur|coeur|Ærø|aero|Øre|ore|Ångström|angstrom|Łódź|lodz|Đorđe|dorde|İzmir|izmir|ırmak|irmak|Zürich|zurich|Zuerich|façade|facade|naïve|naive|résumé|resume|résume
    Αθήνα|αθηνα|ΑΘΗΝΑ|ΟΔΟΣ|οδος|οδός|οδοσ|Ώρα|ωρα|Москва|москва|мосвка|Ёлка|елка|Елка|ёж|еж|йод|иод|Київ|київ|Кіпр|її|ії|Ґанок|ганок|Њ|Љ|Нь|щи|ши
    と|ど|は|ば|ぱ|ハ|バ|ﾊ|カ|ガ|が|か|東京|中国|한국|שלום|سلام|a\u0000b|ab\u0000|a\u0001b|a\u200Bb|a\u200Db|a\u00ADb|a\u202Eb|\uFEFFab|a\u2060b|a\u00A0b|a\u2003b|a\u3000b|a\tb|a\nb| ab|ab |  ab|a  b
    a\uD800|\uD800a|a\uDC00b|\u0301|\u0301a|a\u0301|a\u0301\u0301|a\u0323\u0301|a\u0301\u0323|ạ́|q\u0323\u0307|q\u0307\u0323|\u00E1\u0323
""".trimIndent().lines().flatMap { it.split('|') }.map(::conEscapes).filter { it.isNotEmpty() }

/** `\uXXXX`, `\t` y `\n` de [PALABRAS]: así no hay en este archivo ningún carácter que no se vea. */
private fun conEscapes(texto: String): String =
    Regex("""\\u([0-9A-F]{4})""").replace(texto) { it.groupValues[1].toInt(16).toChar().toString() }.replace("\\t", "\t").replace("\\n", "\n")

private val MARCAS = listOf('\u0300', '\u0301', '\u0302', '\u0303', '\u0304', '\u0306', '\u0307', '\u0308', '\u030A', '\u030B', '\u030C', '\u0323', '\u0327', '\u0328')

/** Unos 5 000 títulos, sin repetir. No está el vacío, que en una línea no se vería: va siempre el primero, empatado con lo que no pesa. */
internal fun titulos(): List<String> {
    val letras = ('a'..'z').map { it.toString() }
    return (
        LATIN + OTROS_ALFABETOS + SIGNOS + EMOJI + PALABRAS +
            // Cada letra con cada marca, descompuesta; y cada pareja de letras, con la ñ, donde se vería una contracción.
            letras.flatMap { l -> MARCAS.map { l + it } } + (letras + "ñ").let { con -> con.flatMap { a -> con.map { a + it } } } +
            // Lo que pesa cada signo entre dos letras, y no solo.
            SIGNOS.filter { it.length == 1 && it[0] < '\u0100' || it[0] in '\u2000'..'\u2064' }.map { "a${it}b" }
        ).distinct()
}

/** Etiquetas de un nombre de internet: de una palabra cualquiera a las que IDNA cambia, codifica o rechaza. */
private val ETIQUETAS_DE_HOST = """
    foro|FORO|foro-2|foro_2|-foro|foro-|fo--ro|123|1a|españa|ESPAÑA|espan\u0303a|cañón|málaga|col·legi|coŀlegi|façade|straße|STRASSE|ẞ|öl|ÖL|ångström|łódź|đorđe|ærø|cœur|ﬁn|ｆｏｒｏ|ⅳ|²|İzmir|ırmak|ſi
    αθήνα|ΑΘΗΝΑ|οδος|ΟΔΟΣ|οδός|\u0345|α\u0345|москва|МОСКВА|ёлка|київ|中国|例え|한국|שלום|سلام|परीक्षा|ไทย|☎|☎️|🔑|👩‍💻|❤️|a\u200Db|a\u200Cb|a\u200Bb|a\u00ADb|a\u2060b|\u2800|\u3164|a\u202Eb|a b|a%20b|%66oro|%C3%B1|%FF|%|a%2Eb
    xn--espaa-rta|XN--ESPAA-RTA|xn--mlaga-hqa|xn--fa-hia|xn--strae-oqa|xn--80adxhks|xn--fiqs8s|xn--r8jz45g|xn--a|xn--|xn--foro-|xn--foro|xn--999999999|xn--a-ecp|xn--ls8h|xn--\u00F1|xn--espaa-rt!|раypal|bаnco|fοro
""".trimIndent().lines().flatMap { it.split('|') }.map(::conEscapes)

/** Con ellas enteras y no con sus partes: esquema, usuario, puerto, IP, puntos de otras escrituras y lo que no es un enlace. */
private val ENLACES = """
    |foro|localhost|localhost:8080|https://|https:///|http:|://foro.example|//foro.example|/ruta|?q=foro.example|#foro|foro.example.|foro.example..|.foro.example|foro..example|www.|www.www.foro.example|WWW.foro.example|wwwforo.example|www2.foro.example
    https://ana@foro.example|https://ana:clave@foro.example|https://ana:cl@ve@foro.example/x|ana@foro.example|ana:clave@foro.example|mailto:ana@foro.example|https://foro.example:8443|foro.example:8443/x|foro.example:x|foro.example:|https://foro.example:99999
    HTTPS://FORO.EXAMPLE|http://foro.example|ftp://foro.example|ftp:foro.example|https:foro.example|https:/foro.example|https:\\foro.example|https://foro.example\\@otro.example|https://foro.example?x@otro.example|https://foro.example#@otro.example|https://foro.example/a/b?c=d#e
    javascript:alert(1)|javascript://foro.example/%0a|intent://foro.example/|file://foro.example/x|file:///x|data:text/plain,foro|android://abc@app.example|androidapp://app.example|about:blank|otpauth://totp/foro|c:\\foro|ssh://ana@foro.example:22
    127.0.0.1|127.1|0x7f.1|0177.0.0.1|2130706433|https://2130706433/|https://0x7f000001|256.1.1.1|1.2.3.4.5|1.2.3|192.168.1.1:8080|https://１２７.0.0.1|https://[::1]|[::1]:8080|https://[2001:DB8::1]/x|https://[::ffff:1.2.3.4]|https://[::1|https://[fe80::1%25eth0]
    foro。example|foro．example|foro｡example|españa。example|https://foro\u3002example\uFF0Emas| https://foro.example |\thttps://foro.example\n|https://fo\tro.example|\u00A0https://foro.example|\u2003foro.example|https:// foro.example|foro.example otro.example
    例え.テスト|пример.испытание|παράδειγμα.δοκιμή|실례.테스트|例子.测试|उदाहरण.परीक्षा|مثال.إختبار|בײַשפּיל.טעסט|xn--r8jz45g.xn--zckzah|xn--e1afmkfd.xn--80akhbyknj4f|españa.example.españa.example|tienda.españa.example|TIENDA.ESPAÑA.EXAMPLE|www.españa.example|www.xn--espaa-rta.example
    \u2800|\u3164|\u200B|https://\u200B|https://\u00AD.example|https://%00|https://%20|https://foro%2eexample|https://foro%00.example|https://www.\u200B|a\uD800.example|\uDC00.example|Foro de ejemplo|foro, ejemplo|foro;example|foro,example|«foro.example»|(foro.example)|foro.example,otro.example
""".trimIndent().lines().flatMap { it.split('|') }.map(::conEscapes)

/** Unos 500 enlaces, sin repetir y con el vacío, que ahí sí se ve. */
internal fun hosts(): List<String> = (
    ENLACES + ETIQUETAS_DE_HOST.flatMap { listOf(it, "$it.example", "https://www.$it.example/entrar?a=b", "https://ana:clave@sub.$it.example:8443") } +
        // El tope de una etiqueta, 63, en claro y codificada, y el de un nombre.
        listOf(59, 63, 64, 200).flatMap { n -> listOf("a", "ñ", "中").map { it.repeat(n) + ".example" } } + ("a".repeat(60) + ".").repeat(5) + "example"
    ).distinct()
