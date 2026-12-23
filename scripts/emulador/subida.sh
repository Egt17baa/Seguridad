#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P, task P.1 (R6-8): the update from the published 2.1.2, with a vault made there, and the copy from before 3.0:
#
#   bash scripts/emulador/subida.sh <publicado.apk> <clavero-2.1.2.apk> <nuevo.apk>
#
# The first two are apk-2.1.2.sh's. Three cases, each from a clean install of the 2.1.2 and then `adb install -r`:
#   A  with a folder of automatic copies: the copy is made there with no question;
#   B  with none: «Exportar una copia antes»;
#   C  with none: «Seguir sin copia», and there must be no copy, or the count of A would prove nothing.
# The copy's vault.json must be the vault.bin read as root before the update, byte for byte. Last, the control of the
# signature: the published APK, with the upload key, cannot be updated by an APK with the test key.
#
# A screen that could not be read is never taken for one without the text: each reading ends in yes, no or unreadable, and a
# failure says how many there were of each. It also says the step, what was expected and which screen there was, by its
# package, its counts, the fixed texts of `conocidos`, Clavero's buttons by the texts in its code, and the ids of another
# app's buttons. Nothing read from the vault or
# from the screen, and never a password; the invented names and text written here (UNA, DOS and TEXTO) do come out, as what
# was expected.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
publicado="${1:?uso: subida.sh <publicado.apk> <clavero-2.1.2.apk> <nuevo.apk>}"
firmado="${2:?falta clavero-2.1.2.apk}"
nuevo="${3:?falta el APK nuevo}"
paquete="io.github.egt17baa.seguridad"
# Invented, and only here: they are typed with `input text`, which takes no spaces.
MAESTRA="kaluvo-remit-9402-zendra-tupi"
OTRA_MAESTRA="ferdo-lanix-7731-quombe-asil"
UNA="Prueba-uno"
DOS="Prueba-dos"
TEXTO="Nota-inventada-5083"
CARPETA="ClaveroCopias"
antes="$trabajo/antes.bin"
copia="$trabajo/copia.sgbak"
borra() { rm -f "$antes" "$copia" "$trabajo/ui.xml" "$trabajo/ficha.txt" "$trabajo/instala.txt"; }
trap borra EXIT
sub() { python3 -I "$raiz/scripts/emulador/subida.py" "$@"; }

# The texts of the app, from its sources. Those of the 2.1.2 are the same (compared with its tag), or its steps would fail.
fuentes="app/src/main/java/app/seguridad"
saltar="$(texto_de GUIDE_SKIP "$fuentes/settings/Guide.kt")"
crear_primera="$(texto_de EMPTY_CREATE_FIRST "$fuentes/vault/ListTexts.kt")"
que_guardar="$(texto_de NEW_ENTRY_CHOOSE "$fuentes/vault/FormHelpers.kt")"
ajustes_arriba="$(texto_de SETTING_LOCK_TITLE "$fuentes/settings/SettingsSearch.kt")"
incorrecta="$(texto_de WRONG_MASTER "$fuentes/vault/Vault.kt")"
pantallas="$fuentes/ui/screens/VaultUpgrade.kt"
pregunta="$(texto_de CORE_COPY_TITLE "$pantallas")"
exportar="$(texto_de CORE_COPY_EXPORT "$pantallas")"
sin_copia="$(texto_de CORE_COPY_SKIP "$pantallas")"
hecha="$(texto_de CORE_COPY_DONE_TITLE "$pantallas")"
hecha_a_mano="$(texto_de CORE_COPY_DONE_MANUAL "$pantallas")"
prefijo="$(texto_de CORE_COPY_PREFIX "$fuentes/vault/AutoBackup.kt")"
bloqueada="🔒 Bóveda bloqueada"
# The picker's, in English (the image) and in Spanish.
usar_carpeta=("Use this folder" "Usar esta carpeta")
permitir=("Allow" "Permitir")
guardar=("Save" "Guardar")
conocidos=(
    "Antes de empezar" "$saltar" "Crea tu bóveda" "No coinciden" "$crear_primera" "$que_guardar" "Nueva entrada" "$bloqueada" "$incorrecta"
    "Bloquear" "$ajustes_arriba" "Elegir carpeta" "Hacer una copia ahora" "$pregunta" "$exportar" "$sin_copia" "$hecha"
    "$(texto_de CORE_COPY_AUTO_FAILED "$pantallas")" "$(texto_de CORE_COPY_AUTO_NOT_DONE "$pantallas")" "$(texto_de CORE_COPY_EXPORT_FAILED "$pantallas")"
    "$(texto_de CORE_COPY_SAVE_FAILED "$pantallas")" "No se pudo abrir la bóveda" "$(texto_de NUCLEO_NO_CARGA "$fuentes/nucleo/NucleoTexts.kt")"
    "${usar_carpeta[@]}" "${permitir[@]}" "${guardar[@]}" "$CARPETA" "Can’t use this folder" "Create new folder" "Recent" "Recent files" "Downloads" "Documents"
    "No items" "Failed to save document" "Wait" "Close app"
)
CASO="Preparación"
PASO="empezar"
NOTA=""

