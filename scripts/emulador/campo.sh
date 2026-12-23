#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis: shared by the scripts of the password field (campo-*.sh), after comun.sh; it is sourced, never run.
# What it says: lengths, fixed words and counts; never what is typed (which is invented) nor a screen.
set -euo pipefail

paquete="io.github.egt17baa.seguridad.pruebacampo"
teclado="$paquete/app.seguridad.pruebacampo.TecladoDePrueba"
fuente="app/src/pruebaCampo/java/app/seguridad/pruebacampo/OrdenesDePrueba.kt"
# The names of the counters (R37-2), in the order in which the screen gives them. The first three are the losses of the focus.
mapfile -t CONTADORES < <(sed -nE 's/^    [A-Z_]+\("([^"]+)"\),$/\1/p' "$raiz/app/src/pruebaCampo/java/app/seguridad/pruebacampo/Contadores.kt")
[ "${#CONTADORES[@]}" -gt 3 ] || falla "No están los contadores en Contadores.kt."
al_teclado="$(texto_de ORDEN_AL_TECLADO "$fuente")"
a_la_pantalla="$(texto_de ORDEN_A_LA_PANTALLA "$fuente")"
ESPERA="${EMULADOR_ESPERA:-45}"
ESPERA_TECLADO="${EMULADOR_ESPERA:-90}"
export ADB_TOPE="${ADB_TOPE:-60}"
# The text fields of the screen, from the top (PruebaCampoActivity.kt).
declare -A SITIO=(["Propio"]=1 ["De hoy"]=2 ["Propio 2"]=3 ["Propio numérico"]=4 ["Buscar"]=5 ["De hoy sin marca"]=6)
CUANTOS=6
# The two of the dialog, which are the only ones on the screen then.
SITIO["Propio del diálogo"]=1 SITIO["De Android"]=2
EN_DIALOGO=2
# The only one of its screen (ControlActivity.kt).
SITIO["De control"]=1
# The number that the screen gives each field of ours (its order «foco», PruebaCampoActivity.kt).
declare -A PROPIOS=(["Propio"]=1 ["Propio 2"]=2 ["Propio numérico"]=3 ["Propio del diálogo"]=4)
cuantos_con() { case "$1" in "Propio del diálogo" | "De Android") echo "$EN_DIALOGO" ;; "De control") echo 1 ;; *) echo "$CUANTOS" ;; esac; }
# «Clavero-93», what row 1 writes.
CLAVE=0043006c0061007600650072006f002d00390033

n_ordenes=0 n_resumenes=0 n_pantallas=0 n_ilegibles=0 n_tarde=0 n_recuperados=0 n_revividos=0
# How many times each thing is done: cuenta_fallos says it.
de_veces=3
dicho=""
declare -A fallos=() mala=()
orden_de_fallos=() n_fallos=0
# With something in $se_apunta, a failure is only written down: what is known to fail, or is being measured (R39-6).
se_apunta="" n_apuntados=0
# fallo <row, or the measure> <text>: said at once the first time; all of them again at the end.
fallo() {
    local que="$1: $2"
    if [ -n "$se_apunta" ]; then
        echo "SE APUNTA (vez $vez) $que"
        apunta "Fallos que no se juzgan. $1" "$2"
        n_apuntados=$((n_apuntados + 1))
        return 0
    fi
    mala[$1]=1
    if [ -z "${fallos[$que]:-}" ]; then orden_de_fallos+=("$que"); echo "FALLA (vez $vez) $que"; fi
    n_fallos=$((n_fallos + 1))
    fallos[$que]=$((${fallos[$que]:-0} + 1))
}

