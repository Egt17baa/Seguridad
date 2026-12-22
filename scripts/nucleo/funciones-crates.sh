#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 2 (M-2 of the review of task 2.1): the features that are on in each crate of the core's .so.
#
#   bash scripts/nucleo/funciones-crates.sh [nucleo]           compares them with scripts/nucleo/funciones-revisadas.txt
#   bash scripts/nucleo/funciones-crates.sh --lista [nucleo]   prints them, in the format of that file
#
# A feature can be turned on without a new crate and without touching the line of the crate in Cargo.toml: from a section
# [target.…] or from a new version of a crate in the middle. `lizard` of curve25519-dalek, for example, brings code of
# another holder. So the list is the one of `cargo tree` for each of the three ABIs of the APK, and a difference fails until
# somebody reviews it and changes the file by hand. [nucleo] is another directory with the manifest (the tests use a copy).
# One line per crate, version and set of features: «crate version [features] ABIs». checkCrateLicenses runs it.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
solo_lista=no
if [ "${1:-}" = "--lista" ]; then solo_lista=si; shift; fi
nucleo="${1:-$raiz/nucleo}"
revisadas="$raiz/scripts/nucleo/funciones-revisadas.txt"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
for abi in aarch64-linux-android armv7-linux-androideabi x86_64-linux-android; do
    cargo tree --locked -e normal,no-proc-macro --no-dedupe --prefix none -f '{p}|{f}' --target "$abi" \
        --manifest-path "$nucleo/Cargo.toml" > "$tmp/$abi"
    # Fail closed: a tree without the core or with nothing else is a broken run, never an empty list.
    if ! grep -q '^clavero_nucleo v' "$tmp/$abi" || [ "$(sort -u "$tmp/$abi" | wc -l)" -lt 2 ]; then
        echo "funciones-crates: the tree of $abi has no clavero_nucleo or no crates" >&2
        exit 1
    fi
    # «crate vX.Y.Z (path)|features» → «crate X.Y.Z [features] ABI»
    sed -E 's/^([^ ]+) v([^ |]+)[^|]*\|(.*)$/\1 \2 [\3]/' "$tmp/$abi" | LC_ALL=C sort -u | sed "s/\$/ ${abi%%-*}/" >> "$tmp/todas"
done
LC_ALL=C sort "$tmp/todas" | awk '{ abi = $NF; sub(/ [^ ]+$/, "")
    if ($0 == antes) { printf " %s", abi } else { if (NR > 1) print ""; printf "%s %s", $0, abi; antes = $0 } } END { print "" }' > "$tmp/lista"
if [ "$solo_lista" = si ]; then cat "$tmp/lista"; exit 0; fi

grep -v -E '^(#|$)' "$revisadas" > "$tmp/revisadas" || { echo "funciones-crates: $revisadas has no crate" >&2; exit 1; }
if ! diff -U0 --label "reviewed" --label "cargo tree" "$tmp/revisadas" "$tmp/lista" > "$tmp/diferencias"; then
    echo "funciones-crates: the active features are not the reviewed ones. Review each difference (a licence goes to the Abogado Digital) and change scripts/nucleo/funciones-revisadas.txt:" >&2
    grep -E '^[-+][^-+]' "$tmp/diferencias" >&2
    exit 1
fi
echo "funciones-crates: OK ($(wc -l < "$tmp/lista") lines, as reviewed)"
