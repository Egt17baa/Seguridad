// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

// 3.0 (O-7 of the Abogado, at the start): both go back to the Abogado at the end.

/** Shown alone when no processor type (ABI) of this device has a core .so in the APK (for example, 32-bit x86). */
const val NUCLEO_ABI = "Esta versión de Clavero no funciona con el procesador de este móvil."

/** What a screen says when the core fails inside ([Codigo.INTERNO]); each screen adds what it knows. */
const val NUCLEO_INTERNO = "Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo."

/**
 * Shown alone when this device's processor has a .so in the APK but the core does not load: only the base APK of an
 * app bundle installed, a damaged .so, or `JNI_OnLoad` failing (I-3 of the branch review of part 0).
 */
const val NUCLEO_NO_CARGA = "Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla desde donde la descargaste."

/** The ABIs the APK carries a core .so for (`cargoAndroid` in `gradle/nucleo.gradle.kts`). */
val ABIS_DEL_NUCLEO = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

/** What the only screen says when the core did not load, from this device's ABIs (`Build.SUPPORTED_ABIS`). */
fun textoSinNucleo(abisDelMovil: List<String>): String =
    if (abisDelMovil.any { it in ABIS_DEL_NUCLEO }) NUCLEO_NO_CARGA else NUCLEO_ABI
