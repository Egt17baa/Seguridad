#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.8): the password field with accessibility, with Compose around it, and at work (B8, B9 and B10), on
# arrancar.sh google.
#
#   bash scripts/emulador/campo-pantalla.sh Clavero-prueba-campo.apk
#
# Three times: what accessibility is given, in the node and in the events; the dialog, the focus lost and back in four ways, the
# rotation with a composition open, «Siguiente» and the keyboard that must not cover the field; how long a change and its painting
# take; and orders that arrive when the field is closed. Then TalkBack, in one session: with it on, uiautomator cannot be used (it
# turns it off), so the field is reached with Tab. What TalkBack says is not heard here.
#
# As the other two: a failure does not stop it, and it says which measure and how many of the three times.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
# shellcheck source=scripts/emulador/campo.sh
source "$(dirname "${BASH_SOURCE[0]}")/campo.sh"
apk="${1:?uso: campo-pantalla.sh <apk de prueba-campo>}"
TEXTO=Clavero-93
UN_EMOJI=0078d83dde00 # «x😀»
TECLA_X=52
en_el_emulador=/data/local/tmp/eventos-del-campo

titulo "El campo con la accesibilidad, el foco, el giro y el trabajo (B8, B9 y B10)"
comienza "$apk"
abre_la_prueba
# Every process of the turn is this one: the screen is closed and opened, the app is not.
el_pid="$pid"

# espera_que <order> <answer> [seconds]: until the screen gives that answer.
espera_que() {
    local fin=$((SECONDS + ${3:-15}))
    while [ "$SECONDS" -lt "$fin" ]; do
        if pide "$1" && [ "$dicho" = "$2" ]; then return 0; fi
        sleep 0.5
    done
    motivo="«$1» no llega a «$2» ($dicho)"
    return 1
}
# espera_foco <window or package>: until Android gives it the focus.
espera_foco() {
    local fin=$((SECONDS + 15)) foco=""
    while [ "$SECONDS" -lt "$fin" ]; do
        foco="$(con_foco)"
        if [ "$foco" = "$1" ]; then return 0; fi
        sleep 0.5
    done
    motivo="el foco no llega a $1 (lo tiene ${foco:-nadie})"
    return 1
}
sigue_viva() { [ "$(pid_de "$paquete")" = "$el_pid" ] || { fallo "$1" "la app de prueba se ha cerrado"; el_pid="$(pid_de "$paquete")"; }; }

# --- B8: the node and the events ---

# mira_nodo <measure> <field> <name> <what it must be> [what it says to the app itself]
mira_nodo() {
    local dice=""
    for _ in 1 2 3; do
        if lee pantalla && dice="$(py nodo "$trabajo/ui.xml" "$paquete" "${SITIO[$2]}" "$CUANTOS" "$3" "$TEXTO" 2> /dev/null)"; then break; fi
        sleep 1
    done
    [ "$dice" = "$4" ] || fallo "$1" "el nodo es: ${dice:-ninguno${sin_pantalla:+ (la pantalla no se lee: $sin_pantalla)}}; tenía que ser: $4"
    [ -n "${5:-}" ] || return 0
    pide nodo || true
    [ "$dicho" = "$5" ] || fallo "$1" "la vista da: $dicho; tenía que dar: $5"
    # Whose node that was: its «nombre» is this one's, and not that of another field.
    pide foco || true
    [ "$dicho" = "${PROPIOS[$2]}" ] || fallo "$1" "la vista que contesta es otra: $dicho"
}
# What the dump has to say of the name. On Android 13 it says none (emulador.py, describe), and there it is only the view that answers
# for it, with the node that Android gives to TalkBack. On any other version, a dump without names is a failure.
en_el_volcado="con su nombre"
if [ "$(adb_ shell getprop ro.build.version.sdk | tr -d '\r')" = 33 ]; then en_el_volcado="el volcado no dice nombres"; fi
b8_nodo() {
    local modo que suyo="password, focusable, $en_el_volcado" acciones="clave editable enfocable nombre pegar poner"
    for modo in oculta ver; do
        que="B8, el nodo de «Propio»$([ "$modo" = oculta ] || echo " con «Ver»")"
        listo "$que" "Propio" || continue
        pide "$modo" && escribe confirma "$CLAVE" || { fallo "$que" "no se puede preparar: $dicho"; continue; }
        mira_nodo "$que" "Propio" "Propio" "$suyo, 10 puntos" "$acciones 10"
        limpia && escribe confirma "$UN_EMOJI" || { fallo "$que" "no se puede preparar: $dicho"; continue; }
        mira_nodo "$que, con «x😀»" "Propio" "Propio" "$suyo, 2 puntos" "$acciones 2"
    done
    pide oculta || true
    que="B8, el control del nodo, en «Buscar»"
    listo "$que" "Buscar" && escribe confirma "$CLAVE" || return 0
    for _ in 1 2 3; do
        if lee pantalla && [[ "$(py nodo "$trabajo/ui.xml" "$paquete" "${SITIO[Buscar]}" "$CUANTOS" Buscar "$TEXTO" 2> /dev/null)" == *", el texto" ]]; then return 0; fi
        sleep 1
    done
    fallo "$que" "no lleva el texto: no verlo en el propio no prueba nada"
}

