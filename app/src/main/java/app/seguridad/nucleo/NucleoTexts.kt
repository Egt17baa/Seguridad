// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

// 3.0 (O-7 of the Abogado, at the start; NUCLEO_AUTOPRUEBA and the caution of NUCLEO_NO_CARGA, R8-5, provisional): all go back to the Abogado at the end.

/** Shown alone when no processor type (ABI) of this device has a core .so in the APK (for example, 32-bit x86). */
const val NUCLEO_ABI = "Esta versión de Clavero no funciona con el procesador de este móvil."

/**
 * What a screen says when the core fails inside ([Codigo.INTERNO]); each screen adds what it knows. No screen shows it yet:
 * they catch the exception with their own generic text (N-3 of the review of task 1.8, for task 1.10).
 */
const val NUCLEO_INTERNO = "Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo."

/**
 * Shown alone when this device's processor has a .so in the APK but the core does not load: only the base APK of an
 * app bundle installed, a damaged .so, or `JNI_OnLoad` failing (I-3 of the branch review of part 0).
 */
const val NUCLEO_NO_CARGA =
    "Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla encima, sin desinstalarla antes: al desinstalarla se borra " +
        "la bóveda de este móvil."

/** The ABIs the APK carries a core .so for (`cargoAndroid` in `gradle/nucleo.gradle.kts`). */
val ABIS_DEL_NUCLEO = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

/**
 * Shown alone when the core loaded but its self-test failed ([EstadoDelNucleo.AUTOPRUEBA_FALLIDA], R8-5): the copy
 * installed is not damaged and installing the same one again fixes nothing, and uninstalling loses the vault
 * (`allowBackup="false"`). Also true when what failed was the memory (M-4 of the review of task 1.8).
 */
const val NUCLEO_AUTOPRUEBA =
    "Clavero comprueba su cifrado cada vez que arranca, y en este móvil la comprobación ha fallado. Por eso no se abre: no ha " +
        "tocado tu bóveda, tus copias ni tus ajustes. No desinstales Clavero: al desinstalarlo se borra la bóveda de este móvil. " +
        "Cierra la app del todo y ábrela otra vez; si sigue igual, instala encima una versión más nueva cuando la haya."

/**
 * What the only screen says without the core: why it is not ready ([estado]) and, if it did not load, whether the APK has a
 * .so for this device's ABIs (`Build.SUPPORTED_ABIS`).
 */
fun textoSinNucleo(estado: EstadoDelNucleo, abisDelMovil: List<String>): String = when {
    estado == EstadoDelNucleo.AUTOPRUEBA_FALLIDA -> NUCLEO_AUTOPRUEBA
    abisDelMovil.any { it in ABIS_DEL_NUCLEO } -> NUCLEO_NO_CARGA
    else -> NUCLEO_ABI
}
