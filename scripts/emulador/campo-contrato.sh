#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.6): the contract of the password field with a keyboard (B1, B2 and B3), on arrancar.sh google.
#
#   bash scripts/emulador/campo-contrato.sh Clavero-prueba-campo.apk        # the contract, three times
#   bash scripts/emulador/campo-contrato.sh Clavero-prueba-campo.apk 60     # only row 18 (R39-6, the second run)
#
# Only row 18, with the window from edge to edge, as MainActivity has it: on Android 13, that many times, and one of each three also with
# the window of before; on Android 16, half of them, as there every window of an activity is from edge to edge. «Propio del diálogo»,
# one of each six, and one of each three. Each one on a screen just opened, and about half of them just after the control that moves the
# focus. The window of before is the control, which has to fail: one of each ten times at least, or the run is not good. From edge to edge
# nothing may be lost. In the others a loss of the focus is only counted, but it has to be told (B11): the keyboard goes, and an order
# without an answer is not enough. It has to have been in sight just before the row, or it proves nothing. Any other failure of the row
# is red in every window, as nothing excuses it. After each loss, without opening the screen again: how the field is, and then what cures
# it, one thing after another with one tap each (R39-4). If the first tap does not, the run is red; and also if the first one of all, on
# the screen just opened, gets to the field and it does not write.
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
cambia_de_teclado() {
    local otro
    otro="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r' | grep -v "^$paquete/" | sed -n 1p || true)"
    [ -n "$otro" ] || { dicho="no hay otro teclado"; return 1; }
    if [[ "$otro" =~ ^[A-Za-z0-9._]+/[A-Za-z0-9._]+$ ]]; then apunta "El otro teclado" "$otro"; fi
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
    # Only row 18: tras_perder does it, one thing after another.
    if [ -n "$veces" ]; then return 0; fi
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
# Whether a field of ours has lost the focus in this row, whether after any of its losses the keyboard was still there, and whether an
# order got no answer. And whether something was lost and the keyboard was told that it was done.
perdido="" sigue_ahi="" sin_contestar="" callada=""
# asoma_el_teclado <field>: whether its window sees the keyboard, in three seconds at most. Without it, not seeing it later proves nothing.
asoma_el_teclado() {
    local fin=$((SECONDS + 3))
    until pide asoma - "${PROPIOS[$1]}" && [ "$dicho" = 1 ]; do
        if [ "$SECONDS" -ge "$fin" ]; then motivo="antes de la fila no se ve el teclado: $dicho"; return 1; fi
        sleep 0.5
    done
}
# mira_si_se_esconde <field>: just after a loss, whether the keyboard goes (B11): not in sight twice in a row, half a second apart, as a
# change of keyboard hides it for a moment. In three seconds at most, and one look more if the last one did not see it.
mira_si_se_esconde() {
    local dijo="$dicho" fin=$((SECONDS + 3)) sin_verlo=0
    while true; do
        if pide asoma - "${PROPIOS[$1]}" && [ "$dicho" = 0 ]; then sin_verlo=$((sin_verlo + 1)); else sin_verlo=0; fi
        if [ "$sin_verlo" -ge 2 ]; then break; fi
        if [ "$sin_verlo" = 0 ] && [ "$SECONDS" -ge "$fin" ]; then sigue_ahi=1; break; fi
        sleep 0.5
    done
    dicho="$dijo"
}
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
    traza=() cuentas="" perdido="" sigue_ahi="" sin_contestar="" callada=""
    while read -r n_paso de orden hex n <&3; do
        cual_paso="paso $n_paso de $de ($orden)"
        antes="$cuentas"
        lee_cuentas
        if [ "$n_paso" != 1 ]; then
            compara "$antes" "$cuentas"
            if [ "$cambia" != nada ]; then traza+=("antes del $cual_paso: $cambia"); fi
            no_pedido "$nombre, antes del $cual_paso"
            if pierde && [ -n "${PROPIOS[$campo]:-}" ]; then perdido=1; mira_si_se_esconde "$campo"; fi
        fi
        antes="$cuentas" bien=1
        paso "$orden" "$hex" "$n" || bien=""
        lee_cuentas
        compara "$antes" "$cuentas"
        traza+=("$cual_paso: $cambia")
        no_pedido "$nombre, $cual_paso"
        if [ "$fila" = 18 ] && { [ "$campo" = Propio ] || [ -n "$veces" ]; }; then apunta "$nombre, $cual_paso, contadores" "$cambia"; fi
        if pierde_alguno; then di_perdida "$nombre, $cual_paso"; fi
        if pierde && [ -n "${PROPIOS[$campo]:-}" ]; then perdido=1; mira_si_se_esconde "$campo"; fi
        if [ -z "$bien" ]; then
            if [ "$dicho" = "sin respuesta" ]; then sin_contestar=1; fi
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
                # With or without the focus: every order said that it was done, and the text is not what they wrote.
                if [[ "$juicio" == distinto:* ]] && [ -n "${PROPIOS[$campo]:-}" ]; then callada=1; fi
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

# --- Only row 18: the second run of R39-6 ---

# When no other case begins: the job has 230 minutes, and what has not been measured has to be said, not cut short.
TOPE_DE_LA_TANDA="${EMULADOR_TOPE:-11400}"
declare -A CAMPO_DE=([antigua]="Propio" [borde]="Propio" [dialogo]="Propio del diálogo")
declare -A VARIANTE_DE=([antigua]=" en la ventana antigua" [borde]=" de borde a borde" [dialogo]="")
declare -A toca=([antigua]=0 [borde]=0 [dialogo]=0) hechas=([antigua]=0 [borde]=0 [dialogo]=0) sin_alto=([antigua]=0 [borde]=0 [dialogo]=0)
declare -A avisadas=([antigua]=0 [borde]=0 [dialogo]=0) por_la_causa=([antigua]=0 [borde]=0 [dialogo]=0)
declare -A con_perdida=([antigua]=0 [borde]=0 [dialogo]=0) con_fallo=([antigua]=0 [borde]=0 [dialogo]=0) sordos=([antigua]=0 [borde]=0 [dialogo]=0)
# Two pairs just after that control and two without it, so that each order of the pair has both.
tras_los_controles() { [ $(((vez - 1) / 2 % 2)) = 0 ]; }

# juzga <row> <text>: a failure in any case, also where the losses are only written down.
juzga() { local se_apunta=""; fallo "$@"; }

# subio <counter>: how much that one goes up in $cambia.
subio() { if [[ ", $cambia," == *", $1 +"* ]]; then local r=", $cambia,"; r="${r#*", $1 +"}"; echo "${r%%,*}"; else echo 0; fi; }
# otro_proceso_del_teclado: a new one for the test keyboard, in use.
otro_proceso_del_teclado() {
    local suyo
    suyo="$(pid_de "$paquete:teclado")"
    if [[ "$suyo" =~ ^[0-9]+$ ]]; then adb_ shell kill -9 "$suyo" > /dev/null 2>&1 || true; fi
    sleep 3
    pon_teclado "$paquete" "$ESPERA_TECLADO" > /dev/null || { motivo="el teclado no vuelve: $motivo"; return 1; }
}
# reabre <case>: closes the screen and opens it, as that case has it.
reabre() {
    pide acaba || true
    sleep 1
    abre_la_pantalla
    como_es "$1"
}
como_es() {
    if [ "$1" = dialogo ]; then pide dialogo || true; sleep 1; fi
}
# primer_toque <field>: one tap, which has to be enough. What it needs after that is only to go on: if the tap gets to the field and it
# does not write, it is the field's (the table of R39-4), and no cure takes that away.
primer_toque() {
    local destino="" sigue="" cuentas_del_toque=""
    motivo="" recuperado=""
    pantalla_dice vacia || true
    if un_toque "$1" "tocarlo sin haberlo perdido"; then return 0; fi
    echo "    «$1»$variante, un toque sin haber perdido el foco: $sigue. Contadores del toque: $cambia. Lo recibe: $destino."
    case "$sigue" in
        "llegan a la vista"* | "tiene el foco"*) juzga "«$1»$variante" "sin haber perdido el foco, no le basta un toque" ;;
        *) apunta "«$1»$variante, un toque sin haber perdido el foco" "$sigue" ;;
    esac
    enfoca "$1"
}
# prepara <case>: its field ready on a screen just opened. If touching it is not enough, with a new process for the keyboard, and then
# for the test app: a field that has gone deaf must not leave the next ones without a measure.
prepara() {
    local campo="${CAMPO_DE[$1]}" con
    for con in "" "otro proceso del teclado" "otro proceso de la app"; do
        case "$con" in
            "otro proceso del teclado") otro_proceso_del_teclado || continue; reabre "$1" ;;
            "otro proceso de la app") proceso_nuevo || continue; como_es "$1" ;;
            *) reabre "$1" ;;
        esac
        if primer_toque "$campo"; then
            if [ -n "$con" ]; then apunta "Con la pantalla recién abierta no recibía nada, y sí con" "$con"; fi
            return 0
        fi
        echo "    «$campo»$variante, con la pantalla recién abierta${con:+ y $con}: $motivo."
        di_estado "$campo"
    done
    return 1
}

