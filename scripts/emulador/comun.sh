#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): shared by the scripts of the emulator job; it is sourced, never run.
#
# What reaches the log: fixed texts, counts and the harness's own one-line result. Never logcat (only how many «Fatal
# signal» lines of one process it has, counted inside the emulator, two counts about the process of its test
# program, and eight about the taps that Android drops), a crash report, a whole screen of Clavero or a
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

# The screen as uiautomator sees it (FLAG_SECURE does not stop it), only in $trabajo. pantalla_ventanas has every window,
# the keyboard's included; pantalla, only the active one. 1 if it could not be read, with why in $sin_pantalla: that is not a
# screen without the app (CI #197). `uiautomator dump` may end well without a file when the screen does not keep still for a
# second or has no active window (DumpCommand.java), and `exec-out cat` gives the error of cat as if it were the file: so what
# counts is a whole dump. $sin_pantalla never says what is on the screen, only words of uiautomator's own.
sin_pantalla=""
pantalla() {
    local dice="" codigo=0 archivo
    sin_pantalla=""
    rm -f "$trabajo/ui.xml"
    dice="$(adb_ shell "rm -f /data/local/tmp/ui.xml; uiautomator dump ${1:-} /data/local/tmp/ui.xml 2>&1; echo codigo=\$?; if [ -s /data/local/tmp/ui.xml ]; then echo archivo=si; else echo archivo=no; fi" 2>&1)" || codigo=$?
    archivo="$(tr -d '\r' <<< "$dice" | sed -n 's/^archivo=//p' | tail -n 1)"
    if [ "$codigo" = 0 ] && [ "$archivo" != no ]; then
        adb_ exec-out cat /data/local/tmp/ui.xml > "$trabajo/ui.xml" 2> /dev/null || true
        if py volcado "$trabajo/ui.xml" > /dev/null 2>&1; then return 0; fi
    fi
    rm -f "$trabajo/ui.xml"
    sin_pantalla="$(por_que_no_se_lee "$codigo" "${archivo:-sin saber}" "$dice")"
    return 1
}
# por_que_no_se_lee <code of adb> <file: si, no> <what uiautomator says>
por_que_no_se_lee() {
    local dice="$3" suyo que
    suyo="$(tr -d '\r' <<< "$dice" | sed -n 's/^codigo=\([0-9]*\)$/\1/p' | tail -n 1)"
    if [ "$1" = 124 ]; then que="uiautomator no acaba en ${ADB_TOPE:-120} s"
    elif [[ "$dice" == *"could not get idle state"* ]]; then que="la pantalla no se queda quieta (could not get idle state)"
    elif [[ "$dice" == *"null root node"* ]]; then que="no hay ventana activa (null root node)"
    else
        # Only the name of the exception: its message is not ours.
        que="$(grep -oE '[A-Za-z]+(Exception|Error)\b' <<< "$dice" | sed -n 1p || true)"
        que="${que:-uiautomator no dice por qué}"
    fi
    echo "$que; código ${suyo:-ninguno}, adb $1, archivo: $2"
}
pantalla_ventanas() { pantalla --windows; }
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

# marcos_del_nucleo <pid> <place>: of PuenteSolo, the test program of FA0-10, never of Clavero: how many frames of the core there were in the
# stack of each OutOfMemoryError, which ART writes in the log, the fewest and the most. Nothing goes to a file, and what is not two
# numbers fails and is not printed. A stack ends where the number of the frame does not grow, so it does not need its first line, which
# the log may lose. The .so is loaded from inside the APK, so its frames name base.apk and the
# <place> where it begins there (py posicion). The code of the test app names base.apk too, and in Android 16 with an offset of its own
# (R65-4): only the place tells them apart. Without it, 0 0.
marcos_del_nucleo() { local m; m="$(adb_ shell "logcat -d -v threadtime --pid=$1 | awk 'function c(t) { if (n[t]) { if (!a || n[t] < a) a = n[t]; if (n[t] > m) m = n[t] } n[t] = 0 } match(\$0, /native: #[0-9]+/) { k = substr(\$0, RSTART + 9, RLENGTH - 9) + 0; if (k <= p[\$4]) c(\$4); p[\$4] = k; if (\$0 ~ /\/base\.apk \(offset $2\)/) n[\$4]++ } END { for (t in n) c(t); print a + 0, m + 0 }'" | tr -d '\r')" || m=""; [[ "$m" =~ ^[0-9]+\ [0-9]+$ ]] || falla "El recuento de marcos no son dos cifras."; echo "$m"; }

