#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (task 0b.7): the password field with keys, with copy and cut, and with Gboard (B4, B5, B7 and the part of
# R-24 that is the app's), on arrancar.sh google.
#
#   bash scripts/emulador/campo-gboard.sh Clavero-prueba-campo.apk
#   bash scripts/emulador/campo-gboard.sh teclas Clavero-prueba-campo.apk    only the keys (B7), without Gboard: Android 9
#
# 1. With the test keyboard: B4, whose control is that the same orders do copy in «Buscar» (one that does not copy there proves
#    nothing and is left out, and it says so); B7; the arrows, the dead keys and a key that arrives late (H-8).
# 2. With Gboard, touching its keys, with the system in Spanish, which this script sets (it restarts the emulator): B5, what
#    Gboard does with a password field, and slides over the delete key and the space bar.
#
# As campo-contrato.sh: a failure does not stop it, and it says which measure, which field and how many of the three times.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
# shellcheck source=scripts/emulador/campo.sh
source "$(dirname "${BASH_SOURCE[0]}")/campo.sh"
modo=todo
if [ "${1:-}" = teclas ]; then modo=teclas; shift; fi
apk="${1:?uso: campo-gboard.sh [teclas] <apk de prueba-campo>}"
gboard="com.google.android.inputmethod.latin"
SELECCIONAR_TODO=16908319 # android.R.id.selectAll
TECLA_X=52

titulo "El campo con teclas y con Gboard (B4, B5, B7 y R-24)"
comienza "$apk"
abre_la_prueba

declare -A apuntes=()
orden_de_apuntes=()
# apunta <measure> <answer>: written down, with no right answer. At the end, the different ones it gave, each with its times.
apunta() {
    if [ -z "${apuntes[$1]:-}" ]; then orden_de_apuntes+=("$1"); fi
    apuntes[$1]+="$2"$'\n'
}
di_apuntes() {
    local que
    for que in "${orden_de_apuntes[@]}"; do
        di "Se apunta. $que: $(printf '%s' "${apuntes[$que]}" | awk '{ if (!($0 in n)) orden[++k] = $0; n[$0]++ } END { for (i = 1; i <= k; i++) printf "%s%s (%d)", (i > 1 ? "; " : ""), orden[i], n[orden[i]] }')."
    done
}
teclas() { adb_ shell input keyevent "$@" > /dev/null 2>&1; }
combina() { adb_ shell input keycombination "$@" > /dev/null 2>&1; }

# mide <field> <name=text>…: in $cual, the name of what the field has (emulador.py cual). It looks up to three times until it
# is the first name: a key takes a moment.
mide() {
    local intento primero="${2%%=*}"
    for intento in 1 2 3; do
        sleep 0.5
        pantalla_dice resumen || true
        cual="$(py cual "$trabajo/resumen.txt" "$@")" || cual="sin respuesta"
        if [ "$cual" = "$primero" ]; then
            if [ "$intento" -gt 1 ]; then n_tarde=$((n_tarde + 1)); fi
            return 0
        fi
        sleep 1
    done
}
# exige <measure> <field> bien=<text> <name=text>…: a failure if it is not the first one.
exige() {
    local que="$1"
    shift
    mide "$@"
    [ "$cual" = bien ] || { fallo "$que" "$cual"; return 1; }
}
# listo <measure> <field>: empty, and the one that gets what is typed. Touched again only if it is not.
listo() {
    if limpia && escribe confirma 0037; then
        hay_texto
        if [ "$quien" = "$2 1" ] && limpia; then return 0; fi
    fi
    enfoca "$2" || { fallo "$1" "no se puede escribir en «$2»: $motivo"; return 1; }
}

# --- B4: copy and cut ---

