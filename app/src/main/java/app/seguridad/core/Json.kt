// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.core

import kotlinx.serialization.json.Json

/**
 * The app's JSON settings: unknown keys are ignored, and nulls and default values are left out when writing.
 *
 * All the JSON the app writes goes through here (JsonTest), because of the property set first (R79). kotlinx.serialization keeps the
 * buffers it writes with, in static pools, for the next time: with the vault locked, pieces of its JSON stayed there. With 0 it keeps
 * none. **It erases nothing**: the buffers are left to the garbage collector, which erases when and if it wants. The library reads the
 * property once, the first time it uses the pools, so it has to be set before any writing.
 */
val appJson: Json = run {
    System.setProperty("kotlinx.serialization.json.pool.size", "0")
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }
}
