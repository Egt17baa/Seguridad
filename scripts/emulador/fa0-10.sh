#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), FA0-10: what Android keeps when the core crashes, without and with its guard
# (nucleo/src/cierre.rs, the «cierre sin informe»; R6-4 of director-1.6-cierre.md). One APK, one run:
#
#   bash scripts/emulador/fa0-10.sh Clavero-prueba-abort.apk
#
# 1. The control, three times: the core puts back the handlers there were before its guard and aborts. A new native crash of
#    that very process must be on record (ApplicationExitInfo, reason 5), its tombstone (as root) must hold the invented
#    patterns, the app must count the same, and the two other detectors must see it: the «Fatal signal» line of that process
#    and a new entry in DropBox. «No encontrado», a crash that is not the test's, two counts that differ or a detector
#    that sees nothing fail: without this control, finding nothing afterwards would prove nothing.
# 2. The guard, three times per mode (abort, a write to null, the compiler's trap): the close has the guard's mark and none
#    of the detectors sees anything (sin_informe in comun.sh). The app must say the same.
# 3. ART, with the app compiled ahead of time: null accesses, stack overflows and collections still work under the guard.
# 4. For information only: whether the report comes back with debug.ignoreappsignalhandler, for who debugs.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: fa0-10.sh <apk de prueba-abort>}"
paquete="io.github.egt17baa.seguridad.pruebaabort"
fuente="app/src/pruebaAbort/java/app/seguridad/pruebaabort/InformeDeCierre.kt"
leer="$(texto_de LEER "$fuente")"
control="$(texto_de PROVOCAR_CONTROL "$fuente")"

titulo "FA0-10: lo que queda cuando falla el núcleo, sin la guarda y con ella"
py autoprueba
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"

tombstones() { adb_ shell 'ls /data/tombstones/ 2>/dev/null' | tr -d '\r' | grep '\.pb$' | sort || true; }
abre() { adb_ shell am start -W -n "$paquete/app.seguridad.pruebaabort.PruebaAbortActivity" > /dev/null 2>&1 || falla "No se abre la app de prueba."; }

# Why there is no result: the texts of that app (InformeDeCierre.kt) are fixed and carry no data.
aviso() {
    local inicio
    for inicio in "Android no " "No " "El informe " "El último cierre" "El núcleo no " "Cierre del " "Esta prueba necesita " "Esta app no tiene "; do
        if py empieza "$trabajo/ui.xml" "$paquete" "$inicio" 2> /dev/null; then return 0; fi
    done
    echo "sin aviso"
}

# cierra <what> <button>: presses it in a new process, waits until that process is gone and leaves its pid in $pid.
cierra() {
    local fin
    abre
    espera_texto "$2" || falla "$1: no sale el botón «$2»."
    pid="$(pid_de "$paquete")"
    [[ "$pid" =~ ^[0-9]+$ ]] || falla "$1: la app de prueba no tiene un proceso."
    toca "$2"
    fin=$((SECONDS + ESPERA))
    while [ "$(pid_de "$paquete")" = "$pid" ]; do
        [ "$SECONDS" -lt "$fin" ] || falla "$1: la app de prueba no se ha cerrado ($(pantalla; aviso))."
        sleep 1
    done
}

# lee <what> <start of the line>: opens the app again, presses «Leer el informe» and leaves its line in $linea.
lee() {
    local fin
    abre
    espera_texto "$leer" || falla "$1: no sale el botón «$leer»."
    toca "$leer"
    linea=""
    fin=$((SECONDS + ESPERA))
    while [ "$SECONDS" -lt "$fin" ]; do
        if pantalla && linea="$(py empieza "$trabajo/ui.xml" "$paquete" "$2")"; then break; fi
        linea=""
        sleep 1
    done
    [ -n "$linea" ] || falla "$1: la app no da la línea que se espera ($(aviso))."
    di "$1. La app: $linea"
}

