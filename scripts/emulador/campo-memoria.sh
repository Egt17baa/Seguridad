#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.9): what is typed, in the memory of the JVM (B6), on arrancar.sh google.
#
#   bash scripts/emulador/campo-memoria.sh Clavero-prueba-campo.apk
#
# Three times, and each time every field and way in a new process of the app: 24 letters and figures at random are typed, and
# four heap dumps are searched for them (emulador.py trozo): before and after collecting the garbage, and both again once the
# field is empty. B6 is our field, typed letter by letter: no piece of 8 or more. Its controls: today's field must have it
# whole, or the search would prove nothing; and the garbage of «Basura», made before the first letter for the first dump and just before
# any other one without a collection, says whether such a dump sees what nobody keeps (R15-4, U-1). The other ways are only
# written down. A second pattern, never typed, says how long a piece comes out by chance (V-1).
#
# The pattern goes only to the test keyboard, which is another process, so the app has it by its field and by no other way.
# The summary of the fields is asked for only after the dumps of a field of ours that is full (U-5): ours is a hash made in the
# core, but today's would copy the text. The dumps never leave the runner, and each one is deleted as soon as it is searched. What this does not see: native memory (the copies that Android makes to paint
# with «Ver», H-5), the stacks, and the processes of the keyboard and of the system.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
# shellcheck source=scripts/emulador/campo.sh
source "$(dirname "${BASH_SOURCE[0]}")/campo.sh"
apk="${1:?uso: campo-memoria.sh <apk de prueba-campo>}"
PEGAR=16908322 # android.R.id.paste
en_el_emulador=/data/local/tmp/campo.hprof
volcado="$trabajo/campo.hprof"
trap 'rm -f "$volcado"' EXIT

titulo "Lo que se escribe, en la memoria de la JVM (B6)"
comienza "$apk"
abre_la_prueba

estrena() { proceso_nuevo || falla "La app de prueba no se cierra: lo escrito antes seguiría en su memoria."; }

n_volcados=0 n_antes=0 n_con_basura=0 n_mientras=0 n_mientras_bien=0
ya_hay_basura=""
la_basura="$(py basura)"
trozo="" veces="" sueltas="" de_basura="" por_azar="" mayor_azar=0
# vuelca_memoria <antes|después>: a heap dump of the app, before collecting or after it, searched and deleted. $trozo, $veces,
# $sueltas, $de_basura and $por_azar, the longest piece of the pattern that was not typed. The first one of a pattern looks for the garbage that was there before its first letter: if that one is
# still there, so is all that was let go of while typing (U-1 of the review of task 0b.9). Any other, for one made just before.
vuelca_memoria() {
    local con=() bien="" de_antes="$ya_hay_basura"
    ya_hay_basura=""
    if [ "$1" = después ]; then con=(-g); elif [ -n "$de_antes" ]; then true; else pide basura && [ "$dicho" = hecho ] || { motivo="«Basura»: $dicho"; return 1; }; fi
    motivo="Android no hace el volcado"
    trozo="" veces="" sueltas="" de_basura="" por_azar=""
    if adb_ shell am dumpheap "${con[@]}" "$pid" "$en_el_emulador" > /dev/null 2>&1 && adb_ exec-out cat "$en_el_emulador" > "$volcado" 2> /dev/null; then
        motivo="el volcado no está entero (mide $(($(stat -c %s "$volcado") / 1000000)) MB)"
        read -r trozo veces sueltas < <(py trozo "$volcado" "$patron" 2> /dev/null) || true
        read -r de_basura _ < <(py trozo "$volcado" "$la_basura" 2> /dev/null) || true
        read -r por_azar _ < <(py trozo "$volcado" "$sin_escribir" 2> /dev/null) || true
        if [[ "$trozo $veces $sueltas $de_basura $por_azar" =~ ^[0-9]+(\ [0-9]+){4}$ ]]; then bien=1; fi
    fi
    rm -f "$volcado"
    adb_ shell rm -f "$en_el_emulador" > /dev/null 2>&1 || true
    [ -n "$bien" ] || return 1
    [ "$(pid_de "$paquete")" = "$pid" ] || { motivo="la app se ha cerrado"; return 1; }
    n_volcados=$((n_volcados + 1))
    if [ "$por_azar" -gt "$mayor_azar" ]; then mayor_azar="$por_azar"; fi
    if [ "$1" = antes ]; then
        n_antes=$((n_antes + 1))
        if [ -n "$de_antes" ]; then n_mientras=$((n_mientras + 1)); fi
        if [ "$de_basura" = 24 ]; then
            n_con_basura=$((n_con_basura + 1))
            if [ -n "$de_antes" ]; then n_mientras_bien=$((n_mientras_bien + 1)); fi
        fi
    else apunta "«Basura», después de recolectar" "$([ "$de_basura" = 24 ] && echo "sigue entera" || echo "ya no está")"; fi
}

