#!/usr/bin/env bash
# 3.0, part 0 (task 0.7): checks a release .so of the Rust core before it goes in the APK.
#
#   bash scripts/nucleo/comprobar-so.sh <libclavero_nucleo.so> [<rust target>]
#
# Fails if:
#   - a LOAD segment is aligned to less than 0x4000 (16 KB pages);
#   - the .so carries a marker of a test feature (I-1): CLAVERO_FEATURE_TEST_RNG, CLAVERO_FEATURE_CANARIO or (3.0, part 1,
#     task 1.6) CLAVERO_FEATURE_PRUEBA_ABORT, the feature of the test variant pruebaAbort, which is never published;
#   - it needs liblog or imports __android_log*, or exports any dynamic symbol other than JNI_OnLoad;
#   - it carries a path of the machine that built it (/home/, /root/ or /Users/: FA0-09);
#   - with a target, `cargo tree -e features` (the build without --features, that is, the default features) shows
#     test-rng, canario or prueba-abort enabled for it: it catches a test feature added to `default`, not one passed by hand.
# llvm-readelf: from $ANDROID_NDK_HOME, or on the PATH.
set -euo pipefail

so="${1:?usage: comprobar-so.sh <so> [target]}"
target="${2:-}"
[ -f "$so" ] || { echo "comprobar-so: $so does not exist" >&2; exit 1; }

readelf=""
if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -x "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" ]; then
    readelf="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
elif command -v llvm-readelf > /dev/null; then
    readelf="$(command -v llvm-readelf)"
else
    echo "comprobar-so: llvm-readelf not found (set ANDROID_NDK_HOME)" >&2
    exit 1
fi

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
for marca in CLAVERO_FEATURE_TEST_RNG CLAVERO_FEATURE_CANARIO CLAVERO_FEATURE_PRUEBA_ABORT; do
    if grep -a -q "$marca" "$so"; then
        echo "comprobar-so: $so carries $marca: a test feature is in a release .so (I-1)" >&2
        fallo=1
    fi
done

# 3. Nothing reaches logcat, and the only entry is JNI_OnLoad (the others are registered with RegisterNatives).
if "$readelf" -dW "$so" | grep -E -q 'NEEDED.*\[liblog\.so\]'; then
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

# 4. No path of the build machine (its user name) in the .so.
if grep -a -E -q '/(home|root|Users)/' "$so"; then
    echo "comprobar-so: $so carries a path of the machine that built it: $(grep -a -o -E '/(home|root|Users)/[^/]*' "$so" | sort -u | head -3 | tr '\n' ' ')" >&2
    fallo=1
fi

# 5. The features cargo would enable for that target.
if [ -n "$target" ]; then
    raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
    arbol="$(cargo tree --locked --manifest-path "$raiz/nucleo/Cargo.toml" -e features --target "$target" -i clavero_nucleo)"
    if grep -E -q 'feature "(test-rng|canario|prueba-abort)"' <<< "$arbol"; then
        echo "comprobar-so: cargo enables test-rng, canario or prueba-abort for $target" >&2
        fallo=1
    fi
fi

if [ "$fallo" -ne 0 ]; then
    exit 1
fi
echo "comprobar-so: OK $so ($(wc -l <<< "$loads") LOAD, 16 KB, sin marcadores de prueba, sin logcat, solo JNI_OnLoad)"
