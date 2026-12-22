#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis: shared by the scripts of the password field (campo-*.sh), after comun.sh; it is sourced, never run.
# What it says: lengths, fixed words and counts; never what is typed (which is invented) nor a screen.
set -euo pipefail

paquete="io.github.egt17baa.seguridad.pruebacampo"
teclado="$paquete/app.seguridad.pruebacampo.TecladoDePrueba"
fuente="app/src/pruebaCampo/java/app/seguridad/pruebacampo/OrdenesDePrueba.kt"
al_teclado="$(texto_de ORDEN_AL_TECLADO "$fuente")"
a_la_pantalla="$(texto_de ORDEN_A_LA_PANTALLA "$fuente")"
ESPERA="${EMULADOR_ESPERA:-45}"
ESPERA_TECLADO="${EMULADOR_ESPERA:-90}"
export ADB_TOPE="${ADB_TOPE:-60}"
# The text fields of the screen, from the top (PruebaCampoActivity.kt).
declare -A SITIO=(["Propio"]=1 ["De hoy"]=2 ["Propio 2"]=3 ["Propio numérico"]=4 ["Buscar"]=5 ["De hoy sin marca"]=6)
CUANTOS=6
# «Clavero-93», what row 1 writes.
CLAVE=0043006c0061007600650072006f002d00390033

n_ordenes=0 n_resumenes=0 n_pantallas=0 n_tarde=0
declare -A fallos=() mala=()
orden_de_fallos=()
# fallo <row, or the measure> <text>: said at once the first time; all of them again at the end.
fallo() {
    local que="$1: $2"
    mala[$1]=1
    if [ -z "${fallos[$que]:-}" ]; then orden_de_fallos+=("$que"); echo "FALLA (vez $vez) $que"; fi
    fallos[$que]=$((${fallos[$que]:-0} + 1))
}

# What an answer of the test app may be, so that nothing else reaches the log.
dato() { tr -d '\r' < "$1" | sed -n 's/^Broadcast completed: result=-1, data="\([0-9a-zñóíá -]*\)"$/\1/p'; }
# ordena <order> [hex] [n] [modifiers]: to the keyboard; its answer in $dicho. Not in a $(…): it counts.
ordena() {
    local args=(--es orden "$1")
    if [ -n "${2:-}" ] && [ "$2" != - ]; then args+=(--es u "$2"); fi
    if [ -n "${3:-}" ]; then args+=(--ei n "$3"); fi
    if [ -n "${4:-}" ]; then args+=(--ei m "$4"); fi
    n_ordenes=$((n_ordenes + 1))
    if ! adb_ shell am broadcast -p "$paquete" -a "$al_teclado" "${args[@]}" > "$trabajo/teclado.txt" 2>&1; then dicho="adb no responde"; return 1; fi
    dicho="$(dato "$trabajo/teclado.txt")"
    if [ -z "$dicho" ]; then dicho="nada (el teclado no está en marcha o su respuesta no se entiende)"; return 1; fi
}
escribe() { ordena "$@" && [ "$dicho" = hecho ]; }
# pantalla_dice <order> [hex] [n]: to the screen (PruebaCampoActivity.kt); its answer in $trabajo/resumen.txt.
pantalla_dice() {
    local args=(--es orden "$1")
    if [ -n "${2:-}" ] && [ "$2" != - ]; then args+=(--es u "$2"); fi
    if [ -n "${3:-}" ]; then args+=(--ei n "$3"); fi
    if [ "$1" = resumen ]; then n_resumenes=$((n_resumenes + 1)); fi
    adb_ shell am broadcast -p "$paquete" -a "$a_la_pantalla" "${args[@]}" > "$trabajo/resumen.txt" 2>&1
}
# pide <order> [hex] [n]: the same, with a one-line answer in $dicho.
pide() {
    pantalla_dice "$@" || true
    dicho="$(dato "$trabajo/resumen.txt")"
    if [ -z "$dicho" ]; then dicho="nada (la pantalla de prueba no responde)"; return 1; fi
}
hay_texto() { pantalla_dice resumen && quien="$(py quien "$trabajo/resumen.txt")" || quien="la pantalla no responde"; }
# mira <field> <row> <step> [alterada]: the judgement in $juicio. A second look, a second later, and it says so if it was late.
mira() {
    pantalla_dice resumen || true
    juicio="$(py juzga "$trabajo/resumen.txt" "$@")"
    if [ -n "${4:-}" ] || [[ "$juicio" != distinto:* ]]; then return 0; fi
    sleep 1
    pantalla_dice resumen || true
    juicio="$(py juzga "$trabajo/resumen.txt" "$@")"
    if [[ "$juicio" != distinto:* ]]; then n_tarde=$((n_tarde + 1)); fi
}

# How many times Android has given the keyboard a field, and what that field asks for: $arranques, $tipo, $opciones and $inicial.
editor() {
    ordena editor || return 1
    read -r arranques tipo opciones inicial <<< "$dicho"
    [[ "$arranques" =~ ^[0-9]+$ ]]
}
# espera_editor <starts before>: until the keyboard has a field given to it after that and nothing more comes for a while. If
# it had it already, Android may not give it again: then the last one is good, after waiting.
espera_editor() {
    local fin=$((SECONDS + 12)) antes=""
    while [ "$SECONDS" -lt "$fin" ]; do
        if editor && [ "$tipo" != - ] && [ "$arranques" != "$1" ] && [ "$arranques" = "$antes" ]; then return 0; fi
        antes="${arranques:-}"
        sleep 0.5
    done
    editor && [ "$tipo" != - ]
}

