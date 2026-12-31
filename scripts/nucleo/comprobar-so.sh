#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 (task 0.7): checks a release .so of the Rust core before it goes in the APK.
#
#   bash scripts/nucleo/comprobar-so.sh <libclavero_nucleo.so> [<rust target>]
#
# Fails if:
#   - a LOAD segment is aligned to less than 0x4000 (16 KB pages);
#   - the .so carries a marker of a test feature (I-1): CLAVERO_FEATURE_TEST_RNG, CLAVERO_FEATURE_CANARIO (part 3,
#     task 3.4), CLAVERO_FEATURE_PRUEBA_ABORT (3.0, part 1, task 1.6) or CLAVERO_FEATURE_PRUEBA_CAMPO (part 0 bis), the last three
#     the features of the test variants canario, pruebaAbort and pruebaCampo, which are never published;
#   - it carries the name of an entry of the bridge that only a test feature registers (part 3, task 3.8): the ones that read
#     and write the JSON of a vault, probarJsonLeer and probarJsonArchivo, the one of its rules, probarReglas, and the one of the random
#     bytes, probarAzar. It sees the entry even without its marker;
#   - it needs liblog or imports __android_log*, or exports any dynamic symbol other than JNI_OnLoad;
#   - it does not import sigaction, sigfillset and _exit from libc: the guard against crash reports (src/cierre.rs, 3.0, part
#     1, task 1.6), the only code of the core that uses them, is not in it;
#   - it carries a path of the machine that built it (/home/, /root/ or /Users/: FA0-09), or the one of $HOME, $CARGO_HOME,
#     $RUSTUP_HOME, $GITHUB_WORKSPACE or $RUNNER_TEMP, wherever it is (3.0, task P.6);
#   - with a target, `cargo tree -e features` (the build without --features, that is, the default features) shows
#     test-rng, canario, prueba-abort or prueba-campo enabled for it: it catches a test feature added to `default`, not one passed by hand;
#   - (3.0, part 1, task 1.4) an arm64 .so (ELF machine AArch64, whatever the target argument) lacks the ARMv8 Crypto
#     Extension instructions of AES and GHASH: `aese`, `aesmc` and `pmull`/`pmull2`. The crates `aes` 0.9 and `polyval`
#     0.7 build them on aarch64 by default and pick them at run time (`cpufeatures`), with a software fallback; this
#     catches a `--cfg aes_backend="soft"` / `polyval_backend="soft"` or a crate change that drops them.
# llvm-readelf and llvm-objdump: from $ANDROID_NDK_HOME, or on the PATH.
# No output goes into «| grep -q»: its early exit fails the pipe now and then (SIGPIPE, with pipefail) and an `if` would skip
# the check (AU1-1 of the audit of part 1). Read whole into a variable, a tool that fails stops the script (EarlyExitPipeTest).
set -euo pipefail

so="${1:?usage: comprobar-so.sh <so> [target]}"
target="${2:-}"
[ -f "$so" ] || { echo "comprobar-so: $so does not exist" >&2; exit 1; }

herramienta() {
    if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -x "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/$1" ]; then
        echo "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/$1"
    elif command -v "$1" > /dev/null; then
        command -v "$1"
    fi
    return 0
}

readelf="$(herramienta llvm-readelf)"
[ -n "$readelf" ] || { echo "comprobar-so: llvm-readelf not found (set ANDROID_NDK_HOME)" >&2; exit 1; }

fallo=0

# 1. 16 KB pages: the last column of each LOAD line is its alignment.
loads="$("$readelf" -lW "$so" | awk '$1 == "LOAD" { print $NF }')"
[ -n "$loads" ] || { echo "comprobar-so: $so has no LOAD segment" >&2; exit 1; }
while read -r align; do
    if [ $((align)) -lt $((0x4000)) ]; then
        echo "comprobar-so: $so has a LOAD segment aligned to $align (< 0x4000, 16 KB pages)" >&2
        fallo=1
    fi
done <<< "$loads"

# 2. The markers of the test features (nucleo/src/marcadores.rs).
for marca in CLAVERO_FEATURE_TEST_RNG CLAVERO_FEATURE_CANARIO CLAVERO_FEATURE_PRUEBA_ABORT CLAVERO_FEATURE_PRUEBA_CAMPO; do
    if grep -a -q "$marca" "$so"; then
        echo "comprobar-so: $so carries $marca: a test feature is in a release .so (I-1)" >&2
        fallo=1
    fi
done