# --- Reading and touching ---

# mira <nodo|empieza|nombra|campo|enfocado> <package> <text>...: reads the screen now. 0, it is there (X, Y and DATO); 1, read and it is
# not; 2, it could not be read.
mira() {
    local sale r=0
    pantalla || return 2
    sale="$(sub "$1" "$trabajo/ui.xml" "${@:2}" 2> /dev/null)" || r=$?
    [ "$r" != 1 ] || return 1
    [ "$r" = 0 ] && [[ "$sale" =~ ^([0-9]+)\ ([0-9]+)\ ([0-9]+)$ ]] || return 2
    X="${BASH_REMATCH[1]}" Y="${BASH_REMATCH[2]}" DATO="${BASH_REMATCH[3]}"
}

# aqui_falla <reason>: with the case, the step and the screen there is at that moment, read again.
aqui_falla() {
    local donde="La pantalla de ese momento no se ha podido leer."
    for _ in 1 2 3; do
        if pantalla && donde="$(sub donde "$trabajo/ui.xml" "$paquete" "${conocidos[@]}" 2> /dev/null)."; then break; fi
        donde="La pantalla de ese momento no se ha podido leer."
        sleep 1
    done
    falla "$CASO, paso «$PASO»: $1.$NOTA $donde"
}

# What was expected, in words: <what mira takes>.
nombre_de() {
    local que="" t
    for t in "${@:3}"; do que+="${que:+ o }«$t»"; done
    case "$1" in
        campo) que="el campo $que" ;;
        nombra) que="un texto que nombre $que" ;;
        empieza) if [ "$3" = "" ]; then que="ningún texto"; else que="un texto que empiece por $que"; fi ;;
    esac
    if [ "$2" = "$paquete" ]; then echo "$que de Clavero"; else echo "$que de $2"; fi
}

# espera_ver <activo|cualquiera> <what mira takes>: until it is there and, with activo, enabled.
espera_ver() {
    local modo="$1" inicio=$SECONDS r buenas=0 malas=0 apagado=0 que
    shift
    que="$(nombre_de "$@")"
    while :; do
        r=0
        mira "$@" || r=$?
        case "$r" in
            0) if [ "$modo" = cualquiera ] || [ "$DATO" = 1 ]; then return 0; fi; apagado=$((apagado + 1)) ;;
            1) buenas=$((buenas + 1)) ;;
            *) malas=$((malas + 1)) ;;
        esac
        [ $((SECONDS - inicio)) -lt "$ESPERA" ] || break
        sleep 1
    done
    if [ $((buenas + apagado)) = 0 ]; then aqui_falla "se esperaba $que, pero en $ESPERA s no se ha podido leer la pantalla ni una vez ($malas intentos)"; fi
    if [ "$apagado" -gt 0 ]; then aqui_falla "$que está, pero no se ha visto activado en $ESPERA s ($apagado lecturas desactivado, $buenas sin él, $malas fallidas)"; fi
    aqui_falla "en $ESPERA s no se ha visto $que ($buenas lecturas sin él, $malas fallidas)"
}

toca_ahi() { adb_ shell input tap "$X" "$Y" > /dev/null 2>&1 || aqui_falla "Android no admite un toque"; }

