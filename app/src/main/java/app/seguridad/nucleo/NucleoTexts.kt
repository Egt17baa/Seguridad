package app.seguridad.nucleo

// 3.0 (O-7 of the Abogado, at the start): both go back to the Abogado at the end.

/** Shown alone when this device's processor has no core .so in the APK (for example, 32-bit x86). */
const val NUCLEO_ABI = "Esta versión de Clavero no funciona con el procesador de este móvil."

/** What a screen says when the core fails inside ([Codigo.INTERNO]); each screen adds what it knows. */
const val NUCLEO_INTERNO = "Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo."