# oye <field> [borra]: in $trabajo/eventos.txt, everything that the app sends while «Clavero-93» is typed in it, and one letter
# deleted. One field at a time (S-1 of the review of task 0b.8): with two together, what one of them leaked would pass for the
# other's. 1 if it could not be listened to, with why in $motivo.
oye() {
    local antes bien=1
    sitio_de "$1" || return 1
    editor || true
    antes="${arranques:-0}"
    adb_ shell "rm -f $en_el_emulador; timeout 60 uiautomator events > $en_el_emulador 2> /dev/null < /dev/null &" > /dev/null 2>&1 || true
    if espera_que accesibilidad encendida 20; then
        # Connected, and with its listener in place.
        sleep 1
        # shellcheck disable=SC2086
        adb_ shell input tap $xy > /dev/null 2>&1 || true
        # With the focus already there, Android does not start the keyboard again.
        if [ -z "${2:-}" ]; then espera_editor "$antes" || true; fi
        if ! escribe letras "$CLAVE" || { [ -n "${2:-}" ] && ! escribe borra - 1; }; then motivo="no se puede escribir: $dicho"; bien=""; fi
        sleep 1
    else bien=""; fi
    calla_eventos
    adb_ exec-out cat "$en_el_emulador" > "$trabajo/eventos.txt" 2> /dev/null || true
    adb_ shell "rm -f $en_el_emulador" > /dev/null 2>&1 || true
    [ -n "$bien" ] || return 1
    espera_que accesibilidad apagada 20 || { motivo="la escucha no se cierra, y sin eso no se puede leer la pantalla: $motivo"; return 1; }
}
# In the dialog, whose two fields are Views: with only uiautomator listening, Compose's fields send no event.
b9_dialogo_y_b8_eventos() {
    local que="B9, en un diálogo" cambios malos largo elige con cuales otros elige_android
    pide dialogo && espera_que ventana "sin foco" || { fallo "$que" "no se abre: ${motivo:-$dicho}"; return; }
    if ! enfoca "Propio del diálogo"; then fallo "$que" "no se puede escribir en él: $motivo"; pide cierra || true; return; fi
    escribe confirma "$CLAVE" || true
    exige "$que" "Propio del diálogo" "bien=$TEXTO" vacío= || true
    limpia || true
    que="B8, los eventos"
    if oye "Propio del diálogo" borra; then
        read -r cambios malos largo elige con cuales < <(py eventos "$trabajo/eventos.txt" "$paquete" "$TEXTO" 2> /dev/null || echo 0 0 0 0 0 -)
        [ "$cambios" -ge 1 ] || fallo "$que" "«Propio del diálogo» no manda ninguno"
        [ "$malos" -eq 0 ] || fallo "$que" "$malos dicen algo que no son puntos ni un nombre, o no llevan la marca de contraseña ($cuales)"
        [ "$cambios" -eq 0 ] || [ "$largo" -eq 9 ] || fallo "$que" "el último dice $largo puntos y tenía que decir 9"
        if oye "De Android"; then
            read -r otros malos largo elige_android con cuales < <(py eventos "$trabajo/eventos.txt" "$paquete" "$TEXTO" 2> /dev/null || echo 0 0 0 0 0 -)
            [ "$con" -ge 1 ] && [ "$malos" -ge 1 ] || fallo "B8, el control de los eventos" "«De Android» manda $otros y ninguno lleva el texto: no verlo en el propio no prueba nada"
            apunta "Eventos al escribir 10 letras, y en el propio borrar una" "del propio, $cambios de texto y $elige de selección; de un campo de Android, $otros y $elige_android"
        else fallo "B8, el control de los eventos" "sin medir: $motivo"; fi
    else fallo "$que" "sin medir: $motivo"; fi
    rm -f "$trabajo/eventos.txt"
    pide cierra && espera_que ventana "con foco" || fallo "B9, en un diálogo" "no se cierra: ${motivo:-$dicho}"
}