# baja_hasta <what mira takes>: scrolls down until it is there. It only scrolls after a reading that says it is not.
baja_hasta() {
    local r quietas=0 deslizadas=0 malas=0
    while [ "$deslizadas" -lt 40 ] && [ "$malas" -lt 20 ]; do
        r=0
        mira "$@" || r=$?
        [ "$r" != 0 ] || return 0
        if [ "$r" = 2 ]; then
            malas=$((malas + 1))
        elif [ "$quietas" -lt 3 ]; then # The screen may still be loading.
            quietas=$((quietas + 1))
        else
            adb_ shell input swipe $((ANCHO / 2)) $((ALTO * 7 / 10)) $((ANCHO / 2)) $((ALTO * 35 / 100)) 700 > /dev/null 2>&1 || aqui_falla "Android no admite deslizar"
            deslizadas=$((deslizadas + 1))
        fi
        sleep 1
    done
    aqui_falla "al bajar $deslizadas veces no se ha visto $(nombre_de "$@") ($malas lecturas fallidas)"
}

# pulsa <package> <button>[|<other name>] <what mira takes>: touches the enabled button and waits for what comes next. A
# touch can be lost: it is repeated once, only if a new reading still has the button there and enabled and not the next.
pulsa() {
    local de="$1" nombres inicio r
    IFS='|' read -r -a nombres <<< "$2"
    shift 2
    espera_ver activo nodo "$de" "${nombres[@]}"
    toca_ahi
    inicio=$SECONDS
    while [ $((SECONDS - inicio)) -lt $((ESPERA / 3)) ]; do
        sleep 1
        if mira "$@"; then return 0; fi
    done
    r=0
    mira nodo "$de" "${nombres[@]}" || r=$?
    if [ "$r" = 0 ] && [ "$DATO" = 1 ]; then toca_ahi; fi
    espera_ver cualquiera "$@"
}

# The keyboards are off (apaga_teclados), so what is typed goes straight to the field and nothing covers the buttons. If one
# comes up anyway, Back closes it: only after Android says that it is shown, and only once.
cierra_teclado() {
    local estado
    estado="$(adb_ shell dumpsys input_method 2> /dev/null | tr -d '\r')" || return 0
    if grep -Eq '^ *mInputShown=true *$' <<< "$estado"; then
        adb_ shell input keyevent KEYCODE_BACK > /dev/null 2>&1 || true
        sleep 1
    fi
}
apaga_teclados() {
    local lista id
    lista="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r')" || lista=""
    while read -r id; do
        if [[ "$id" =~ ^[A-Za-z0-9._]+/[A-Za-z0-9._]+$ ]]; then adb_ shell ime disable "$id" < /dev/null > /dev/null 2>&1 || true; fi
    done <<< "$lista"
}

# escribe <label> <text>: in the empty field with that label. How long the field is afterwards goes into the reason of a
# later failure; it decides nothing.
escribe() {
    local r visto="no se ha podido leer"
    espera_ver cualquiera campo "$paquete" "$1"
    toca_ahi
    sleep 1
    # A lost touch is repeated once, only if a new reading says that the field has not got the focus.
    if mira enfocado "$paquete" "$1" && [ "$DATO" = 0 ]; then toca_ahi; sleep 1; fi
    adb_ shell input text "$2" > /dev/null 2>&1 || aqui_falla "Android no admite escribir"
    cierra_teclado
    for _ in 1 2 3 4 5; do
        r=0
        mira campo "$paquete" "$1" || r=$?
        if [ "$r" = 0 ] && [ "$DATO" = "${#2}" ]; then NOTA=""; return 0; fi
        if [ "$r" = 0 ]; then visto="enseñaba $DATO"; elif [ "$r" = 1 ]; then visto="ya no se veía"; fi
        sleep 1
    done
    NOTA=" (Antes, el campo «$1» $visto después de escribir ${#2} caracteres.)"
}

# --- Android and its files ---

abre() {
    local sale
    adb_ shell am force-stop "$paquete" > /dev/null 2>&1 || aqui_falla "Android no cierra Clavero"
    sale="$(adb_ shell am start -W -n "$paquete/app.seguridad.MainActivity" 2>&1)" || aqui_falla "Android no abre Clavero"
    grep -q '^Status: ok' <<< "$sale" || aqui_falla "Android no abre Clavero"
}

# lee_ficha: VERSION and PRIMERA (the first install), as Android has them.
lee_ficha() {
    local sale
    adb_ shell dumpsys package "$paquete" > "$trabajo/ficha.txt" 2> /dev/null || aqui_falla "Android no da la ficha de Clavero"
    sale="$(sub instalado "$trabajo/ficha.txt" "$paquete" 2>&1)" || aqui_falla "$sale"
    read -r VERSION PRIMERA <<< "$sale"
}

