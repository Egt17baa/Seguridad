#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.4: the canary (§9.4 of the design). The test app canario makes a vault with invented data, uses it and locks it,
# and after each step its core looks for those data in the memory of the process (nucleo/src/canario.rs). One APK and how many times (R79), one by default:
#
#   bash scripts/emulador/canario.sh Clavero-canario.apk [5]
#
# Each time it is installed anew. They are all done even if one fails, and any in red is red.
#
# The app writes its result in its own folder, which only root reads: counts and names of the needles, never a datum. Its dump of
# the Java heap is read and deleted in the emulator by the app itself, and this script fails if it is still there.
#
# What makes the rest worth something has to be right, or this fails: every needle was written down, a copy of each left on
# purpose is seen in a block, in a stack (the main one too) and in the Java heap, reading them from Kotlin leaves no copies, and all
# the memory was read but for a closed list. The keys must not be in the Java heap either (R68-3). The other leaks
# are told and do not fail it yet (`informa`): today they are the expected red of the plan. The gate of each stretch of part 3
# moves them to `exige`.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: canario.sh <apk de la variante canario> [pasadas]}"
pasadas="${2:-1}"
[[ "$pasadas" =~ ^[1-9][0-9]?$ ]] || falla "uso: canario.sh <apk de la variante canario> [pasadas, de 1 a 99]"
paquete="io.github.egt17baa.clavero.canario"
carpeta="/data/data/$paquete/files"
resultado="$trabajo/canario.txt"
exige="agujas controles portapapeles contaminacion cobertura claves-java"
informa="bloqueada java"

# One time: installs it, reads its result and judges it. `falla` ends only this one.
una() {
    instala "$apk" "$paquete"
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
            "VEREDICTO "* | "Leer la memoria "* | "Tras "* | "Contaminación, "* | "Control en "* | "El volcado de Java"* | "En el volcado de Java"* | "Mostrado, "* | "Del portapapeles, "* | "Reservas de kotlinx.serialization: ninguna." | "  "*) di "$linea" ;;
            *) falla "El resultado tiene una línea que no se espera." ;;
        esac
    done < "$resultado"
    # With pools, pieces of the vault would be in them (core/Json.kt).
    grep -qxF "Reservas de kotlinx.serialization: ninguna." "$resultado" || falla "No consta que kotlinx.serialization no guarde búferes."
    # The two dumps that `java` and `claves-java` judge (R79).
    for cual in "tras abrir y bloquear sin más" "con la bóveda bloqueada"; do
        grep -q "^El volcado de Java, $cual: " "$resultado" || falla "Falta el volcado de Java, $cual."
    done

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
            # With no pools, `java` is expected green (R79): it is told until the CI gives it five times in each Android.
            "VEREDICTO java: BIEN") di "Informativo, java: BIEN." ;;
            "VEREDICTO java: MAL. "*) di "Informativo, java: MAL. ${linea#VEREDICTO java: MAL. }"; echo "::warning::El canario da MAL en «java»: con las reservas a 0 no se esperaba, vuelve al director (R79)." ;;
            "VEREDICTO $que: BIEN") di "Informativo, $que: BIEN sin que se esperase. Si se repite, pásalo a exige en la puerta de su tramo."; echo "::warning::El canario da BIEN en «$que», que era un rojo esperado." ;;
            "VEREDICTO $que: MAL. "*) di "Informativo, $que: rojo esperado hasta la puerta de su tramo de la parte 3. ${linea#VEREDICTO "$que": MAL. }" ;;
            *) falla "No hay veredicto de «$que»." ;;
        esac
    done
}

titulo "El canario: qué queda en la memoria"
comprobar_apk "$apk" "$paquete"
rojas="" verdes=""
for ((n = 1; n <= pasadas; n++)); do
    di "Pasada $n de $pasadas."
    rm -f "$resultado"
    desde="$SECONDS"
    # Not in an `if` nor before a `||`: there, `set -e` would do nothing inside.
    set +e
    (set -e; una)
    acaba=$?
    set -e
    di "La pasada $n ha tardado $((SECONDS - desde)) s."
    # One in red proves nothing, whatever its other verdicts say.
    if [ "$acaba" != 0 ]; then rojas+=" $n"; continue; fi
    for que in $informa; do if grep -qxF "VEREDICTO $que: BIEN" "$resultado"; then verdes+="$que"$'\n'; fi; done
done
for que in $informa; do di "Informativo, $que: BIEN en $(grep -cxF "$que" <<< "$verdes" || true) de $pasadas${rojas:+, sin contar las que están en rojo}."; done
[ -z "$rojas" ] || falla "De $pasadas pasadas, en rojo:$rojas."
