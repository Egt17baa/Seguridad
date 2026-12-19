#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (task 1.1): checks that blake3 enters the core as pure Rust, with no C code in the .so.
#
#   bash scripts/nucleo/comprobar-blake3.sh <directory> [<directory>...]
#
# blake3 has `cc` as a build dependency and its build script runs (it compiles a probe, flag_check.c). With the `pure`
# feature, the output of that build script must not:
#   - link anything: no `rustc-link-` instruction of any kind (lib, search, arg…), no `rustc-cdylib-link-arg` (the old
#     alias of rustc-link-arg-cdylib) and no `rustc-flags`;
#   - turn on a cfg that builds C or assembly: no `rustc-cfg=blake3_*_ffi` and no `rustc-cfg=blake3_neon`.
# Only blake3_*_rust may appear. An instruction counts with `cargo:` or `cargo::` and with spaces before it.
#
# It checks every directory given (each must exist and hold at least one output of that build script) and every
# output under each, so one run covers the three ABIs when the directory is cargo's `target` (target/<triple>/release/
# build/...) or the one the Gradle build uses (nucleo/target/android). An output is `build/blake3/<hash>/run/stdout`
# in the build-dir layout of cargo 1.100 and later, and `build/blake3-<hash>/output` in the layout before it (task 1.1
# bis: with only the old name, the check found no output of a clean 1.100 build, or only stale ones of an older
# toolchain). A directory with none fails (a check that looks at nothing is not a check). It fails closed (task 1.1 bis,
# review M-6): if find fails, the list of outputs may be incomplete, and an output that cannot be read is an error.
set -euo pipefail

[ "$#" -ge 1 ] || { echo "usage: comprobar-blake3.sh <directory> [<directory>...]" >&2; exit 2; }

fallo=0
total=0
for raiz in "$@"; do
    if [ ! -d "$raiz" ]; then
        echo "comprobar-blake3: $raiz does not exist" >&2
        fallo=1
        continue
    fi
    n=0
    if ! lista="$(find "$raiz" \( -path '*/build/blake3/*/run/stdout' -o -path '*/build/blake3-*/output' \) -type f | sort)"; then
        echo "comprobar-blake3: find failed under $raiz (the list of outputs may be incomplete)" >&2
        fallo=1
        continue
    fi
    while IFS= read -r salida; do
        [ -n "$salida" ] || continue
        n=$((n + 1))
        [ -r "$salida" ] || { echo "comprobar-blake3: $salida cannot be read" >&2; fallo=1; continue; }
        if grep -E -q '^[[:space:]]*cargo::?rustc-(link-|cdylib-link-arg)' "$salida"; then
            echo "comprobar-blake3: $salida links something (a rustc-link- or rustc-cdylib-link-arg instruction): C code would be in the .so" >&2
            fallo=1
        fi
        if grep -E -q '^[[:space:]]*cargo::?rustc-flags' "$salida"; then
            echo "comprobar-blake3: $salida passes rustc-flags (they can link a library): C code would be in the .so" >&2
            fallo=1
        fi
        if grep -E -q '^[[:space:]]*cargo::?rustc-cfg=blake3_[a-z0-9_]*_ffi' "$salida"; then
            echo "comprobar-blake3: $salida turns on a blake3_*_ffi cfg: the C or assembly code of blake3 is built" >&2
            fallo=1
        fi
        if grep -E -q '^[[:space:]]*cargo::?rustc-cfg=blake3_neon([^a-z0-9_]|$)' "$salida"; then
            echo "comprobar-blake3: $salida turns on blake3_neon: the C code of blake3 for NEON is built" >&2
            fallo=1
        fi
    done <<< "$lista"
    if [ "$n" -eq 0 ]; then
        echo "comprobar-blake3: no build/blake3/*/run/stdout or build/blake3-*/output under $raiz (was blake3 built there?)" >&2
        fallo=1
    fi
    total=$((total + n))
done

if [ "$fallo" -ne 0 ]; then
    exit 1
fi
echo "comprobar-blake3: OK ($total build script outputs of blake3 in $# directories: nothing linked, no *_ffi cfg, no blake3_neon)"
