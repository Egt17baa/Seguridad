#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.6): the contract of the password field with a keyboard (B1, B2 and B3), on arrancar.sh google.
#
#   bash scripts/emulador/campo-contrato.sh Clavero-prueba-campo.apk
#
# The keyboard is the test's own (TecladoDePrueba.kt): a real one for Android, which writes what `am broadcast` orders.
#
# 1. The controls. Today's field lets the keyboard read what it has, one unit changed in what is expected is seen, and the field
#    outside NoLearningInput does not ask the keyboard not to learn. If one fails, the test keyboard proves nothing, and that is all.
# 2. Three times, in our field and in today's: the 16 sequences (their results are written by hand in emulador.py), what the
#    review of tasks 0b.4 and 0b.5 adds (rows 17 to 22), the five reads and what each field asks the keyboard for.
#
# A failure does not stop it: it goes on with the next row, and at the end it says each one with its row, its step and how many
# of the three times. Out go lengths, fixed words and counts; never what is typed (which is invented) nor a screen.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: campo-contrato.sh <apk de prueba-campo>}"
paquete="io.github.egt17baa.seguridad.pruebacampo"
teclado="$paquete/app.seguridad.pruebacampo.TecladoDePrueba"
fuente="app/src/pruebaCampo/java/app/seguridad/pruebacampo/OrdenesDePrueba.kt"
al_teclado="$(texto_de ORDEN_AL_TECLADO "$fuente")"
a_la_pantalla="$(texto_de ORDEN_A_LA_PANTALLA "$fuente")"
ESPERA="${EMULADOR_ESPERA:-45}"
export ADB_TOPE="${ADB_TOPE:-60}"
# The text fields of the screen, from the top (PruebaCampoActivity.kt).
declare -A SITIO=(["Propio"]=1 ["De hoy"]=2 ["Propio 2"]=3 ["Propio numérico"]=4 ["Buscar"]=5 ["De hoy sin marca"]=6)
CUANTOS=6
# «Clavero-93», what row 1 writes.
CLAVE=0043006c0061007600650072006f002d00390033

titulo "El contrato del campo con el teclado (B1, B2 y B3)"
py autoprueba
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"
py secuencias > "$trabajo/secuencias.txt"