# name | with `input` | key | modifiers (KeyEvent.META_*) | id of the menu (android.R.id)
COPIAS=(
    "Ctrl+C|keycombination 113 31|31|12288|"
    "Ctrl+X|keycombination 113 52|52|12288|"
    "Ctrl+Insert|keycombination 113 124|124|12288|"
    "Mayús+Supr|keycombination 59 112|112|65|"
    "KEYCODE_COPY|keyevent 278|278|0|"
    "KEYCODE_CUT|keyevent 277|277|0|"
    "la orden de copiar del teclado||||16908321"
    "la orden de cortar del teclado||||16908320"
)
# copia_con <row of COPIAS> <adb|teclado>: 1 if that row has no such way.
copia_con() {
    local nombre entrada tecla meta id
    IFS='|' read -r nombre entrada tecla meta id <<< "$1"
    ordena menu - "$SELECCIONAR_TODO" || true
    combina 113 29 || true
    if [ "$2" = teclado ] && [ -n "$id" ]; then ordena menu - "$id" || true
    elif [ "$2" = teclado ]; then ordena tecla - "$tecla" "$meta" || true
    # shellcheck disable=SC2086
    else adb_ shell input $entrada > /dev/null 2>&1 || true; fi
    sleep 0.5
}
copias_buenas=()
control_b4() {
    local fila via vias sin=""
    enfoca "Buscar" || falla "Control: no se puede escribir en «Buscar»: $motivo."
    for fila in "${COPIAS[@]}"; do
        vias="adb teclado"
        if [[ "$fila" == *"||||"* ]]; then vias=teclado; fi
        for via in $vias; do
            # What was selected goes with the empty text: deleting before the cursor would leave it.
            escribe confirma || true
            if ! { limpia && escribe confirma 006700610074006f && pide pon; }; then enfoca "Buscar" || true; sin+="${fila%%|*} ($via), sin medir; "; continue; fi
            copia_con "$fila" "$via"
            pide portapapeles || true
            if [ "$dicho" = "otra cosa" ]; then copias_buenas+=("$via|$fila"); else sin+="${fila%%|*} ($via); "; fi
        done
    done
    [ "${#copias_buenas[@]}" -gt 0 ] || falla "Control: ninguna orden de copiar ni de cortar cambia el portapapeles en «Buscar»: que no lo cambie en el propio no probaría nada."
    di "Control de B4: ${#copias_buenas[@]} órdenes de copiar o cortar cambian el portapapeles en «Buscar»."
    if [ -n "$sin" ]; then di "Fuera de B4, porque tampoco copian en «Buscar»: ${sin%; }."; fi
}
b4() {
    local ver="$1" con="" una fila via que
    if [ "$ver" = ver ]; then con=" con «Ver»"; fi
    pide "$ver" || true
    for una in "${copias_buenas[@]}"; do
        via="${una%%|*}"
        fila="${una#*|}"
        que="B4, ${fila%%|*} ($via) en «Propio»$con"
        listo "$que" "Propio" || continue
        escribe confirma "$CLAVE" && pide pon || { fallo "$que" "no se puede preparar: $dicho"; continue; }
        copia_con "$fila" "$via"
        pide portapapeles || true
        [ "$dicho" = prueba ] || fallo "$que" "el portapapeles dice: $dicho"
        exige "$que" "Propio" bien=Clavero-93 vacío= || true
    done
    que="B4, el menú de la pulsación larga en «Propio»$con"
    if listo "$que" "Propio" && escribe confirma "$CLAVE" && abre_menu "Propio"; then
        [ "$opciones_del_menu" = "Pegar, Vaciar" ] || fallo "$que" "tiene: $opciones_del_menu"
    else fallo "$que" "${motivo:-$dicho}"; fi
    pide oculta || true
}
# abre_menu <field>: held, and what its menu has in $opciones_del_menu. The screen that has it stays in $trabajo/ui.xml.
abre_menu() {
    local fin
    motivo=""
    sitio_de "$1" || return 1
    # shellcheck disable=SC2086
    adb_ shell input swipe $xy $xy 900 > /dev/null 2>&1 || { motivo="no se puede tocar la pantalla"; return 1; }
    fin=$((SECONDS + 10))
    while [ "$SECONDS" -lt "$fin" ]; do
        n_pantallas=$((n_pantallas + 1))
        if pantalla_ventanas && opciones_del_menu="$(py menu "$trabajo/ui.xml")" && [ "$opciones_del_menu" != "ninguna opción" ]; then return 0; fi
        sleep 1
    done
    motivo="no sale ningún menú tras mantener pulsado «$1»"
    return 1
}