# Every file with that name in the shared storage, wherever the picker opened.
busca_archivos() { echo "find /data/media/0 -path /data/media/0/Android -prune -o -type f -name '$1' -print"; }
# lista_archivos <name>: their paths. `find` fails if a file goes away while it reads, so it is tried three times; what was
# read by a `find` that failed is never used.
lista_archivos() {
    local rutas
    for _ in 1 2 3; do
        if rutas="$(adb_ shell "$(busca_archivos "$1")" 2> /dev/null)"; then tr -d '\r' <<< "$rutas"; return 0; fi
        sleep 1
    done
    aqui_falla "no se han podido buscar los archivos «$1» en tres intentos"
}
cuantos_hay() {
    local rutas
    rutas="$(lista_archivos "$1")" || exit 1
    grep -c . <<< "$rutas" || true
}

# copias_de_antes <n>: how many copies from before 3.0 there are, automatic or exported by hand.
copias_de_antes() {
    local solas a_mano
    solas="$(cuantos_hay "$prefijo*.sgbak")"
    a_mano="$(cuantos_hay "seguridad-boveda-*.sgbak")"
    [ $((solas + a_mano)) = "$1" ] || aqui_falla "hay $solas copias automáticas de antes de la 3.0 y $a_mano a mano, y tenía que haber $1 en total"
}

# trae <file> <here>: as root, and the bytes that arrive are the ones there.
trae() {
    local alli aqui
    alli="$(adb_ shell "sha256sum '$1'" 2> /dev/null | tr -d '\r')" || alli=""
    adb_ exec-out "cat '$1'" > "$2" 2> /dev/null || aqui_falla "no se ha podido leer un archivo del emulador"
    aqui="$(sha256sum < "$2")"
    [[ "${alli%% *}" =~ ^[0-9a-f]{64}$ ]] && [ "${alli%% *}" = "${aqui%% *}" ] || aqui_falla "un archivo del emulador no ha llegado entero"
}

# The vault as the 2.1.2 leaves it, with the app closed: nothing writes it any more.
lee_boveda() {
    PASO="leer la bóveda de la 2.1.2"
    adb_ shell am force-stop "$paquete" > /dev/null 2>&1 || aqui_falla "Android no cierra Clavero"
    trae "/data/data/$paquete/files/vault/vault.bin" "$antes"
}

# copia_igual <name> <folder, or nothing>: the only copy with that name carries the vault of before.
copia_igual() {
    local ruta sale
    PASO="comparar la copia con la bóveda de la 2.1.2"
    ruta="$(lista_archivos "$1")" || exit 1
    [[ "$ruta" =~ ^/data/media/0/[A-Za-z0-9/._-]+$ ]] || aqui_falla "no hay una sola copia «$1»"
    if [ -n "${2:-}" ] && [ "$(basename "$(dirname "$ruta")")" != "$2" ]; then aqui_falla "la copia no está en la carpeta elegida"; fi
    trae "$ruta" "$copia"
    sale="$(sub copia "$copia" "$antes" 2>&1)" || aqui_falla "$sale"
    di "$CASO: $sale"
}

# desde_cero <apk>: a clean install; nothing of the case before is left, neither its copies nor the folder the picker remembers.
# The only place that deletes the app: between the 2.1.2 and the new one, never.
desde_cero() {
    local sale hay viejas ruta
    PASO="instalar la 2.1.2 desde cero"
    NOTA=""
    adb_ uninstall "$paquete" > /dev/null 2>&1 || true
    sale="$(adb_ shell "pm path $paquete; echo fin" 2> /dev/null | tr -d '\r')" || sale=""
    [ "$sale" = fin ] || aqui_falla "no se sabe si Clavero sigue instalado, o sigue"
    viejas="$(lista_archivos "*.sgbak")"
    while read -r ruta; do
        if [[ "$ruta" =~ ^/data/media/0/[A-Za-z0-9/._-]+$ ]]; then adb_ shell "rm -f '$ruta'" < /dev/null > /dev/null 2>&1 || true; fi
    done <<< "$viejas"
    hay="$(cuantos_hay "*.sgbak")"
    [ "$hay" = 0 ] || aqui_falla "siguen ahí $hay copias del caso anterior"
    adb_ shell pm clear "$selector" > /dev/null 2>&1 || true
    # In the three places where the picker may open. Android does not let the root of the storage nor Download be chosen.
    adb_ shell "for d in /sdcard /sdcard/Documents /sdcard/Download; do rm -rf \"\$d/$CARPETA\"; mkdir -p \"\$d/$CARPETA\" || exit 1; done" > /dev/null 2>&1 \
        || aqui_falla "no se puede crear la carpeta de las copias"
    pon "$1"
    lee_ficha
    [ "$VERSION" = 143 ] || aqui_falla "la versión instalada es la $VERSION y no la 143"
}

