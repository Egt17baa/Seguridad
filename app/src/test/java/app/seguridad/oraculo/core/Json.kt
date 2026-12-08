// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/core/Json.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.core

import kotlinx.serialization.json.Json

/** The app's JSON settings: unknown keys are ignored, and nulls and default values are left out when writing. */
val appJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