# --- B7: the keys of adb, which are Maestro's too ---

# Judges our field. Today's is the control, with what it does today: Enter leaves the focus where it is, because PasswordField asks
# for no action.
b7() {
    local campo="$1" con_foco="$2" que="B7 en «$1»"
    if [ "$campo" != Propio ]; then que="Control de B7 en «$1»"; fi
    listo "$que" "$campo" || return 0
    adb_ shell input text Clavero-93 > /dev/null 2>&1 || true
    exige "$que, escribir" "$campo" bien=Clavero-93 vacío= || return 0
    teclas 67 || true
    exige "$que, Retroceso" "$campo" bien=Clavero-9 "no borra=Clavero-93" vacío= || return 0
    teclas 66 || true
    sleep 0.5
    adb_ shell input text z > /dev/null 2>&1 || true
    sleep 0.5
    hay_texto
    if [ "$quien" != "$con_foco" ]; then sleep 1; hay_texto; fi
    [ "$quien" = "$con_foco" ] || fallo "$que, Intro" "tras Intro y otra letra hay texto en: $quien; tenía que ser: $con_foco"
}

# --- The arrows and the dead keys (the review of tasks 0b.4 and 0b.5) ---

flechas() {
    local campo="$1" una nombre codigo que
    for una in "izquierda 21" "derecha 22" "Inicio 122" "Fin 123" "arriba 19" "abajo 20"; do
        read -r nombre codigo <<< "$una"
        que="Tecla $nombre en «$campo»"
        listo "$que" "$campo" && escribe confirma 0061006200630064 || continue
        teclas "$codigo" || true
        teclas "$TECLA_X" || true
        if [ "$campo" = Propio ]; then
            exige "$que" "$campo" bien=abcdx "la letra va antes de la última=abcxd" "la letra va al principio=xabcd" "la letra no llega=abcd" || true
        else
            mide "$campo" "la letra va al final=abcdx" "la letra va antes de la última=abcxd" "la letra va al principio=xabcd" "la letra no llega=abcd"
            apunta "$que" "$cual"
        fi
    done
}
# muertas <field>: Android's virtual keyboard gives a dead accent with Alt+E. By adb, or by the test keyboard if that way is not one.
via_acento=""
acento() {
    if [ "$via_acento" = teclado ]; then ordena tecla - 33 18 || true; else combina 57 33 || true; fi
}
muertas() {
    local campo="$1" que="«´» y vocal en «$1»"
    listo "$que" "$campo" || return 0
    acento; teclas 29 || true
    mide "$campo" á=á "la vocal sin acento=a" "el acento suelto y la vocal=´a" nada=
    apunta "$que" "$cual"
    que="«´» dos veces en «$campo»"
    listo "$que" "$campo" || return 0
    acento; acento
    mide "$campo" "un acento=´" "dos acentos=´´" nada=
    apunta "$que" "$cual"
    que="«´» con «b» en «$campo»"
    listo "$que" "$campo" || return 0
    acento; teclas 30 || true
    mide "$campo" "la letra sola=b" "el acento y la letra=´b" nada=
    apunta "$que" "$cual"
}
elige_acento() {
    local via
    for via in adb teclado; do
        via_acento="$via"
        listo "El control de las teclas muertas" "De hoy" || return 0
        acento; teclas 29 || true
        mide "De hoy" á=á
        if [ "$cual" = á ]; then return 0; fi
    done
    via_acento=""
    di "Las teclas muertas no se miden: «´» y «a» no dan «á» en «De hoy» ni por adb ni por el teclado de prueba."
}

# --- H-8: a key through a connection that is not in use any more ---

