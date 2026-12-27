#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.4: the canary (§9.4 of the design). The test app canario makes a vault with invented data, uses it and locks it,
# and after each step its core looks for those data in the memory of the process (nucleo/src/canario.rs). One APK, one run:
#
#   bash scripts/emulador/canario.sh Clavero-canario.apk
#
# The app writes its result in its own folder, which only root reads: counts and names of the needles, never a datum. Its dump of
# the Java heap is read and deleted in the emulator by the app itself, and this script fails if it is still there.
#
# What makes the rest worth something has to be right, or this fails: every needle was written down, a copy of each left on
# purpose is seen in a block, in a stack (the main one too) and in the Java heap, reading them from Kotlin leaves no copies, and all
# the memory was read but for a closed list. The keys must not be in the Java heap either (R68-3). The other leaks
# are told and do not fail it yet (`informa`): today they are the expected red of the plan. The gate of each stretch of part 3
# moves them to `exige`.
#
# CANARIO_SIN_RESERVAS=1, only by hand: the trial of R68-5, with no pool of buffers in kotlinx.serialization. The CI never sets it.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: canario.sh <apk de la variante canario>}"
paquete="io.github.egt17baa.clavero.canario"
carpeta="/data/data/$paquete/files"
resultado="$trabajo/canario.txt"
exige="agujas controles portapapeles contaminacion cobertura claves-java"
informa="bloqueada java"

titulo "El canario: qué queda en la memoria"
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"
[ "${CANARIO_SIN_RESERVAS:-}" != 1 ] || adb_ shell touch "/data/data/$paquete/sin-reservas" || falla "No se puede pedir la prueba sin reservas."
adb_ shell am start -W -n "$paquete/app.seguridad.canario.CanarioActivity" > /dev/null 2>&1 || falla "No se abre la app de prueba."
pid="$(pid_de "$paquete")"
[ -n "$pid" ] || falla "La app de prueba no sigue abierta."

# The result appears whole, when the walk ends, or not at all.
fin=$((SECONDS + ${CANARIO_TOPE:-1200}))
until [ "$(adb_ shell "[ -f $carpeta/canario.txt ] && echo si" | tr -d '\r')" = si ]; do
    [ "$SECONDS" -lt "$fin" ] || falla "El recorrido no acaba en ${CANARIO_TOPE:-1200} s."
    [ "$(pid_de "$paquete")" = "$pid" ] || falla "La app de prueba se ha cerrado a mitad del recorrido."
    sleep 5
done
adb_ exec-out cat "$carpeta/canario.txt" > "$resultado"
# The result itself has to be in the list: an ls that fails would say that nothing is left.
listado="$(adb_ shell "ls $carpeta" | tr -d '\r')" || falla "No se puede mirar qué ha dejado la app de prueba."
grep -qx 'canario\.txt' <<< "$listado" || falla "No se puede mirar qué ha dejado la app de prueba."
restos="$(grep -E '^canario\.hprof|^canario\.sgbak' <<< "$listado" || true)"
adb_ uninstall "$paquete" > /dev/null
[ -z "$restos" ] || falla "La app de prueba ha dejado su volcado o su copia."
[ "$(tail -n 1 "$resultado")" = FIN ] || falla "El resultado no está entero."

while IFS= read -r linea; do
    case "$linea" in
        FIN) ;;
        "ERROR "*) falla "El recorrido no acaba: ${linea#ERROR }" ;;
        "VEREDICTO "* | "Leer la memoria "* | "Tras "* | "Contaminación, "* | "Control en "* | "El volcado de Java"* | "En el volcado de Java"* | "Mostrado, "* | "Del portapapeles, "* | "Reservas de kotlinx.serialization: "* | "  "*) di "$linea" ;;
        *) falla "El resultado tiene una línea que no se espera." ;;
    esac
done < "$resultado"

# The normal run never carries the trial, and the trial never passes for it.
reservas="$(grep -c '^Reservas de kotlinx.serialization: ninguna' "$resultado" || true)"
[ "$reservas" = "${CANARIO_SIN_RESERVAS:-0}" ] || falla "La prueba sin reservas no es la que se ha pedido."

for que in $exige; do
    linea="$(grep "^VEREDICTO $que: " "$resultado" || true)"
    case "$linea" in
        "VEREDICTO $que: BIEN") ;;
        "VEREDICTO $que: MAL. "*) falla "${linea#VEREDICTO }" ;;
        *) falla "No hay veredicto de «$que»." ;;
    esac
done
for que in $informa; do
    linea="$(grep "^VEREDICTO $que: " "$resultado" || true)"
    case "$linea" in
        "VEREDICTO $que: BIEN") di "Informativo, $que: BIEN sin que se esperase. Si se repite, pásalo a exige en la puerta de su tramo."; echo "::warning::El canario da BIEN en «$que», que era un rojo esperado." ;;
        "VEREDICTO $que: MAL. "*) di "Informativo, $que: rojo esperado hasta la puerta de su tramo de la parte 3. ${linea#VEREDICTO "$que": MAL. }" ;;
        *) falla "No hay veredicto de «$que»." ;;
    esac
done