# --- B9: the focus, the rotation and the next field ---

# interrumpe <how>: the field stops being the one that is written in, and the screen is in front again. 1 if it did not happen.
interrumpe() {
    motivo=""
    case "$1" in
        "quitarle el foco") pide quita && [ "$dicho" = hecho ] ;;
        "un diálogo") pide dialogo && espera_que ventana "sin foco" && pide cierra && espera_que ventana "con foco" ;;
        "la persiana") adb_ shell cmd statusbar expand-notifications > /dev/null 2>&1 && espera_foco NotificationShade && adb_ shell cmd statusbar collapse > /dev/null 2>&1 && espera_foco "$paquete" ;;
        "otra app")
            adb_ shell am start -W -a android.settings.SETTINGS > /dev/null 2>&1 && espera_foco com.android.settings &&
                adb_ shell am start -W -n "$paquete/app.seguridad.pruebacampo.PruebaCampoActivity" > /dev/null 2>&1 && espera_foco "$paquete"
            ;;
    esac
}
vuelve() {
    local como que queda
    for como in "quitarle el foco" "un diálogo" "la persiana" "otra app"; do
        que="B9, volver al campo tras $como"
        listo "$que" "Propio" || continue
        escribe confirma 00610062 || { fallo "$que" "no se puede preparar: $dicho"; continue; }
        if ! interrumpe "$como"; then
            fallo "$que" "no se puede provocar: ${motivo:-$dicho}"
            adb_ shell cmd statusbar collapse > /dev/null 2>&1 || true
            pide cierra || true
            continue
        fi
        sleep 1
        ordena confirma 0063 || true
        mide "Propio" "escribe=abc" "no escribe=ab"
        apunta "Tras $como, sin tocar el campo" "$cual"
        case "$cual" in escribe) queda=abc ;; "no escribe") queda=ab ;; *) fallo "$que" "sin tocarlo, $cual"; continue ;; esac
        # It is touched, as anyone would: from here on it has to write, once (H-2).
        toca_campo "Propio" || { fallo "$que" "$motivo"; continue; }
        escribe confirma 0064 || true
        exige "$que" "Propio" "bien=${queda}d" "no escribe=$queda" vacío= || true
    done
}

# «Vaciar» with «cd» still being composed: the keyboard must not bring it back with the next letter (R-1), nor an order that was
# already on its way, which comes through a connection of before (S-4 of the review of task 0b.8). Its control first: through one
# like that, and with nothing emptied in between, the key does write.
vacia_componiendo() {
    local que="B9, «Vaciar» con una composición abierta" antes
    listo "$que" "Propio" || return 0
    if pide guarda && [ "$dicho" = hecho ] && pide vieja - "$TECLA_X" && [ "$dicho" = hecho ]; then
        exige "$que, el control de lo que viene de camino" "Propio" bien=x "no escribe=" || return 0
    else fallo "$que" "no se puede preparar: $dicho"; return; fi
    # The keyboard's own connection writes no more after that one: another field, and back.
    toca_campo "Buscar" && listo "$que" "Propio" || { fallo "$que" "no se puede preparar: ${motivo:-$dicho}"; return; }
    escribe confirma 00610062 && escribe compone 00630064 && editor && antes="$arranques" && pide guarda && [ "$dicho" = hecho ] || { fallo "$que" "no se puede preparar: $dicho"; return; }
    if ! { abre_menu "Propio" && toca Vaciar > /dev/null 2>&1; }; then fallo "$que" "${motivo:-el menú no tiene «Vaciar»: $opciones_del_menu}"; return; fi
    espera_editor "$antes" || true
    exige "$que" "Propio" bien= "no vacía=abcd" "vuelve lo que se componía=cd" || return 0
    pide vieja - "$TECLA_X" && [ "$dicho" = hecho ] || { fallo "$que, lo que viene de camino" "no se puede medir: $dicho"; return; }
    sleep 0.5
    exige "$que, lo que viene de camino" "Propio" bien= "escribe=x" || return 0
    escribe compone 0065 && escribe confirma 0065 || { fallo "$que, y seguir" "no se puede escribir: $dicho"; return; }
    exige "$que, y seguir" "Propio" bien=e "vuelve lo que se componía=cde" "no escribe=" || true
}

