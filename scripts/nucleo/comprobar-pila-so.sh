#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.12 (R71, R74, R75): in each published .so, the entries of the bridge wipe the stack. `#[inline(never)]` only asks:
# this reads what the compiler did.
#
#   bash ../scripts/nucleo/comprobar-pila-so.sh <jniLibs>      # in nucleo/, with the RUSTFLAGS the .so of <jniLibs> were built with
#
# The published .so has no symbols, so it is built again with them (the same build, but for what the linker strips) and its .text has to be,
# byte for byte, the one of <jniLibs>. That the .text of the APK is this one too, the CI compares (suma-text.sh, job misma-so). Then, with
# llvm-objdump (pila-saltos.sh), in each of the three ABIs:
#   - each entry that wipes only calls `trabajo`, its own, and then `borrar_pila`, always: no other jump, also inside, and no condition;
#   - `poner_a_cero` has the whole ZONA in its frame and writes in a loop;
#   - nothing else calls `borrar_pila`, and the ones of entradas_que_no_borran (pila-entradas.sh) do not;
#   - `anadir_tramo` and `escribir_tramo` are functions of their own, and `flujo_lote` calls them: their 16 KiB are not in its frame. Nor are
#     those of `escribir_utf16` in the one of `entradas_para_kotlin_temporal`.
# The control is the test .so of the canary: its `dejar_y_borrar` passes and its `dejar_sin_borrar`, which does not wipe, must not.
#
# It fails closed: no llvm-objdump, an entry that is not found, or one more or one less than the ones src/jni/ registers, is a failure.
set -euo pipefail
jni="${1:?uso: comprobar-pila-so.sh <jniLibs>}"
aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/nucleo/pila-entradas.sh
source "$aqui/pila-entradas.sh"
# shellcheck source=scripts/nucleo/pila-saltos.sh
source "$aqui/pila-saltos.sh"
cd "$aqui/../../nucleo"
falla() { echo "comprobar-pila-so: $*" >&2; exit 1; }
bin="${ANDROID_NDK_HOME:?}/toolchains/llvm/prebuilt/linux-x86_64/bin"
for h in llvm-objdump llvm-objcopy; do [ -x "$bin/$h" ] || falla "falta $h en $bin"; done
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# Entries that LLVM makes one, because they do the same: one of each pair may not be there, and then the other is the code of both.
fundidas="jni::formatos::flujo_soltar=jni::pk::contacto_soltar"

# The entries of the published .so as src/jni/ registers them: «function method». The `probar*` ones are of test features.
registradas() {
    local f modulo
    for f in src/jni/*.rs; do
        modulo="jni::$(basename "$f" .rs)::"
        [ "$modulo" != "jni::mod::" ] || modulo="jni::"
        tr '\n' ' ' < "$f" | grep -o -E 'from_raw_parts\( *jni_str!\("[A-Za-z0-9]+"\), *jni_str!\("[^"]*"\), *[a-z0-9_:]+ as \*mut c_void' |
            sed -E "s/^[^\"]*\"([A-Za-z0-9]+)\".* ([a-z0-9_:]+) as .*/${modulo}\2 \1/"
    done | grep -v ' probar'
}

# con_simbolos <out> [features…]: the three .so with their symbols. Only what the linker strips changes: `strip` in the profile would be
# another build for cargo, with other names inside and another .text.
con_simbolos() {
    local sale="$1" envoltorio="$PWD/target/simbolos/rustc.sh"
    shift
    mkdir -p "$(dirname "$envoltorio")"
    cat > "$envoltorio" << 'FIN'
#!/usr/bin/env bash
orden=()
for a in "$@"; do
    case "$a" in strip=* | -Cstrip=*) a="${a%%=*}=none" ;; esac
    orden+=("$a")
done
exec "${orden[@]}"
FIN
    chmod +x "$envoltorio"
    RUSTC_WRAPPER="$envoltorio" cargo ndk --platform 33 -t arm64-v8a -t armeabi-v7a -t x86_64 -o "$sale" build --release --locked --target-dir target/simbolos "$@"
}

# saltos <so>: saltos_de of all its functions, in $tmp/saltos; what objdump says stays in $tmp/objdump.
saltos() {
    "$bin/llvm-objdump" -d -C "$1" > "$tmp/objdump"
    saltos_de < "$tmp/objdump" > "$tmp/saltos"
    [ "$(wc -l < "$tmp/saltos")" -ge 1000 ] || falla "$1: casi no hay funciones"
}

