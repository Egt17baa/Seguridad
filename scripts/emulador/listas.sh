#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.6, step 1 (I-3): how this Android sorts the titles and which host the search reads of each link today, with the test
# app canario (app/src/canario, ListasDeOrden.kt). Titles and links are invented, and the same in every Android.
#
#   bash scripts/emulador/listas.sh Clavero-canario.apk             the lists are those kept in app/src/test/resources/orden, byte for byte
#   bash scripts/emulador/listas.sh Clavero-canario.apk <folder>    leaves them there, to be kept: by hand, never in the CI
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: listas.sh <apk de la variante canario> [<carpeta>]}"
destino="${2:-}"
paquete="io.github.egt17baa.clavero.canario"
guardadas="$raiz/app/src/test/resources/orden"
sale="$trabajo/listas.txt"

titulo "El orden de los títulos y los hosts de la búsqueda"
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"
instalado="$(adb_ shell pm path "$paquete" | tr -d '\r' | sed -n 's/^package://p')"
[[ "$instalado" =~ ^/data/app/[^\ \']+/base\.apk$ ]] || falla "No se sabe dónde está el APK de prueba."
api="$(adb_ shell getprop ro.build.version.sdk | tr -d '\r')"
[[ "$api" =~ ^[0-9]+$ ]] || falla "Android no dice su versión."
# With exec-out nothing touches the bytes; the exit code does not come back, so the last line says it.
adb_ exec-out "CLASSPATH=$instalado app_process64 / app.seguridad.canario.ListasDeOrden 2> /dev/null" > "$sale" || true
adb_ uninstall "$paquete" > /dev/null
[ "$(tail -n 1 "$sale")" = FIN ] || falla "Las listas no acaban bien ($(grep -x -E 'FALLO [A-Za-z]+' "$sale" || echo "sin motivo"))."
tablas="$(sed -n '1s/^# \(ICU [0-9.]*, Unicode [0-9.]*\)$/\1/p' "$sale")"
[ -n "$tablas" ] || falla "Android no dice la versión de sus tablas."
sed -i 1d "$sale"
[ "$(grep '^#' "$sale" | tr '\n' '|')" = "# plainTitle|# titulo|# hosts|" ] || falla "Las listas no son las tres que tienen que ser."
orden="$trabajo/api$api.txt"
hosts="$trabajo/hosts-api$api.txt"
sed '/^# hosts$/,$d' "$sale" > "$orden"
sed '1,/^# hosts$/d; $d' "$sale" > "$hosts"
di "Android con API $api, $tablas: $(sed '/^# titulo$/,$d' "$orden" | grep -vc '^#') grupos de empatados en la lista, $(sed '1,/^# titulo$/d' "$orden" | grep -c .) en los contactos y $(grep -c . "$hosts") hosts."
for una in "$orden" "$hosts"; do
    nombre="$(basename "$una")"
    if [ -n "$destino" ]; then
        cp "$una" "$destino/$nombre"
    elif ! cmp -s "$una" "$guardadas/$nombre"; then
        falla "«$nombre» no es la guardada: $(diff "$una" "$guardadas/$nombre" 2> /dev/null | grep -c '^[<>]' || true) líneas distintas. SHA-256 de la de aquí: $(sha256sum < "$una" | cut -d ' ' -f 1)."
    fi
done
[ -n "$destino" ] || di "Son las guardadas en app/src/test/resources/orden, byte a byte."