# a_la_vista <measure>: the field with the focus, whole and above the keyboard. The page moves a moment later.
a_la_vista() {
    local dice=""
    for _ in 1 2 3 4; do
        if lee pantalla_ventanas; then dice="$(py tapado "$trabajo/ui.xml" "$paquete")"; fi
        if [ "$dice" = "a la vista" ]; then return 0; fi
        sleep 1
    done
    fallo "$1" "${dice:-la pantalla no se puede leer ($sin_pantalla)}"
}
# gira <1|0>: to horizontal or back.
gira() {
    adb_ shell "settings put system accelerometer_rotation 0; settings put system user_rotation $1" > /dev/null 2>&1 || true
    if [ "$1" = 1 ]; then BAJA="1000 150 1000 450"; else BAJA="1000 600 1000 1100"; fi
    espera_que orientacion $(($1 + 1)) && sleep 2
}
giro() {
    local que="B9, girar con una composición abierta" n campo
    listo "$que" "Propio" || return 0
    escribe confirma 00610062 && escribe compone 00630064 || { fallo "$que" "no se puede preparar: $dicho"; return; }
    if ! gira 1; then fallo "$que" "no gira: $motivo"; gira 0 || true; return; fi
    if exige "$que" "Propio" bien=abcd "se pierde la composición=ab" vacío=; then
        if toca_campo "Propio"; then
            a_la_vista "B9, el teclado no tapa «Propio» en horizontal"
            escribe confirma 0065 || true
            exige "$que, y seguir" "Propio" bien=abcde "se come la composición=abe" "no escribe=abcd" || true
        else fallo "$que, y seguir" "$motivo"; fi
    fi
    # «Siguiente», which is the action of the keyboard, from ours to today's; and Tab, through «Ver», from today's to ours.
    que="B9, de campo en campo"
    if listo "$que" "Propio" && escribe confirma 0037 && editor; then
        n="$arranques"
        escribe accion - 5 || true
        espera_editor "$n" || true
        escribe confirma 0037 || true
        # The letter goes only once the focus is there. On the way it is on «Ver», which is inside today's field, and Compose gives
        # a key also to what has the focus inside (FocusOwnerImpl.dispatchKeyEvent): it would be written in «De hoy» (CI #190).
        for n in 1 2 3; do
            teclas 61 || true
            sleep 0.5
            if pide foco && [ "$dicho" != "sin campo" ]; then break; fi
        done
        [ "$dicho" = "${PROPIOS["Propio 2"]}" ] || fallo "$que" "tras $n tabuladores, el foco lo tiene: $dicho"
        teclas 52 || true
        sleep 0.5
        hay_texto
        if [ "$quien" = "Propio 1, Propio 2 1, De hoy 1" ]; then apunta "Tabuladores de «De hoy» a «Propio 2»" "$n"
        else fallo "$que" "hay texto en $quien; tenía que ser: Propio 1, Propio 2 1, De hoy 1"; fi
    fi
    if ! gira 0; then fallo "B9, volver a girar" "$motivo"; fi
    for campo in "Propio" "Propio 2" "Propio numérico"; do
        que="B9, el teclado no tapa «$campo»"
        if toca_campo "$campo"; then a_la_vista "$que"; else fallo "$que" "sin medir: $motivo"; fi
    done
}

