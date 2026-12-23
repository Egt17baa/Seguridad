#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.6): the contract of the password field with a keyboard (B1, B2 and B3), on arrancar.sh google.
#
#   bash scripts/emulador/campo-contrato.sh Clavero-prueba-campo.apk        # the contract, three times
#   bash scripts/emulador/campo-contrato.sh Clavero-prueba-campo.apk 3      # only row 18, that many times (R37-3 and R37-4)
#
# Only row 18: in «Propio» and in «De hoy» as the screen is, and in «Propio» with the window from edge to edge, as MainActivity has
# it. The first time, «Propio» just after the controls; from then on, each one on a screen just opened. If a field cannot be used
# even so, with a new process for the keyboard, and it is written down. Four times are the four mixes of what the first one has of
# its own: the other keyboard without a process, and the focus just moved and taken away.
#
# The keyboard is the test's own (TecladoDePrueba.kt): a real one for Android, which writes what `am broadcast` orders.
#
# 1. The controls. Today's field lets the keyboard read what it has, one unit changed in what is expected is seen, and the field
#    outside NoLearningInput does not ask the keyboard not to learn. If one fails, the test keyboard proves nothing, and that is all.
# 2. Three times, in our field and in today's: the 16 sequences (their results are written by hand in emulador.py), what the
#    review of tasks 0b.4 and 0b.5 adds (rows 17 to 22), the five reads and what each field asks the keyboard for.
#
# Before and after each step it reads the counters of the test app (R37-2, Contadores.kt): on a failure it says what changed in
# each one, and at the end, any loss of the focus that it had not asked for. They judge nothing.
#
# A failure does not stop it: it goes on with the next row, and at the end it says each one with its row, its step and how many
# of the three times. Out go lengths, fixed words and counts; never what is typed (which is invented) nor a screen.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
# shellcheck source=scripts/emulador/campo.sh
source "$(dirname "${BASH_SOURCE[0]}")/campo.sh"
apk="${1:?uso: campo-contrato.sh <apk de prueba-campo> [veces, solo la fila 18]}"
veces="${2:-}"
if [ "$#" -gt 1 ] && ! [[ "$veces" =~ ^[1-9][0-9]{0,2}$ && "$veces" -le 300 ]]; then falla "Las veces tienen que ser un número del 1 al 300."; fi
titulo "El contrato del campo con el teclado (B1, B2 y B3)"
comienza "$apk"
py secuencias > "$trabajo/secuencias.txt"
declare -A apuntado=() avisos_al_elegir=()

