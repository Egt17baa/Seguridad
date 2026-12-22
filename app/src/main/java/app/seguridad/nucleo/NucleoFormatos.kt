// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the texts `SG1:` and the files `.sgenc` (tasks 2.4 and 2.5 of part 2). The core registers them
 * in `JNI_OnLoad` (`nucleo/src/jni/formatos.rs`), like those of [NucleoNativo]: a declaration here and its line there
 * go together, with the same signature. Call them inside [Nucleo.llamar], which loads the core and translates its
 * codes; whoever gets a handle releases it in a `finally` (R16-8).
 */
internal object NucleoFormatos {
}