# mira_vista <field>: how it is, in $ancho, $alto, $pendientes, $con_foco, $a_la_vista and $huella; 1 if the screen does not say.
mira_vista() {
    ancho="" alto="" pendientes="" con_foco="" a_la_vista="" huella=""
    pide vista - "${PROPIOS[$1]}" && [[ "$dicho" =~ ^([0-9]+\ ){5}0x[0-9a-f]+$ ]] || return 1
    read -r ancho alto pendientes con_foco a_la_vista huella <<< "$dicho"
}
# di_estado <field>: that, and whom the keyboard serves. It only looks.
di_estado() {
    local sirve
    if ! mira_vista "$1"; then echo "    La vista de «$1»: no está ($dicho). Ventana del teclado: $(ventana_del_teclado)"; return 0; fi
    sirve="$(adb_ shell dumpsys input_method 2> /dev/null | tr -d '\r' | py servida "$huella" 2> /dev/null)" || sirve="no se sabe"
    pide altos || true
    echo "    La vista de «$1»: $ancho de ancho y $alto de alto, $a_la_vista a la vista; por colocar, $pendientes; foco, $con_foco. El teclado sirve a (y después): $sirve. Altos: $dicho. Ventana del teclado: $(ventana_del_teclado)"
}

# un_toque <field> [after what]: one tap in its place and what comes of it, in $cambia and $destino; 1 if it does not write. Without another tap
# anywhere: that could cure it unseen.
un_toque() {
    local antes
    destino="sin tocar"
    cambia="sin medir"
    sitio_de "$1" || { sigue="no se encuentra: $motivo"; return 1; }
    # shellcheck disable=SC2086
    destino="$(adb_ shell dumpsys input 2> /dev/null | tr -d '\r' | py destino $xy 2> /dev/null)" || destino="no se sabe"
    editor || true
    antes="${arranques:-0}"
    lee_cuentas
    cuentas_del_toque="$cuentas"
    # shellcheck disable=SC2086
    adb_ shell input tap $xy > /dev/null 2>&1 || { sigue="no se puede tocar la pantalla"; return 1; }
    espera_editor "$antes" "$1" "${2:-tocarlo después de perder el foco}" || true
    lee_cuentas
    compara "$cuentas_del_toque" "$cuentas"
    escribe confirma 0037 || true
    hay_texto
    if [ "$quien" = "$1 1" ] && limpia; then sigue="escribe"; return 0; fi
    if [[ "$cambia" == "sin medir"* ]]; then sigue="no escribe, sin medir por qué"
    elif [ "$(subio "toques que llegan a la pantalla")" = 0 ]; then sigue="los toques no llegan a la pantalla (los recibe: $destino)"
    elif [ "$(subio "toques que llegan a la vista")" = 0 ]; then sigue="llegan a la pantalla y no a la vista"
    elif ! mira_vista "$1"; then sigue="no escribe, sin medir por qué"
    elif [ "$con_foco" = 0 ]; then sigue="llegan a la vista y no gana el foco"
    elif [ "$(subio "conexiones pedidas")" = 0 ]; then sigue="tiene el foco y no pide conexión"
    else sigue="tiene el foco y conexión, y no escribe"; fi
    return 1
}
# compara_con_el_de_hoy: only when the taps get to the screen and not to the field: whether today's gets them in the same state. It
# may cure ours, and it is said.
compara_con_el_de_hoy() {
    local antes
    lee_cuentas
    antes="$cuentas"
    toca_campo "De hoy" || true
    lee_cuentas
    compara "$antes" "$cuentas"
    apunta "Con «Propio» sordo, al tocar «De hoy»" "$cambia"
    echo "    En el mismo estado, al tocar «De hoy» (lo que cure ya no vale por sí solo): $cambia."
}
# tras_perder <field> <case>: with the screen as the loss has left it (R39-4): how the field is, and which of the three things cures
# it, each one with one tap.
tras_perder() {
    local cura curado="" destino="" sigue="" cuentas_del_toque=""
    di_estado "$1"
    pantalla_dice vacia || true
    for cura in "un toque y nada más" "otro proceso del teclado de prueba" "abrir otra vez la pantalla"; do
        case "$cura" in
            otro*) otro_proceso_del_teclado || { echo "    $cura: no se puede ($motivo)."; continue; } ;;
            abrir*) reabre "$2" ;;
        esac
        if un_toque "$1"; then curado="$cura"; fi
        echo "    $cura: $sigue. Contadores del toque: $cambia. Lo recibe: $destino."
        if [ -n "$curado" ]; then break; fi
        apunta "«$1»$variante, sordo tras perder el foco, con $cura" "$sigue"
        di_estado "$1"
        if [ "$cura" = "un toque y nada más" ] && [ "$sigue" = "llegan a la pantalla y no a la vista" ] && [ "$1" = Propio ]; then compara_con_el_de_hoy; fi
    done
    apunta "«$1»$variante, tras perder el foco, vuelve con" "${curado:-ninguna de las tres cosas}"
    [ "$curado" = "un toque y nada más" ]
}

