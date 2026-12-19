#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (R-3 of the licence gate): the sweep of the headers of the sources of the crates that the .so links.
#
#   bash scripts/nucleo/barrido-cabeceras.sh
#
# A crate may carry a notice in the header of one of its files (code adapted from BearSSL, for example) with no NOTICE or
# LICENSE file at all, so «no crate has a NOTICE file» is not enough. For each crate of scripts/nucleo/licencias-crates.sh
# this looks, in the comments of `src/**/*.rs` (not tests or benches), for «copyright», «adapted from», «derived from»,
# «ported from» and «based on» (any case). Every file that matches must be in scripts/nucleo/avisos-revisados.txt
# («crate-version path», the version included, so a new version of a crate is reviewed again). A file that is not there
# fails: the Abogado Digital reviews the notice and the file is added with its attribution, if it needs one (avisos-revisados.txt
# says where each one is attributed). checkCrateLicenses runs it. It looks at line comments (`//`, `///`, `//!`) and at
# block comments (lines that start with `/*` or ` *`). AVISOS_REVISADOS=<file> with BARRIDO_PRUEBA=1 replaces the allow-list (for the tests only).
# It fails if licencias-crates.sh fails or lists no crate, and if it finds no file with a notice at all (polyval is
# always there: a sweep that finds nothing is broken, not clean).
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
# The override is only for the tests of the sweep itself: it needs BARRIDO_PRUEBA=1 too, so a stray AVISOS_REVISADOS in the
# environment never weakens the gate (and checkCrateLicenses clears both).
if [ "${BARRIDO_PRUEBA:-}" = "1" ] && [ -n "${AVISOS_REVISADOS:-}" ]; then
    lista="$AVISOS_REVISADOS"
else
    lista="$raiz/scripts/nucleo/avisos-revisados.txt"
fi
registro="$(cargo metadata --locked --format-version 1 --manifest-path "$raiz/nucleo/Cargo.toml" |
    python3 -I -c '
import json, sys
meta = json.load(sys.stdin)
for p in meta["packages"]:
    print(p["name"], p["version"], p["manifest_path"].rsplit("/", 1)[0])
')"
# The list first, so that a failure of licencias-crates.sh stops the sweep (a process substitution is not covered by -e).
crates="$(bash "$raiz/scripts/nucleo/licencias-crates.sh")"
[ -n "$crates" ] || { echo "barrido-cabeceras: licencias-crates.sh lists no crate" >&2; exit 1; }
encontrados="$(mktemp)"
trap 'rm -f "$encontrados"' EXIT
while read -r nombre version _; do
    dir="$(awk -v n="$nombre" -v v="$version" '$1 == n && $2 == v { print $3 }' <<< "$registro")"
    [ -n "$dir" ] && [ -d "$dir/src" ] || { echo "barrido-cabeceras: no sources of $nombre $version" >&2; exit 1; }
    (cd "$dir" && grep -rIlE -i '^\s*(//|/\*|\*).*(copyright|adapted from|derived from|ported from|based on)' src --include='*.rs' || true) |
        sed "s|^|$nombre-$version |"
done <<< "$crates" | LC_ALL=C sort -u > "$encontrados"

[ -s "$encontrados" ] || { echo "barrido-cabeceras: no file with a notice found: the sweep is broken" >&2; exit 1; }
{ grep -v -E '^\s*(#|$)' "$lista" || true; } | LC_ALL=C sort -u > "$encontrados.revisados"
trap 'rm -f "$encontrados" "$encontrados.revisados"' EXIT
nuevos="$(LC_ALL=C comm -23 "$encontrados" "$encontrados.revisados")"
if [ -n "$nuevos" ]; then
    echo "barrido-cabeceras: files with a notice that nobody has reviewed (R-3: the Abogado Digital reviews them, then add them to scripts/nucleo/avisos-revisados.txt):" >&2
    echo "$nuevos" >&2
    exit 1
fi
echo "barrido-cabeceras: OK ($(wc -l < "$encontrados") files with a notice, all reviewed)"
