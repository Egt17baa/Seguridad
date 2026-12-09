#!/usr/bin/env bash
# 3.0, part 1 (task 1.1): checks that blake3 enters the core as pure Rust, with no C code in the .so.
#
#   bash scripts/nucleo/comprobar-blake3.sh <target dir of cargo> [<build dir where to look>...]
#
# blake3 has `cc` as a build dependency and its build script runs (it compiles a probe, flag_check.c). With the `pure`
# feature, the output of that build script must have no `rustc-link-lib`, no `rustc-link-search` and no `rustc-cfg` that
# ends in `_ffi` (only blake3_*_rust): the C and assembly implementations are not compiled or linked. It looks at every
# output of that build script under the directory, so one run covers the three ABIs when the directory is cargo's
# `target` (target/<triple>/release/build/...): `build/blake3/<hash>/run/stdout` in the build-dir layout of cargo 1.100
# and later, and `build/blake3-<hash>/output` in the layout before it (task 1.1 bis: with only the old name, the check
# found no output of a clean 1.100 build, or only stale ones of an older toolchain). It fails if it finds none (a check
# that looks at nothing is not a check).
set -euo pipefail

raiz="${1:?usage: comprobar-blake3.sh <target dir>}"
[ -d "$raiz" ] || { echo "comprobar-blake3: $raiz does not exist" >&2; exit 1; }

fallo=0
n=0
while IFS= read -r salida; do
    n=$((n + 1))
    if grep -E -q '^cargo:?:?rustc-link-(lib|search)' "$salida"; then
        echo "comprobar-blake3: $salida links something (rustc-link-lib or rustc-link-search): C code would be in the .so" >&2
        fallo=1
    fi
    if grep -E -q '^cargo:?:?rustc-cfg=blake3_[a-z0-9_]*_ffi' "$salida"; then
        echo "comprobar-blake3: $salida turns on a blake3_*_ffi cfg: the C or assembly code of blake3 is built" >&2
        fallo=1
    fi
done < <(find "$raiz" \( -path '*/build/blake3/*/run/stdout' -o -path '*/build/blake3-*/output' \) -type f | sort)

if [ "$n" -eq 0 ]; then
    echo "comprobar-blake3: no build/blake3/*/run/stdout or build/blake3-*/output under $raiz (was blake3 built there?)" >&2
    exit 1
fi
if [ "$fallo" -ne 0 ]; then
    exit 1
fi
echo "comprobar-blake3: OK ($n build script outputs of blake3: no rustc-link-lib, no *_ffi cfg)"