# pon <arguments of install>: only Android's code of the failure leaves.
pon() {
    adb_ install "$@" > "$trabajo/instala.txt" 2>&1 || aqui_falla "no se ha podido instalar el APK ($(codigo_de_instalar))"
}
codigo_de_instalar() { grep -Eo 'INSTALL_[A-Z_]+' "$trabajo/instala.txt" | sed -n 1p | grep . || echo "sin código de Android"; }

# actualiza <what>: the new one over the 2.1.2, as Play and the phone do. The same first install and a higher version, or it
# would be another install and not an update.
actualiza() {
    local version primera
    PASO="actualizar con install -r"
    lee_ficha
    version="$VERSION" primera="$PRIMERA"
    adb_ install -r "$nuevo" > "$trabajo/instala.txt" 2>&1 || aqui_falla "Android no actualiza la 2.1.2 ($(codigo_de_instalar))"
    lee_ficha
    [ "$PRIMERA" = "$primera" ] || aqui_falla "la fecha de la primera instalación ha cambiado: no es una actualización"
    [ "$VERSION" -gt "$version" ] || aqui_falla "el versionCode no sube ($version y $VERSION)"
    di "$CASO: actualizada $1, del versionCode $version al $VERSION, con la misma fecha de instalación."
}

# --- The steps in Clavero ---

crea_boveda() {
    PASO="crear la bóveda en la 2.1.2"
    abre
    espera_ver cualquiera nodo "$paquete" "Antes de empezar"
    baja_hasta nodo "$paquete" "Entendido"
    pulsa "$paquete" "Entendido" nodo "$paquete" "$saltar"
    pulsa "$paquete" "$saltar" nodo "$paquete" "Crea tu bóveda"
    baja_hasta campo "$paquete" "Contraseña maestra (mínimo 10 caracteres)"
    escribe "Contraseña maestra (mínimo 10 caracteres)" "$MAESTRA"
    baja_hasta campo "$paquete" "Repítela"
    escribe "Repítela" "$MAESTRA"
    baja_hasta nodo "$paquete" "Entiendo que si olvido la contraseña maestra nadie puede recuperar lo que guarde."
    toca_ahi
    baja_hasta nodo "$paquete" "Crear bóveda"
    pulsa "$paquete" "Crear bóveda" nodo "$paquete" "$crear_primera"
}

# crea_entrada <button that asks what to keep> <name> [<text>]: a note, the shortest form.
crea_entrada() {
    PASO="guardar una entrada"
    pulsa "$paquete" "$1" nodo "$paquete" "$que_guardar"
    baja_hasta nodo "$paquete" "Nota"
    pulsa "$paquete" "Nota" nodo "$paquete" "Nueva entrada"
    escribe "Nombre (p. ej. «Correo» o «Cartera»)" "$2"
    if [ -n "${3:-}" ]; then
        baja_hasta campo "$paquete" "Nota"
        escribe "Nota" "$3"
    fi
    baja_hasta nodo "$paquete" "Guardar"
    # A name typed in a field does not count (subida.py): this is the one in the list.
    pulsa "$paquete" "Guardar" nodo "$paquete" "$2"
}

# abre_con <master> <what mira takes>: from «Bóveda bloqueada».
abre_con() {
    local maestra="$1"
    shift
    espera_ver cualquiera nodo "$paquete" "$bloqueada"
    escribe "Contraseña maestra" "$maestra"
    pulsa "$paquete" "Desbloquear" "$@"
}

