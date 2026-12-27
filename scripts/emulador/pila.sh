#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.5, step 2 (R71): how deep the stack goes in each entry of the bridge on ART, with the test app canario, after
# canario.sh in the same emulator:
#
#   bash scripts/emulador/pila.sh Clavero-canario.apk
#
# It only measures: no figure of an entry fails it. What fails it is a measure that cannot be trusted (pila-entradas.sh): a control that
# does not go down what it goes down on purpose, or a list that is not, name by name, the one that must come. The app writes names and
# numbers, never a datum.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
# shellcheck source=scripts/nucleo/pila-entradas.sh
source "$(dirname "${BASH_SOURCE[0]}")/../nucleo/pila-entradas.sh"
apk="${1:?uso: pila.sh <apk de la variante canario>}"
paquete="io.github.egt17baa.clavero.canario"

titulo "La pila a través del puente"
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"
instalado="$(adb_ shell pm path "$paquete" | tr -d '\r' | sed -n 's/^package://p')"
[[ "$instalado" =~ ^/data/app/[^\ \']+/base\.apk$ ]] || falla "No se sabe dónde está el APK de prueba."
for opcion in "" -Xcheck:jni; do
    que="La pila, $([ -z "$opcion" ] && echo "sin CheckJNI" || echo "con CheckJNI")"
    salida="$(ADB_TOPE=$((ESPERA + 30)) adb_ shell "CLASSPATH=$instalado timeout -s KILL $ESPERA app_process64 $opcion / app.seguridad.canario.PilaDelPuente '$instalado!/lib/x86_64/libclavero_nucleo.so' 2> /dev/null; echo \"salida \$?\"" | tr -d '\r')" || true
    [ "$(tail -n 2 <<< "$salida")" = $'FIN\nsalida 0' ] || falla "$que: no acaba bien ($(grep -x -E 'FALLO [A-Za-z]+' <<< "$salida" || echo "sin motivo"); $(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida"))."
    lineas="$(sed '$d' <<< "$salida" | sed '$d')"
    mal="$(mal_la_pila "$lineas" GetByteArrayRegion SetByteArrayRegion NewByteArray)"
    [ -z "$mal" ] || falla "$que: $mal."
    di "$que, en bytes, de menos a más en cinco veces:"
    while IFS= read -r linea; do di "  $linea"; done <<< "$lineas"
done
adb_ uninstall "$paquete" > /dev/null
