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

/** Qué se le pide a una aguja con la bóveda bloqueada (R68-2 del director). Mostrado es solo lo que el recorrido pinta o copia. */
internal enum class Clase { CLAVE, NUNCA_MOSTRADA, MOSTRADA, TESTIGO }

/** Un secreto inventado que se busca. */
internal data class Aguja(val numero: Int, val nombre: String, val clase: Clase)

/** Las dos primeras las apunta el núcleo, en `formato/sobre.rs`; sus números son los de `canario.rs`. */
internal val KEK = Aguja(1, "KEK", Clase.CLAVE)
internal val CLAVE_DE_LOS_DATOS = Aguja(2, "clave de los datos", Clase.CLAVE)
internal val MAESTRA = Aguja(3, "contraseña maestra", Clase.CLAVE)
internal val ADJUNTO = Aguja(4, "contenido del adjunto", Clase.MOSTRADA)
internal val CLAVE_DEL_ADJUNTO = Aguja(5, "clave del adjunto, en bytes", Clase.CLAVE)
internal val CLAVE_DEL_ADJUNTO_64 = Aguja(6, "clave del adjunto, en Base64", Clase.CLAVE)
internal val SEMILLA = Aguja(7, "semilla de la identidad, en bytes", Clase.NUNCA_MOSTRADA)
internal val SEMILLA_64 = Aguja(8, "semilla de la identidad, en Base64", Clase.NUNCA_MOSTRADA)

/**
 * Un texto que se pinta igual que los de la entrada 1 y no pasa por la bóveda: lo que deja parece del dibujo de Android. Sale en la
 * lista y en la ficha, como el título y el usuario.
 */
internal val TESTIGO = Aguja(9, "texto testigo", Clase.TESTIGO)

/** Otro que solo sale en la ficha, como los demás campos (N-1 del repaso): con el de arriba, pintado dos veces, sobraría una copia. */
internal val TESTIGO_DE_LA_FICHA = Aguja(40, "texto testigo de la ficha", Clase.TESTIGO)

/** La entrada 0 se busca, se abre y se copia, menos el secreto de su 2FA, del que solo se pinta el código; las otras dos no salen nunca. */
internal const val ENTRADAS = 3
internal fun aguja(entrada: Int, campo: Campo) =
    Aguja(
        10 + entrada * 10 + campo.ordinal,
        "${campo.nombre} de la entrada ${entrada + 1}",
        if (entrada > 0 || campo == Campo.SECRETO_2FA || campo == Campo.BYTES_2FA) Clase.NUNCA_MOSTRADA else Clase.MOSTRADA,
    )

/** Todas las que tiene que haber al acabar. */
internal val AGUJAS: List<Aguja> =
    listOf(KEK, CLAVE_DE_LOS_DATOS, MAESTRA, ADJUNTO, CLAVE_DEL_ADJUNTO, CLAVE_DEL_ADJUNTO_64, SEMILLA, SEMILLA_64, TESTIGO, TESTIGO_DE_LA_FICHA) +
        (0 until ENTRADAS).flatMap { e -> Campo.entries.map { aguja(e, it) } }

/**
 * Una línea del informe del núcleo. [zona]: n, nativa; p, pila; j, de Java; h, el volcado. [dueno]: v, vivo; s, ya suelto; -, no se
 * sabe. [parcel]: está como la escribe un `Parcel` de `ClipData`, con lo suyo delante y detrás (`en_un_parcel` de `canario.rs`).
 */
internal data class Hallazgo(
    val aguja: Int,
    val forma: Int,
    val zona: Char,
    val region: String,
    val dueno: Char,
    val control: Boolean,
    val cuenta: Int,
    val parcel: Boolean = false,
)

/**
 * Lo que da un barrido: cuántas veces se ha visto cada aguja y dónde, los bytes leídos, los que no, los que
 * ya no estaban al ir a leerlos, los sucesos del asignador en el paso y si su anillo se ha desbordado.
 */