# What an answer of the test app may be, so that nothing else reaches the log: these phrases, or figures, alone or after what the
# node has or before whether the keyboard reads the text. Any other one is as if there were none.
FRASES='hecho|rechazado|sin campo|sin respuesta|orden desconocida|hexadecimal no válido|prueba|vacío|otra cosa|no estaba|sigue|con foco|sin foco|encendida|apagada|midiendo|no se puede medir'
CIFRAS='(0x[0-9a-f]{1,8}|[0-9]{1,9}|-)( (0x[0-9a-f]{1,8}|[0-9]{1,9}|-)){0,5}( sí| no)?'
DEL_NODO='((clave|editable|enfocable|nombre|pegar|poner|copiar|cortar) )*([0-9]{1,5}|otro texto)'
# The counters: that many figures and nothing else.
DE_CONTADORES="[0-9]{1,9}( [0-9]{1,9}){$((${#CONTADORES[@]} - 1))}"
# The trail of who took the focus away (Rastro.kt, R37-4): whole names of methods of Android and Compose, one or more.
METODO='(android|androidx\.compose)(\.[a-z0-9_]+)+(\.[A-Z][A-Za-z0-9_$]*)\.[A-Za-z0-9_$<>-]+'
DEL_RASTRO="$METODO( $METODO){0,19}|sin rastro"
dato() { tr -d '\r' < "$1" | sed -nE "s/^Broadcast completed: result=-1, data=\"($FRASES|$CIFRAS|$DE_CONTADORES|$DEL_NODO|$DEL_RASTRO)\"\$/\\1/p"; }
# autoprueba_de_dato: what may pass and what may not.
autoprueba_de_dato() {
    local uno contadores
    contadores="$(seq -s ' ' "${#CONTADORES[@]}")"
    for uno in "$contadores" "hecho" "no se puede medir" "3 0x81 0x3000005 0" "1 -" "10 0 0 10 - sí" "2100 4800" "clave editable enfocable nombre pegar poner 10" "clave otro texto" "988 147 0 1 147 0xfa3b21" \
        "sin rastro" 'android.view.View.sizeChange androidx.compose.ui.focus.FocusOwnerImpl.clearFocus-$ui'; do
        printf 'Broadcasting: x\nBroadcast completed: result=-1, data="%s"\n' "$uno" > "$trabajo/teclado.txt"
        [ "$(dato "$trabajo/teclado.txt")" = "$uno" ] || falla "El filtro de las respuestas no deja pasar una de las suyas."
    done
    for uno in "casa secreta" "hecho casa" "clavero 93" "casa" "10 casa" "$contadores 1" "$contadores casa" \
        "android.view.View.sizeChange casa" "android.casa" "app.seguridad.Casa.secreta" "android.view.View.sizeChange 93"; do
        printf 'Broadcast completed: result=-1, data="%s"\n' "$uno" > "$trabajo/teclado.txt"
        [ -z "$(dato "$trabajo/teclado.txt")" ] || falla "El filtro de las respuestas deja pasar un texto."
    done
}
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
# llega ordena …: the field has answered, whether it did it or refused it.
llega() { "$@" && [[ "$dicho" == hecho || "$dicho" == rechazado ]]; }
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
# espera_editor <starts before> [field] [after what]: espera_campo, and then it writes down whether that field of ours has the focus,
# which changes nothing of the answer (R37-2).
espera_editor() {
    local bien=0 dijo
    espera_campo "$1" || bien=1
    if [ -n "${2:-}" ] && [ -n "${PROPIOS[$2]:-}" ]; then
        dijo="$dicho"
        pide foco || true
        # The screen says the focus of its own window only.
        if [ "$2" = "Propio del diálogo" ] && pide vista - "${PROPIOS[$2]}"; then
            if [[ "$dicho" =~ ^([0-9]+\ ){3}1\  ]]; then dicho="lo tiene"; else dicho="no lo tiene"; fi
        elif [ "$dicho" = "${PROPIOS[$2]}" ]; then dicho="lo tiene"; elif [ "$dicho" = "sin campo" ]; then dicho="no lo tiene, ni otro de los propios"; fi
        apunta "El foco de «$2» al acabar de esperar al teclado, tras $3" "$dicho$([ "$bien" = 0 ] || echo " (y el teclado no tiene campo)")"
        dicho="$dijo"
    fi
    return "$bien"
}
# espera_campo <starts before>: until the keyboard has a field given to it after that and nothing more comes for a while. If
# it had it already, Android may not give it again: then the last one is good, after waiting.
espera_campo() {
    local fin=$((SECONDS + 12)) antes=""
    while [ "$SECONDS" -lt "$fin" ]; do
        if editor && [ "$tipo" != - ] && [ "$arranques" != "$1" ] && [ "$arranques" = "$antes" ]; then return 0; fi
        antes="${arranques:-}"
        sleep 0.5
    done
    editor && [ "$tipo" != - ]
}

# From where to where the finger goes to see what is above; in a horizontal screen there is less room.
BAJA="1000 600 1000 1100"
# lee: pantalla, counted; and, in $n_ilegibles, those that could not be read.
lee() {
    n_pantallas=$((n_pantallas + 1))
    if "$@"; then return 0; fi
    n_ilegibles=$((n_ilegibles + 1))
    return 1
}
# sitio_de <field>: its centre in $xy, from the page at its top. In $motivo, a screen that could not be read is not one without
# the field.
sitio_de() {
    local intento leidas=0 nodos=0
    for intento in 1 2 3 4 5 6; do
        if lee pantalla; then
            if xy="$(py campo "$trabajo/ui.xml" "$paquete" "${SITIO[$1]}" "$(cuantos_con "$1")" 2> /dev/null)"; then return 0; fi
            leidas=$((leidas + 1))
            nodos="$(py cuantos "$trabajo/ui.xml" "$paquete" 2> /dev/null || echo 0)"
        fi
        # The page may be scrolled down. Outside a dialog, that would close it.
        # shellcheck disable=SC2086
        if [ "$intento" -gt 1 ] && [ "$(cuantos_con "$1")" = "$CUANTOS" ]; then adb_ shell input swipe $BAJA 200 > /dev/null 2>&1 || true; fi
        sleep 1
    done
    if [ "$leidas" = 0 ]; then motivo="la pantalla no se ha podido leer ninguna de las $intento veces ($sin_pantalla)"
    else motivo="no se ve entre los $(cuantos_con "$1") campos de texto ($nodos nodos de la app; pantallas leídas, $leidas de $intento)"; fi
    return 1
}
tocado="" n_tocados=0
# toca_campo <field>: touches it in its place, and waits until the test keyboard has it. $tocado, if it got to touch it.
toca_campo() {
    local antes
    tocado=""
    sitio_de "$1" || return 1
    tocado=1
    n_tocados=$((n_tocados + 1))
    editor || true
    antes="${arranques:-0}"
    # shellcheck disable=SC2086
    adb_ shell input tap $xy > /dev/null 2>&1 || { motivo="no se puede tocar la pantalla"; return 1; }
    espera_editor "$antes" "$1" "tocarlo" || { motivo="tras tocarlo, el teclado no tiene ningún campo ($dicho)"; return 1; }
}

# --- The counters of the test app (R37-2) ---

cuentas="" cambia="" n_mirados=0 n_sin_contar=0
# lee_cuentas: as they are now, in $cuentas; empty if they could not be read. $dicho stays as it was.
lee_cuentas() {
    local dijo="$dicho"
    cuentas=""
    if pide contadores && [[ "$dicho" =~ ^$DE_CONTADORES$ ]]; then cuentas="$dicho"; fi
    dicho="$dijo"
}
# compara <before> <after>: in $cambia, which ones have gone up and how much. A new process begins again from nothing.
compara() {
    local i n
    local -a antes=() ahora=()
    cambia=""
    if [ -z "$1" ] || [ -z "$2" ]; then cambia="sin medir"; return; fi
    read -ra antes <<< "$1"
    read -ra ahora <<< "$2"
    for i in "${!CONTADORES[@]}"; do
        n=$((ahora[i] - antes[i]))
        if [ "$n" -lt 0 ]; then cambia="sin medir: el proceso es otro"; return; fi
        if [ "$n" -gt 0 ]; then cambia+="${cambia:+, }${CONTADORES[$i]} +$n"; fi
    done
    cambia="${cambia:-nada}"
}
# pierde: whether $cambia has any loss of the focus.
pierde() { [[ "$cambia" == *"${CONTADORES[0]}"* || "$cambia" == *"${CONTADORES[1]}"* || "$cambia" == *"${CONTADORES[2]}"* ]]; }
# no_pedido <where>: $cambia is of a moment in which the script does not move the focus: if it was lost, that is written down.
no_pedido() {
    n_mirados=$((n_mirados + 1))
    if [[ "$cambia" == "sin medir"* ]]; then n_sin_contar=$((n_sin_contar + 1)); fi
    if pierde; then apunta "Pérdidas de foco que el guion no ha pedido" "$1: $cambia"; fi
}
# vigila <where> <order>…: the order, with the counters read before and after it. If on the way the script itself had to touch a
# field, what is lost may be its own doing, and it is written down apart.
vigila() {
    local donde="$1" antes tocados="$n_tocados"
    shift
    lee_cuentas
    antes="$cuentas"
    "$@"
    lee_cuentas
    compara "$antes" "$cuentas"
    if [ "$n_tocados" = "$tocados" ]; then no_pedido "$donde"
    elif pierde; then apunta "Pérdidas de foco en un rato en que el guion ha tocado algún campo" "$donde: $cambia"; fi
}
# pierde_alguno: whether $cambia has a loss of the focus of ours or of today's (R37-4).
pierde_alguno() { pierde || [[ "$cambia" == *"pérdidas de foco del de hoy"* ]]; }
# ventana_del_teclado: what Android has of the keyboard's window: its frame, what it takes from the app and where it takes the
# taps. Figures and nothing else.
ventana_del_teclado() {
    local dice
    dice="$(adb_ shell dumpsys window windows 2> /dev/null | tr -d '\r' | awk '/^ *Window #[0-9]+ Window/ { suya = /InputMethod}/ } suya' |
        grep -oE '(mGivenContentInsets|mGivenVisibleInsets)=\[-?[0-9]+,-?[0-9]+\]\[-?[0-9]+,-?[0-9]+\]|mTouchableInsets=[0-9]+|mGivenInsetsPending=(true|false)|touchable region=SkRegion\([0-9(),-]*\)|[ (]frame=\[-?[0-9]+,-?[0-9]+\]\[-?[0-9]+,-?[0-9]+\]|isOnScreen=(true|false)' |
        paste -s -d ' ' | tr -s ' ' | cut -c1-600)" || dice=""
    echo "${dice:-sin ventana}"
}
# di_perdida <where>: just after a loss, before anything is touched: who took the focus away and how tall things are.
di_perdida() {
    local dijo="$dicho" rastro altos
    pide rastro || true
    rastro="$dicho"
    pide altos || true
    altos="$dicho"
    echo "    $1: el foco lo quita: ${rastro// / < }"
    echo "    $1: altos (contenido, ventana y teclado): $altos. Ventana del teclado: $(ventana_del_teclado)"
    apunta "Quién quita el foco, $1" "${rastro// / < }"
    dicho="$dijo"
}