# --- B10: the work ---

medir() {
    local que="B10, «Medir»" fin antes
    # Nobody listening: with accessibility on, each change also sends it two texts as long as the field.
    espera_que accesibilidad apagada 20 || { fallo "$que" "sin medir: $motivo"; return; }
    listo "$que" "Propio" || return 0
    espera_que accesibilidad apagada 20 && pide mide || { fallo "$que" "no se puede preparar: $dicho"; return; }
    # From here to the end nobody asks for the focus to move (R37-2).
    lee_cuentas
    antes="$cuentas"
    fin=$((SECONDS + 90))
    dicho=midiendo
    while [ "$dicho" = midiendo ] && [ "$SECONDS" -lt "$fin" ]; do sleep 1; pide medida || true; done
    lee_cuentas
    compara "$antes" "$cuentas"
    no_pedido "«Medir»"
    if ! [[ "$dicho" =~ ^([0-9]+)\ ([0-9]+)$ ]]; then fallo "$que" "$dicho"; return; fi
    [ "${BASH_REMATCH[2]}" -le 16000 ] || fallo "$que" "p99 de más de 16 ms"
    apunta "«Medir», 1 000 veces escribir y borrar con el campo lleno" "p50 ${BASH_REMATCH[1]} µs, p99 ${BASH_REMATCH[2]} µs"
}
# What «Medir» leaves out. The emulator paints without a graphics card: only the difference between one field and another says something.
pintar() {
    local como campo que total p50 p90 p99 lentos
    for como in "«Propio», oculto" "«Propio», con «Ver»" "«De hoy»"; do
        campo="Propio"
        if [ "$como" = "«De hoy»" ]; then campo="De hoy"; fi
        que="Pintar 60 cambios con 4 095 unidades, $como"
        enfoca "$campo" || { apunta "$que" "sin medir"; continue; }
        if [[ "$como" == *Ver* ]]; then pide ver || true; fi
        for _ in 1 2 3 4 5 6 7; do escribe letras 0061 512 || true; done
        if escribe letras 0061 511 && espera_que accesibilidad apagada 20 && adb_ shell dumpsys gfxinfo "$paquete" reset > /dev/null 2>&1 && escribe vaiven 0062 30 &&
            adb_ shell dumpsys gfxinfo "$paquete" > "$trabajo/dumpsys.txt" 2> /dev/null && read -r total p50 p90 p99 lentos < <(py fotogramas "$trabajo/dumpsys.txt" "$paquete"); then
            hay_texto
            if [ "$quien" = "$campo 4095" ]; then apunta "$que" "$total fotogramas, p50 $p50 ms, p90 $p90 ms, p99 $p99 ms, $lentos lentos"; else apunta "$que" "sin medir (hay texto en $quien)"; fi
        else apunta "$que" "sin medir (${dicho})"; fi
        pide oculta || true
    done
    rm -f "$trabajo/dumpsys.txt"
}
soltados() { pantalla_dice resumen || true; grep -c ': soltado' "$trabajo/resumen.txt" || true; }
# The keyboard still has the connection of a field that is closed.
tarde() {
    local que="B10, órdenes con el campo ya soltado" n
    enfoca "Propio" && escribe compone 00610062 && pide suelta || { fallo "$que" "no se puede preparar: ${motivo:-$dicho}"; return; }
    n="$(soltados)"
    [ "$n" = 4 ] || fallo "$que" "hay $n campos soltados y tenían que ser 4"
    for n in "confirma 0063" "compone 0064" "borra - 1" "termina" "accion - 6" "menu - 16908322"; do
        # Without an answer, the order has not reached the field, and that it does not close proves nothing (S-2).
        # shellcheck disable=SC2086
        llega ordena $n || { fallo "$que" "sin medir: «${n%% *}» no llega ($dicho)"; continue; }
        # T-4: the released field takes it and does nothing (3 of 3 in CI #194).
        [ "$dicho" = hecho ] || fallo "$que" "«${n%% *}» da «$dicho» y tenía que dar «hecho»"
    done
    teclas 52 67 66 || true
    sleep 1
    sigue_viva "$que"
    n="$(soltados)"
    [ "$n" = 4 ] || fallo "$que" "después, la pantalla da $n campos soltados y tenían que ser 4"
}
# reabre: the screen, closed for good and opened again, with its fields new.
reabre() {
    local fin=$((SECONDS + 15))
    pide acaba || true
    while pide orientacion && [ "$SECONDS" -lt "$fin" ]; do sleep 0.5; done
    abre_la_pantalla
    sigue_viva "B10, cerrar la pantalla y abrirla"
}