# llega_tarde <teclado|app>: the key goes through a connection kept from before, once the focus is in another field. The keyboard
# may be stopped by Android itself before the app sees it; the test screen uses the old connection directly, so only the
# field's own guard can stop it. The control of both: before that, the same key through the same connection does write.
llega_tarde() {
    local que="H-8, una tecla tardía ($1)" pone=pide
    if [ "$1" = teclado ]; then pone=ordena; fi
    enfoca "Propio" || { fallo "$que" "no se puede escribir en «Propio»: $motivo"; return; }
    "$pone" guarda && [ "$dicho" = hecho ] && "$pone" vieja - "$TECLA_X" || { fallo "$que" "no se puede preparar: $dicho"; return; }
    mide "Propio" bien=x nada=
    [ "$cual" = bien ] || { fallo "$que" "su control no escribe con la conexión todavía en uso ($cual): no se puede provocar así"; return; }
    pide reinicia || true
    toca_campo "Buscar" || { fallo "$que" "no se puede pasar a «Buscar»: $motivo"; return; }
    "$pone" vieja - "$TECLA_X" || true
    sleep 0.5
    mide "Buscar" "nada, y hay texto en «Propio» (1)=" letra=x
    hay_texto
    [ "$quien" = "Propio 1" ] || fallo "$que" "tras cambiar de campo, la tecla escribe: hay texto en $quien"
}

# --- Gboard ---