n_ordenes=0 n_resumenes=0 n_pantallas=0 n_tarde=0
declare -A fallos=() mala=() apuntado=() avisos_al_elegir=()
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
# ordena <order> [hex] [n]: to the keyboard; its answer in $dicho. Not in a $(…): it counts.
ordena() {
    local args=(--es orden "$1")
    if [ -n "${2:-}" ] && [ "$2" != - ]; then args+=(--es u "$2"); fi
    if [ -n "${3:-}" ]; then args+=(--ei n "$3"); fi
    n_ordenes=$((n_ordenes + 1))
    if ! adb_ shell am broadcast -p "$paquete" -a "$al_teclado" "${args[@]}" > "$trabajo/teclado.txt" 2>&1; then dicho="adb no responde"; return 1; fi
    dicho="$(dato "$trabajo/teclado.txt")"
    if [ -z "$dicho" ]; then dicho="nada (el teclado no está en marcha o su respuesta no se entiende)"; return 1; fi
}
escribe() { ordena "$@" && [ "$dicho" = hecho ]; }
# To the screen: resumen, vacia, reinicia, pon.
pantalla_dice() {
    if [ "$1" = resumen ]; then n_resumenes=$((n_resumenes + 1)); fi
    adb_ shell am broadcast -p "$paquete" -a "$a_la_pantalla" --es orden "$1" > "$trabajo/resumen.txt" 2>&1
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

# toca_campo <field>: touches it in its place, and waits until the keyboard has it.
toca_campo() {
    local xy="" antes intento
    for intento in 1 2 3 4 5 6; do
        n_pantallas=$((n_pantallas + 1))
        if pantalla && xy="$(py campo "$trabajo/ui.xml" "$paquete" "${SITIO[$1]}" "$CUANTOS" 2> /dev/null)"; then break; fi
        xy=""
        # The page may be scrolled down.
        if [ "$intento" -gt 1 ]; then adb_ shell input swipe 1000 600 1000 1100 200 > /dev/null 2>&1 || true; fi
        sleep 1
    done
    if [ -z "$xy" ]; then
        motivo="no se ven sus $CUANTOS campos de texto a la vez ($(py cuantos "$trabajo/ui.xml" "$paquete" 2> /dev/null || echo 0) nodos de la app)"
        return 1
    fi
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
# enfoca <field>: touched, empty and proved to be the one that gets what is typed.
enfoca() {
    local intento
    motivo=""
    for intento in 1 2 3; do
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

# cambia_de_teclado: to another one and back, as from its button. The new session has its own count of starts.
cambia_de_teclado() {
    local otro
    otro="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r' | grep -v "^$paquete/" | sed -n 1p || true)"
    [ -n "$otro" ] || { dicho="no hay otro teclado"; return 1; }
    adb_ shell ime set "$otro" > /dev/null 2>&1 || { dicho="no se puede poner el otro teclado"; return 1; }
    sleep 2
    adb_ shell ime set "$teclado" > /dev/null 2>&1 || { dicho="no se puede volver al teclado de prueba"; return 1; }
    sleep 1
    espera_editor ninguno || { dicho="el teclado, al volver, no tiene campo"; return 1; }
    dicho=hecho
}

# paso <order> <hex> <n>: a step of a row; $dicho is «hecho» if it was done.
paso() {
    local antes
    case "$1" in
        reinicia)
            editor || return 1
            antes="$arranques"
            pantalla_dice reinicia || { dicho="la pantalla no responde"; return 1; }
            espera_editor "$antes" || { dicho="el teclado no tiene campo tras reiniciar la conexión"; return 1; }
            if [ "$arranques" = "$antes" ]; then dicho="la conexión no se ha reiniciado"; return 1; fi
            ;;
        cambia) cambia_de_teclado ;;
        tecla) adb_ shell input keyevent "$3" > /dev/null 2>&1 || { dicho="adb no manda la tecla"; return 1; } ;;
        lote | selecciona)
            # What the keyboard has heard until here does not count.
            sleep 0.5
            ordena avisos || return 1
            escribe "$1" "$2" "$3" || return 1
            sleep 0.5
            ordena avisos || return 1
            avisos="$dicho"
            if [ "$1" = selecciona ]; then avisos_al_elegir[$campo]="$avisos"; fi
            ;;
        *) escribe "$1" "$2" "$3" ;;
    esac
}

# una_fila <field> <row>: its steps, one by one, with the field looked at after each one. 1 if the field cannot be used at all.
una_fila() {
    local campo="$1" fila="$2" n_paso de orden hex n nombre
    nombre="Fila $fila en «$campo»"
    if ! limpia && ! enfoca "$campo"; then fallo "«$campo»" "se deja en la fila $fila, que no puede empezar con el campo vacío: $motivo"; return 1; fi
    while read -r n_paso de orden hex n <&3; do
        if ! paso "$orden" "$hex" "$n"; then
            fallo "$nombre" "paso $n_paso de $de ($orden): $dicho"
            enfoca "$campo" || true
            return 0
        fi
        if [ "$orden" = lote ] && [ "$campo" = Propio ] && [ "$avisos" != 1 ]; then fallo "$nombre" "paso $n_paso de $de (lote): el teclado recibe $avisos avisos y tenía que recibir 1"; fi
        mira "$campo" "$fila" "$n_paso"
        case "$juicio" in
            igual | "sin mirar") ;;
            apunta:*)
                if [ -n "${apuntado[$nombre]:-}" ] && [ "${apuntado[$nombre]}" != "$juicio" ]; then fallo "$nombre" "no da siempre lo mismo (${apuntado[$nombre]#apunta: }; ahora, ${juicio#apunta: })"; fi
                apuntado[$nombre]="$juicio"
                ;;
            *)
                fallo "$nombre" "paso $n_paso de $de ($orden): ${juicio#distinto: }"
                enfoca "$campo" || true
                return 0
                ;;
        esac
    done 3< <(sed -n "s/^$fila //p" "$trabajo/secuencias.txt")
}

