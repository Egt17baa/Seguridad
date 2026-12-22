#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): shared by the scripts of the emulator job; it is sourced, never run.
#
# What reaches the log: fixed texts, counts and the harness's own one-line result. Never logcat (only how many «Fatal
# signal» lines of one process it has, counted inside the emulator), a crash report, a whole screen of Clavero or a
# screenshot. Every datum in the emulator is invented.

SDK="${ANDROID_HOME:?falta ANDROID_HOME}"
SERIE="${EMULADOR_SERIE:-emulator-5554}"
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
trabajo="${RUNNER_TEMP:?falta RUNNER_TEMP}/emulador"
# How long a screen may take, in seconds.
ESPERA="${EMULADOR_ESPERA:-90}"
# The certificate of app/debug.keystore, the public test key (the same constant as in build-apk.yml).
HUELLA_DE_PRUEBA="C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834"
mkdir -p "$trabajo"

di() { echo "$*"; if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "- $*" >> "$GITHUB_STEP_SUMMARY"; fi; }
# To stderr (GitHub reads its commands there too): inside a $(…) it would be lost.
falla() { echo "::error::$*" >&2; if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "- **FALLA:** $*" >> "$GITHUB_STEP_SUMMARY"; fi; exit 1; }
titulo() { echo "== $* =="; if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then printf '\n### %s\n\n' "$*" >> "$GITHUB_STEP_SUMMARY"; fi; }

# Never waits for ever: an adb that hangs is a failure.
adb_() { timeout "${ADB_TOPE:-120}" "$SDK/platform-tools/adb" -s "$SERIE" "$@"; }
py() { python3 -I "$raiz/scripts/emulador/emulador.py" "$@"; }

# build-tools of the runner, the newest one.
herramienta() {
    local dir
    dir="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -n 1)"
    [ -x "$dir$1" ] || falla "No está $1 en build-tools."
    echo "$dir$1"
}

# A `const val` of the app's sources, so the scripts never keep their own copy of a text.
texto_de() {
    local valor
    valor="$(py constante "$1" "$raiz/$2")" || falla "No está $1 en $2."
    echo "$valor"
}

# The screen as uiautomator sees it (FLAG_SECURE does not stop it), only in $trabajo.
pantalla() {
    rm -f "$trabajo/ui.xml"
    adb_ shell 'rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml' > /dev/null 2>&1 || return 1
    adb_ exec-out cat /data/local/tmp/ui.xml > "$trabajo/ui.xml" 2> /dev/null && [ -s "$trabajo/ui.xml" ]
}
se_ve() { py centro "$trabajo/ui.xml" "$1" > /dev/null 2>&1; }
toca() {
    local xy
    xy="$(py centro "$trabajo/ui.xml" "$1")" || return 1
    # shellcheck disable=SC2086
    adb_ shell input tap $xy
}
# espera_texto <text>: until a node with that exact text is on the screen; 1 if it never is.
espera_texto() {
    local fin=$((SECONDS + ESPERA))
    while [ "$SECONDS" -lt "$fin" ]; do
        if pantalla && se_ve "$1"; then return 0; fi
        sleep 1
    done
    return 1
}

pid_de() { adb_ shell pidof "$1" | tr -d '\r' || true; }

# The reports of a crash, as root: the tombstones, their copies in DropBox and the lines debuggerd writes in the log.
# cuenta <what> <shell command>: its number, or a failure: a count that cannot be read never counts as zero.
cuenta() {
    local n
    n="$(adb_ shell "$2" | tr -d '\r ')" || true
    [[ "$n" =~ ^[0-9]+$ ]] || falla "No se puede contar: $1."
    echo "$n"
}
# Each one reads first and counts after, so what cannot be read prints nothing instead of a zero: a directory that ls
# refuses, or a log that fails or is empty (it goes to a file inside the emulator, deleted at once).
hay_tombstones() { cuenta "los tombstones" 'f="$(ls /data/tombstones/)" && echo "$f" | grep -c .'; }
tombstones_de() { cuenta "los tombstones de $1" "ls /data/tombstones/ > /dev/null && grep -r -l -F $1 /data/tombstones/ | grep -c ."; }
en_dropbox() { cuenta "las entradas de DropBox" 'f="$(ls /data/system/dropbox/)" && echo "$f" | grep -c SYSTEM_TOMBSTONE'; }
senales_fatales() { cuenta "las líneas del registro" "logcat -d -b main,crash > /data/local/tmp/registro && [ -s /data/local/tmp/registro ] && grep -a -c 'Fatal signal .* pid $1 ' /data/local/tmp/registro; rm -f /data/local/tmp/registro"; }