declare -A mayor=() enteros=() unas=() azares=() a_mirar=()
orden_de_la_tabla=()
# medido <field> <way> <moment> <antes|después>: the dump, for the table: the worst of the three times. 1 if there is none.
medido() {
    local fila="| $1 | $2 | $3 | $4 |"
    if [ -z "${mayor[$fila]:-}" ]; then orden_de_la_tabla+=("$fila"); mayor[$fila]="-"; enteros[$fila]="-"; unas[$fila]="-"; azares[$fila]="-"; fi
    if ! vuelca_memoria "$4"; then return 1; fi
    if [ "${mayor[$fila]}" = - ] || [ "$trozo" -gt "${mayor[$fila]}" ]; then mayor[$fila]="$trozo"; fi
    if [ "${enteros[$fila]}" = - ] || [ "$veces" -gt "${enteros[$fila]}" ]; then enteros[$fila]="$veces"; fi
    if [ "${unas[$fila]}" = - ] || [ "$sueltas" -gt "${unas[$fila]}" ]; then unas[$fila]="$sueltas"; fi
    if [ "${azares[$fila]}" = - ] || [ "$por_azar" -gt "${azares[$fila]}" ]; then azares[$fila]="$por_azar"; fi
    # Under the 8 of B6: at the end, whoever gives the verdict has to look at the ones that chance does not reach.
    if [ "$1" = Propio ] && [ "$trozo" -ge 4 ] && [ "$trozo" -le 7 ]; then a_mirar["$2, $3, $4 de recolectar: $trozo"]="$trozo"; fi
}
di_tabla() {
    local fila tabla=$'\n| Campo | Cómo se escribe | Momento | Recolección | Trozo máximo (de 24) | Por azar | Veces entero | Letras sueltas seguidas |\n|---|---|---|---|---|---|---|---|\n'
    for fila in "${orden_de_la_tabla[@]}"; do tabla+="$fila ${mayor[$fila]} | ${azares[$fila]} | ${enteros[$fila]} | ${unas[$fila]} |"$'\n'; done
    echo "$tabla"
    if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "$tabla" >> "$GITHUB_STEP_SUMMARY"; fi
}