# cambia_de_teclado: to another one and back, as from its button. The new session has its own count of starts.
# Only row 18: what may make its first time different (R37-4). Of each four times, the first two have the other keyboard without a
# process, and the odd ones come just after the control that moves the focus and takes it away. The first of all is left as it is.
frio() { [ "$vez" -gt 1 ] && [ $(((vez - 1) % 4)) -lt 2 ]; }
tras_los_controles() { [ $((vez % 2)) = 1 ]; }
# prepara_el_otro <package>: takes its process away if this time wants it so, and says whether it had one.
prepara_el_otro() {
    local suyo
    suyo="$(pid_de "$1")"
    if frio && [[ "$suyo" =~ ^[0-9]+$ ]]; then
        adb_ shell kill -9 "$suyo" > /dev/null 2>&1 || true
        sleep 1
        suyo="$(pid_de "$1")"
    fi
    echo "    Vez $vez, «$campo»$variante: el otro teclado, $([ -n "$suyo" ] && echo "en marcha" || echo "sin proceso")."
}
cambia_de_teclado() {
    local otro
    otro="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r' | grep -v "^$paquete/" | sed -n 1p || true)"
    [ -n "$otro" ] || { dicho="no hay otro teclado"; return 1; }
    if [[ "$otro" =~ ^[A-Za-z0-9._]+/[A-Za-z0-9._]+$ ]]; then apunta "El otro teclado" "$otro"; fi
    if [ -n "$veces" ]; then prepara_el_otro "${otro%%/*}"; fi
    adb_ shell ime set "$otro" > /dev/null 2>&1 || { dicho="no se puede poner el otro teclado"; return 1; }
    sleep 2
    [ "$(teclado_en_uso)" = "$otro" ] || { dicho="Android no pone el otro teclado"; return 1; }
    pon_teclado "$paquete" 20 > /dev/null || { dicho="no se puede volver al teclado de prueba: $motivo"; return 1; }
    sleep 1
    espera_editor ninguno "$campo" "cambiar de teclado" || { dicho="el teclado, al volver, no tiene campo"; return 1; }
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
            espera_editor "$antes" "$campo" "reiniciar la conexión" || { dicho="el teclado no tiene campo tras reiniciar la conexión"; return 1; }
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

como_vuelve() { if [ -n "$recuperado" ]; then echo "vuelve al tocar otro campo"; else echo "vuelve al tocarlo"; fi; }
# retoma <field>: after a row that failed, for the next one.
retoma() {
    local antes tocados="$n_tocados"
    lee_cuentas
    antes="$cuentas"
    if enfoca "$1"; then echo "«$1»$variante $(como_vuelve)."; else echo "«$1»$variante no vuelve: $motivo."; fi
    lee_cuentas
    compara "$antes" "$cuentas"
    pide altos || true
    echo "    Al volver, con $((n_tocados - tocados)) toques: $cambia. Altos: $dicho. Ventana del teclado: $(ventana_del_teclado)"
}

# What the screen has of its own in this row, for its name.
variante=""
traza=()
# al_fallar <row and field> <what>: where the focus is, before anything is touched, and what each step changed.
al_fallar() {
    local foco una
    pide foco || true
    foco="$dicho"
    pide ventana || true
    apunta "$1, al fallar" "foco, $foco; ventana, $dicho"
    echo "$1, vez $vez, $2. Foco: $foco. Ventana: $dicho."
    for una in "${traza[@]}"; do echo "    $una"; done
}

# una_fila <field> <row>: its steps, one by one, with the field looked at after each one. 1 if the field cannot be used at all.
una_fila() {
    local campo="$1" fila="$2" n_paso de orden hex n nombre antes bien cual_paso
    nombre="Fila $fila en «$campo»$variante"
    # Each row begins with a field that writes, whatever the one before did to it.
    if ! recibe "$campo"; then
        if ! enfoca "$campo"; then fallo "«$campo»$variante" "se deja en la fila $fila, que no puede empezar: $motivo"; return 1; fi
        fallo "«$campo»$variante" "al empezar la fila $fila no recibía lo que se escribe; $(como_vuelve)"
    fi
    traza=() cuentas=""
    while read -r n_paso de orden hex n <&3; do
        cual_paso="paso $n_paso de $de ($orden)"
        antes="$cuentas"
        lee_cuentas
        if [ "$n_paso" != 1 ]; then
            compara "$antes" "$cuentas"
            if [ "$cambia" != nada ]; then traza+=("antes del $cual_paso: $cambia"); fi
            no_pedido "$nombre, antes del $cual_paso"
        fi
        antes="$cuentas" bien=1
        paso "$orden" "$hex" "$n" || bien=""
        lee_cuentas
        compara "$antes" "$cuentas"
        traza+=("$cual_paso: $cambia")
        no_pedido "$nombre, $cual_paso"
        if [ "$fila" = 18 ] && { [ "$campo" = Propio ] || [ -n "$veces" ]; }; then apunta "$nombre, $cual_paso, contadores" "$cambia"; fi
        if pierde_alguno; then di_perdida "$nombre, $cual_paso"; fi
        if [ -z "$bien" ]; then
            fallo "$nombre" "paso $n_paso de $de ($orden): $dicho"
            al_fallar "$nombre" "en el $cual_paso"
            retoma "$campo"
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
                al_fallar "$nombre" "en el $cual_paso"
                retoma "$campo"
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

abre_la_prueba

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
if ! control_de_cuentas; then
    [ -z "$veces" ] || falla "Control: los contadores no ven lo que tenían que ver (${motivo:-sin motivo})."
    di "Control de los contadores: no vale (${motivo:-sin motivo}). Lo que digan no prueba nada."
fi
echo "Controles: bien."

# prepara <field> [edges]: that field ready on a screen just opened. If touching it is not enough, the keyboard gets a new process
# and the screen is opened again: that says which of the two had gone deaf.
prepara() {
    local suyo
    reabre "${2:-}"
    if enfoca "$1"; then return 0; fi
    echo "«$1»$variante, con la pantalla recién abierta: $motivo. Ventana del teclado: $(ventana_del_teclado)"
    suyo="$(pid_de "$paquete:teclado")"
    if [[ "$suyo" =~ ^[0-9]+$ ]]; then adb_ shell kill -9 "$suyo" > /dev/null 2>&1 || true; fi
    sleep 3
    pon_teclado "$paquete" "$ESPERA_TECLADO" > /dev/null || { motivo="el teclado no vuelve: $motivo"; return 1; }
    reabre "${2:-}"
    if enfoca "$1"; then apunta "Con la pantalla recién abierta no recibía nada" "con otro proceso del teclado, sí"; return 0; fi
    apunta "Con la pantalla recién abierta no recibía nada" "con otro proceso del teclado, tampoco"
    return 1
}
# reabre [edges]: closes the screen and opens it.
reabre() {
    pide acaba || true
    sleep 1
    abre_la_pantalla
    if [ -n "${1:-}" ]; then pide borde || true; sleep 1; fi
}

# solo_la_18: row 18, $veces times, whatever fails (R37-3 and R37-4). It ends the script.
solo_la_18() {
    local antes hechas=0 malas=0 seguidas=0 caso
    de_veces="$veces"
    # The control of the counters has just taken the focus away.
    enfoca "Propio" || falla "No se puede escribir en «Propio»: $motivo."
    for vez in $(seq 1 "$veces"); do
        antes="$n_fallos"
        for caso in "Propio" "De hoy" "Propio de borde a borde"; do
            variante=""
            if [ "$caso" = "Propio de borde a borde" ]; then variante=" de borde a borde"; fi
            if [ "$vez $caso" != "1 Propio" ] && ! prepara "${caso%"$variante"}" "$variante"; then
                fallo "«${caso%"$variante"}»$variante" "no se puede preparar: $motivo"
                seguidas=$((seguidas + 1))
            elif [ "$vez" -gt 1 ] && [ "$caso" = Propio ] && tras_los_controles && ! { control_de_cuentas && enfoca Propio; }; then
                fallo "«Propio»" "no se puede preparar tras los controles: $motivo"
                seguidas=$((seguidas + 1))
            elif una_fila "${caso%"$variante"}" 18; then seguidas=0
            else seguidas=$((seguidas + 1)); fi
            if [ "$seguidas" = 5 ]; then break; fi
        done
        hechas="$vez"
        if [ "$n_fallos" != "$antes" ]; then malas=$((malas + 1)); fi
        if [ $((vez % 10)) = 0 ]; then echo "Vez $vez de $veces: hecho, a los $SECONDS s. Con algún fallo, $malas."; fi
        if [ "$seguidas" = 5 ]; then fallo "La fila 18" "se deja: 5 veces seguidas sin poder empezar"; break; fi
    done
    [ "$(pid_de "$paquete")" = "$pid" ] || fallo "La app de prueba" "se ha cerrado durante la tanda"
    mira_cierres
    adb_ shell "ime reset" > /dev/null 2>&1 || true
    adb_ uninstall "$paquete" > /dev/null 2>&1 || true
    rm -f "$trabajo/ui.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt"
    di "Solo la fila 18, en «Propio», en «De hoy» y en «Propio» de borde a borde: $hechas veces de $veces, y $malas con algún fallo, en $SECONDS s."
    di_no_pedidas
    di_apuntes
    cuenta_fallos "La fila 18 no se cumple"
    echo "La fila 18 se cumple."
    exit 0
}
if [ -n "$veces" ]; then solo_la_18; fi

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
mira_cierres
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
di "B10, ningún cierre: $(bien_en B10 | cut -d , -f 1)."
di "Lecturas: $n_ordenes órdenes al teclado, $n_resumenes resúmenes (de ellos, $n_tarde llegaron tarde) y $n_pantallas pantallas (sin poder leerlas, $n_ilegibles), en $SECONDS s. Campos que han hecho falta recuperar: $n_recuperados; con el foco y tocados otra vez: $n_revividos."
di_no_pedidas
di_apuntes
cuenta_fallos "El contrato no se cumple"
echo "El contrato se cumple."