elige_carpeta() {
    local inicio hay=0
    PASO="llegar a «Copia automática», en Ajustes"
    pulsa "$paquete" "Ajustes" nodo "$paquete" "$ajustes_arriba"
    baja_hasta nodo "$paquete" "Elegir carpeta"
    PASO="abrir el selector de carpetas"
    pulsa "$paquete" "Elegir carpeta" empieza "$selector" ""
    PASO="entrar en la carpeta $CARPETA, en el selector de carpetas"
    baja_hasta nodo "$selector" "$CARPETA"
    toca_ahi
    sleep 2
    # Outside the folder the button is there and off: only then is the touch taken for lost, and repeated once.
    if mira nodo "$selector" "${usar_carpeta[@]}" && [ "$DATO" = 0 ] && mira nodo "$selector" "$CARPETA"; then toca_ahi; fi
    PASO="usar la carpeta, en el selector de carpetas"
    pulsa "$selector" "$(IFS='|'; echo "${usar_carpeta[*]}")" nodo "$selector" "${permitir[@]}"
    PASO="dar el permiso de la carpeta, en la pregunta del selector"
    espera_ver cualquiera nombra "$selector" "$CARPETA"
    pulsa "$selector" "$(IFS='|'; echo "${permitir[*]}")" empieza "$paquete" ""
    PASO="esperar la primera copia automática de la 2.1.2"
    baja_hasta empieza "$paquete" "Carpeta: "
    inicio=$SECONDS
    while [ $((SECONDS - inicio)) -lt "$ESPERA" ]; do
        hay="$(cuantos_hay "seguridad-auto-*.sgbak")"
        if [ "$hay" -gt 0 ]; then sleep 2; return 0; fi
        sleep 1
    done
    aqui_falla "en $ESPERA s la 2.1.2 no ha hecho ninguna copia automática en la carpeta"
}

rechaza_otra_maestra() {
    PASO="abrir la versión nueva con otra contraseña maestra"
    abre
    abre_con "$OTRA_MAESTRA" nodo "$paquete" "$incorrecta"
    copias_de_antes 0
}

# mira_la_nota <when>: from the list, the text inside the first entry (I-2 of the review): its name alone could be there with
# its content lost. A note is hidden until «Mostrar».
mira_la_nota() {
    PASO="leer la nota de la primera entrada, $1"
    pulsa "$paquete" "$UNA" nodo "$paquete" "Atrás"
    baja_hasta nodo "$paquete" "Mostrar"
    pulsa "$paquete" "Mostrar" nodo "$paquete" "$TEXTO"
    di "$CASO: el texto de la primera entrada está entero, $1."
}

# segunda_entrada: the vault keeps working: another entry, a lock, and the two are there with no other copy nor question. Between
# the lock and the master password, a new process (I-1 of the review): the old one opens the vault it has in memory, and
# only a new one reads the file that the new version wrote.
segunda_entrada() {
    crea_entrada "Añadir" "$DOS"
    PASO="bloquear, cerrar Clavero y volver a abrir"
    pulsa "$paquete" "Bloquear" nodo "$paquete" "$bloqueada"
    abre
    abre_con "$MAESTRA" nodo "$paquete" "$UNA"
    # A dialog is a window of its own: with one on top, the entries would not be in the active window.
    sleep 5
    espera_ver cualquiera nodo "$paquete" "$UNA"
    espera_ver cualquiera nodo "$paquete" "$DOS"
    copias_de_antes 1
    di "$CASO: otra maestra se rechaza; una segunda entrada se guarda, y al cerrar Clavero y abrirlo están las dos, sin otra copia."
}

# --- The cases ---

caso_a() {
    CASO="Caso A"
    titulo "$CASO: con carpeta de copias automáticas"
    desde_cero "$firmado"
    crea_boveda
    crea_entrada "$crear_primera" "$UNA" "$TEXTO"
    elige_carpeta
    copias_de_antes 0
    lee_boveda
    actualiza "con carpeta"
    rechaza_otra_maestra
    PASO="abrir la versión nueva con la contraseña maestra"
    abre
    abre_con "$MAESTRA" nodo "$paquete" "$hecha"
    copias_de_antes 1
    copia_igual "$prefijo*.sgbak" "$CARPETA"
    PASO="cerrar el aviso de la copia"
    pulsa "$paquete" "Entendido" nodo "$paquete" "$UNA"
    mira_la_nota "tras actualizar"
    PASO="volver a la lista"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"
    segunda_entrada
    mira_la_nota "tras cerrar Clavero y abrirlo"
    di "$CASO: bien."
}