# control_de_cuentas: touching another field, and taking the focus away, have to be seen. 1 if they are not: a nought proves nothing.
control_de_cuentas() {
    local antes
    enfoca "Propio" || return 1
    lee_cuentas
    antes="$cuentas"
    toca_campo "De hoy" || return 1
    lee_cuentas
    compara "$antes" "$cuentas"
    apunta "Control de los contadores, al tocar otro campo" "$cambia"
    pierde || { motivo="al tocar otro campo: $cambia"; return 1; }
    toca_campo "Propio" || return 1
    lee_cuentas
    antes="$cuentas"
    pide quita && [ "$dicho" = hecho ] || { motivo="no se puede quitar el foco: $dicho"; return 1; }
    lee_cuentas
    compara "$antes" "$cuentas"
    apunta "Control de los contadores, al quitar el foco" "$cambia"
    pierde || { motivo="al quitar el foco: $cambia"; return 1; }
}
di_no_pedidas() {
    if [ "$n_mirados" -le "$n_sin_contar" ]; then di "Contadores: sin medir. No se sabe si se ha perdido el foco."; return; fi
    di "Contadores: leídos antes y después de $n_mirados pasos en los que el guion no mueve el foco (sin poder leerlos, $n_sin_contar). Pérdidas de foco que no ha pedido: $([ -n "${apuntes["Pérdidas de foco que el guion no ha pedido"]:-}" ] && echo "las que se apuntan" || echo "ninguna")."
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
# is touched before, which makes Android give it a new connection; $recuperado says that it was needed. In a field of ours that
# is a failure: it had gone deaf, as in row 18, and that must not end in green because the script brought it back. One that could
# not be touched, because the screen could not be read, has not gone deaf: nobody has tried it (CI #190).
# And until it has been tried no other one is touched: that could cure it unseen.
enfoca() {
    local intento otro="De hoy" probado=""
    case "$1" in "De hoy") otro="Buscar" ;; "Propio del diálogo") otro="De Android" ;; esac
    motivo="" recuperado=""
    for intento in 1 2 3; do
        if [ -n "$probado" ]; then toca_campo "$otro" || true; recuperado=1; fi
        pantalla_dice vacia || true
        if toca_campo "$1"; then
            if escribe confirma 0037; then
                hay_texto
                if [ "$quien" = "$1 1" ] && limpia; then
                    if [ -n "$recuperado" ]; then
                        n_recuperados=$((n_recuperados + 1))
                        case "$1" in Propio*) fallo "«$1»" "no recibía lo que se escribe hasta tocar otro campo" ;; esac
                    fi
                    return 0
                fi
                motivo="al escribir una letra tiene texto: $quien"
            else
                motivo="al escribir una letra, el teclado dice: $dicho"
            fi
        fi
        if [ -n "$tocado" ]; then probado=1; fi
        sleep 1
    done
    return 1
}