registradas > "$tmp/registradas"
sin="$(entradas_que_no_borran | sed 's/: .*//')"
for m in $sin; do [ "$(grep -c " $m\$" "$tmp/registradas")" = 1 ] || falla "$m no borra, pero no está registrada"; done
total="$(wc -l < "$tmp/registradas")"
declaradas="$(grep -h -o -E 'external fun [A-Za-z0-9]+' ../app/src/main/java/app/seguridad/nucleo/*.kt | grep -c -v ' probar')"
[ "$total" = "$declaradas" ] || falla "src/jni/ registra $total entradas y Kotlin declara $declaradas"

con_simbolos "$tmp/so"
con_simbolos "$tmp/canario" --features canario
for abi in arm64-v8a armeabi-v7a x86_64; do
    so="$tmp/so/$abi/libclavero_nucleo.so"
    "$bin/llvm-objcopy" --dump-section ".text=$tmp/con" "$so" /dev/null
    "$bin/llvm-objcopy" --dump-section ".text=$tmp/sin" "$jni/$abi/libclavero_nucleo.so" /dev/null
    [ -s "$tmp/con" ] && cmp "$tmp/con" "$tmp/sin" || falla "$abi: el .text con símbolos no es el de $jni"
    saltos "$so"
    mal="$(no_pone_a_cero "$(zona_de_la_pila)" < "$tmp/objdump")"
    [ -z "$mal" ] || falla "$abi: poner_a_cero: $mal"
    : > "$tmp/borran"
    while read -r funcion metodo; do
        for par in $fundidas; do
            if ! awk -F '\t' -v f="$funcion" '$1 == f { hay = 1 } END { exit !hay }' "$tmp/saltos"; then
                case "$funcion" in "${par%=*}") funcion="${par#*=}" ;; "${par#*=}") funcion="${par%=*}" ;; esac
            fi
        done
        if grep -q -x "$metodo" <<< "$sin"; then
            dice="$(awk -F '\t' -v f="$funcion" '$1 == f { print "está"; if ($2 ~ /pila::/) print "y borra" }' "$tmp/saltos" | paste -s -d ' ' -)"
            [ "$dice" = "está" ] || falla "$abi: $metodo ($funcion) no tiene que borrar: ${dice:-no está}"
        else
            mal="$(no_borra "$tmp/saltos" "$funcion")"
            [ -z "$mal" ] || falla "$abi: $metodo ($funcion) $mal"
            echo "$funcion" >> "$tmp/borran"
        fi
    done < "$tmp/registradas"
    # The other way: who calls borrar_pila, or poner_a_cero, in the whole .so.
    diff <(sort -u "$tmp/borran") <(awk -F '\t' '("|" $2 "|") ~ /\|[?]?pila::borrar_pila\|/ { print $1 }' "$tmp/saltos" | sort) || falla "$abi: los que llaman a borrar_pila no son las entradas que borran"
    [ "$(awk -F '\t' '("|" $2 "|") ~ /\|[?]?pila::poner_a_cero\|/ { print $1 }' "$tmp/saltos")" = pila::borrar_pila ] || falla "$abi: poner_a_cero no está aparte"
    for par in anadir_tramo=formatos::flujo_lote escribir_tramo=formatos::flujo_lote sesion::escribir_utf16=sesion::entradas_para_kotlin_temporal; do
        awk -F '\t' -v f="jni::${par%=*}" -v quien="jni::${par#*=}" '$1 == f { esta++ } index($1, quien) && index("|" $2 "|", "|" f "|") { llama++ } END { exit !(esta == 1 && llama) }' "$tmp/saltos" ||
            falla "$abi: ${par%=*} no está aparte, o ${par#*=} no la llama"
    done
    # The control: what has to pass, passes, and what does not wipe does not.
    saltos "$tmp/canario/$abi/libclavero_nucleo.so"
    mal="$(no_borra "$tmp/saltos" canario::medida_pila::dejar_y_borrar)"
    [ -z "$mal" ] || falla "$abi: el control que borra: $mal"
    mal="$(no_borra "$tmp/saltos" canario::medida_pila::dejar_sin_borrar)"
    case "$mal" in
        "" | *"veces que está"*) falla "$abi: el control que no borra no se ve: «$mal»" ;;
        *) ;;
    esac
    echo "comprobar-pila-so: OK $abi, $total entradas: $(wc -l < "$tmp/borran" | tr -d ' ') borran, $(wc -w <<< "$sin" | tr -d ' ') no, y el mismo .text ($(wc -c < "$tmp/con" | tr -d ' ') bytes)"
done