pon_gboard() {
    if ! esta_en_espanol; then motivo="$(reinicia_en_espanol 2>&1)" || { motivo="${motivo##*$'\n'}"; return 1; }; fi
    pon_teclado "$gboard" 60 || return 1
    motivo="$(prepara_gboard 2>&1)" || return 1
    abre_la_pantalla
}
# teclea <key>…: touches those keys, one after another, where they were when the field was touched.
teclea() {
    local una xy_ orden=""
    for una in "$@"; do
        if [ "$una" = espacio ]; then xy_="$(py espacio "$trabajo/gboard.xml" "$gboard" 2> /dev/null)" || xy_=""
        else xy_="$(py tecla "$trabajo/gboard.xml" "$gboard" "$una" 2> /dev/null)" || xy_=""; fi
        if [ -z "$xy_" ]; then motivo="no se ve la tecla «$una» ($(como_es_el_teclado))"; return 1; fi
        orden+="input tap $xy_; sleep 0.2; "
    done
    adb_ shell "$orden" > /dev/null 2>&1 || { motivo="no se puede tocar el teclado"; return 1; }
}
# Names of keys and counts, never what is typed: enough to know which layout it is.
como_es_el_teclado() {
    local fila borrar
    fila="$(py fila "$trabajo/gboard.xml" "$gboard" a 2> /dev/null)" || fila="0"
    borrar="$(py borrar "$trabajo/gboard.xml" "$gboard" 2> /dev/null)" || borrar="ninguna"
    echo "$(py cuantos "$trabajo/gboard.xml" "$gboard" 2> /dev/null || echo 0) nodos de Gboard; en la fila de la «a», ${fila%% *} teclas; la de borrar, $borrar"
}
# ve_gboard <key>: its keys as they are now, with that one among them, in $trabajo/gboard.xml.
ve_gboard() {
    local fin=$((SECONDS + 20))
    while [ "$SECONDS" -lt "$fin" ]; do
        n_pantallas=$((n_pantallas + 1))
        if pantalla_ventanas; then
            mv "$trabajo/ui.xml" "$trabajo/gboard.xml"
            if py tecla "$trabajo/gboard.xml" "$gboard" "$1" > /dev/null 2>&1; then return 0; fi
        fi
        sleep 1
    done
    motivo="no se ve la tecla «$1» de Gboard ($(como_es_el_teclado))"
    return 1
}
# The number row may not be there: then, through the keyboard of symbols.
teclea_7() {
    if teclea 7; then return 0; fi
    teclea símbolos && ve_gboard 7 && teclea 7 letras && ve_gboard a
}
limpia_g() { pide vacia && pide reinicia && sleep 1; }
enfoca_g() {
    local intento
    motivo=""
    for intento in 1 2 3; do
        pide vacia || true
        # shellcheck disable=SC2086
        if sitio_de "$1" && adb_ shell input tap $xy > /dev/null 2>&1 && ve_gboard a && limpia_g && teclea a; then
            mide "$1" bien=a "una A mayúscula=A" nada=
            if [ "$cual" = bien ] && limpia_g; then return 0; fi
            motivo="al tocar la «a» de Gboard: $cual"
        fi
        sleep 1
    done
    return 1
}
# prueba_g <field> <what> <text it must have> <key>…: touches the keys and looks at the field. The other names are what goes wrong.
prueba_g() {
    local campo="$1" que="B5, $2 en «$1»" texto="$3"
    shift 3
    if [ "${1:-}" = 7 ]; then teclea_7 || { fallo "$que" "$motivo"; return 1; }
    elif [ "$#" -gt 0 ] && ! teclea "$@"; then fallo "$que" "$motivo"; return 1; fi
    exige "$que" "$campo" "bien=$texto" vacío= "sin la última=${texto%?}" "con un espacio al final=$texto " "con la primera en mayúscula=${texto^}"
}
b5() {
    local campo="$1" que base=casa
    prueba_g "$campo" "«casa»" casa c a s a || return 0
    prueba_g "$campo" "«ñ»" casañ ñ || return 0
    prueba_g "$campo" "«7»" casañ7 7 || return 0
    prueba_g "$campo" "borrar dos veces" casa borrar borrar || return 0
    que="B5, pegar en «$campo»"
    pide pon || true
    if abre_menu "$campo" && { toca Pegar > /dev/null 2>&1 || toca Paste > /dev/null 2>&1; }; then
        # Today's field may select the word that is held, and then what is pasted takes its place.
        if [ "$campo" != Propio ]; then
            mide "$campo" bien=casaprueba "sustituye lo elegido=prueba"
            if [ "$cual" = "sustituye lo elegido" ]; then apunta "$que" "$cual"; base=; fi
        fi
        exige "$que" "$campo" "bien=${base}prueba" "no pega=casa" vacío= || return 0
    else fallo "$que" "${motivo:-el menú no tiene «Pegar»: $opciones_del_menu}"; return 0; fi
    prueba_g "$campo" "otra letra tras pegar" "${base}pruebaa" a || return 0
}
# A Backspace on «x😀»: it comes from the clipboard, because Gboard may not offer emojis in a password.
b5_emoji() {
    local campo="$1" que="B5, un retroceso sobre «x😀» en «$1»"
    if ! { limpia_g && pide pon 0078d83dde00 && teclas 279; }; then fallo "$que" "no se puede preparar: $dicho"; return; fi
    exige "$que, antes" "$campo" bien=x😀 vacío= || return 0
    teclea borrar || { fallo "$que" "$motivo"; return; }
    if [ "$campo" = Propio ]; then exige "$que" "$campo" bien=x "vacío: hay que contar el par como dos unidades (R16-16)=" "no borra=x😀" || true
    else
        mide "$campo" x=x vacío= "no borra=x😀" 'x y medio par=x\ud83d'
        apunta "$que" "$cual"
    fi
}
# desliza <key>: from its centre to the left, as Gboard's gestures ask.
desliza() {
    local x y
    if [ "$1" = espacio ]; then read -r x y < <(py espacio "$trabajo/gboard.xml" "$gboard" 2> /dev/null) || { motivo="no se ve la barra espaciadora ($(como_es_el_teclado))"; return 1; }
    else read -r x y < <(py tecla "$trabajo/gboard.xml" "$gboard" "$1" 2> /dev/null) || { motivo="no se ve la tecla «$1» ($(como_es_el_teclado))"; return 1; }; fi
    adb_ shell input swipe "$x" "$y" "$((x - 400 > 20 ? x - 400 : 20))" "$y" 500 > /dev/null 2>&1 || { motivo="no se puede deslizar"; return 1; }
}
# After a slide, a letter and a deletion: where they go says if the focus has moved and if Gboard believes something else (H-3, H-4).
deslizamientos() {
    local campo="$1" gesto nombre que queda antes r h v
    for gesto in borrar espacio; do
        nombre="la tecla de borrar"
        if [ "$gesto" = espacio ]; then nombre="la barra espaciadora"; fi
        que="Deslizar sobre $nombre en «$campo»"
        if ! { limpia_g && teclea c a s a; }; then fallo "$que" "no se puede preparar: ${motivo:-$dicho}"; continue; fi
        mide "$campo" bien=casa
        [ "$cual" = bien ] || { fallo "$que" "no se puede preparar: $cual"; continue; }
        if [ "$campo" = Propio ]; then suma_cuentas; fi
        antes="$rechaza $hasta $vacios"
        desliza "$gesto" || { fallo "$que" "$motivo"; continue; }
        mide "$campo" "no cambia nada=casa" "lo borra todo=" "borra una letra=cas" "borra dos=ca" "borra tres=c" "escribe un espacio=casa "
        apunta "$que" "$cual"
        queda="$cual"
        if [ "$campo" = Propio ]; then
            suma_cuentas
            read -r r h v <<< "$antes"
            apunta "Lo que pide Gboard al deslizar sobre $nombre en «Propio»" "$((rechaza - r)) sitios que se rechazan, de ellos $((hasta - h)) para elegir hasta el final, y $((vacios - v)) textos vacíos"
        fi
        teclea ñ || { fallo "$que" "$motivo"; continue; }
        mide "$campo" "al final=casañ" "sola, tras borrarlo todo=ñ" "al final, tras borrar una=casñ" "al principio=ñcasa" "dentro, tras la primera=cñasa" "dentro, tras la segunda=cañsa" "dentro, tras la tercera=casña" "al final, tras un espacio=casa ñ" "no llega=casa"
        apunta "$que, la letra siguiente" "$cual"
        hay_texto
        [[ "$quien" =~ ^"$campo"\ [0-9]+$ ]] || fallo "$que" "el foco ha cambiado: hay texto en $quien"
        if [ "$campo" = Propio ] && [ "$queda" = "no cambia nada" ] && [ "$cual" = "al final" ]; then
            teclea borrar || { fallo "$que" "$motivo"; continue; }
            exige "$que, y borrar después" "$campo" bien=casa "no borra: Gboard cree otra cosa=casañ" "borra de más=cas" || true
        fi
    done
}
# R-24, the app's part: what Android has written down that this field asks Gboard for.
r24() {
    local pares="" tipo opciones que="R-24, lo que el campo pide a Gboard" n=""
    if adb_ shell dumpsys input_method > "$trabajo/dumpsys.txt" 2> /dev/null; then pares="$(py editor "$trabajo/dumpsys.txt" "$paquete" 2> /dev/null)" || pares=""; fi
    if [ -z "$pares" ]; then fallo "$que" "Android no apunta ningún campo de la app"; else
        while read -r tipo opciones; do
            if [ "$tipo" != 0x81 ] || [ $((opciones & 0x3000000)) -ne $((0x3000000)) ]; then fallo "$que" "inputType=$tipo imeOptions=$opciones; se esperaba 0x81 con 0x1000000 y 0x2000000"; fi
        done <<< "$pares"
        lo_que_pide="$(paste -s -d ';' <<< "$pares")"
    fi
}
# palabras <field>: with «cas» typed, how many texts of Gboard start so. Its keys have one letter each.
palabras() {
    local que="Palabras que empiezan por «cas» en la tira de Gboard, en «$1»"
    if ! { limpia_g && teclea c a s; }; then apunta "$que" "sin medir"; return; fi
    mide "$1" bien=cas
    if [ "$cual" = bien ] && pantalla_ventanas; then apunta "$que" "$(py tira "$trabajo/ui.xml" "$gboard" cas)"; else apunta "$que" "sin medir"; fi
}

