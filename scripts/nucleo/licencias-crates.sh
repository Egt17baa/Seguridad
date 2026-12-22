#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 (task 0.8, O-4); part 1 (task 1.1): the crates that the core's .so links, one per line: «name version licence».
#
#   bash scripts/nucleo/licencias-crates.sh
#
# From `cargo tree` for each of the three ABIs of the APK (aarch64-linux-android, armv7-linux-androideabi and
# x86_64-linux-android), united: the dependencies by platform are not the same (cpufeatures enters on aarch64 and
# x86_64 and not on armv7; libc, on the three since task 1.6 of part 1, for src/cierre.rs), so one ABI alone could leave a
# crate unattributed. `cargo tree` follows the features
# that are on, like rustc does; `cargo metadata` lists optional dependencies that are off (password-hash and phc, through
# argon2), so it is used only for the licences. The normal dependencies of clavero_nucleo, transitively, without the
# procedural macros and what only they use (they run at compile time and are not in the .so). When a crate offers several
# licences, the one Clavero uses is chosen: Apache-2.0 if it is one of them, otherwise MIT. Both are compatible with the
# app's GPL-3.0-only; the choice is the one the licence gate of part 1 approved (task 1.7 bis, RP-19 of the director).
# checkCrateLicenses compares this list with the «--- crates ---» block of NOTICE.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
for abi in aarch64-linux-android armv7-linux-androideabi x86_64-linux-android; do
    cargo tree --locked -e normal --no-dedupe --prefix depth --target "$abi" \
        --manifest-path "$raiz/nucleo/Cargo.toml" > "$tmp/$abi.tree"
done
cargo metadata --locked --format-version 1 --manifest-path "$raiz/nucleo/Cargo.toml" > "$tmp/meta.json"
python3 -I -c '
import json, re, sys

def elegir(licencia):
    alternativas = [a.strip().strip("()") for a in licencia.replace("/", " OR ").split(" OR ")]
    if " AND " in licencia:
        return licencia
    for preferida in ("Apache-2.0", "MIT"):
        if preferida in alternativas:
            return preferida
    return licencia

with open(sys.argv[1]) as f:
    licencias = {(p["name"], p["version"]): p.get("license") or "SIN-LICENCIA" for p in json.load(f)["packages"]}

def de_una_abi(ruta):
    crates, saltar, raiz = set(), None, False
    for linea in open(ruta):
        m = re.match(r"(\d+)(\S+) v(\S+)(.*)", linea.rstrip("\n"))
        if not m:
            continue
        profundidad, nombre, version, resto = int(m[1]), m[2], m[3], m[4]
        if profundidad == 0 and nombre == "clavero_nucleo":
            raiz = True
        if saltar is not None and profundidad > saltar:
            continue
        saltar = profundidad if "(proc-macro)" in resto else None
        if profundidad > 0 and saltar is None:
            crates.add((nombre, version))
    # Fail closed: a tree with no root or no crates is a broken run, never an empty list.
    if not raiz or not crates:
        sys.exit(f"licencias-crates.sh: {ruta}: tree without clavero_nucleo or without crates")
    return crates

union = set()
for ruta in sys.argv[2:]:
    union |= de_una_abi(ruta)
for nombre, version in sorted(union):
    print(nombre, version, elegir(licencias[(nombre, version)]))
' "$tmp/meta.json" "$tmp"/aarch64-linux-android.tree "$tmp"/armv7-linux-androideabi.tree "$tmp"/x86_64-linux-android.tree
