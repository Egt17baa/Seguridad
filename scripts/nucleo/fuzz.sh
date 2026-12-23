#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 2 (task 2.13; R16-7): the fuzzing of the core's parsers, by hand and never in the CI.
#
#   bash scripts/nucleo/fuzz.sh <target|todos> <seconds>
#
# «todos» runs every target, one after the other. It needs the nightly below, the one the CI fixes for Miri, and cargo-fuzz
# (cargo install cargo-fuzz --version 0.13.2 --locked).
#
# What it finds stays in nucleo/fuzz/target, which git ignores: never commit it (O-8). A failure goes first to
# nucleo/fuzz/semillas/<target>/ as a seed (invented data only), where `cargo test` fails with it, and is fixed afterwards.
set -euo pipefail
nightly=nightly-2026-11-15
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$raiz/nucleo"

objetivos="$(sed -n 's/^name = "\([a-z0-9_]*\)"$/\1/p' fuzz/Cargo.toml | grep -v '^clavero_fuzz$')"
que="${1:-}" segundos="${2:-}"
if ! [[ "$segundos" =~ ^[1-9][0-9]*$ ]] || { [ "$que" != todos ] && ! grep -qx -- "$que" <<< "$objetivos"; }; then
    echo "usage: fuzz.sh <target|todos> <seconds>; targets:" $objetivos >&2
    exit 2
fi
[ "$que" = todos ] || objetivos="$que"

# What is fuzzed is what the app has: the same dependencies, features and versions as the core.
dependencias() {
    awk '/^\[/ { d = ($0 == "[dependencies]") } d && /^[a-z]/ && !/^(jni|log|libfuzzer-sys) / { sub(/ *#.*/, ""); sub(/path = "\.\.\//, "path = \""); print }' "$1" | sort
}
if ! diff <(dependencias Cargo.toml) <(dependencias fuzz/Cargo.toml); then
    echo "fuzz.sh: the dependencies of nucleo/Cargo.toml and nucleo/fuzz/Cargo.toml are not the same" >&2
    exit 1
fi
versiones() { awk '/^name = /{ n = $3 } /^version = /{ print n, $3 }' "$1" | sort; }
# Every version of a crate that both have is one of the core's.
nucleo="$(versiones Cargo.lock)"
otras="$(comm -13 <(echo "$nucleo") <(versiones fuzz/Cargo.lock) | while read -r n v; do
    if grep -q "^$n " <<< "$nucleo"; then echo "$n $v"; fi
done)"
if [ -n "$otras" ]; then
    echo "fuzz.sh: nucleo/fuzz/Cargo.lock has other versions than nucleo/Cargo.lock: $otras" >&2
    exit 1
fi

for o in $objetivos; do
    corpus="fuzz/target/corpus/$o"
    fallos="fuzz/target/fallos/$o"
    mkdir -p "$corpus" "$fallos"
    echo "== $o, $segundos s"
    cargo "+$nightly" fuzz run "$o" "$corpus" "fuzz/semillas/$o" -- \
        -max_total_time="$segundos" -timeout=25 -use_value_profile=1 -print_final_stats=1 -artifact_prefix="$PWD/$fallos/"
done
echo "fuzz.sh: no failure in:" $objetivos