# sitio_de <field>: its centre in $xy, from the page at its top.
sitio_de() {
    local intento
    for intento in 1 2 3 4 5 6; do
        n_pantallas=$((n_pantallas + 1))
        if pantalla && xy="$(py campo "$trabajo/ui.xml" "$paquete" "${SITIO[$1]}" "$CUANTOS" 2> /dev/null)"; then return 0; fi
        # The page may be scrolled down.
        if [ "$intento" -gt 1 ]; then adb_ shell input swipe 1000 600 1000 1100 200 > /dev/null 2>&1 || true; fi
        sleep 1
    done
    motivo="no se ve entre los $CUANTOS campos de texto ($(py cuantos "$trabajo/ui.xml" "$paquete" 2> /dev/null || echo 0) nodos de la app)"
    return 1
}
# toca_campo <field>: touches it in its place, and waits until the test keyboard has it.
toca_campo() {
    local antes
    sitio_de "$1" || return 1
    editor || true
    antes="${arranques:-0}"
    # shellcheck disable=SC2086
    adb_ shell input tap $xy > /dev/null 2>&1 || { motivo="no se puede tocar la pantalla"; return 1; }
    espera_editor "$antes" || { motivo="tras tocarlo, el teclado no tiene ningún campo ($dicho)"; return 1; }
}

# limpia: the keyboard itself deletes everything; if it cannot, the screen does, and the field has to be touched again.
limpia() {
    if escribe termina && escribe borra - 5000; then
        hay_texto
        if [ "$quien" = nadie ]; then return 0; fi
    fi
    return 1
}
# recibe <field>: it gets what is typed, and is left empty. That it is empty proves nothing: one that has gone deaf is empty too.
recibe() {
    limpia && escribe confirma 0037 || return 1
    hay_texto
    [ "$quien" = "$1 1" ] && limpia
}
# enfoca <field>: touched, empty and proved to be the one that gets what is typed. If touching it is not enough, another field
# is touched before, which makes Android give it a new connection; $recuperado says that it was needed.
enfoca() {
    local intento otro="De hoy"
    if [ "$1" = "$otro" ]; then otro="Buscar"; fi
    motivo="" recuperado=""
    for intento in 1 2 3; do
        if [ "$intento" = 2 ]; then toca_campo "$otro" || true; recuperado=1; fi
        pantalla_dice vacia || true
        if toca_campo "$1"; then
            if escribe confirma 0037; then
                hay_texto
                if [ "$quien" = "$1 1" ] && limpia; then return 0; fi
                motivo="al escribir una letra tiene texto: $quien"
            else
                motivo="al escribir una letra, el teclado dice: $dicho"
            fi
        fi
        sleep 1
    done
    return 1
}

# comienza <apk>: the test app, just installed.
comienza() {
    py autoprueba
    comprobar_apk "$1" "$paquete"
    # One left by an earlier step: Android takes a moment to forget its keyboard too, and that one must not pass for the new one.
    adb_ uninstall "$paquete" > /dev/null 2>&1 || true
    for _ in $(seq 1 30); do
        if ! grep -q "^$paquete/" <<< "$(adb_ shell ime list -a -s 2> /dev/null | tr -d '\r')"; then break; fi
        sleep 1
    done
    instala "$1" "$paquete"
}
# abre_la_prueba: the test keyboard in use and the test screen open and answering.
abre_la_prueba() {
    adb_ shell settings put secure show_ime_with_hard_keyboard 1 > /dev/null 2>&1 || falla "No se puede poner el ajuste del teclado en pantalla."
    pon_teclado "$paquete" "$ESPERA_TECLADO" || falla "No se puede usar el teclado de prueba: $motivo."
    [ "$puesto" = "$teclado" ] || falla "Android llama al teclado de prueba $puesto, y no $teclado."
    abre_la_pantalla
}
abre_la_pantalla() {
    local fin dice
    fin=$((SECONDS + ESPERA))
    until dice="$(adb_ shell am start -W -n "$paquete/app.seguridad.pruebacampo.PruebaCampoActivity" 2>&1)" && [[ "$dice" != *Error* ]]; do
        [ "$SECONDS" -lt "$fin" ] || falla "No se abre la app de prueba en $ESPERA s."
        sleep 1
    done
    until pantalla_dice resumen && py quien "$trabajo/resumen.txt" > /dev/null 2>&1; do
        [ "$SECONDS" -lt "$fin" ] || falla "La pantalla de prueba no responde (¿sin núcleo, o cerrada? proceso: $(pid_de "$paquete"))."
        sleep 1
    done
    pid="$(pid_de "$paquete")"
}

# cuenta_fallos <text>: each failure and how many times; red if there is any.
cuenta_fallos() {
    local que
    [ "${#orden_de_fallos[@]}" -gt 0 ] || return 0
    for que in "${orden_de_fallos[@]}"; do di "$que (${fallos[$que]} de 3 veces)."; done
    falla "$1: fallos distintos, ${#orden_de_fallos[@]}, arriba."
}
