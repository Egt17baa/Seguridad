#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task S (parts P and 0 bis): what can be tested on Google's image (arrancar.sh google), in one run:
#
#   bash scripts/emulador/sonda-google.sh Clavero.apk
#
# S1 the versions of Gboard and TalkBack; S2 Gboard is the keyboard and what Clavero asks it for; S3 its keys can be seen;
# S4 the same in Spanish, with «ñ», after a restart; S5 TalkBack turns on and off; S6 `uiautomator events` receives events;
# S7 the file picker opens from Clavero, can be read and goes back.
#
# A «no» is an answer, with its reason, and the next line is measured all the same: the script ends well with the seven
# answers, whatever they are. It fails, at the end, if one is missing, if Clavero never reached its first screen or if a
# control saw what was not there yet (S3, S7): then that line proves nothing. S4 goes last because it restarts the emulator; the summary has them in order.
# Out go fixed texts, counts, versions, the two numbers of the text field and the names of two keys of the keyboard: never the content
# of a window. S5 never uses uiautomator: while it is connected, Android turns the other accessibility services off.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: sonda-google.sh <apk de release>}"
paquete="io.github.egt17baa.seguridad"
gboard="com.google.android.inputmethod.latin"
talkback="com.google.android.marvin.talkback"
importar="Importar una copia exportada"
# Seven answers must fit in the 30 minutes of the step even if many things never come.
ESPERA="${EMULADOR_ESPERA:-45}"
# A restart that begins later than this could be cut by that limit, without an answer.
LIMITE_S4="${SONDA_LIMITE_S4:-960}"

titulo "Sonda de la imagen de Google"
py autoprueba
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"
export ADB_TOPE="${ADB_TOPE:-60}"

declare -A respuesta
# responde <line> <sí|no> <text>: one answer per line, seen at once in the log.
responde() {
    local tras=":"
    if [ "$2" = sí ]; then tras=","; fi
    respuesta[$1]="$1: $2$tras $3."
    echo "${respuesta[$1]}"
}
control_roto=""
sin_primera=""

fin_en() { fin=$((SECONDS + ESPERA)); }
queda() { [ "$SECONDS" -lt "$fin" ]; }
nodos_de() { py cuantos "$trabajo/ui.xml" "$1" 2> /dev/null || echo 0; }
# vuelca <service>: a dumpsys into $trabajo/dumpsys.txt, never into the log.
vuelca() { adb_ shell dumpsys "$1" > "$trabajo/dumpsys.txt" 2> /dev/null; }
# The package of the window with the focus, from dumpsys (no uiautomator).
con_foco() { adb_ shell dumpsys window 2> /dev/null | tr -d '\r' | sed -n 's/.*mCurrentFocus=Window{[^ ]* u[0-9]* \([A-Za-z0-9_.]*\)[/}].*/\1/p' | tail -n 1 || true; }
a_inicio() { adb_ shell input keyevent KEYCODE_HOME > /dev/null 2>&1 || true; }

# Clavero in a new process, at «Crea tu bóveda», with no keyboard on the screen.
reabre() {
    adb_ shell am force-stop "$paquete" > /dev/null 2>&1 || true
    adb_ shell am start -W -n "$paquete/app.seguridad.MainActivity" > /dev/null 2>&1 || true
    espera_texto "Crea tu bóveda"
}

s1() {
    local p v versiones=()
    for p in "$gboard" "$talkback"; do
        v="$(adb_ shell dumpsys package "$p" 2> /dev/null | tr -d '\r' | sed -n 's/^ *versionName=\([A-Za-z0-9._-]*\).*/\1/p' | sed -n 1p)" || v=""
        [ -n "$v" ] || { responde S1 no "Android no da la versión de $p (¿no está en la imagen?)"; return; }
        versiones+=("$v")
    done
    responde S1 sí "Gboard ${versiones[0]} y TalkBack ${versiones[1]}"
}

# toca_campo: touches the first text field of Clavero. The dump with every window is already in $trabajo/ui.xml.
toca_campo() {
    local xy
    xy="$(py editable "$trabajo/ui.xml" "$paquete" 2> /dev/null)" || return 1
    # shellcheck disable=SC2086
    adb_ shell input tap $xy
}

# espera_ventanas: every window, with Clavero's among them; 1 if it never is.
espera_ventanas() {
    fin_en
    while queda; do
        if pantalla_ventanas && [ "$(nodos_de "$paquete")" -gt 0 ]; then return 0; fi
        sleep 1
    done
    return 1
}