# caso_de_enfoca <deaf or nothing> <times that the screen cannot be read>: enfoca itself, with an invented screen where touching
# another field cures ours. It must be a failure whenever it was deaf, and never if it was not (T-1 of the second review of 0b.8).
caso_de_enfoca() (
    sordo="$1" ilegibles="$2" en="" dicho=hecho n_recuperados=0
    sleep() { :; }
    pantalla_dice() { :; }
    escribe() { :; }
    limpia() { :; }
    hay_texto() { quien="$en 1"; if [ "$en" = Propio ] && [ -n "$sordo" ]; then quien=nadie; fi; }
    fallo() { echo "$1 $2"; }
    toca_campo() {
        tocado=""
        if [ "$ilegibles" -gt 0 ]; then ilegibles=$((ilegibles - 1)); return 1; fi
        tocado=1 en="$1"
        if [ "$1" != Propio ]; then sordo=""; fi
    }
    enfoca Propio || echo "no se puede"
)
# caso_de_cierres <what the counter says, or nothing if it fails>: mira_cierres with an invented Android (T-2).
caso_de_cierres() (
    cuenta="$1"
    sleep() { :; }
    adb_() { echo 36; }
    py() { [ -n "$cuenta" ] && echo "$cuenta"; }
    fallo() { echo "$1"; }
    mira_cierres 2> /dev/null
)
autoprueba_de_lo_comun() {
    local ilegibles
    for ilegibles in 0 1 2; do
        [ -z "$(caso_de_enfoca "" "$ilegibles")" ] || falla "«enfoca» da por sordo un campo que escribe ($ilegibles lecturas de la pantalla fallidas)."
    done
    for ilegibles in 0 1; do
        [ "$(caso_de_enfoca sordo "$ilegibles")" = "«Propio» no recibía lo que se escribe hasta tocar otro campo" ] || falla "«enfoca» da por bueno un campo sordo ($ilegibles lecturas de la pantalla fallidas)."
    done
    cambia=""
    compara "$(seq -s ' ' "${#CONTADORES[@]}")" "$(seq -s ' ' 2 "$((${#CONTADORES[@]} + 1))")"
    [[ "$cambia" == "${CONTADORES[0]} +1, "*", ${CONTADORES[-1]} +1" ]] || falla "La cuenta de lo que cambia no ve lo que cambia."
    compara "$(seq -s ' ' "${#CONTADORES[@]}")" "$(seq -s ' ' "${#CONTADORES[@]}")"
    [ "$cambia" = nada ] || falla "La cuenta de lo que cambia ve lo que no cambia."
    [ -z "$(caso_de_cierres "2 0")" ] && [ -n "$(caso_de_cierres "0 0")" ] && [ -n "$(caso_de_cierres "2 1")" ] && [ -n "$(caso_de_cierres "")" ] || falla "«mira_cierres» da por bueno lo que no se ha podido contar."
}

# comienza <apk>: the test app, just installed.
comienza() {
    py autoprueba
    autoprueba_de_dato
    autoprueba_de_lo_comun
    comprobar_apk "$1" "$paquete"
    # One left by an earlier step: Android takes a moment to forget its keyboard too, and that one must not pass for the new one.
    adb_ uninstall "$paquete" > /dev/null 2>&1 || true
    for _ in $(seq 1 30); do
        if ! grep -q "^$paquete/" <<< "$(adb_ shell ime list -a -s 2> /dev/null | tr -d '\r')"; then break; fi
        sleep 1
    done
    instala "$1" "$paquete"
}
teclas() { adb_ shell input keyevent "$@" > /dev/null 2>&1; }
# With something in $antigua, the screen opens with the window of before, the control of row 18 (R39-2).
antigua=""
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
    until dice="$(adb_ shell am start -W -n "$paquete/app.seguridad.pruebacampo.PruebaCampoActivity" ${antigua:+--ez antigua true} 2>&1)" && [[ "$dice" != *Error* ]]; do
        [ "$SECONDS" -lt "$fin" ] || falla "No se abre la app de prueba en $ESPERA s."
        sleep 1
    done
    until pantalla_dice resumen && py quien "$trabajo/resumen.txt" > /dev/null 2>&1; do
        [ "$SECONDS" -lt "$fin" ] || falla "La pantalla de prueba no responde (¿sin núcleo, o cerrada? proceso: $(pid_de "$paquete"))."
        sleep 1
    done
    pid="$(pid_de "$paquete")"
}

# proceso_nuevo: the test screen in a new process, or 1 if the old one does not end: the old one may still have what was typed
# before. Closed first, and ended by its number: a force-stop would end the test keyboard too, and Android would choose another one.
proceso_nuevo() {
    local viejo fin
    pide acaba || true
    sleep 1
    viejo="$(pid_de "$paquete")"
    if [[ "$viejo" =~ ^[0-9]+$ ]]; then
        adb_ shell kill -9 "$viejo" > /dev/null 2>&1 || true
        fin=$((SECONDS + 15))
        while [ "$(pid_de "$paquete")" = "$viejo" ]; do
            [ "$SECONDS" -lt "$fin" ] || { motivo="el proceso de antes no se cierra"; return 1; }
            sleep 1
        done
    fi
    abre_la_pantalla
    [[ "$pid" =~ ^[0-9]+$ ]] || falla "La app de prueba no tiene un proceso."
}

# --- Gboard, touching its keys ---

gboard="com.google.android.inputmethod.latin"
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
    local fin=$((SECONDS + 20)) leidas=0
    rm -f "$trabajo/gboard.xml"
    while [ "$SECONDS" -lt "$fin" ]; do
        if lee pantalla_ventanas; then
            leidas=$((leidas + 1))
            mv "$trabajo/ui.xml" "$trabajo/gboard.xml"
            if py tecla "$trabajo/gboard.xml" "$gboard" "$1" > /dev/null 2>&1; then return 0; fi
        fi
        sleep 1
    done
    if [ "$leidas" = 0 ]; then motivo="la pantalla no se ha podido leer ($sin_pantalla)"; else motivo="no se ve la tecla «$1» de Gboard ($(como_es_el_teclado))"; fi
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
            if [ "$cual" = bien ] && limpia_g; then if [ "$intento" -gt 1 ]; then n_recuperados=$((n_recuperados + 1)); fi; return 0; fi
            motivo="al tocar la «a» de Gboard: $cual"
        fi
        sleep 1
    done
    return 1
}

