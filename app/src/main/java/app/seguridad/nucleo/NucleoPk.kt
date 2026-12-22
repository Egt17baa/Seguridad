// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the identities, the messages, the signatures and the cards (from task 2.8 of part 2). The core
 * registers them in `JNI_OnLoad` (`nucleo/src/jni/pk.rs`), like those of [NucleoNativo]: a declaration here and its
 * line there go together, with the same signature. Call them inside [Nucleo.llamar], which loads the core and
 * translates its codes; a handle is used only through [Nucleo.conManejador] (R16-8), except the identity, which its
 * `Identity` closes.
 */
internal object NucleoPk {
}