# motivos_del_toque <seconds>: how many times Android has written each reason to drop a tap since that many seconds ago (InputDispatcher.cpp of
# Android 13 and 16; R65-6). Its lines may name other windows, so only eight numbers leave the emulator: the lines read, and the seven
# reasons below. It never fails and decides nothing. Nothing read is not a zero; and all zeros do not prove that the app got the tap.
motivos_del_toque() { local m t a b c e f g h; m="$(adb_ shell "logcat -d -v epoch | awk -v d=\$((\$(date +%s) - $1)) '\$1 >= d { t++ } \$1 >= d && / InputDispatcher *:/ { if (/touchable window|touched window|no targets/) a++; else if (/stale/) b++; else if (/paused/) c++; else if (/not respon/) e++; else if (/untrusted touch/) f++; else if (/dispatch is disabled/) g++; else if (/[Dd]ropp|Not sending/) h++ } END { print t+0, a+0, b+0, c+0, e+0, f+0, g+0, h+0 }'" 2> /dev/null | tr -d '\r')" || m=""; [[ "$m" =~ ^[1-9][0-9]*(\ [0-9]+){7}$ ]] || { echo "los descartes de Android: no se lee"; return 0; }; read -r t a b c e f g h <<< "$m"; echo "descartes que apunta Android desde el toque: sin ventana $a, caducado $b, en pausa $c, no responde $e, tapado por otra app $f, entrada desactivada $g, otro motivo $h; líneas leídas: $t"; }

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

# --- Google's image (arrancar.sh google; task S of 3.0). These return 1 and say why on stderr: the caller decides. ---

# abre_crea_tu_boveda <package>: Clavero, just installed, from its first screen to «Crea tu bóveda» (the steps of fa0-08.sh).
abre_crea_tu_boveda() {
    local saltar aceptado=""
    saltar="$(texto_de GUIDE_SKIP app/src/main/java/app/seguridad/settings/Guide.kt)" || return 1
    adb_ shell am start -W -n "$1/app.seguridad.MainActivity" > /dev/null 2>&1 || { echo "Android no abre Clavero" >&2; return 1; }
    espera_texto "Antes de empezar" || { echo "no sale «Antes de empezar»" >&2; return 1; }
    # The notice's button may be below the fold.
    for _ in 1 2 3 4 5 6; do
        if pantalla && toca "Entendido"; then aceptado=1; break; fi
        adb_ shell input swipe 500 1500 500 600 300 || true
    done
    [ -n "$aceptado" ] || { echo "no se encuentra «Entendido»" >&2; return 1; }
    espera_texto "$saltar" || { echo "no sale la guía corta" >&2; return 1; }
    toca "$saltar" || { echo "no se puede saltar la guía corta" >&2; return 1; }
    espera_texto "Crea tu bóveda" || { echo "no sale «Crea tu bóveda»" >&2; return 1; }
}

# The package of the file picker: Google's images rename it.
paquete_del_selector() {
    local p
    for p in com.google.android.documentsui com.android.documentsui; do
        if [[ "$(adb_ shell pm path "$p" 2> /dev/null | tr -d '\r')" == package:* ]]; then echo "$p"; return 0; fi
    done
    echo "no está ninguno de los dos paquetes, com.google.android.documentsui y com.android.documentsui" >&2
    return 1
}