# marca <options>: whether it asks the keyboard not to learn (EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING).
marca() { [[ "$1" =~ ^0x[0-9a-f]+$ ]] && [ $(($1 & 0x1000000)) -ne 0 ]; }

# With «Clavero-93» in the field: what the keyboard reads of it, in $dicho.
lecturas() { limpia && escribe confirma "$CLAVE" && mira "$1" 1 1 && [ "$juicio" = igual ] && ordena lee "$CLAVE"; }

# B3 and B2 in a field of ours, touched again with its text, so that an initial text would be seen.
b3_y_b2() {
    local otro="De hoy" tipo_bueno="$2"
    if ! lecturas "$1"; then
        fallo "Lecturas de «$1»" "no se ha podido medir (${juicio:-sin mirar}; el teclado dice: $dicho)"
        enfoca "$1" || true
        return
    fi
    [[ "$dicho" =~ ^0\ 0\ 0\ 0\ [0-]\ no$ ]] && leido=0 || fallo "Lecturas de «$1»" "el teclado lee: $dicho"
    if ! toca_campo "$otro" || ! toca_campo "$1"; then fallo "Editor de «$1»" "no se ha podido medir ($motivo)"; return; fi
    editor_dice="inputType=$tipo imeOptions=$opciones, texto inicial $inicial"
    if [ "$tipo" != "$tipo_bueno" ] || ! marca "$opciones" || [ $((opciones & 0x2000000)) -eq 0 ] || [[ ! "$inicial" =~ ^[0-]$ ]]; then
        fallo "Editor de «$1»" "$editor_dice; tenía que ser $tipo_bueno, con 0x1000000 y 0x2000000 y sin texto inicial"
    fi
    # That was this very field and not the other one: its last letter goes.
    escribe borra - 1 || true
    hay_texto
    [ "$quien" = "$1 9" ] || fallo "Editor de «$1»" "el editor leído es de otro campo (tras borrar, tiene texto: $quien)"
}

adb_ shell settings put secure show_ime_with_hard_keyboard 1 > /dev/null 2>&1 || falla "No se puede poner el ajuste del teclado en pantalla."
adb_ shell "ime enable '$teclado' && ime set '$teclado'" > "$trabajo/ime.txt" 2>&1 || falla "Android no acepta el teclado de prueba."
adb_ shell am start -W -n "$paquete/app.seguridad.pruebacampo.PruebaCampoActivity" > /dev/null 2>&1 || falla "No se abre la app de prueba."
fin=$((SECONDS + ESPERA))
until pantalla_dice resumen && py quien "$trabajo/resumen.txt" > /dev/null 2>&1; do
    [ "$SECONDS" -lt "$fin" ] || falla "La pantalla de prueba no responde (¿sin núcleo, o cerrada? proceso: $(pid_de "$paquete"))."
    sleep 1
done
pid="$(pid_de "$paquete")"

vez=0
enfoca "De hoy" || falla "Control: no se puede escribir en «De hoy»: $motivo."
lecturas "De hoy" || falla "Control: no se puede medir el campo de hoy (${juicio:-sin mirar}; el teclado dice: $dicho)."
read -r leidas _ <<< "$dicho"
[ "$leidas" = 10 ] && [[ "$dicho" == *" sí" ]] || falla "Control: el campo de hoy no deja leer su texto ($dicho): no leer nada en el propio no probaría nada."
mira "De hoy" 1 1 alterada
[[ "$juicio" == distinto:* ]] || falla "Control: con una unidad cambiada en lo esperado, el juicio es «$juicio»: no vale."
editor && marca "$opciones" || falla "Control: «De hoy» no pide no aprender (${opciones:-sin campo}), y dentro de NoLearningInput tenía que pedirlo."
enfoca "De hoy sin marca" || falla "Control: no se puede escribir en «De hoy sin marca»: $motivo."
editor && [ "$tipo" != - ] || falla "Control: «De hoy sin marca» no da su editor ($dicho)."
if marca "$opciones"; then falla "Control: «De hoy sin marca» también pide no aprender ($opciones): verlo en el propio no prueba nada."; fi
echo "Controles: bien."