# --- What is measured, and what is only written down ---

cual=""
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
# listo <measure> <field>: empty, and the one that gets what is typed. Touched again only if it is not. One of ours that had the
# focus and still needed that is counted apart, in $n_revividos (S-7 of the review of task 0b.8).
listo() {
    if limpia && escribe confirma 0037; then
        hay_texto
        if [ "$quien" = "$2 1" ] && limpia; then return 0; fi
    fi
    if [ -n "${PROPIOS[$2]:-}" ] && pide foco && [ "$dicho" = "${PROPIOS[$2]}" ]; then
        n_revividos=$((n_revividos + 1))
        apunta "Un campo propio con el foco que no escribía y se ha tocado otra vez" "$1"
    fi
    enfoca "$2" || { fallo "$1" "no se puede escribir en «$2»: $motivo"; return 1; }
}
opciones_del_menu=""
# abre_menu <field>: held, and what its menu has in $opciones_del_menu. The screen that has it stays in $trabajo/ui.xml.
abre_menu() {
    local fin leidas=0
    motivo=""
    sitio_de "$1" || return 1
    # shellcheck disable=SC2086
    adb_ shell input swipe $xy $xy 900 > /dev/null 2>&1 || { motivo="no se puede tocar la pantalla"; return 1; }
    fin=$((SECONDS + 10))
    while [ "$SECONDS" -lt "$fin" ]; do
        if lee pantalla_ventanas; then
            leidas=$((leidas + 1))
            if opciones_del_menu="$(py menu "$trabajo/ui.xml")" && [ "$opciones_del_menu" != "ninguna opción" ]; then return 0; fi
        fi
        sleep 1
    done
    if [ "$leidas" = 0 ]; then motivo="la pantalla no se ha podido leer ($sin_pantalla)"; else motivo="no sale ningún menú tras mantener pulsado «$1»"; fi
    return 1
}
# bien_en <start of the measure>: «bien» or not. A field of ours that went deaf is nobody's «bien».
bien_en() { local que; for que in "${orden_de_fallos[@]}"; do if [[ "$que" == "$1"* || "$que" == "«Propio"* ]]; then echo "MAL"; return; fi; done; echo "bien, 3 de 3 veces"; }