for n in 1 2 3; do
    # Only this crash's report: the app of the test is the only one whose reports matter here.
    adb_ shell 'rm -f /data/tombstones/*'
    dropbox="$(en_dropbox)"
    cierra "Control $n" "$control"
    fin=$((SECONDS + ESPERA))

    # The crash on record is this process's: the newest of the package, native, with its pid.
    ultimo=""
    motivo="sin registro"
    while [ "$SECONDS" -lt "$fin" ]; do
        ultimo="$(ultimo_cierre "$paquete")"
        if grep -q "pid=$pid " <<< "$ultimo" && grep -q "reason=5 " <<< "$ultimo"; then break; fi
        if grep -q "pid=$pid " <<< "$ultimo"; then motivo="$(marca_de "$ultimo")"; fi
        ultimo=""
        sleep 1
    done
    [ -n "$ultimo" ] || falla "Control $n: Android no apunta un cierre del núcleo (reason 5) de ese proceso ($motivo)."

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
    [ -n "$cuenta" ] || falla "Control $n: no hay ningún tombstone de la app de prueba."

    # The other two detectors must see it too.
    visto="$(hay_tombstones)"
    [ "$visto" != 0 ] || falla "Control $n: el detector de tombstones no ve el que hay."
    visto="$(senales_fatales "$pid")"
    [ "$visto" != 0 ] || falla "Control $n: no hay ninguna línea «Fatal signal» de ese proceso: el detector no vale."
    while :; do
        visto="$(en_dropbox)"
        if [ "$visto" -gt "$dropbox" ]; then break; fi
        [ "$SECONDS" -lt "$fin" ] || falla "Control $n: DropBox no tiene ninguna entrada nueva: el detector no vale."
        sleep 1
    done

    lee "Control $n" "Informe del "
    di "Control $n. El tombstone, con adb root: $cuenta; también lo ven el registro y DropBox."

    [[ "$linea" == *", de esta app."* ]] || falla "Control $n: el informe que lee la app no es el de la prueba."
    if ! [[ "$linea" =~ encontrado\ [0-9]+\ (vez|veces)\ \(pila:\ ([0-9]+),\ montón:\ ([0-9]+),\ registro:\ ([0-9]+)\) ]]; then
        falla "Control $n: «no encontrado» sin control positivo. No quiere decir que el informe esté limpio: la prueba no vale."
    fi
    app="pila=${BASH_REMATCH[2]} monton=${BASH_REMATCH[3]} registro=${BASH_REMATCH[4]} app=1"
    [ "$app" != "pila=0 monton=0 registro=0 app=1" ] || falla "Control $n: el recuento de la app es cero: la prueba no vale."
    [ "$app" = "$cuenta" ] || falla "Control $n: la app y el tombstone no cuentan lo mismo."
    adb_ shell am force-stop "$paquete"
done
di "**Control: encontrado las tres veces.** Sin la guarda, el informe de cierre guarda memoria del núcleo."
# Android copies each tombstone to DropBox twice (text and protobuf): the last control's must be there before counting.
sleep 10

# The trap is SIGILL on x86_64, the emulator's processor.
for modo in "PROVOCAR_ABORTO 6" "PROVOCAR_NULO 11" "PROVOCAR_TRAMPA 4"; do
    read -r nombre senal <<< "$modo"
    boton="$(texto_de "$nombre" "$fuente")"
    for n in 1 2 3; do
        que="$boton, $n"
        adb_ shell 'rm -f /data/tombstones/*'
        dropbox="$(en_dropbox)"
        cierra "$que" "$boton"
        sin_informe "$que" "$paquete" "$pid" "$senal" "$dropbox"
        lee "$que" "Cierre del "
        [[ "$linea" == *" por la guarda: señal $senal ("*"), estado $((128 + senal)). Android no tiene ningún informe de él." ]] \
            || falla "$que: la app no dice lo mismo que el sistema."
        adb_ shell am force-stop "$paquete"
    done
done
di "**Con la guarda: ningún informe, tres veces en cada modo.**"

adb_ shell cmd package compile -m speed -f "$paquete" > "$trabajo/compila.txt" 2>&1 || true
grep -q "^Success" "$trabajo/compila.txt" || falla "ART: no se ha podido compilar la app de prueba."
art="$(texto_de COMPROBAR_ART "$fuente")"
bien="$(texto_de ART_BIEN "$fuente")"
abre
espera_texto "$art" || falla "ART: no sale el botón «$art»."
pid="$(pid_de "$paquete")"
toca "$art"
espera_texto "$bien" || falla "ART: no sale el resultado bueno ($(py empieza "$trabajo/ui.xml" "$paquete" "ART falla" 2> /dev/null || echo "sin resultado"); $(marca_de "$(ultimo_cierre "$paquete")"))."
[ "$(pid_de "$paquete")" = "$pid" ] || falla "ART: la app de prueba se ha cerrado."
di "$bien"
adb_ shell am force-stop "$paquete"

# For information only, in a subshell: nothing here fails the run.
adb_ shell setprop debug.ignoreappsignalhandler 1 || true
medido="$(
    GITHUB_STEP_SUMMARY=""
    adb_ shell 'rm -f /data/tombstones/*'
    cierra "Depuración" "$(texto_de PROVOCAR_ABORTO "$fuente")"
    sleep 20
    echo "$(marca_de "$(ultimo_cierre "$paquete")"), $(hay_tombstones) archivos en /data/tombstones"
)" 2> /dev/null || medido="no se ha podido medir"
di "Informativo, abortar con la guarda y debug.ignoreappsignalhandler a 1: $medido."
adb_ shell setprop debug.ignoreappsignalhandler 0 || true
adb_ uninstall "$paquete" > /dev/null