# pon_teclado <package> [seconds]: its keyboard, enabled and in use; its identifier, as Android writes it, in $puesto. The system
# learns of a keyboard from a notice that comes some time after `adb install` ends (CI #183), so each step waits for what it
# needs and is proved by Android's own lists, not by the exit code of `ime`. In $motivo, on a failure: the step, what `ime`
# answered (identifiers of keyboards, nothing else) and whether the keyboard was on the list.
pon_teclado() {
    local inicio=$SECONDS tope="${2:-60}" paso="ver" dice="nada" lista=""
    puesto=""
    while :; do
        lista="$(adb_ shell ime list -a -s 2> /dev/null | tr -d '\r')" || lista=""
        puesto="$(sed -n "/^${1//./\\.}\//{p;q}" <<< "$lista")"
        if [ -n "$puesto" ]; then
            if [ "$paso" = ver ]; then paso=activar; echo "Android tiene el teclado de $1 en su lista a los $((SECONDS - inicio)) s."; fi
            if ! grep -qxF "$puesto" <<< "$(adb_ shell ime list -s 2> /dev/null | tr -d '\r')"; then
                paso=activar
                dice="$(adb_ shell ime enable "$puesto" 2>&1)" || true
            fi
            if grep -qxF "$puesto" <<< "$(adb_ shell ime list -s 2> /dev/null | tr -d '\r')"; then
                paso=poner
                if [ "$(teclado_en_uso)" = "$puesto" ]; then return 0; fi
                dice="$(adb_ shell ime set "$puesto" 2>&1)" || true
                if [ "$(teclado_en_uso)" = "$puesto" ]; then return 0; fi
            fi
        fi
        [ $((SECONDS - inicio)) -lt "$tope" ] || break
        sleep 1
    done
    if [ "$paso" = ver ]; then dice="$(adb_ shell ime enable "${teclado:-$1}" 2>&1)" || true; fi
    dice="$(tr -d '\r' <<< "$dice" | paste -s -d ' ' | cut -c1-200)"
    motivo="en $tope s, no llega a «$paso» el teclado de $1; en la lista de Android, $([ -n "$puesto" ] && echo "sí ($puesto)" || echo "no, entre $(grep -c . <<< "$lista" || true)"); el puesto es $(teclado_en_uso); el paquete, $([[ "$(adb_ shell pm path "$1" 2> /dev/null || true)" == package:* ]] && echo instalado || echo "sin instalar"), y $(grep -q "$1/" <<< "$(adb_ shell cmd package query-services --brief -a android.view.InputMethod 2> /dev/null)" && echo "con su servicio de teclado a la vista" || echo "sin que se vea su servicio de teclado"); «ime» responde: ${dice:-nada}"
    return 1
}
teclado_en_uso() { adb_ shell settings get secure default_input_method 2> /dev/null | tr -d '\r' || true; }

# Gboard as the keyboard in use, on the screen even if the emulator says it has a hardware one. If Android has not chosen it
# by itself after a while, it is chosen as Settings would.
prepara_gboard() {
    local gboard=com.google.android.inputmethod.latin inicio=$SECONDS puesto="" motivo=""
    adb_ shell settings put secure show_ime_with_hard_keyboard 1 > /dev/null 2>&1 || { echo "no se puede poner el ajuste del teclado en pantalla" >&2; return 1; }
    while [ $((SECONDS - inicio)) -lt 15 ]; do
        if [[ "$(teclado_en_uso)" == "$gboard/"* ]]; then return 0; fi
        sleep 1
    done
    pon_teclado "$gboard" 30 > /dev/null || { echo "Gboard no es el teclado puesto: $motivo" >&2; return 1; }
}

segundos_encendido() { adb_ shell cat /proc/uptime 2> /dev/null | tr -d '\r' | sed -n 's/^\([0-9]*\)\..*/\1/p' || true; }

# calla_eventos: ends `uiautomator events`. While it listens, no screen can be read (UiAutomation admits one client). Its class is
# not in its command line: it changes its own name to «uiautomator» (Launcher.java, setArgV0; CI #190).
calla_eventos() { adb_ shell 'pkill -f "^uiautomator"' > /dev/null 2>&1 || true; }

talkback="com.google.android.marvin.talkback"
# vuelca <service>: a dumpsys into $trabajo/dumpsys.txt, never into the log.
vuelca() { adb_ shell dumpsys "$1" > "$trabajo/dumpsys.txt" 2> /dev/null; }
# The package of the window with the focus, from dumpsys (no uiautomator).
con_foco() { adb_ shell dumpsys window 2> /dev/null | tr -d '\r' | sed -n 's/.*mCurrentFocus=Window{[^ ]* u[0-9]* \([A-Za-z0-9_.]*\)[/}].*/\1/p' | tail -n 1 || true; }
# conectado, puesto, caido, apagado, otro or ilegible.
lector_esta() { if vuelca accessibility; then py lector "$trabajo/dumpsys.txt" "$talkback"; else echo ilegible; fi; }

# reinicia_en_espanol: the emulator, restarted with Spanish as its language. Everything installed stays.
reinicia_en_espanol() {
    local motivo desde ahora fin
    # Android keeps the language in both places, and the setting wins if it is there (Settings.System, SYSTEM_LOCALES).
    adb_ shell 'setprop persist.sys.locale es-ES; settings put system system_locales es-ES; sync' > /dev/null 2>&1 || { echo "no se puede poner el idioma" >&2; return 1; }
    # The settings go to disk a moment later.
    sleep 5
    adb_ shell sync > /dev/null 2>&1 || true
    desde=$SECONDS
    adb_ reboot > /dev/null 2>&1 || { echo "«adb reboot» no funciona" >&2; return 1; }
    fin=$((SECONDS + 120))
    # esperar.sh would take the old start for the new one.
    while [ "$SECONDS" -lt "$fin" ] && [ "$(ADB_TOPE=10 adb_ shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; do sleep 1; done
    # Its own failure is only a reason here: nothing of it goes to the summary or becomes an error of GitHub.
    if ! motivo="$(GITHUB_STEP_SUMMARY="" EMULADOR_ARRANQUE=300 timeout 420 bash "$raiz/scripts/emulador/esperar.sh" 2>&1)"; then
        motivo="$(sed -n 's/^::error:://p' <<< "$motivo" | tail -n 1)"
        echo "el emulador no vuelve después de reiniciar (${motivo:-sin respuesta en 420 s})" >&2
        return 1
    fi
    ahora="$(segundos_encendido)"
    [ -n "$ahora" ] && [ "$ahora" -le $((SECONDS - desde + 5)) ] || { echo "el emulador no se ha reiniciado" >&2; return 1; }
    esta_en_espanol || { echo "Android ha reiniciado, pero no está en español" >&2; return 1; }
}
esta_en_espanol() { [[ "$(adb_ shell am get-config 2> /dev/null | tr -d '\r' | sed -n 1p)" == *es-rES* ]]; }