# --- B8: TalkBack ---

TALKBACK="$talkback/$talkback.TalkBackService"
espera_lector() {
    local fin=$((SECONDS + 45))
    while estado="$(lector_esta)"; [ "$estado" != "$1" ] && [ "$SECONDS" -lt "$fin" ]; do sleep 1; done
    [ "$estado" = "$1" ]
}
con_talkback() {
    local que="B8, con TalkBack" permiso n
    # What it would ask for on a screen of its own, over ours.
    adb_ shell dumpsys package "$talkback" > "$trabajo/dumpsys.txt" 2> /dev/null || true
    n=0
    while read -r permiso <&3; do
        if [ -n "$permiso" ] && adb_ shell pm grant "$talkback" "$permiso" > /dev/null 2>&1; then n=$((n + 1)); fi
    done 3< <(py permisos "$trabajo/dumpsys.txt")
    echo "TalkBack: $n permisos concedidos."
    adb_ shell "settings put secure enabled_accessibility_services $TALKBACK; settings put secure accessibility_enabled 1" > /dev/null 2>&1 || true
    for vez in 1 2 3; do
        if ! espera_lector conectado; then fallo "$que" "sin medir: no se conecta ($estado)"; continue; fi
        reabre
        if ! espera_foco "$paquete"; then fallo "$que" "sin medir: $motivo"; continue; fi
        # If the last thing used was a key and not a finger, Android gives the focus to the first field as the screen opens
        # (ViewRootImpl.performTraversals), and a Tab would take it away: it is asked before pressing any (CI #190).
        sleep 1
        n=0
        while pide foco && [ "$dicho" = "sin campo" ] && [ "$n" -lt 4 ]; do
            teclas 61 || true
            n=$((n + 1))
            sleep 1
        done
        [ "$dicho" = "${PROPIOS["Propio"]}" ] || { fallo "$que, llegar a «Propio»" "tras $n tabuladores, el foco lo tiene: $dicho"; continue; }
        apunta "Con TalkBack, tabuladores hasta «Propio» al abrir la pantalla" "$n"
        pide nodo || true
        [ "$dicho" = "clave editable enfocable nombre pegar poner 0" ] || fallo "$que, el nodo" "la vista da: $dicho"
        espera_editor ninguno && escribe letras "$CLAVE" || fallo "$que, escribir" "$dicho"
        if exige "$que, escribir" "Propio" "bien=$TEXTO" vacío=; then
            escribe borra - 3 || fallo "$que, borrar" "$dicho"
            exige "$que, borrar" "Propio" bien=Clavero "no borra=$TEXTO" vacío= || true
        fi
        # And with Tab, to the next one of ours: what is typed goes to the one that has the focus, and only there.
        limpia || true
        for n in 1 2 3; do
            teclas 61 || true
            sleep 1
            if pide foco && [ "$dicho" != "sin campo" ]; then break; fi
        done
        if [ "$dicho" = "${PROPIOS["Propio 2"]}" ]; then
            espera_editor ninguno && escribe letras "$CLAVE" || fallo "$que, escribir en «Propio 2»" "$dicho"
            exige "$que, escribir en «Propio 2»" "Propio 2" "bien=$TEXTO" vacío= || true
        else fallo "$que, llegar a «Propio 2»" "tras $n tabuladores, el foco lo tiene: $dicho"; fi
        sigue_viva "$que"
        estado="$(lector_esta)"
        [ "$estado" = conectado ] || fallo "$que" "al acabar, TalkBack no sigue conectado ($estado)"
    done
    vez=3
    # Off, whatever it said: what comes after must not run with it on.
    adb_ shell 'settings put secure accessibility_enabled 0; settings delete secure enabled_accessibility_services' > /dev/null 2>&1 || true
    espera_lector apagado || fallo "$que" "no se apaga ($estado)"
    adb_ shell am force-stop "$talkback" > /dev/null 2>&1 || true
}