# Both on the same field, touched once.
s2_y_s3() {
    local motivo pares="" par bien=1 n=0 q="" borrar="" visto="" antes=0 leido=""
    if ! motivo="$(prepara_gboard 2>&1)"; then
        responde S2 no "$motivo"
        responde S3 no "$motivo"
        return
    fi
    if ! reabre; then
        responde S2 no "Gboard está puesto, pero Clavero no llega a «Crea tu bóveda»"
        responde S3 no "Clavero no llega a «Crea tu bóveda»"
        return
    fi
    if espera_ventanas; then
        visto=1
        # The control of S3: no key before the field is touched.
        antes="$(nodos_de "$gboard")"
        [ "$antes" = 0 ] || control_roto+="S3, hay nodos de Gboard antes de tocar el campo; "
    elif ! pantalla; then
        responde S2 no "Gboard está puesto, pero uiautomator no lee la pantalla de Clavero"
        responde S3 no "uiautomator no lee la pantalla de Clavero"
        return
    fi
    if ! toca_campo; then
        responde S2 no "Gboard está puesto, pero no se encuentra ningún campo de texto en «Crea tu bóveda»"
        responde S3 no "no se encuentra ningún campo de texto en «Crea tu bóveda»"
        return
    fi

    fin_en
    while queda; do
        if vuelca input_method && pares="$(py editor "$trabajo/dumpsys.txt" "$paquete" 2> /dev/null)"; then break; fi
        pares=""
        sleep 1
    done
    if [ -z "$pares" ]; then
        responde S2 no "Gboard está puesto, pero Android no apunta ningún campo de Clavero"
    else
        while read -r tipo opciones; do
            [ "$tipo" = 0x81 ] && [ $((opciones & 0x1000000)) -ne 0 ] || bien=""
        done <<< "$pares"
        par="$(sed 's/^\(.*\) \(.*\)$/inputType=\1 imeOptions=\2/' <<< "$pares" | paste -s -d ';')"
        if [ -n "$bien" ]; then responde S2 sí "Gboard es el teclado puesto; $par, con la marca de no aprender"
        else responde S2 no "Gboard es el teclado puesto, pero se esperaba inputType=0x81 con la marca 0x1000000 y hay $par"; fi
    fi

    if [ -z "$visto" ]; then
        responde S3 no "«uiautomator dump --windows» no da ninguna ventana de Clavero, y sin él sí se lee"
        return
    fi
    if [ "$antes" != 0 ]; then responde S3 no "su control falla, hay nodos de Gboard antes de tocar el campo"; return; fi
    fin_en
    while queda; do
        if pantalla_ventanas; then
            leido=1
            n="$(nodos_de "$gboard")"
            q="$(py tecla "$trabajo/ui.xml" "$gboard" q 2> /dev/null)" || q=""
            borrar="$(py borrar "$trabajo/ui.xml" "$gboard" 2> /dev/null)" || borrar=""
            if [ -n "$q" ] && [ -n "$borrar" ]; then break; fi
        fi
        sleep 1
    done
    if [ -n "$q" ] && [ -n "$borrar" ]; then responde S3 sí "$n nodos de Gboard, con la «q»; la de borrar se llama «$borrar»"
    elif [ "$n" -gt 0 ]; then responde S3 no "hay $n nodos de Gboard, pero la «q» $([ -n "$q" ] && echo sí || echo no) está y la de borrar $([ -n "$borrar" ] && echo "sí («$borrar»)" || echo no)"
    else responde S3 no "$(sin_nodos "$leido")"; fi
}

# sin_nodos <1 if the screen could be read after the touch>: why no key was seen. What could not be read says so.
sin_nodos() {
    if [ -z "$1" ]; then echo "la pantalla no se ha podido leer después de tocar el campo"
    elif ! vuelca input_method || ! grep -Eq 'mInputShown=|mDecorViewVisible=' "$trabajo/dumpsys.txt"; then
        echo "uiautomator no ve ningún nodo de Gboard, y dumpsys no dice si el teclado está en la pantalla"
    elif grep -Eq 'mInputShown=true|mDecorViewVisible=true' "$trabajo/dumpsys.txt"; then
        echo "Android da el teclado por visible, pero uiautomator no ve ningún nodo suyo"
    else echo "el teclado no sale en la pantalla"; fi
}