# un_caso <case>: row 18 in its field, what the counters say of it, and what comes after a loss. 1 if it cannot be measured.
un_caso() {
    local caso="$1" campo="${CAMPO_DE[$1]}" antes apuntados nombre fallos_antes malo="" la_pantalla la_fila_falla=""
    variante="${VARIANTE_DE[$caso]}"
    nombre="«$campo»$variante"
    # The edges are what is judged; in the others a loss of the focus is only counted, if it is told (R39-2, R39-5).
    se_apunta=1 antigua=""
    if [ "$caso" = borde ]; then se_apunta=""; fi
    if [ "$caso" = antigua ]; then antigua=1; fi
    if ! prepara "$caso"; then motivo="no se puede escribir en él: $motivo"; return 1; fi
    if [ "$campo" = Propio ] && tras_los_controles && ! { control_de_cuentas && primer_toque Propio; }; then motivo="tras los controles, $motivo"; return 1; fi
    asoma_el_teclado "$campo" || return 1
    lee_cuentas
    antes="$cuentas" apuntados="$n_apuntados" fallos_antes="$n_fallos"
    una_fila "$campo" 18 || { motivo="la fila no puede empezar"; return 1; }
    if [ "$n_apuntados" != "$apuntados" ] || [ "$n_fallos" != "$fallos_antes" ]; then con_fallo[$caso]=$((con_fallo[$caso] + 1)) malo=1 la_fila_falla=1; fi
    lee_cuentas
    compara "$antes" "$cuentas"
    if [[ "$cambia" == "sin medir"* ]]; then motivo="los contadores: $cambia"; return 1; fi
    hechas[$caso]=$((hechas[$caso] + 1))
    # The control is the screen of the window of before, and nothing else counts for it.
    la_pantalla="$(subio "veces que la pantalla se queda sin alto")"
    if [ "$la_pantalla" != 0 ] ||
        { [ "$caso" != antigua ] && [ "$(subio "veces que el diálogo se queda sin alto")$(subio "veces que la vista se queda sin tamaño")" != 00 ]; }; then
        sin_alto[$caso]=$((sin_alto[$caso] + 1))
        apunta "$nombre, sin alto o sin tamaño" "$cambia"
        fallo "$nombre" "algo se queda sin alto en la fila 18"
    fi
    if pierde; then
        # After the last step: nobody has looked yet.
        if [ -z "$perdido" ]; then perdido=1; mira_si_se_esconde "$campo"; fi
        con_perdida[$caso]=$((con_perdida[$caso] + 1))
        if [ "$la_pantalla" != 0 ]; then por_la_causa[$caso]=$((por_la_causa[$caso] + 1)); fi
        fallo "$nombre" "pierde el foco en la fila 18 sin que el guion lo pida"
        if [ -n "$sigue_ahi" ]; then juzga "$nombre" "pierde el foco y nada lo dice: el teclado sigue ahí"
        elif [ -z "$callada" ]; then avisadas[$caso]=$((avisadas[$caso] + 1)); fi
        apunta "$nombre, tras perder el foco" "el teclado ${sigue_ahi:+sigue ahí}$([ -n "$sigue_ahi" ] || echo "se esconde")${sin_contestar:+; la orden, sin respuesta}${callada:+; la orden, hecha}"
    elif [ -n "$la_fila_falla" ]; then juzga "$nombre" "la fila falla sin perder el foco"; fi
    if [ -n "$callada" ]; then juzga "$nombre" "se pierde lo escrito y el teclado dice que está hecho"; fi
    echo "Vez $vez, $nombre: ${malo:+con fallo; }$cambia."
    if [ -n "$perdido$malo" ] && ! tras_perder "$campo" "$caso"; then
        # CI #202, not seen again in the first run: nobody knows whose it is, so if it comes back it has to be looked at.
        sordos[$caso]=$((sordos[$caso] + 1)); juzga "$nombre" "tras perder el foco no vuelve con un toque"
    fi
}