internal class Informe(
    val hallazgos: List<Hallazgo>,
    val zonasSinLeer: List<Pair<String, Long>>,
    val leido: Long,
    val sinLeer: Long,
    val idos: Long,
    val sucesos: Long,
    val desbordado: Boolean,
) {
    /** Cuántas hay en [zonas], de esos [duenos], que no son una copia de control. */
    fun fugas(zonas: String, duenos: String = "vs-", cuales: (Aguja) -> Boolean = { true }): Int = porForma(zonas, duenos, cuales).values.sum()

    /** Lo mismo, por la forma en la que están escritas. */
    fun porForma(zonas: String, duenos: String, cuales: (Aguja) -> Boolean): Map<Int, Int> {
        val numeros = AGUJAS.filter(cuales).map { it.numero }.toSet()
        return hallazgos.filter { !it.control && it.zona in zonas && it.dueno in duenos && it.aguja in numeros }.groupBy { it.forma }.mapValues { (_, h) -> h.sumOf { it.cuenta } }
    }
}

private val NUMEROS = AGUJAS.map { it.numero }.toSet()

/** Lee el informe del núcleo. Uno que no acaba con su última línea, o que dice algo que no se entiende, no vale. */
internal fun leerInforme(bytes: ByteArray): Informe {
    val lineas = String(bytes, Charsets.US_ASCII).removeSuffix("\n").split("\n")
    val fin = lineas.last().split(" ")
    require(fin.size == 6 && fin[0] == "leido" && fin[5] in listOf("0", "1")) { "informe sin final" }
    val (sinLeer, vistos) = lineas.dropLast(1).map { it.split(" ") }.partition { it[0] == "sinleer" }
    val zonas = sinLeer.map { c ->
        require(c.size == 3) { "informe" }
        c[1] to c[2].toLong()
    }
    require(zonas.sumOf { it.second } == fin[2].toLong()) { "informe que no suma" }
    val hallazgos = vistos.map { c ->
        require(c.size == 7 && c[2] in listOf("n", "p", "j", "h") && c[4] in listOf("v", "s", "-") && c[5] in listOf("0", "1", "2") && c[1].toInt() in FORMAS.indices) { "informe" }
        require(c[0].toInt() in NUMEROS) { "informe con una aguja que no existe" }
        Hallazgo(c[0].toInt(), c[1].toInt(), c[2][0], c[3], c[4][0], c[5] == "1", c[6].toInt(), c[5] == "2")
    }
    return Informe(hallazgos, zonas, fin[1].toLong(), fin[2].toLong(), fin[3].toLong(), fin[4].toLong(), fin[5] == "1").also { require(it.leido > 0) { "informe vacío" } }
}

/** Los [patrones] del núcleo, de dos en dos: la aguja y su forma. */
internal fun parejas(patrones: IntArray): List<Pair<Int, Int>> {
    require(patrones.size % 2 == 0) { "patrones" }
    return patrones.toList().chunked(2) { it[0] to it[1] }.onEach { require(it.first in NUMEROS) { "patrón de una aguja que no existe" } }
}

/** Las que no se han apuntado: una que no existió no puede dar un verde. */
internal fun agujasQueFaltan(patrones: List<Pair<Int, Int>>): List<Aguja> {
    val apuntadas = patrones.map { it.first }.toSet()
    return AGUJAS.filter { it.numero !in apuntadas }
}

/** Un sitio en el que se dejan copias de control. [region] y [dueno], si tienen que ser esos: la pila de ese hilo, un bloque vivo. */
internal enum class Sitio(val nombre: String, val zona: Char, val region: String? = null, val dueno: Char? = null) {
    BLOQUE("un bloque del núcleo", 'n', dueno = 'v'),
    PILA("la pila de un hilo", 'p', region = "canario"),
    PILA_PRINCIPAL("la pila del hilo principal", 'p', region = "principal"),
    JAVA("el montón de Java", 'j'),
    VOLCADO("el volcado de Java", 'h'),
}

/**
 * Los patrones cuya copia de control no se ha visto en [sitio]. En un bloque, además, el anillo tiene que decir que es del núcleo y
 * sigue vivo: si no atribuye nada (los punteros con etiqueta de arm64), una copia nuestra pasaría por una del dibujo.
 */