s7() {
    local selector tocado="" abierto="" foco foco_leido="" ultimo n=0
    selector="$(paquete_del_selector 2> /dev/null)" || { responde S7 no "no está ninguno de los dos paquetes del selector, com.google.android.documentsui y com.android.documentsui"; return; }
    reabre || { responde S7 no "$selector está, pero Clavero no llega a «Crea tu bóveda»"; return; }
    # The control of S7: nothing of the picker before the button is touched. reabre has just read this screen.
    if [ "$(nodos_de "$selector")" != 0 ]; then
        control_roto+="S7, hay nodos del selector antes de tocar el botón; "
        responde S7 no "su control falla, hay nodos del selector antes de tocar el botón"
        return
    fi
    # The button may be below the fold.
    for _ in 1 2 3 4 5 6; do
        if pantalla && toca "$importar"; then tocado=1; break; fi
        adb_ shell input swipe 500 1500 500 600 300 || true
    done
    [ -n "$tocado" ] || { responde S7 no "$selector está, pero no se encuentra «$importar»"; return; }
    fin_en
    while queda; do
        foco="$(con_foco)"
        if [ -n "$foco" ]; then foco_leido=1; fi
        if [ "$foco" = "$selector" ]; then abierto=1; fi
        if pantalla; then
            n="$(nodos_de "$selector")"
            if [ "$n" -gt 0 ]; then break; fi
        fi
        sleep 1
    done
    if [ "$n" = 0 ]; then
        if [ -n "$abierto" ]; then responde S7 no "$selector está y se abre, pero no se lee"
        elif [ -n "$foco_leido" ]; then responde S7 no "$selector está, pero no se abre"
        else responde S7 no "$selector está, pero no se ve ningún nodo suyo, y no se sabe si se abre"; fi
        return
    fi
    # Pressed again only if the last thing read is still the picker: one more would close Clavero.
    for _ in 1 2 3; do
        adb_ shell input keyevent KEYCODE_BACK || true
        for _ in 1 2 3 4 5; do
            sleep 2
            ultimo=""
            pantalla || continue
            # The page may have been scrolled down to the button.
            if se_ve "Crea tu bóveda" || se_ve "$importar"; then
                responde S7 sí "$selector se abre desde Clavero, se lee ($n nodos) y Atrás vuelve a «Crea tu bóveda»"
                return
            fi
            if [ "$(nodos_de "$selector")" -gt 0 ]; then ultimo=selector; else ultimo=otra; fi
        done
        [ "$ultimo" = selector ] || break
    done
    if [ -n "$ultimo" ]; then responde S7 no "$selector se abre y se lee ($n nodos), pero Atrás no vuelve a «Crea tu bóveda»"
    else responde S7 no "$selector se abre y se lee ($n nodos), pero la pantalla no se ha podido leer después de Atrás"; fi
}

s6() {
    local cuentas todos suyos
    a_inicio
    adb_ shell am force-stop com.android.settings > /dev/null 2>&1 || true
    # Counted inside the emulator; the events themselves never leave it.
    cuentas="$(adb_ shell 'f=/data/local/tmp/eventos; rm -f $f
timeout 25 uiautomator events > $f 2> /dev/null &
sleep 8
am start -W -a android.settings.SETTINGS > /dev/null 2>&1
wait
echo "$(grep -c "EventType: " $f) $(grep "EventType: " $f | grep -c "PackageName: com.android.settings;")"
rm -f $f' 2> /dev/null | tr -d '\r' | tail -n 1)" || cuentas=""
    # One left behind would keep every later dump from connecting.
    adb_ shell 'pkill -f "[u]iautomator.Launcher"' > /dev/null 2>&1 || true
    if ! [[ "$cuentas" =~ ^([0-9]+)\ ([0-9]+)$ ]]; then responde S6 no "no se pueden contar los eventos"; return; fi
    todos="${BASH_REMATCH[1]}"
    suyos="${BASH_REMATCH[2]}"
    if [ "$suyos" -gt 0 ]; then responde S6 sí "$todos eventos al abrir Ajustes, $suyos de Ajustes"
    elif [ "$todos" -gt 0 ]; then responde S6 no "$todos eventos, pero ninguno de Ajustes"
    else responde S6 no "«uiautomator events» no escribe ningún evento"; fi
}

