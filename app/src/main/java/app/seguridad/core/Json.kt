// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.core

import kotlinx.serialization.json.Json

/** The app's JSON settings: unknown keys are ignored, and nulls and default values are left out when writing. */
val appJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
