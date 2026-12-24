// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

/** Los campos de una entrada del recorrido, cada uno con su aguja. */
internal enum class Campo(val nombre: String) {
    TITULO("título"),
    USUARIO("usuario"),
    CONTRASENA("contraseña"),
    WEB("web"),
    NOTAS("notas"),
    OCULTO("campo oculto"),
    SECRETO_2FA("secreto del 2FA, en texto"),
    BYTES_2FA("secreto del 2FA, en bytes"),
}

/** Un secreto inventado que se busca. [nuncaMostrada]: es de una entrada que el recorrido ni pinta ni copia. */
internal data class Aguja(val numero: Int, val nombre: String, val nuncaMostrada: Boolean = false)

/** Las dos primeras las apunta el núcleo, en `formato/sobre.rs`; sus números son los de `canario.rs`. */
internal val KEK = Aguja(1, "KEK")
internal val CLAVE_DE_LOS_DATOS = Aguja(2, "clave de los datos")
internal val MAESTRA = Aguja(3, "contraseña maestra")
internal val ADJUNTO = Aguja(4, "contenido del adjunto")
internal val CLAVE_DEL_ADJUNTO = Aguja(5, "clave del adjunto, en bytes")
internal val CLAVE_DEL_ADJUNTO_64 = Aguja(6, "clave del adjunto, en Base64")
internal val SEMILLA = Aguja(7, "semilla de la identidad, en bytes", nuncaMostrada = true)
internal val SEMILLA_64 = Aguja(8, "semilla de la identidad, en Base64", nuncaMostrada = true)

/** La entrada 0 se busca, se abre y se copia; las otras dos no salen nunca de la bóveda. */
internal const val ENTRADAS = 3
internal fun aguja(entrada: Int, campo: Campo) =
    Aguja(10 + entrada * 10 + campo.ordinal, "${campo.nombre} de la entrada ${entrada + 1}", nuncaMostrada = entrada > 0)

/** Todas las que tiene que haber al acabar. */
internal val AGUJAS: List<Aguja> =
    listOf(KEK, CLAVE_DE_LOS_DATOS, MAESTRA, ADJUNTO, CLAVE_DEL_ADJUNTO, CLAVE_DEL_ADJUNTO_64, SEMILLA, SEMILLA_64) +
        (0 until ENTRADAS).flatMap { e -> Campo.entries.map { aguja(e, it) } }

/** Una línea del informe del núcleo. [zona]: n, nativa; p, pila; j, de Java; h, el volcado. [dueno]: v, vivo; s, ya suelto; -, no se sabe. */
internal data class Hallazgo(
    val aguja: Int,
    val forma: Int,
    val zona: Char,
    val region: String,
    val dueno: Char,
    val control: Boolean,
    val cuenta: Int,
)

/** Lo que da un barrido: cuántas veces se ha visto cada aguja y dónde, los bytes leídos, los que no, y los sucesos del asignador. */
internal class Informe(val hallazgos: List<Hallazgo>, val zonasSinLeer: List<Pair<String, Long>>, val leido: Long, val sinLeer: Long, val sucesos: Long) {
    /** Cuántas hay en [zonas] que no son una copia de control. */
    fun fugas(zonas: String, cuales: (Aguja) -> Boolean = { true }): Int {
        val numeros = AGUJAS.filter(cuales).map { it.numero }.toSet()
        return hallazgos.filter { !it.control && it.zona in zonas && it.aguja in numeros }.sumOf { it.cuenta }
    }
}

/** Lee el informe del núcleo. Uno que no acaba con su última línea, o que dice algo que no se entiende, no vale. */
internal fun leerInforme(bytes: ByteArray): Informe {
    val lineas = String(bytes, Charsets.US_ASCII).removeSuffix("\n").split("\n")
    val fin = lineas.last().split(" ")
    require(fin.size == 4 && fin[0] == "leido") { "informe sin final" }
    val (sinLeer, vistos) = lineas.dropLast(1).map { it.split(" ") }.partition { it[0] == "sinleer" }
    val zonas = sinLeer.map { c ->
        require(c.size == 3) { "informe" }
        c[1] to c[2].toLong()
    }
    require(zonas.sumOf { it.second } == fin[2].toLong()) { "informe que no suma" }
    val hallazgos = vistos.map { c ->
        require(c.size == 7 && c[2] in listOf("n", "p", "j", "h") && c[4] in listOf("v", "s", "-") && c[5] in listOf("0", "1")) { "informe" }
        Hallazgo(c[0].toInt(), c[1].toInt(), c[2][0], c[3], c[4][0], c[5] == "1", c[6].toInt())
    }
    return Informe(hallazgos, zonas, fin[1].toLong(), fin[2].toLong(), fin[3].toLong()).also { require(it.leido > 0) { "informe vacío" } }
}

/** Los [patrones] del núcleo, de dos en dos: la aguja y su forma. */
internal fun parejas(patrones: IntArray): List<Pair<Int, Int>> {
    require(patrones.size % 2 == 0) { "patrones" }
    return patrones.toList().chunked(2) { it[0] to it[1] }
}