lector_esta() { if vuelca accessibility; then py lector "$trabajo/dumpsys.txt" "$talkback"; else echo ilegible; fi; }
s5() {
    local servicio="$talkback/$talkback.TalkBackService" estado antes encima="" foco despues
    a_inicio
    fin_en
    while antes="$(lector_esta)"; [ "$antes" != apagado ] && queda; do sleep 1; done
    [ "$antes" = apagado ] || { responde S5 no "antes de encender TalkBack, dumpsys no lo da por apagado ($antes)"; return; }
    adb_ shell "settings put secure enabled_accessibility_services $servicio; settings put secure accessibility_enabled 1" > /dev/null 2>&1 || true
    fin_en
    while estado="$(lector_esta)"; [ "$estado" != conectado ] && queda; do sleep 1; done
    if [ "$estado" = conectado ]; then
        encima="no se ha podido mirar si sale una pantalla encima"
        for _ in 1 2 3 4 5; do
            sleep 2
            foco="$(con_foco)"
            case "$foco" in
                "$talkback") encima="al encenderlo sale una pantalla suya encima" ;;
                *permissioncontroller) encima="al encenderlo sale la pregunta de un permiso" ;;
                ?*) case "$encima" in "no se ha podido"*) encima="no sale ninguna pantalla suya encima" ;; esac ;;
            esac
        done
    fi
    # Off again, whatever it said: the lines after this one must not run with it on.
    adb_ shell 'settings put secure accessibility_enabled 0; settings delete secure enabled_accessibility_services' > /dev/null 2>&1 || true
    fin_en
    while despues="$(lector_esta)"; [ "$despues" != apagado ] && queda; do sleep 1; done
    adb_ shell am force-stop "$talkback" > /dev/null 2>&1 || true
    a_inicio
    case "$estado:$despues" in
        conectado:apagado) responde S5 sí "TalkBack se conecta y se apaga; $encima" ;;
        conectado:*) responde S5 no "TalkBack se conecta, pero no se apaga ($despues); $encima" ;;
        puesto:*) responde S5 no "Android acepta el ajuste, pero TalkBack no llega a conectarse" ;;
        caido:*) responde S5 no "TalkBack se cierra al encenderlo" ;;
        apagado:*) responde S5 no "Android no hace caso del ajuste que enciende TalkBack" ;;
        *) responde S5 no "dumpsys no dice si TalkBack está conectado ($estado)" ;;
    esac
}

segundos_encendido() { adb_ shell cat /proc/uptime 2> /dev/null | tr -d '\r' | sed -n 's/^\([0-9]*\)\..*/\1/p' || true; }