xy="" cual="" motivo="" opciones_del_menu="" lo_que_pide=""
vez=0
if [ "$modo" = todo ]; then
    control_b4
    elige_acento
fi
for vez in 1 2 3; do
    if [ "$modo" = todo ]; then b4 oculta; b4 ver; fi
    enfoca "Propio" || true
    b7 "Propio" "Propio 9, De hoy 1"
    b7 "De hoy" "De hoy 10"
    if [ "$modo" = todo ]; then
        for campo in "Propio" "De hoy"; do
            flechas "$campo"
            if [ -n "$via_acento" ]; then muertas "$campo"; fi
        done
        llega_tarde teclado
        llega_tarde app
    fi
    echo "Vez $vez de 3, con las teclas: hecho, a los $SECONDS s."
done
[ "$(pid_de "$paquete")" = "$pid" ] || fallo "La app de prueba" "se ha cerrado durante las teclas"

compone=0 borra=0 retrocede=0 rechaza=0 hasta=0 vacios=0 cuentas_leidas=""
# suma_cuentas: what Gboard has asked our field for since the last time (LogicaDelCampo.cuentas).
suma_cuentas() {
    local a b c d e f
    pide cuentas || true
    if [[ "$dicho" =~ ^[0-9]+(\ [0-9]+){5}$ ]]; then
        read -r a b c d e f <<< "$dicho"
        compone=$((compone + a)) borra=$((borra + b)) retrocede=$((retrocede + c)) rechaza=$((rechaza + d)) hasta=$((hasta + e)) vacios=$((vacios + f))
        cuentas_leidas=1
    else fallo "Las cuentas de Gboard" "$dicho"; fi
}
if [ "$modo" = todo ]; then
    vez=1
    if pon_gboard; then
        for vez in 1 2 3; do
            for campo in "De hoy" "Propio"; do
                if ! enfoca_g "$campo"; then fallo "Gboard en «$campo»" "no se puede escribir en él: $motivo"; continue; fi
                if [ "$campo" = Propio ]; then pide cuentas || true; r24; fi
                b5 "$campo"
                b5_emoji "$campo"
                deslizamientos "$campo"
                if [ "$campo" = Propio ]; then suma_cuentas; fi
                palabras "$campo"
            done
            if enfoca_g "Buscar"; then palabras "Buscar"; else apunta "Palabras que empiezan por «cas» en la tira de Gboard, en «Buscar»" "sin medir ($motivo)"; fi
            echo "Vez $vez de 3, con Gboard: hecho, a los $SECONDS s."
        done
        [ "$(pid_de "$paquete")" = "$pid" ] || fallo "La app de prueba" "se ha cerrado con Gboard"
    else fallo "Gboard" "no se puede usar: $motivo"; fi