/** Las que no se han apuntado: una que no existió no puede dar un verde. */
internal fun agujasQueFaltan(patrones: List<Pair<Int, Int>>): List<Aguja> {
    val apuntadas = patrones.map { it.first }.toSet()
    return AGUJAS.filter { it.numero !in apuntadas }
}

/** Los patrones cuya copia de control no se ha visto en [zona]. */
internal fun controlesQueFaltan(patrones: List<Pair<Int, Int>>, informe: Informe, zona: Char): List<Pair<Int, Int>> {
    val vistos = informe.hallazgos.filter { it.control && it.zona == zona && it.cuenta > 0 }.map { it.aguja to it.forma }.toSet()
    return patrones.filter { it !in vistos }
}

/** Las agujas que el recorrido lee de Kotlin (R66-3): leerlas más veces no puede dejar más copias. */
internal val LEIDAS_DE_KOTLIN = setOf(CLAVE_DEL_ADJUNTO, CLAVE_DEL_ADJUNTO_64, SEMILLA, SEMILLA_64)

/** Dónde sube la cuenta de esas agujas entre [antes] y [despues]: nativas, pilas y Java, cada una por su lado. */
internal fun contamina(antes: Informe, despues: Informe): List<String> = LEIDAS_DE_KOTLIN.flatMap { a ->
    listOf('n', 'p', 'j').mapNotNull { zona ->
        val (de, a2) = antes.fugas("$zona") { it == a } to despues.fugas("$zona") { it == a }
        if (a2 > de) "${a.nombre}, ${ZONAS.getValue(zona)}: de $de a $a2" else null
    }
}

internal val ZONAS = mapOf('n' to "nativas", 'p' to "pilas", 'j' to "Java", 'h' to "volcado de Java")

/** Un informe en líneas, sin ningún dato: el total y, por aguja, dónde está. */
internal fun lineas(titulo: String, i: Informe): List<String> {
    val total = i.hallazgos.filter { !it.control }.groupBy { it.zona }.entries.joinToString(", ") { (z, h) -> "${ZONAS[z]} ${h.sumOf { it.cuenta }}" }
    val porAguja = AGUJAS.mapNotNull { a ->
        val suyos = i.hallazgos.filter { it.aguja == a.numero && !it.control }
        if (suyos.isEmpty()) return@mapNotNull null
        val donde = suyos.groupBy { Triple(it.zona, it.region, it.dueno) }.entries.joinToString("; ") { (k, h) ->
            val dueno = when (k.third) {
                'v' -> ", bloque vivo del núcleo"
                's' -> ", bloque que el núcleo ya soltó"
                else -> ""
            }
            "${ZONAS[k.first]} ${h.sumOf { it.cuenta }} (${k.second}$dueno)"
        }
        "  ${a.nombre}: $donde"
    }
    val sinLeer = if (i.zonasSinLeer.isEmpty()) "" else i.zonasSinLeer.joinToString("; ", " (", ")") { (zona, n) -> "$zona, ${n / 1024} KiB" }
    return listOf("$titulo: ${total.ifEmpty { "nada" }}. Leídos ${i.leido / 1024} KiB; sin poder leer, ${i.sinLeer / 1024} KiB$sinLeer; el núcleo ha dado y soltado ${i.sucesos} bloques.") + porAguja
}

/** Una línea de veredicto, que es lo que lee `scripts/emulador/canario.sh`. */
internal fun veredicto(que: String, fallos: List<String>): String =
    if (fallos.isEmpty()) "VEREDICTO $que: BIEN" else "VEREDICTO $que: MAL. ${fallos.joinToString("; ")}"

/** Lo que se ve de una fuga en su veredicto: cuántas y de cuántas agujas. */
internal fun fugas(paso: String, i: Informe, zonas: String, cuales: (Aguja) -> Boolean = { true }): List<String> {
    val n = i.fugas(zonas, cuales)
    val agujas = AGUJAS.count { a -> cuales(a) && i.fugas(zonas) { it == a } > 0 }
    return if (n == 0) emptyList() else listOf("$paso: $n copias de $agujas agujas")
}

// Los textos de la pantalla (SourceTextsTest los revisa también).
internal const val TITULO = "Prueba de memoria de Clavero"
internal const val EXPLICACION = "Esta app solo sirve para una prueba de Clavero y no se publica. Crea sola una bóveda con datos " +
    "inventados, la abre y la bloquea, y busca esos datos en su propia memoria. Empieza al abrirla y tarda unos minutos. " +
    "No escribas nada tuyo en ella."
internal const val EN_MARCHA = "Haciendo la prueba…"
internal const val HECHA = "La prueba ha acabado. El resultado está en la carpeta privada de esta app."
internal const val SIN_NUCLEO = "El núcleo no se ha cargado, así que no se puede hacer la prueba."