# detectores_ven <what> <package> <pid> <entries in DropBox before>: the control of the three: that process was closed by a
# signal without the core's guard, and each of them must see it, or seeing nothing afterwards would prove nothing.
detectores_ven() {
    local fin=$((SECONDS + ESPERA)) informes registro dropbox
    while :; do
        informes="$(tombstones_de "$2")"
        registro="$(senales_fatales "$3")"
        dropbox="$(en_dropbox)"
        if [ "$informes" -gt 0 ] && [ "$registro" -gt 0 ] && [ "$dropbox" -gt "$4" ]; then break; fi
        if [ "$SECONDS" -ge "$fin" ]; then
            [ "$informes" -gt 0 ] || falla "$1: el detector de tombstones no ve ninguno de $2."
            [ "$registro" -gt 0 ] || falla "$1: no hay ninguna línea «Fatal signal» de ese proceso: el detector no vale."
            falla "$1: DropBox no tiene ninguna entrada nueva: el detector no vale."
        fi
        sleep 1
    done
    informes="$(hay_tombstones)"
    [ "$informes" -gt 0 ] || falla "$1: el detector de tombstones no ve el que hay."
}

# The newest close Android has on record of a package (ApplicationExitInfo #0), whole.
ultimo_cierre() {
    adb_ shell dumpsys activity exit-info "$1" | tr -d '\r' | awk '/ApplicationExitInfo #0:/ { dentro = 1; next } /ApplicationExitInfo #1:/ { dentro = 0 } dentro' || true
}
marca_de() { grep -o 'reason=.*status=-\?[0-9]*' <<< "$1" | sed -n 1p || true; }

# sin_informe <what> <package> <pid> <signal> <entries in DropBox before>: that process was closed by the core's guard
# (nucleo/src/cierre.rs: an exit of its own with status 128 + signal) and Android kept no report of it. Twenty seconds,
# fixed: debuggerd needs far less, and waiting for something that must not come cannot end earlier.
sin_informe() {
    local ultimo n
    sleep 20
    ultimo="$(ultimo_cierre "$2")"
    grep -q "pid=$3 " <<< "$ultimo" || falla "$1: Android no apunta el cierre de ese proceso."
    grep -Eq " reason=1 .*status=$((128 + $4))( |$)" <<< "$ultimo" || falla "$1: el cierre no lleva la marca de la guarda ($(marca_de "$ultimo"))."
    n="$(hay_tombstones)"
    [ "$n" = 0 ] || falla "$1: hay $n archivos en /data/tombstones ($(tombstones_de "$2") con el nombre de $2)."
    n="$(senales_fatales "$3")"
    [ "$n" = 0 ] || falla "$1: debuggerd ha escrito en el registro ($n líneas)."
    n="$(en_dropbox)"
    [ "$n" = "$5" ] || falla "$1: DropBox tiene $((n - $5)) entradas nuevas."
    di "$1: $(marca_de "$ultimo"); ningún tombstone, ninguna línea «Fatal signal» y ninguna entrada nueva en DropBox."
}

# The APK must carry the public test key (never the upload key), not be debuggable, and be the package given.
comprobar_apk() {
    local apk="$1" paquete="$2" huella ficha archivos
    [ -f "$apk" ] || falla "No está el APK $apk."
    ficha="$("$(herramienta aapt2)" dump badging "$apk")"
    grep -q "^package: name='$paquete'" <<< "$ficha" || falla "El APK no es $paquete."
    if grep -q '^application-debuggable' <<< "$ficha"; then falla "El APK de $paquete es debuggable."; fi
    huella="$("$(herramienta apksigner)" verify --print-certs "$apk" | awk '/certificate SHA-256 digest/ && !n++ { print toupper($NF) }')"
    [ "$huella" = "$HUELLA_DE_PRUEBA" ] || falla "El APK de $paquete no está firmado con la clave pública de prueba."
    # Read whole, never into «| grep -q»: with pipefail, its early exit would fail the pipe now and then (SIGPIPE).
    archivos="$(unzip -Z1 "$apk")"
    grep -qxF "lib/x86_64/libclavero_nucleo.so" <<< "$archivos" || falla "El APK de $paquete no lleva el núcleo para x86_64."
}

instala() {
    adb_ uninstall "$2" > /dev/null 2>&1 || true
    adb_ install "$1" > "$trabajo/instala.txt" 2>&1 || falla "No se ha podido instalar $2: $(tail -n 1 "$trabajo/instala.txt")"
}
