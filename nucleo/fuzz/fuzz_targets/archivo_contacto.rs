// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
#![no_main]

libfuzzer_sys::fuzz_target!(|datos: &[u8]| {
    clavero_fuzz::correr(clavero_fuzz::objetivos::archivo_contacto, datos);
});