# mira_cierres: whether Android has on record any crash or ANR of the test app since it was installed (ApplicationExitInfo: 4, 5
# and 6). Its control is the close that this very function asks for, which has to be there.
mira_cierres() {
    local malos=0 todos=0
    adb_ shell am force-stop "$paquete" > /dev/null 2>&1 || true
    sleep 2
    adb_ shell dumpsys activity exit-info "$paquete" > "$trabajo/dumpsys.txt" 2> /dev/null || true
    read -r todos malos < <(py cierres "$trabajo/dumpsys.txt" || echo 0 0) || true
    rm -f "$trabajo/dumpsys.txt"
    if [ "$todos" -eq 0 ]; then fallo "B10, cierres" "Android no apunta ni el que acaba de pedir el guion: no ver ninguno no prueba nada"
    elif [ "$malos" -gt 0 ]; then fallo "B10, cierres" "Android apunta $malos cierres por un fallo o por no responder"; fi
}

# cuenta_fallos <text>: each failure and how many times; red if there is any.
cuenta_fallos() {
    local que
    [ "${#orden_de_fallos[@]}" -gt 0 ] || return 0
    for que in "${orden_de_fallos[@]}"; do di "$que (${fallos[$que]} de $de_veces veces)."; done
    falla "$1: fallos distintos, ${#orden_de_fallos[@]}, arriba."
}