internal fun controlesQueFaltan(patrones: List<Pair<Int, Int>>, informe: Informe, sitio: Sitio): List<Pair<Int, Int>> {
    fun vale(h: Hallazgo) = h.control && h.cuenta > 0 && h.zona == sitio.zona && h.region == (sitio.region ?: h.region) && h.dueno == (sitio.dueno ?: h.dueno)
    val vistos = informe.hallazgos.filter(::vale).map { it.aguja to it.forma }.toSet()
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

/** Lo que se sabe que no se deja leer, por su nombre exacto: la memoria de la GPU del emulador. Otra se mira antes de ponerla aquí. */
internal val SIN_LEER_CONOCIDAS = setOf("goldfish_address_space")

/** Lo que no se ha mirado en un barrido: ahí un «nada» no vale. También un anillo desbordado, que ya no sabe de quién es cada bloque. */
internal fun sinCubrir(paso: String, i: Informe): List<String> =
    i.zonasSinLeer.filter { it.first !in SIN_LEER_CONOCIDAS }.map { (zona, n) -> "$paso: sin leer $zona, ${n / 1024} KiB" } +
        if (i.desbordado) listOf("$paso: el anillo del asignador se ha desbordado") else emptyList()

/**
 * Lo que sobra en la memoria nativa y en las pilas con la bóveda bloqueada (R68-2): las claves y lo nunca mostrado, en cualquier
 * sitio; lo mostrado, en una pila o en un bloque vivo del núcleo, y en el resto solo si deja más copias que su
 * testigo, forma por forma: una copia nuestra en UTF-8 no se tapa con una del dibujo en UTF-16. Las [delPortapapeles] no cuentan.
 */
internal fun sobraBloqueada(paso: String, i: Informe, antesDeCopiar: Informe? = null): List<String> {
    val deMas = AGUJAS.filter { it.clase == Clase.MOSTRADA }.flatMap { a ->
        val suTestigo = i.porForma("n", "s-") { it == testigoDe(a) }
        val copias = i.porForma("n", "s-") { it == a }.mapValues { (forma, n) -> if (a == COPIADA && forma == UTF8) n - delPortapapeles(i, antesDeCopiar) else n }
        copias.filter { (forma, n) -> n > (suTestigo[forma] ?: 0) }
            .map { (forma, n) -> "${a.nombre} $n en ${FORMAS[forma]}, y su testigo ${suTestigo[forma] ?: 0}" }
    }
    return listOfNotNull(
        contadas(paso, i, "np") { it.clase == Clase.CLAVE || it.clase == Clase.NUNCA_MOSTRADA },
        contadas("$paso, mostrado y en una pila", i, "p") { it.clase == Clase.MOSTRADA },
        contadas("$paso, mostrado y en un bloque vivo del núcleo", i, "n", "v") { it.clase == Clase.MOSTRADA },
        if (deMas.isEmpty()) null else "$paso, mostrado y con más copias que su testigo: ${deMas.joinToString("; ")}",
    )
}

/** La única que el recorrido lleva al portapapeles. */
internal val COPIADA = aguja(0, Campo.CONTRASENA)

/**
 * Las copias que ha dejado Android al pasar [COPIADA] al portapapeles, que se cuentan aparte (R76 del director). Tienen que cumplirlo
 * todo: ser de lo copiado y en UTF-8; no haber ninguna en [antesDeCopiar], el informe del paso anterior; estar en la memoria nativa,
 * fuera de las pilas y de todo bloque vivo del núcleo; y llevar alrededor lo que escribe un `Parcel` de `ClipData`. Cualquier otra
 * es un fallo. Sin [antesDeCopiar] no se ha copiado nada.
 */
internal fun delPortapapeles(i: Informe, antesDeCopiar: Informe?): Int {
    if (antesDeCopiar == null || (antesDeCopiar.porForma("np", "vs-") { it == COPIADA }[UTF8] ?: 0) > 0) return 0
    return enUnParcel(i, COPIADA)
}

private fun enUnParcel(i: Informe, a: Aguja): Int =
    i.hallazgos.filter { it.aguja == a.numero && it.forma == UTF8 && it.zona == 'n' && it.dueno != 'v' && it.parcel }.sumOf { it.cuenta }

/** El control de esa marca: con el [TESTIGO] escrito en un `Parcel` vivo, tiene que salir. Si Android lo escribe de otra forma, falla. */
internal fun controlDelParcel(i: Informe): List<String> =
    if (enUnParcel(i, TESTIGO) > 0) emptyList() else listOf("el texto testigo, en un Parcel de ClipData, no sale con su marca")

/** El testigo que se pinta las mismas veces que [mostrada]. */
private fun testigoDe(mostrada: Aguja) = if (mostrada == aguja(0, Campo.TITULO) || mostrada == aguja(0, Campo.USUARIO)) TESTIGO else TESTIGO_DE_LA_FICHA

/** Los testigos que no han dejado ninguna copia nativa: con lo mostrado ya pintado, la comparación no diría nada (R68-2). */
internal fun testigosSinRastro(i: Informe): List<String> =
    listOf(TESTIGO, TESTIGO_DE_LA_FICHA).filter { t -> i.fugas("n", "s-") { it == t } == 0 }.map { "el ${it.nombre} no deja ninguna copia" }

/** De lo mostrado, lo que está en un bloque que el núcleo ya soltó: el núcleo borra al soltar, así que lo ha escrito otro después. */
internal fun enBloquesSoltados(i: Informe): Int = i.fugas("n", "s") { it.clase == Clase.MOSTRADA }

/** Las que no pueden quedar en el montón de Java con la bóveda bloqueada (R68-3). */
internal val CLAVES_EN_JAVA = setOf(MAESTRA, KEK, CLAVE_DE_LOS_DATOS, CLAVE_DEL_ADJUNTO)

/**
 * Lo que juzga el veredicto `java`: lo nunca mostrado y la clave del adjunto en Base64, que es como la tiene la app. Esta no va en
 * [CLAVES_EN_JAVA] porque viaja en el JSON hasta que la lista esté en Rust (R70, B2).
 */
internal fun esDelVeredictoJava(a: Aguja) = a.clase == Clase.NUNCA_MOSTRADA || a == CLAVE_DEL_ADJUNTO_64

/**
 * Los veredictos `java` y, con [CLAVES_EN_JAVA], `claves-java`: lo que sobra en cada uno de los [volcados], con cuándo se hizo. Son dos (R79 del director): el del final puede
 * perderse lo que ya estaba tras abrir y bloquear sin más.
 */
internal fun sobraEnJava(volcados: List<Pair<String, Informe>>, cuales: (Aguja) -> Boolean = ::esDelVeredictoJava): List<String> =
    volcados.mapNotNull { (cuando, i) -> contadas("en el volcado, $cuando", i, "h", cuales = cuales) }

/** Lo que la biblioteca ha leído de la propiedad que pone `core/Json.kt`: los caracteres que guarda en sus reservas. */
internal fun topeDeLasReservas(): Int =
    Class.forName("kotlinx.serialization.json.internal.ArrayPoolsKt").getDeclaredField("MAX_CHARS_IN_POOL").apply { isAccessible = true }.getInt(null)

/** Falla si la biblioteca guarda búferes: tendrían trozos de la bóveda (R79 del director). */
internal fun sinReservas(tope: Int): String {
    check(tope == 0) { "sigue habiendo reservas" }
    return "Reservas de kotlinx.serialization: ninguna."
}

/** Lo que dice `NucleoCanario.borrados()`: las veces que la zona no cabía en la pila, y en cada hilo, cuántas se ha ido a borrar. */
internal class Borrados(val noCabe: Int, val hilos: Map<String, Int>)

internal fun leerBorrados(bytes: ByteArray): Borrados {
    val lineas = String(bytes, Charsets.US_ASCII).removeSuffix("\n").split("\n")
    val hilos = lineas.drop(1).map { l -> l.split(" ").also { require(it.size == 2 && it[1].toInt() > 0) { "hilos" } } }
    return Borrados(lineas[0].toInt(), hilos.associate { it[0] to it[1].toInt() }.also { require(it.size == hilos.size) { "hilos" } })
}

/** El hilo en el que la app llama al núcleo (`Dispatchers.Default` e `IO`), con los 15 caracteres que guarda Linux. */
internal const val DE_LA_APP = "DefaultDispatch"

/** Los dos hilos de la bóveda abierta (`NucleoHilos`), «clavero-nucleo-1» y «-2», con esos 15 caracteres: los dos se llaman igual. */
internal const val DE_LA_BOVEDA = "clavero-nucleo-"

/**
 * Los hilos que pueden borrar la pila (tarea 3.12): los de la app y los dos de la prueba. En el principal, nunca: son 8 MiB que no se
 * han tocado y no lleva secretos al núcleo.
 */
internal val HILOS_QUE_BORRAN = setOf(DE_LA_APP, DE_LA_BOVEDA, "canario", "recorrido")

/** Por qué no vale: la zona no cabía alguna vez, la app no ha borrado ninguna o lo ha hecho un hilo que no está en la lista. */
internal fun sinBorrar(b: Borrados): List<String> = listOfNotNull(
    if (b.noCabe == 0) null else "la zona no cabía ${b.noCabe} veces",
    if (DE_LA_APP in b.hilos) null else "la app no ha borrado la pila ninguna vez",
) + (b.hilos.keys - HILOS_QUE_BORRAN).map { "se ha borrado en un hilo que no está en la lista: $it" }

internal val ZONAS = mapOf('n' to "nativas", 'p' to "pilas", 'j' to "Java", 'h' to "volcado de Java")

/** El nombre de cada forma de `canario.rs`, por su número. */
private val FORMAS = listOf("bytes", "UTF-8", "UTF-16", "Latin-1")
private const val UTF8 = 1

/** Un informe en líneas, sin ningún dato: el total y, por aguja, dónde está y cómo está escrita. */
internal fun lineas(titulo: String, i: Informe): List<String> {
    val total = i.hallazgos.filter { !it.control }.groupBy { it.zona }.entries.joinToString(", ") { (z, h) -> "${ZONAS[z]} ${h.sumOf { it.cuenta }}" }
    val porAguja = AGUJAS.mapNotNull { a ->
        val suyos = i.hallazgos.filter { it.aguja == a.numero && !it.control }
        if (suyos.isEmpty()) return@mapNotNull null
        // De una pila no se dice de quién es el bloque: puede ocupar el sitio de uno grande que el núcleo soltó, y no es suya.
        val donde = suyos.groupBy { it.copy(cuenta = 0, dueno = if (it.zona == 'p') '-' else it.dueno) }.entries.joinToString("; ") { (k, h) ->
            val dueno = when (k.dueno) {
                'v' -> ", bloque vivo del núcleo"
                's' -> ", bloque que el núcleo ya soltó"
                else -> ""
            }
            "${ZONAS[k.zona]} ${h.sumOf { it.cuenta }} (${k.region}, ${FORMAS[k.forma]}$dueno${if (k.parcel) ", con lo que rodea a un Parcel de ClipData" else ""})"
        }
        "  ${a.nombre}: $donde"
    }
    val sinLeer = if (i.zonasSinLeer.isEmpty()) "" else i.zonasSinLeer.joinToString("; ", " (", ")") { (zona, n) -> "$zona, ${n / 1024} KiB" }
    return listOf("$titulo: ${total.ifEmpty { "nada" }}. Leídos ${i.leido / 1024} KiB; sin poder leer, ${i.sinLeer / 1024} KiB$sinLeer; ya no estaban, ${i.idos / 1024} KiB; el núcleo ha dado y soltado ${i.sucesos} bloques.") + porAguja
}

/** Una línea de veredicto, que es lo que lee `scripts/emulador/canario.sh`. */
internal fun veredicto(que: String, fallos: List<String>): String =
    if (fallos.isEmpty()) "VEREDICTO $que: BIEN" else "VEREDICTO $que: MAL. ${fallos.joinToString("; ")}"

/** Lo que se ve de una fuga en su veredicto: cuántas copias de cada aguja. `null` si no hay ninguna. */
internal fun contadas(paso: String, i: Informe, zonas: String, duenos: String = "vs-", cuales: (Aguja) -> Boolean): String? {
    val suyas = AGUJAS.filter(cuales).map { a -> a to i.fugas(zonas, duenos) { it == a } }.filter { it.second > 0 }
    return if (suyas.isEmpty()) null else "$paso: ${suyas.sumOf { it.second }} (${suyas.joinToString(", ") { (a, n) -> "${a.nombre} $n" }})"
}

// Los textos de la pantalla (SourceTextsTest los revisa también).
internal const val TITULO = "Prueba de memoria de Clavero"
internal const val EXPLICACION = "Esta app solo sirve para una prueba de Clavero y no se publica. Crea sola una bóveda con datos " +
    "inventados, la abre y la bloquea, y busca esos datos en su propia memoria. Empieza al abrirla y tarda unos minutos. " +
    "No escribas nada tuyo en ella."
internal const val EN_MARCHA = "Haciendo la prueba…"
internal const val HECHA = "La prueba ha acabado. El resultado está en la carpeta privada de esta app."
internal const val SIN_NUCLEO = "El núcleo no se ha cargado, así que no se puede hacer la prueba."