# tiene <n>: our field has that many units, asked without touching its text; the summary would come too soon (step 2 of the plan).
tiene() {
    local intento
    for intento in 1 2 3; do
        if pide nodo && [[ "$dicho" == *" $1" ]]; then return 0; fi
        sleep 1
    done
    motivo="el campo no tiene $1 unidades ($dicho)"
    return 1
}
# pon_patron <field> <way>: a new pattern, typed that way in a new process.
pon_patron() {
    local campo="$1" manera="$2" una letras=() alfabeto=todo
    patron="" sin_escribir="" hex="" motivo=""
    if [ "$manera" = "con Gboard" ]; then alfabeto=letras; fi
    ya_hay_basura=""
    read -r patron hex < <(py azar "$alfabeto") || true
    read -r sin_escribir _ < <(py azar "$alfabeto") || true
    [[ "$patron" =~ ^[a-z0-9]{24}$ && "$sin_escribir" =~ ^[a-z0-9]{24}$ && "$hex" =~ ^[0-9a-f]{96}$ ]] || falla "No hay un patrón al azar."
    estrena
    if [ "$manera" = "con Gboard" ]; then enfoca_g "$campo" || return 1
    else enfoca "$campo" || return 1; fi
    pide basura && [ "$dicho" = hecho ] || { motivo="«Basura»: $dicho"; return 1; }
    ya_hay_basura=1
    motivo="el teclado o la pantalla no lo escriben"
    case "$manera" in
        "letra a letra") escribe letras "$hex" || return 1 ;;
        "en composición") escribe compone "$hex" && escribe termina || return 1 ;;
        pegado) escribe pon "$hex" && escribe menu - "$PEGAR" || return 1 ;;
        "con Gboard")
            for ((una = 0; una < ${#patron}; una++)); do letras+=("${patron:una:1}"); done
            # Its own reason would name a key.
            teclea "${letras[@]}" || { motivo="no se ve alguna tecla ($(como_es_el_teclado))"; return 1; } ;;
        "con «Ver»")
            pide ver && [ "$dicho" = hecho ] || return 1
            escribe letras "${hex:0:48}" && tiene 12 || return 1
            # Step 6 bis: one more with the letters in sight and still typing.
            medido "$campo" "$manera" "a medias" antes || return 1
            motivo="el teclado o la pantalla no lo escriben"
            escribe letras "${hex:48}" || return 1 ;;
    esac
    if [ "$campo" = Propio ]; then tiene 24; fi
}
# mide_memoria <field> <way>: the four dumps. Red only where B6 or its control are.
mide_memoria() {
    local campo="$1" manera="$2" que="B6, «$1», $2" momento cuando puerta=""
    if [ "$manera" = "letra a letra" ]; then puerta=1; fi
    if ! pon_patron "$campo" "$manera"; then sin_medir "$que" "$puerta" "no se puede preparar: $motivo"; return; fi
    for momento in escrito vaciado; do
        if [ "$momento" = vaciado ]; then
            if ! { pide vacia && [ "$dicho" = hecho ] && { [ "$campo" != Propio ] || tiene 0; }; }; then sin_medir "$que, $momento" "$puerta" "no se vacía: $dicho"; return; fi
            sleep 1
        fi
        for cuando in antes después; do
            if ! medido "$campo" "$manera" "$momento" "$cuando"; then sin_medir "$que, $momento, $cuando de recolectar" "$puerta" "$motivo"; continue; fi
            [ -n "$puerta" ] || continue
            if [ "$campo" = Propio ]; then
                [ "$trozo" -lt 8 ] || fallo "$que, $momento, $cuando de recolectar" "hay un trozo de 8 o más caracteres seguidos"
            elif [ "$momento" = escrito ]; then
                [ "$veces" -ge 1 ] || fallo "B6, el control: $que, $cuando de recolectar" "no se encuentra entero en el campo de hoy: no encontrarlo en el propio no prueba nada"
            fi
        done
        if [ "$momento" = escrito ] && [ "$campo" = Propio ]; then
            mide "$campo" "bien=$patron"
            [ "$cual" = bien ] || sin_medir "$que, lo que hay escrito" "$puerta" "no es el patrón: los volcados no prueban nada"
        fi
    done
}
# sin_medir <what> <gate or nothing> <why>
sin_medir() { if [ -n "$2" ]; then fallo "$1" "$3"; else apunta "$1" "sin medir ($3)"; fi; }

xy="" motivo="" patron="" sin_escribir="" hex=""
for vez in 1 2 3; do
    mide_memoria "De hoy" "letra a letra"
    mide_memoria "Propio" "letra a letra"
    mide_memoria "Propio" "en composición"
    mide_memoria "Propio" pegado
    mide_memoria "Propio" "con «Ver»"
    echo "Vez $vez de 3: hecho, a los $SECONDS s."
done
vez=1
if pon_gboard; then
    for vez in 1 2 3; do mide_memoria "Propio" "con Gboard"; done
    echo "Con Gboard: hecho, a los $SECONDS s."
else apunta "B6, «Propio», con Gboard" "sin medir ($motivo)"; fi
mira_cierres
adb_ shell "ime reset; rm -f $en_el_emulador" > /dev/null 2>&1 || true
adb_ uninstall "$paquete" > /dev/null 2>&1 || true
rm -f "$trabajo/ui.xml" "$trabajo/gboard.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt" "$trabajo/dumpsys.txt"

di "B6, lo escrito letra a letra en el campo propio: $(bien_en B6)."
di_tabla
di "«Por azar» es el trozo más largo de otros 24 caracteres que nadie escribe, en los mismos volcados: como mucho, $mayor_azar."
for una in "${!a_mirar[@]}"; do
    # Against the longest of all the dumps: one against one, chance alone would win many times.
    [ "${a_mirar[$una]}" -gt "$mayor_azar" ] || continue
    di "**MIRAR ANTES DEL VEREDICTO (U-2):** en «Propio», un trozo de 4 a 7 caracteres, más largo que por azar ($mayor_azar). $una."
    echo "::warning::MIRAR ANTES DEL VEREDICTO (U-2): en «Propio», un trozo de 4 a 7 caracteres, más largo que por azar ($mayor_azar). $una."
done
la_cuenta="la que había antes de la primera letra, $n_mientras_bien de $n_mientras veces; todas, $n_con_basura de $n_antes"
if [ "$n_antes" = 0 ]; then di "El control de la basura, sin medir: no hay ningún volcado."
elif [ "$n_con_basura" = "$n_antes" ]; then di "El control de la basura: un volcado sin recolectar ve también lo que se soltó mientras se escribía ($la_cuenta)."
else di "**El control de la basura no sale siempre ($la_cuenta):** «antes de recolectar» no prueba nada, y B6 vale solo para lo que sigue referenciado (R15-4)."; fi
di "No lo dice esta medida: ni las letras sueltas, que el teclado entrega una a una (la última columna las apunta, sin ser puerta), ni la memoria nativa (con «Ver», ahí quedan letras sueltas, H-5), ni la pila, ni los procesos del teclado y del sistema."
di_apuntes
di "Lecturas: $n_volcados volcados y $n_ordenes órdenes al teclado de prueba, en $SECONDS s. Campos que han hecho falta recuperar: $n_recuperados; con el foco y tocados otra vez: $n_revividos."
cuenta_fallos "B6 no se cumple"
echo "B6 se cumple."