# The same by the names of the entries: the bridge registers each one by its name, so it is in the .so.
for entrada in probarJsonLeer probarJsonArchivo probarReglas probarAzar; do
    if grep -a -q "$entrada" "$so"; then
        echo "comprobar-so: $so has the test entry $entrada: a test feature is in a release .so (I-1)" >&2
        fallo=1
    fi
done

# 3. Nothing reaches logcat, and the only entry is JNI_OnLoad (the others are registered with RegisterNatives).
dinamica="$("$readelf" -dW "$so")"
if grep -E -q 'NEEDED.*\[liblog\.so\]' <<< "$dinamica"; then
    echo "comprobar-so: $so needs liblog.so" >&2
    fallo=1
fi
simbolos="$("$readelf" --dyn-syms -W "$so" | awk '$5 == "GLOBAL" || $5 == "WEAK" { print $7, $8 }')"
if grep -E -q '__android_log' <<< "$simbolos"; then
    echo "comprobar-so: $so imports __android_log*" >&2
    fallo=1
fi
exportados="$(awk '$1 != "UND" { print $2 }' <<< "$simbolos" | sed 's/@.*//' | sort -u | tr '\n' ' ')"
if [ "$exportados" != "JNI_OnLoad " ]; then
    echo "comprobar-so: $so exports: $exportados(only JNI_OnLoad)" >&2
    fallo=1
fi

for simbolo in sigaction sigfillset _exit; do
    if ! grep -E -q "^UND $simbolo(@|$)" <<< "$simbolos"; then
        echo "comprobar-so: $so does not import $simbolo: the guard of nucleo/src/cierre.rs is not in it" >&2
        fallo=1
    fi
done

# 4. No path of the build machine (its user name) in the .so.
if grep -a -E -q '/(home|root|Users)/' "$so"; then
    echo "comprobar-so: $so carries a path of the machine that built it: $(grep -a -o -E '/(home|root|Users)/[^/]*' "$so" | sort -u | sed -n '1,3p' | tr '\n' ' ')" >&2
    fallo=1
fi

for variable in HOME CARGO_HOME RUSTUP_HOME GITHUB_WORKSPACE RUNNER_TEMP; do
    ruta="${!variable:-}"
    ruta="${ruta%/}"
    if [ -n "$ruta" ] && grep -a -F -q -- "$ruta/" "$so"; then
        echo "comprobar-so: $so carries the path of $variable ($ruta)" >&2
        fallo=1
    fi
done

# 5. The features cargo would enable for that target.
if [ -n "$target" ]; then
    raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
    arbol="$(cargo tree --locked --manifest-path "$raiz/nucleo/Cargo.toml" -e features --target "$target" -i clavero_nucleo)"
    if grep -E -q 'feature "(test-rng|canario|prueba-abort|prueba-campo)"' <<< "$arbol"; then
        echo "comprobar-so: cargo enables test-rng, canario, prueba-abort or prueba-campo for $target" >&2
        fallo=1
    fi
fi

# 6. arm64: AES and GHASH with the processor's instructions (aese, aesmc, pmull). Fails closed: no llvm-objdump, or
# a disassembly without instructions, is a failure. Only the mnemonic column is read, word for word.
arm64=""
cabecera="$("$readelf" -hW "$so")"
if grep -E -q 'Machine:[[:space:]]+AArch64' <<< "$cabecera"; then
    arm64=", AES y GHASH con aese, aesmc y pmull"
    objdump="$(herramienta llvm-objdump)"
    if [ -z "$objdump" ]; then
        echo "comprobar-so: llvm-objdump not found (set ANDROID_NDK_HOME): cannot check the AES and GHASH instructions" >&2
        exit 1
    fi
    mnemonicos="$("$objdump" -d --no-show-raw-insn "$so" | awk -F '\t' 'NF >= 2 { gsub(/[[:space:]]/, "", $2); print $2 }')"
    if [ "$(wc -l <<< "$mnemonicos")" -lt 1000 ]; then
        echo "comprobar-so: the disassembly of $so has almost no instructions: cannot check AES and GHASH" >&2
        exit 1
    fi
    for par in 'aese:^aese$' 'aesmc:^aesmc$' 'pmull:^pmull2?$'; do
        if ! grep -E -q "${par#*:}" <<< "$mnemonicos"; then
            echo "comprobar-so: $so has no ${par%%:*} instruction: AES-GCM would run without the ARMv8 Crypto Extensions" >&2
            fallo=1
        fi
    done
fi

if [ "$fallo" -ne 0 ]; then
    exit 1
fi
echo "comprobar-so: OK $so ($(wc -l <<< "$loads") LOAD, 16 KB, sin marcadores de prueba, sin logcat, solo JNI_OnLoad, con la guarda de cierre.rs$arm64)"