fi
adb_ shell "ime reset" > /dev/null 2>&1 || true
adb_ uninstall "$paquete" > /dev/null 2>&1 || true
rm -f "$trabajo/ui.xml" "$trabajo/gboard.xml" "$trabajo/resumen.txt" "$trabajo/teclado.txt" "$trabajo/dumpsys.txt"

# bien_en <start of the measure>: «bien» or not, for the three criteria.
bien_en() { local que; for que in "${orden_de_fallos[@]}"; do if [[ "$que" == "$1"* ]]; then echo "MAL"; return; fi; done; echo "bien, 3 de 3 veces"; }
di "B7, las teclas de adb: $(bien_en B7)."
if [ "$modo" = todo ]; then
    di "B4, copiar y cortar: $(bien_en B4)."
    if [ -n "$cuentas_leidas" ]; then
        di "B5, Gboard: $(bien_en B5)."
        di "R-24, el campo pide a Gboard: ${lo_que_pide:-sin medir}."
        di "R16-15, Gboard en «Propio»: escribe en composición $compone veces, y con una composición abierta borra $borra veces y manda $retrocede retrocesos. Pide otro sitio del cursor, que el campo rechaza, $rechaza veces."
        if [ $((borra + retrocede)) -gt 0 ]; then
            di "**VUELVE AL DIRECTOR (R16-15):** Gboard borra a mitad de una composición en un campo de contraseña."
            echo "::warning::VUELVE AL DIRECTOR (R16-15): Gboard borra a mitad de una composición en un campo de contraseña."
        fi
    else di "B5, Gboard: SIN MEDIR."; fi
    di "H-8, una tecla por una conexión vieja: $(bien_en H-8)."
fi
di_apuntes
di "Lecturas: $n_ordenes órdenes al teclado de prueba, $n_resumenes resúmenes (de ellos, $n_tarde llegaron tarde) y $n_pantallas pantallas, en $SECONDS s."
cuenta_fallos "El campo no se porta como se espera"
echo "El campo se porta como se espera."
