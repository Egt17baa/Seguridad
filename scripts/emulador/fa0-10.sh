#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), FA0-10: what Android keeps when the core aborts, the owner's test of fa0-10-abort.md
# §4 in the emulator, three times:
#
#   bash scripts/emulador/fa0-10.sh Clavero-prueba-abort.apk
#
# Each time it presses «Provocar el cierre», checks that a new native crash of that very process is on record
# (ApplicationExitInfo, reason 5), counts the invented patterns in its tombstone (as root), and presses «Leer el informe»,
# whose line must say the same. This is the «before» (no mechanism yet), that is, the positive control: it passes only if
# the patterns are found, both ways, all three times. «No encontrado», a crash that is not the test's, a report that
# cannot be read or two counts that differ fail: none of them ever counts as a clean report.
# When there is a mechanism, its «after» needs its own mode, and that mode needs this same control green in the same run.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: fa0-10.sh <apk de prueba-abort>}"
paquete="io.github.egt17baa.seguridad.pruebaabort"
fuente="app/src/pruebaAbort/java/app/seguridad/pruebaabort/InformeDeCierre.kt"
provocar="$(texto_de PROVOCAR "$fuente")"
leer="$(texto_de LEER "$fuente")"

titulo "FA0-10: lo que queda al abortar («antes», sin mecanismo)"
py autoprueba
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"

tombstones() { adb_ shell 'ls /data/tombstones/ 2>/dev/null' | tr -d '\r' | grep '\.pb$' | sort || true; }
abre() { adb_ shell am start -W -n "$paquete/app.seguridad.pruebaabort.PruebaAbortActivity" > /dev/null 2>&1 || falla "No se abre la app de prueba."; }

# Why there is no result: the texts of that app (InformeDeCierre.kt) are fixed and carry no data.
aviso() {
    local inicio
    for inicio in "Android no " "No " "El informe " "El núcleo no " "Esta prueba necesita " "Esta app no tiene "; do
        if py empieza "$trabajo/ui.xml" "$paquete" "$inicio" 2> /dev/null; then return 0; fi
    done
    echo "sin aviso"
}

for n in 1 2 3; do
    # Only this crash's report: the app of the test is the only one whose reports matter here.
    adb_ shell 'rm -f /data/tombstones/*'
    abre
    espera_texto "$provocar" || falla "Vez $n: no sale el botón «$provocar»."
    pid="$(pid_de "$paquete")"
    [[ "$pid" =~ ^[0-9]+$ ]] || falla "Vez $n: la app de prueba no tiene un proceso."
    toca "$provocar"
    fin=$((SECONDS + ESPERA))
    while [ "$(pid_de "$paquete")" = "$pid" ]; do
        [ "$SECONDS" -lt "$fin" ] || falla "Vez $n: la app de prueba no se ha cerrado ($(pantalla; aviso))."
        sleep 1
    done

    # The crash on record is this process's: the newest of the package, native, with its pid.
    ultimo=""
    motivo="sin registro"
    while [ "$SECONDS" -lt "$fin" ]; do
        ultimo="$(adb_ shell dumpsys activity exit-info "$paquete" | tr -d '\r' | awk '/ApplicationExitInfo #0:/ { dentro = 1; next } /ApplicationExitInfo #1:/ { exit } dentro' || true)"
        if grep -q "pid=$pid " <<< "$ultimo" && grep -q "reason=5 " <<< "$ultimo"; then break; fi
        if grep -q "pid=$pid " <<< "$ultimo"; then motivo="$(grep -o 'reason=.*status=[0-9]*' <<< "$ultimo" | head -n 1 || true)"; fi
        ultimo=""
        sleep 1
    done
    [ -n "$ultimo" ] || falla "Vez $n: Android no apunta un cierre del núcleo (reason 5) de ese proceso ($motivo)."

    # Its tombstone, as root. The package name in it says it is this app's.
    cuenta=""
    while [ "$SECONDS" -lt "$fin" ]; do
        for t in $(tombstones); do
            adb_ exec-out cat "/data/tombstones/$t" > "$trabajo/informe.pb"
            cuenta="$(py patron "$trabajo/informe.pb" "$paquete")"
            rm -f "$trabajo/informe.pb"
            if [[ "$cuenta" == *"app=1" ]]; then break 2; fi
            cuenta=""
        done
        sleep 1
    done
    [ -n "$cuenta" ] || falla "Vez $n: no hay ningún tombstone de la app de prueba."

    abre
    espera_texto "$leer" || falla "Vez $n: no sale el botón «$leer»."
    toca "$leer"
    linea=""
    fin=$((SECONDS + ESPERA))
    while [ "$SECONDS" -lt "$fin" ]; do
        if pantalla && linea="$(py empieza "$trabajo/ui.xml" "$paquete" "Informe del ")"; then break; fi
        linea=""
        sleep 1
    done
    [ -n "$linea" ] || falla "Vez $n: la app no da el recuento del informe ($(aviso))."
    di "Vez $n. La app: $linea"
    di "Vez $n. El tombstone, con adb root: $cuenta"

    [[ "$linea" == *", de esta app."* ]] || falla "Vez $n: el informe que lee la app no es el de la prueba."
    if ! [[ "$linea" =~ encontrado\ [0-9]+\ (vez|veces)\ \(pila:\ ([0-9]+),\ montón:\ ([0-9]+),\ registro:\ ([0-9]+)\) ]]; then
        falla "Vez $n: «no encontrado» sin control positivo. No quiere decir que el informe esté limpio: la prueba no vale."
    fi
    app="pila=${BASH_REMATCH[2]} monton=${BASH_REMATCH[3]} registro=${BASH_REMATCH[4]} app=1"
    [ "$app" != "pila=0 monton=0 registro=0 app=1" ] || falla "Vez $n: el recuento de la app es cero: la prueba no vale."
    [ "$app" = "$cuenta" ] || falla "Vez $n: la app y el tombstone no cuentan lo mismo."
    adb_ shell am force-stop "$paquete"
done
adb_ uninstall "$paquete" > /dev/null
di "**Control positivo: encontrado las tres veces.** El informe de cierre guarda memoria del núcleo cuando aborta."