# solo_la_18: the second run of R39-6. Whatever fails, it goes on with the next one, and it ends the script.
solo_la_18() {
    local caso sdk minimo sin_tiempo="" con_antigua con_dialogo
    local -a casos=()
    de_veces="$veces"
    sdk="$(adb_ shell getprop ro.build.version.sdk | tr -d '\r')"
    case "$sdk" in
        33) con_antigua=3 con_dialogo=6 ;;
        36) con_antigua="" con_dialogo=3 de_veces=$(((veces + 1) / 2)) ;;
        *) falla "Esta pasada es de Android 13 y de Android 16." ;;
    esac
    for vez in $(seq 1 "$de_veces"); do
        casos=(borde)
        if [ -n "$con_antigua" ] && [ $((vez % con_antigua)) = 0 ]; then
            if [ $((vez / con_antigua % 2)) = 1 ]; then casos=(antigua borde); else casos=(borde antigua); fi
        fi
        if [ $((vez % con_dialogo)) = 0 ]; then casos+=(dialogo); fi
        for caso in "${casos[@]}"; do
            toca[$caso]=$((toca[$caso] + 1))
            [ "$SECONDS" -lt "$TOPE_DE_LA_TANDA" ] || { sin_tiempo=1; continue; }
            un_caso "$caso" || { echo "Vez $vez, «${CAMPO_DE[$caso]}»$variante: sin medir ($motivo)."; apunta "«${CAMPO_DE[$caso]}»$variante, sin medir" "$motivo"; }
        done
        if [ $((vez % 10)) = 0 ]; then echo "Vez $vez de $de_veces: hecho, a los $SECONDS s."; fi
    done
    se_apunta="" variante=""
    casos=(antigua borde dialogo)
    if [ -z "$con_antigua" ]; then casos=(borde dialogo); fi
    for caso in "${casos[@]}"; do
        [ "${hechas[$caso]}" = "${toca[$caso]}" ] || fallo "La pasada" "«${CAMPO_DE[$caso]}»${VARIANTE_DE[$caso]}, medido ${hechas[$caso]} veces de ${toca[$caso]}${sin_tiempo:+ (se acabó el tiempo)}"
        di "«${CAMPO_DE[$caso]}»${VARIANTE_DE[$caso]}: ${hechas[$caso]} veces de ${toca[$caso]}; sin alto, ${sin_alto[$caso]}; pierde el foco, ${con_perdida[$caso]} (por quedarse sin alto, ${por_la_causa[$caso]}; lo avisa, ${avisadas[$caso]}); la fila 18 falla, ${con_fallo[$caso]}; tras una pérdida o un fallo no vuelve con un toque, ${sordos[$caso]}."
    done
    if [ -n "$con_antigua" ]; then
        minimo=$(((toca[antigua] + 9) / 10))
        if [ "$minimo" = 0 ]; then minimo=1; fi
        [ "${por_la_causa[antigua]}" -ge "$minimo" ] || fallo "El control" "en la ventana antigua se pierde el foco por quedarse sin alto ${por_la_causa[antigua]} veces y tenían que ser $minimo o más: la pasada no vale"
    fi
    [ "$(pid_de "$paquete")" = "$pid" ] || fallo "La app de prueba" "se ha cerrado durante la tanda"
    mira_cierres
    adb_ shell "ime reset" > /dev/null 2>&1 || true
    adb_ uninstall "$paquete" > /dev/null 2>&1 || true
    rm -f "$trabajo/ui.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt"
    di "Solo la fila 18, $de_veces veces, en $SECONDS s."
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