# --- Autofill ---

# nuevas_sesiones <field> <screen>: how many autofill sessions Android writes down for touching it and typing, in a new process
# (U-4 of the review of task 0b.9). Its history has only the last 20 of all, so the ones that were not there before are what
# counts. The field is touched directly: enfoca may touch another one. Only what is asked for here is counted or said.
nuevas_sesiones() {
    local antes ahora una n=0 pantalla_="$paquete/app.seguridad.pruebacampo.$2"
    proceso_nuevo || return 1
    el_pid="$pid"
    if [ "$2" = ControlActivity ]; then
        motivo="no se abre su pantalla"
        [[ "$(adb_ shell am start -W -n "$pantalla_" 2>&1)" == *"Status: ok"* ]] || return 1
    fi
    motivo="Android no da su historial"
    antes="$(ids_de_autorrelleno "$pantalla_")" || return 1
    toca_campo "$1" || return 1
    motivo="no se puede escribir en él"
    escribe letras 00610062 || return 1
    if [ "$1" = Propio ]; then hay_texto; [ "$quien" = "Propio 2" ] || { motivo="lo escrito no está en él"; return 1; }; fi
    sleep 2
    motivo="Android no da su historial"
    ahora="$(ids_de_autorrelleno "$pantalla_")" || return 1
    sigue_viva "B10, escribir en un proceso nuevo"
    for una in $ahora; do if [[ " $antes " != *" $una "* ]]; then n=$((n + 1)); fi; done
    nuevas="$n"
}
ids_de_autorrelleno() { adb_ shell dumpsys autofill 2> /dev/null | py autorrelleno "$1"; }
autorrelleno() {
    local control nuevas="" que="Sesiones de autorrelleno"
    nuevas_sesiones "De control" ControlActivity || { apunta "$que" "sin medir (el control: $motivo)"; return; }
    control="$nuevas"
    nuevas_sesiones "Propio" PruebaCampoActivity || { apunta "$que" "sin medir («Propio»: $motivo)"; return; }
    apunta "$que" "«Propio», $nuevas; un campo normal, de control, $control$([ "$control" -gt 0 ] || echo " (el control no sale: no prueba nada)")"
    [ "$nuevas" = 0 ] || fallo "$que" "«Propio» abre alguna, y no tenía que ofrecerse"
}

motivo="" xy="" estado=""
for vez in 1 2 3; do
    b8_nodo
    b9_dialogo_y_b8_eventos
    vuelve
    vacia_componiendo
    giro
    sigue_viva "B9, el foco y el giro"
    medir
    pintar
    sigue_viva "B10, medir y pintar"
    autorrelleno
    tarde
    reabre
    echo "Vez $vez de 3: hecho, a los $SECONDS s."
done
con_talkback
echo "TalkBack: hecho, a los $SECONDS s."
mira_cierres
adb_ shell "ime reset; settings put system user_rotation 0" > /dev/null 2>&1 || true
adb_ uninstall "$paquete" > /dev/null 2>&1 || true
rm -f "$trabajo/ui.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt" "$trabajo/dumpsys.txt"

di "B8, lo que se da a la accesibilidad: $(bien_en B8)."
di "B9, el campo entre los de Compose: $(bien_en B9)."
di "B10, sin fallar ni frenar: $(bien_en B10)."
di_no_pedidas
di_apuntes
di "No se oye lo que dice TalkBack: si echa en falta el evento de selección, no lo dice este guion."
di "Lecturas: $n_ordenes órdenes al teclado de prueba, $n_resumenes resúmenes (de ellos, $n_tarde llegaron tarde) y $n_pantallas pantallas (sin poder leerlas, $n_ilegibles), en $SECONDS s. Campos que han hecho falta recuperar: $n_recuperados; con el foco y tocados otra vez: $n_revividos."
cuenta_fallos "El campo no convive como se espera"
echo "El campo convive como se espera."