caso_b() {
    CASO="Caso B"
    titulo "$CASO: sin carpeta, con la copia a mano"
    desde_cero "$firmado"
    crea_boveda
    crea_entrada "$crear_primera" "$UNA"
    copias_de_antes 0
    lee_boveda
    actualiza "sin carpeta"
    rechaza_otra_maestra
    PASO="abrir la versión nueva con la contraseña maestra"
    abre
    abre_con "$MAESTRA" nodo "$paquete" "$pregunta"
    PASO="abrir el selector de guardar"
    pulsa "$paquete" "$exportar" nodo "$selector" "${guardar[@]}"
    PASO="guardar la copia, en el selector de guardar"
    pulsa "$selector" "$(IFS='|'; echo "${guardar[*]}")" nodo "$paquete" "$hecha_a_mano"
    copias_de_antes 1
    copia_igual "seguridad-boveda-*.sgbak"
    PASO="cerrar el aviso de la copia"
    pulsa "$paquete" "Entendido" nodo "$paquete" "$UNA"
    segunda_entrada
    di "$CASO: bien."
}

caso_c() {
    CASO="Caso C"
    titulo "$CASO: sin carpeta y sin copia"
    desde_cero "$firmado"
    crea_boveda
    crea_entrada "$crear_primera" "$UNA"
    copias_de_antes 0
    actualiza "sin carpeta"
    PASO="abrir la versión nueva con la contraseña maestra"
    abre
    abre_con "$MAESTRA" nodo "$paquete" "$pregunta"
    PASO="seguir sin copia"
    pulsa "$paquete" "$sin_copia" nodo "$paquete" "$UNA"
    PASO="cerrar Clavero y volver a abrir, sin que pregunte otra vez"
    abre
    abre_con "$MAESTRA" nodo "$paquete" "$UNA"
    # Long enough for a question, or for a copy that should not be made, to be there.
    sleep 5
    espera_ver cualquiera nodo "$paquete" "$UNA"
    copias_de_antes 0
    di "$CASO: bien. La entrada se ve, también al cerrar Clavero y abrirlo; no pregunta otra vez y no hay ninguna copia."
}

control_de_la_firma() {
    local codigo
    CASO="Control de la firma"
    titulo "$CASO"
    desde_cero "$publicado"
    PASO="abrir el APK publicado"
    abre
    espera_ver cualquiera nodo "$paquete" "Antes de empezar"
    PASO="actualizar el APK publicado con otra clave"
    if adb_ install -r "$nuevo" > "$trabajo/instala.txt" 2>&1; then aqui_falla "Android actualiza el APK publicado con uno firmado con otra clave"; fi
    codigo="$(codigo_de_instalar)"
    [ "$codigo" = INSTALL_FAILED_UPDATE_INCOMPATIBLE ] || aqui_falla "Android no lo rechaza por la firma ($codigo)"
    lee_ficha
    [ "$VERSION" = 143 ] || aqui_falla "la versión instalada ya no es la 143"
    di "$CASO: el APK publicado arranca, y Android no deja actualizarlo con otra clave (INSTALL_FAILED_UPDATE_INCOMPATIBLE)."
}

titulo "La subida desde la 2.1.2 publicada"
sub autoprueba
for apk in "$publicado" "$firmado"; do [ -f "$apk" ] || falla "No está el APK $(basename "$apk")."; done
comprobar_apk "$nuevo" "$paquete"
version_nueva="$("$(herramienta aapt2)" dump badging "$nuevo" | sed -n "s/^package: name='[^']*' versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/versionCode \1, versionName \2/p")"
[ -n "$version_nueva" ] || falla "aapt2 no da la versión del APK nuevo."
suma_nueva="$(sha256sum < "$nuevo")"
di "APK probado: $version_nueva, SHA-256 ${suma_nueva%% *}."
selector="$(paquete_del_selector)" || falla "No se encuentra el selector de archivos de Android."
medida="$(adb_ shell wm size 2> /dev/null | tr -d '\r' | sed -n 's/^.* size: \([0-9]*\)x\([0-9]*\)$/\1 \2/p' | sed -n '$p')" || medida=""
[[ "$medida" =~ ^[1-9][0-9]*\ [1-9][0-9]*$ ]] || falla "Android no dice cuánto mide la pantalla."
read -r ANCHO ALTO <<< "$medida"
apaga_teclados
caso_a
caso_b
caso_c
control_de_la_firma
di "Casos A, B y C: bien."