leido="" editor_dice="" editor_propio="" editor_numerico=""
for vez in 1 2 3; do
    for campo in "De hoy" "Propio"; do
        if ! enfoca "$campo"; then fallo "«$campo»" "no se puede escribir en él: $motivo"; continue; fi
        for fila in $(cut -d' ' -f1 "$trabajo/secuencias.txt" | uniq); do
            if [ "$fila" = 20 ]; then pantalla_dice pon || true; fi
            una_fila "$campo" "$fila" || break
        done
        echo "Vez $vez de 3, «$campo»: hecho, a los $SECONDS s."
    done
    if enfoca Propio; then b3_y_b2 Propio 0x81; else fallo "Lecturas de «Propio»" "no se puede escribir en él: $motivo"; fi
    editor_propio="${editor_dice:-$editor_propio}"
    editor_dice=""
    if enfoca "Propio numérico"; then b3_y_b2 "Propio numérico" 0x12; else fallo "Lecturas de «Propio numérico»" "no se puede escribir en él: $motivo"; fi
    editor_numerico="${editor_dice:-$editor_numerico}"
    editor_dice=""
done
[ "$(pid_de "$paquete")" = "$pid" ] || fallo "La app de prueba" "se ha cerrado durante la tanda"
adb_ shell "ime reset" > /dev/null 2>&1 || true
adb_ uninstall "$paquete" > /dev/null 2>&1 || true
rm -f "$trabajo/ui.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt"

# bien <first row> <last row> <field>…: how many of those rows never failed.
bien() {
    local i campo n=0 malas="$1" ultima="$2"
    shift 2
    for i in $(seq "$malas" "$ultima"); do
        for campo in "$@"; do if [ -n "${mala["Fila $i en «$campo»"]:-}" ] || [ -n "${mala["«$campo»"]:-}" ]; then continue 2; fi; done
        n=$((n + 1))
    done
    echo "$n"
}
di "Control: el campo de hoy deja leer $leidas de 10 unidades; el propio, ${leido:-sin medir o alguna (véase abajo)}."
di "Contrato: $(bien 1 16 "Propio" "De hoy") de 16 secuencias, 3 de 3 veces. Además, en «Propio», $(bien 17 22 "Propio") de 6."
di "Editor de «Propio»: ${editor_propio:-sin medir}; el numérico: ${editor_numerico:-sin medir}."
for nombre in "Fila 14 en «De hoy»" "Fila 17 en «De hoy»" "Fila 18 en «De hoy»" "Fila 19 en «De hoy»" "Fila 20 en «De hoy»" "Fila 21 en «De hoy»" "Fila 22 en «De hoy»" "Fila 22 en «Propio»"; do
    que="${apuntado[$nombre]:-sin medir}"
    di "Se apunta. $nombre: ${que#apunta: }."
done
di "Se apunta. Avisos al teclado tras elegir un sitio que no es el final: «De hoy», ${avisos_al_elegir["De hoy"]:-sin medir}; «Propio», ${avisos_al_elegir["Propio"]:-sin medir}."
di "Lecturas: $n_ordenes órdenes al teclado, $n_resumenes resúmenes (de ellos, $n_tarde llegaron tarde) y $n_pantallas pantallas, en $SECONDS s."
if [ "${#orden_de_fallos[@]}" -gt 0 ]; then
    for que in "${orden_de_fallos[@]}"; do di "$que (${fallos[$que]} de 3 veces)."; done
    falla "El contrato no se cumple: fallos distintos, ${#orden_de_fallos[@]}, arriba."
fi
echo "El contrato se cumple."