s4() {
    local motivo desde ahora xy borrar fila leido="" antes=0 despues=0 lecturas=0 n=0
    if [ "$SECONDS" -gt "$LIMITE_S4" ]; then responde S4 no "no ha dado tiempo a reiniciar: la sonda ya llevaba $SECONDS s"; return; fi
    # Android keeps the language in both places, and the setting wins if it is there (Settings.System, SYSTEM_LOCALES).
    adb_ shell 'setprop persist.sys.locale es-ES; settings put system system_locales es-ES; sync' > /dev/null 2>&1 || { responde S4 no "no se puede poner el idioma"; return; }
    # The settings go to disk a moment later.
    sleep 5
    adb_ shell sync > /dev/null 2>&1 || true
    desde=$SECONDS
    adb_ reboot > /dev/null 2>&1 || { responde S4 no "«adb reboot» no funciona"; return; }
    fin=$((SECONDS + 120))
    # esperar.sh would take the old start for the new one.
    while queda && [ "$(ADB_TOPE=10 adb_ shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; do sleep 1; done
    # Its own failure is a «no» here, not the job's: nothing of it goes to the summary or becomes an error of GitHub.
    if ! motivo="$(GITHUB_STEP_SUMMARY="" EMULADOR_ARRANQUE=300 timeout 420 bash "$raiz/scripts/emulador/esperar.sh" 2>&1)"; then
        motivo="$(sed -n 's/^::error:://p' <<< "$motivo" | tail -n 1)"
        responde S4 no "el emulador no vuelve después de reiniciar (${motivo:-sin respuesta en 420 s})"
        return
    fi
    ahora="$(segundos_encendido)"
    [ -n "$ahora" ] && [ "$ahora" -le $((SECONDS - desde + 5)) ] || { responde S4 no "el emulador no se ha reiniciado"; return; }
    [[ "$(adb_ shell am get-config 2> /dev/null | tr -d '\r' | sed -n 1p)" == *es-rES* ]] || { responde S4 no "Android ha reiniciado, pero no está en español"; return; }
    motivo="$(prepara_gboard 2>&1)" || { responde S4 no "tras reiniciar, $motivo"; return; }
    reabre || { responde S4 no "tras reiniciar, Clavero no llega a «Crea tu bóveda»"; return; }
    espera_ventanas || { responde S4 no "tras reiniciar, «uiautomator dump --windows» no da ninguna ventana de Clavero"; return; }
    toca_campo || { responde S4 no "tras reiniciar, no se encuentra ningún campo de texto"; return; }
    fin_en
    while queda; do
        if pantalla_ventanas; then
            leido=1
            n="$(nodos_de "$gboard")"
            if py tecla "$trabajo/ui.xml" "$gboard" ñ > /dev/null 2>&1; then
                borrar="$(py borrar "$trabajo/ui.xml" "$gboard" 2> /dev/null)" || borrar=""
                responde S4 sí "en español, la «ñ» tiene su tecla$([ -z "$borrar" ] || echo "; la de borrar se llama «$borrar»")"
                return
            fi
            # The keys are there and «ñ» is not among them: no need to wait more.
            if xy="$(py tecla "$trabajo/ui.xml" "$gboard" n 2> /dev/null)" && [ $((fin - SECONDS)) -lt $((ESPERA * 2 / 3)) ]; then break; fi
        fi
        sleep 1
    done
    if [ "$n" = 0 ]; then responde S4 no "en español, $(sin_nodos "$leido")"; return; fi
    if [ -z "${xy:-}" ]; then responde S4 no "en español, hay $n nodos de Gboard, pero no se ve la «ñ» ni la «n»"; return; fi
    # What tells why, if «ñ» does not come out either: ten keys in the row of the «a» are the Spanish layout, with «ñ» under
    # another name; nine, the English one. The name of the delete key says the language of Gboard's own texts.
    fila="$(py fila "$trabajo/ui.xml" "$gboard" a 2> /dev/null)" || fila=""
    borrar="$(py borrar "$trabajo/ui.xml" "$gboard" 2> /dev/null)" || borrar=""
    antes="$n"
    # Held, not tapped: its other letters come out while the finger is down. CANCEL, not UP: nothing is typed.
    # shellcheck disable=SC2086
    adb_ shell input motionevent DOWN $xy > /dev/null 2>&1 || true
    motivo=""
    for _ in 1 2 3 4; do
        sleep 1
        pantalla_ventanas || continue
        lecturas=$((lecturas + 1))
        n="$(nodos_de "$gboard")"
        if [ "$n" -gt "$despues" ]; then despues="$n"; fi
        if py tecla "$trabajo/ui.xml" "$gboard" ñ > /dev/null 2>&1; then motivo=1; break; fi
    done
    # shellcheck disable=SC2086
    adb_ shell input motionevent CANCEL $xy > /dev/null 2>&1 || true
    if [ -n "$motivo" ]; then responde S4 sí "en español, la «ñ» no tiene tecla propia, pero sale al mantener la «n»"
    else
        motivo="la fila de la «a» $([ -n "$fila" ] && echo "tiene ${fila%% *} teclas y acaba en «${fila#* }»" || echo "no se ve"), y la de borrar $([ -n "$borrar" ] && echo "se llama «$borrar»" || echo "no se ve")"
        if [ "$lecturas" = 0 ]; then responde S4 no "en español, la «ñ» no tiene tecla, y la pantalla no se ha podido leer con la «n» mantenida; $motivo"
        else responde S4 no "en español, la «ñ» no tiene tecla y no se ve al mantener la «n» ($antes nodos antes y $despues con ella mantenida, en $lecturas lecturas); $motivo"; fi
    fi
}

# Each one in a condition: a command that fails inside is its own «no», never the end of the script.
s1 || true
if ! llega="$(abre_crea_tu_boveda "$paquete" 2>&1)"; then sin_primera="${llega##*$'\n'}"; fi
s2_y_s3 || true
s7 || true
s6 || true
s5 || true
s4 || true
rm -f "$trabajo/ui.xml" "$trabajo/dumpsys.txt"

faltan=""
for linea in S1 S2 S3 S4 S5 S6 S7; do
    if [ -n "${respuesta[$linea]:-}" ]; then di "${respuesta[$linea]}"; else faltan+=" $linea"; fi
done
di "La sonda ha tardado $SECONDS s; quedan $(df -m --output=avail "$trabajo" | tail -n 1 | tr -d ' ') MB libres en disco."
[ -z "$control_roto" ] || falla "Control: ${control_roto}verlos después no prueba nada."
[ -z "$sin_primera" ] || falla "Clavero, recién instalado, no llega a «Crea tu bóveda»: $sin_primera. Es un fallo del guion o de la app, no un «no»."
[ -z "$faltan" ] || falla "Sin respuesta:$faltan. Es un fallo del guion, no un «no»."
echo "Las siete líneas tienen respuesta."
