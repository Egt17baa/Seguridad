// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

// 3.0: the first sentence of NUCLEO_ABI is O-7 of the Abogado, at the start; NUCLEO_ABI, NUCLEO_NO_CARGA and NUCLEO_AUTOPRUEBA are,
// word for word, O-3, O-1 and O-2 of abogado-1.8-textos.md. All go back to the Abogado at the end.

/**
 * Shown alone when no processor type (ABI) of this device has a core .so in the APK (for example, 32-bit x86). Who updates
 * from 2.1.x there has a vault inside, so it says what uninstalling loses.
 */
const val NUCLEO_ABI =
    "Esta versión de Clavero no funciona con el procesador de este móvil. Si ya tenías aquí una bóveda, no desinstales " +
        "Clavero ni borres sus datos: se borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado " +
        "fuera de la app."

/**
 * What a screen says when the core fails inside ([Codigo.INTERNO]) and something may be left half done: never alone, always with
 * what is known ([textoDeInterno], 3.0, task 3.3; N-3 of the review of task 1.8). Approved as O-7 (b) of the Abogado.
 */
const val NUCLEO_INTERNO = "Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo."

/**
 * Shown alone when this device's processor has a .so in the APK but the core does not load: only the base APK of an
 * app bundle installed, a damaged .so, or `JNI_OnLoad` failing (I-3 of the branch review of part 0). It does not prove that
 * the copy is damaged: any LinkageError or SecurityException ends here, also with no memory to load the .so, or on an x86
 * device that says it runs ARM too. So the text says «puede que», and to restart first (the result lasts the whole process).
 */
const val NUCLEO_NO_CARGA =
    "Clavero no se abre porque no ha podido cargar una de sus partes. Puede que esta copia de la app esté incompleta o " +
        "dañada. No desinstales Clavero ni borres sus datos, aunque Android te lo pida para instalar otra copia: se borrarían " +
        "las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el móvil y abre " +
        "Clavero otra vez. Si sigue igual, instala encima la misma versión o una más nueva, descargada del mismo sitio que la " +
        "que tienes."

/** The ABIs the APK carries a core .so for (`cargoAndroid` in `gradle/nucleo.gradle.kts`). */
val ABIS_DEL_NUCLEO = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

/**
 * Shown alone when the core loaded but its self-test failed ([EstadoDelNucleo.AUTOPRUEBA_FALLIDA], R8-5): the copy
 * installed is not damaged and installing the same one again fixes nothing, and uninstalling loses the vault
 * (`allowBackup="false"`). Also true when what failed was the memory (M-4 of the review of task 1.8): «esta vez». «Las copias
 * de tus bóvedas», not «tus copias»: the copy of a photo that was being shared does go at the start.
 */
const val NUCLEO_AUTOPRUEBA =
    "Clavero comprueba su cifrado cada vez que arranca, y esta vez la comprobación ha fallado. Por eso no se abre. No ha " +
        "cambiado tus bóvedas, las copias de tus bóvedas ni tus ajustes. No desinstales Clavero ni borres sus datos: se " +
        "borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el " +
        "móvil y abre Clavero otra vez. Si sigue igual y sale una versión más nueva, instálala encima, descargada del mismo " +
        "sitio que la que tienes."

/**
 * What the only screen says without the core: why it is not ready ([estado]) and, if it did not load, whether the APK has a
 * .so for this device's ABIs (`Build.SUPPORTED_ABIS`).
 */
fun textoSinNucleo(estado: EstadoDelNucleo, abisDelMovil: List<String>): String = when {
    estado == EstadoDelNucleo.AUTOPRUEBA_FALLIDA -> NUCLEO_AUTOPRUEBA
    abisDelMovil.any { it in ABIS_DEL_NUCLEO } -> NUCLEO_NO_CARGA
    else -> NUCLEO_ABI
}

/**
 * 3.0, tasks 3.2 and 3.3 (R47 of the director): what is known of the vault when something fails, and the sentence that says it.
 * Without memory it goes alone; after a failure of the core, behind [NUCLEO_INTERNO] (task 3.3).
 */
enum class Sabido(val frase: String) {
    /** Nothing began to be written. */
    NADA_CAMBIADO("No se ha cambiado nada."),

    /** The copy before importing ended and was confirmed, not only begun. */
    COPIA_HECHA_SIN_IMPORTAR("La copia de antes de importar sí está hecha, pero no se ha importado nada."),

    /** The save was confirmed. */
    GUARDADO("Lo que has cambiado sí está guardado."),

    /** Any other case. */
    NO_SE_SABE("No se sabe si se ha guardado: abre la bóveda otra vez y compruébalo."),
}

/** 3.0, task 3.3 (N-3): what is said of a failure inside the core ([esInterno]), and only of one: that, and then what is known. */
fun textoDeInterno(sabido: Sabido): String = "$NUCLEO_INTERNO ${sabido.frase}"

/** Whether this is a failure inside the core, and not a code that says something of the data. */
internal fun Throwable.esInterno(): Boolean = this is NucleoException && codigo == Codigo.INTERNO
