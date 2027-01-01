#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, R28-3 and R28-5: the move from the published 2.1.2 to 3.0, with the two apps installed at once (case D):
#
#   bash scripts/emulador/subida.sh <publicado.apk> <nuevo.apk>
#
# The first is apk-2.1.2.sh's, as published. The steps are those of the README, «Si ya usas Clavero: cómo pasar a la 3.0»:
# two vaults are made in the 2.1.2, one with a note and a file and the other with a password; each is exported, with a name of
# its own; 3.0 is installed next to it; the first copy goes in with «Importar una copia exportada» and the second with
# «Importar como bóveda nueva»; everything is looked at in both, and the 2.1.2 is deleted. On the way: each copy's
# vault.json is the vault.bin of the 2.1.2 read as root, byte for byte; importing changes nothing of the 2.1.2, which still
# opens its two vaults; and 3.0 still opens them after the 2.1.2 is gone. Not here: a 2FA code, whose screens change every
# second and cannot be read (the JVM's tests read it, R28-5).
#
# At the end, 3.0 on its own, in the release APK and on ART: a vault made in it, with an entry, is read by a new process; its
# copy is opened again as another vault; and an automatic copy goes to a folder chosen in the picker (task P.1's cases A, B and
# C did it, and R28-3 took them away).
#
# A screen that could not be read is never taken for one without the text: each reading ends in yes, no or unreadable, and a
# failure says how many there were of each. It also says the step, what was expected and which screen there was, by its
# package, its counts, the fixed texts of `conocidos`, Clavero's buttons by the texts in its code, and the ids of another
# app's buttons. Nothing read from the vault or
# from the screen, and never a master password; the invented names and texts written here (UNA, DOS, TEXTO, CLAVE…) do come out, as what
# was expected.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
publicado="${1:?uso: subida.sh <publicado.apk> <nuevo.apk>}"
nuevo="${2:?falta el APK nuevo}"
antigua="io.github.egt17baa.seguridad"
nueva="io.github.egt17baa.clavero"
# The app the steps are being done in; `en` changes it.
paquete="$antigua"
# Invented, and only here: they are typed with `input text`, which takes no spaces.
MAESTRA="kaluvo-remit-9402-zendra-tupi"
OTRA_MAESTRA="ferdo-lanix-7731-quombe-asil"
UNA="Prueba-uno"
DOS="Prueba-dos"
TEXTO="Nota-inventada-5083"
CLAVE="Clave-inventada-6214"
SEGUNDA="Segunda-inventada"
TERCERA="Tercera-inventada"
TERCERA_MAESTRA="sorvi-pelun-3865-drasko-ombe"
TRES="Prueba-tres"
TEXTO_TRES="Nota-inventada-7492"
ADJUNTO="Adjunto-inventado.txt"
COPIA_UNA="Copia-una.sgbak"
COPIA_DOS="Copia-dos.sgbak"
COPIA_TRES="Copia-tres.sgbak"
CARPETA="ClaveroCopias"
# Not one of these runs: the copy with a kind of each and an attachment that the v2.1.2 wrote, invented too (its README.txt).
GUARDADA="backup-2.1.2.sgbak"
GUARDADA_MAESTRA="maestra-de-prueba-212"
original="$trabajo/original.txt"
vuelto="$trabajo/vuelto.txt"
boveda_una="$trabajo/una.bin"
boveda_dos="$trabajo/dos.bin"
boveda_tres="$trabajo/tres.bin"
otra_vez="$trabajo/otra-vez.bin"
copia="$trabajo/copia.sgbak"
borra() { rm -f "$original" "$vuelto" "$boveda_una" "$boveda_dos" "$boveda_tres" "$otra_vez" "$copia" "$trabajo/ui.xml" "$trabajo/ficha.txt" "$trabajo/instala.txt"; }
trap borra EXIT
sub() { python3 -I "$raiz/scripts/emulador/subida.py" "$@"; }

# The texts of the app, from its sources. Those of the 2.1.2 are the same (compared with its tag), or its steps would fail.
fuentes="app/src/main/java/app/seguridad"
saltar="$(texto_de GUIDE_SKIP "$fuentes/settings/Guide.kt")"
crear_primera="$(texto_de EMPTY_CREATE_FIRST "$fuentes/vault/ListTexts.kt")"
que_guardar="$(texto_de NEW_ENTRY_CHOOSE "$fuentes/vault/FormHelpers.kt")"
ajustes_arriba="$(texto_de SETTING_LOCK_TITLE "$fuentes/settings/SettingsSearch.kt")"
incorrecta="$(texto_de WRONG_MASTER "$fuentes/vault/Vault.kt")"
textos="$fuentes/vault/VaultsTexts.kt"
cambiar="$(texto_de VAULT_CHANGE "$textos")"
boveda_nueva="$(texto_de VAULT_NEW "$textos")"
nombre_boveda="$(texto_de VAULT_NAME_LABEL "$textos")"
crear="$(texto_de VAULT_CREATE "$textos")"
elegir="$(texto_de VAULT_CHOOSE "$textos")"
importar_nueva="$(texto_de VAULT_IMPORT_NEW "$textos")"
importada="$(texto_de VAULT_IMPORT_NEW_DONE "$textos")"
cerrar="$(texto_de PASSWORD_CHANGE_CLOSE "$fuentes/tools/ToolTexts.kt")"
exportar="$(texto_de VAULT_EXPORT "$fuentes/settings/SettingsSearch.kt")"
# Written here, not read: the app no longer has this name (R46, task 3.7), and the case D checks that no such copy is ever made.
prefijo="seguridad-antes-de-3-0-"
automatica="$(texto_de AUTO_BACKUP_PREFIX "$fuentes/vault/AutoBackup.kt")"
comprobacion="$fuentes/vault/BackupCheckTexts.kt"
comprobar="$(texto_de BACKUP_CHECK_TITLE "$comprobacion")"
elegir_copia="$(texto_de BACKUP_CHECK_PICK "$comprobacion")"
su_maestra="$(texto_de BACKUP_CHECK_PASSWORD "$comprobacion")"
hazlo="$(texto_de BACKUP_CHECK_RUN "$comprobacion")"
sin_problemas="$(texto_de BACKUP_CHECK_OK "$comprobacion")"
importar="Importar una copia exportada"
contrasena_de_la_copia="Contraseña maestra de la copia"
una_maestra="Contraseña maestra (mínimo 10 caracteres)"
bloqueada="🔒 Bóveda bloqueada"
# The picker's, in English (the image) and in Spanish.
raices=("Show roots" "Mostrar raíces")
descargas=("Downloads" "Descargas")
guardar=("Save" "Guardar")
usar_carpeta=("Use this folder" "Usar esta carpeta")
permitir=("Allow" "Permitir")
conocidos=(
    "Antes de empezar" "$saltar" "Crea tu bóveda" "No coinciden" "$crear_primera" "$que_guardar" "Nueva entrada" "$bloqueada" "$incorrecta"
    "Bloquear" "$ajustes_arriba" "$exportar" "$boveda_nueva" "$importar" "$importar_nueva" "$importada" "$contrasena_de_la_copia" "$elegir"
    "$comprobar" "$elegir_copia" "$hazlo" "$sin_problemas" "$(texto_de BACKUP_CHECK_BUSY "$comprobacion")" "$(texto_de BACKUP_CHECK_HAS_PROBLEMS "$comprobacion")"
    "Copia importada" "$(texto_de COPY_WRONG_PASSWORD_OR_DAMAGED "$fuentes/vault/BackupCheckTexts.kt")" "No se pudo abrir la bóveda" "$(texto_de NUCLEO_NO_CARGA "$fuentes/nucleo/NucleoTexts.kt")"
    "${raices[@]}" "${descargas[@]}" "${guardar[@]}" "${usar_carpeta[@]}" "${permitir[@]}" "$CARPETA" "Elegir carpeta" "Hacer una copia ahora" "Can’t use this folder" "Recent" "Recent files" "Documents" "No items" "Failed to save document" "Wait" "Close app"
)
CASO="Preparación"
PASO="empezar"
NOTA=""
AVISOS=0
MAESTRA_PUESTA=""

# --- Reading and touching ---

# pantalla_sin_avisos: reads the screen. Android's notice that an app does not respond covers everything and takes the taps: if it is of an
# app other than Clavero, «Wait», and that reading is one that could not be made (1), so the caller reads again. Five at most in
# a run, and each one is told. If it is of Clavero, the case fails. Android says whose it is, in the title of its window (of all of them, if there are more); the screen is never
# believed for it, and without that answer nothing is touched.
pantalla_sin_avisos() {
    local xy de
    pantalla || return 1
    xy="$(sub aviso "$trabajo/ui.xml" 2> /dev/null)" || return 0
    de="$(adb_ shell dumpsys window windows 2> /dev/null | tr -d '\r' | sed -n 's/^.*Application Not Responding: \([A-Za-z0-9._:]*\).*$/\1/p' | sort -u | paste -sd ' ')" || de=""
    sin_pantalla="hay un aviso de que ${de:-una app que no se sabe} no responde"
    case "$de" in
        "") return 1 ;;
        *"$antigua"* | *"$nueva"*) aqui_falla "Clavero no responde, según Android" ;;
    esac
    AVISOS=$((AVISOS + 1))
    [ "$AVISOS" -le 5 ] || aqui_falla "Android ha avisado más de 5 veces de que otra app no responde; la última, $de"
    # shellcheck disable=SC2086
    adb_ shell input tap $xy > /dev/null 2>&1 || aqui_falla "Android no admite un toque"
    di "$CASO, paso «$PASO»: Android avisa de que $de no responde; se toca «Wait» ($AVISOS de 5)."
    sleep 2
    return 1
}

# espera_calma: what Android does by itself after starting leaves the apps without a processor, and then it says that they do not
# respond. Until its load of the last minute is below its processors, 180 s at most; it goes on anyway, and says so.
espera_calma() {
    local inicio=$SECONDS carga="" nucleos=""
    PASO="esperar a que Android se calme"
    while :; do
        read -r carga nucleos <<< "$(adb_ shell 'echo "$(cut -d " " -f 1 /proc/loadavg) $(nproc)"' 2> /dev/null | tr -d '\r')" || true
        if [[ "$carga" =~ ^[0-9]+[.][0-9]+$ ]] && [[ "$nucleos" =~ ^[1-9][0-9]*$ ]] && [ "${carga%.*}" -lt "$nucleos" ]; then
            di "Android, en calma tras $((SECONDS - inicio)) s (carga $carga, $nucleos procesadores)."
            return 0
        fi
        [ $((SECONDS - inicio)) -lt 180 ] || break
        sleep 5
    done
    di "Android no se ha calmado en 180 s (carga ${carga:-sin leer}, ${nucleos:-sin leer} procesadores); se sigue."
}

# mira <nodo|empieza|acaba|nombra|campo|enfocado|unico> <package> <text>...: reads the screen now. 0, it is there (X, Y and DATO); 1, read and it is
# not; 2, it could not be read.
mira() {
    local sale r=0
    pantalla_sin_avisos || return 2
    sale="$(sub "$1" "$trabajo/ui.xml" "${@:2}" 2> /dev/null)" || r=$?
    [ "$r" != 1 ] || return 1
    [ "$r" = 0 ] && [[ "$sale" =~ ^([0-9]+)\ ([0-9]+)\ ([0-9]+)$ ]] || return 2
    X="${BASH_REMATCH[1]}" Y="${BASH_REMATCH[2]}" DATO="${BASH_REMATCH[3]}"
}

# aqui_falla <reason>: with the case, the step and the screen there is at that moment, read again.
aqui_falla() {
    local donde="La pantalla de ese momento no se ha podido leer." maestras=""
    if [ -n "$MAESTRA_PUESTA" ]; then maestras="$(en_que_difieren "$MAESTRA_PUESTA")" || maestras=""; fi
    for _ in 1 2 3; do
        if pantalla && donde="$(sub donde "$trabajo/ui.xml" "$paquete" "${conocidos[@]}" 2> /dev/null)."; then break; fi
        donde="La pantalla de ese momento no se ha podido leer."
        sleep 1
    done
    donde="${maestras:+$maestras }$donde"
    falla "$CASO, paso «$PASO»: $1.$NOTA $donde"
}

# What was expected, in words: <what mira takes>.
nombre_de() {
    local que="" t
    for t in "${@:3}"; do que+="${que:+ o }«$t»"; done
    case "$1" in
        campo) que="el campo $que" ;;
        unico) que="un solo campo de texto" ;;
        acaba) que="un texto que acabe en $que" ;;
        nombra) que="un texto con $que" ;;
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
    if teclado_a_la_vista; then
        adb_ shell input keyevent KEYCODE_BACK > /dev/null 2>&1 || true
        sleep 1
    fi
}
# teclado_a_la_vista: Android 13 says it in the middle of a line, with other values, and Android 16 in one of its own. uiautomator
# does not show the keyboard, and a touch on a button that is under it writes a letter.
teclado_a_la_vista() {
    local estado
    estado="$(adb_ shell dumpsys input_method 2> /dev/null | tr -d '\r')" || return 1
    grep -Eq '(^|[[:space:]])mInputShown=true([[:space:]]|$)' <<< "$estado"
}
# quita_la_camara: on a phone with a camera in its screen (the pixel_6 that arrancar.sh asks for), Android 13 takes its height off that
# of the apps, and uiautomator cuts at that height from the top: what is in the last 128 pixels above the navigation bar loses its text
# or is not there at all (the tabs of Clavero, «Save» of the picker). Without the made-up camera, the two are the same. Only on Android 13.
# A version or a list that could not be read is never taken for another Android or for no camera: after five tries, it fails and says so.
quita_la_camara() {
    local version_de_android="" lista id alto="" leida=""
    for _ in 1 2 3 4 5; do
        version_de_android="$(adb_ shell getprop ro.build.version.release 2> /dev/null | tr -d '\r')" || version_de_android=""
        if [[ "$version_de_android" =~ ^[0-9]+([.][0-9]+)*$ ]]; then break; fi
        version_de_android=""
        sleep 2
    done
    [ -n "$version_de_android" ] || aqui_falla "Android no dice su versión"
    [ "$version_de_android" = 13 ] || return 0
    for _ in 1 2 3 4 5; do
        lista="$(lista_de_capas)" || lista=""
        while read -r id; do
            if [ -n "$id" ]; then adb_ shell cmd overlay disable "$id" < /dev/null > /dev/null 2>&1 || true; fi
        done <<< "$(sed -n 's/^\[x\] \(com[.]android[.]internal[.]emulation[.][a-z0-9_]*\)$/\1/p' <<< "$lista")"
        sleep 6
        lista="$(lista_de_capas)" || continue
        leida=1
        alto="$(adb_ shell dumpsys window displays 2> /dev/null | tr -d '\r' | sed -n 's/^.* app=[0-9]*x\([0-9]*\) .*$/\1/p' | sed -n 1p)" || alto=""
        if ! grep -qF '[x] com.android.internal.emulation.' <<< "$lista" && [ -n "$alto" ]; then
            di "Android 13, sin cámara simulada: las apps tienen $alto píxeles de alto."
            return 0
        fi
    done
    [ -n "$leida" ] || aqui_falla "no se ha podido leer si Android 13 simula una cámara"
    aqui_falla "Android 13 no deja quitar la cámara simulada"
}
# lista_de_capas: Android's overlays, one a line, «[x]» the ones in use. Fails if Android does not answer or names none: it always has some.
lista_de_capas() {
    local sale
    sale="$(adb_ shell cmd overlay list 2> /dev/null | tr -d '\r')" || return 1
    grep -Eq '^\[[x ]\] [a-z]' <<< "$sale" || return 1
    echo "$sale"
}

# apaga_teclados: seconds after starting, Android 13 turns its own on again if it was turned off too soon. So until a reading some
# seconds later still has none, five times at most; if one stays, cierra_teclado closes it each time.
apaga_teclados() {
    local lista id
    for _ in 1 2 3 4 5; do
        lista="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r')" || lista=""
        while read -r id; do
            if [[ "$id" =~ ^[A-Za-z0-9._]+/[A-Za-z0-9._]+$ ]]; then adb_ shell ime disable "$id" < /dev/null > /dev/null 2>&1 || true; fi
        done <<< "$lista"
        sleep 6
        lista="$(adb_ shell ime list -s 2> /dev/null | tr -d '\r')" || continue
        if [ -z "$lista" ]; then return 0; fi
    done
    di "Android no deja apagar su teclado: se cierra cada vez que sale."
}

# escribe <label> <text>: in the empty field with that label. An Android that has just started loses some keys: a field that ends with
# another length is emptied and written again, twice at most, and it is told: the lengths and the keyboard, never the text. If its
# length is still another, it goes into the reason of a later failure, and there it stays although the next field is well written.
escribe() {
    local visto="no se ha podido leer" vez
    for vez in 1 2 3; do
        if escribe_una_vez "$1" "$2"; then return 0; fi
        if [ "$vez" = 3 ] || [[ "$visto" != enseñaba* ]]; then break; fi
        di "$CASO, paso «$PASO»: el campo «$1» $visto caracteres de ${#2} ($(teclado)); se vacía y se escribe otra vez."
        vacia "$1" || break
    done
    NOTA=" (Antes, el campo «$1» $visto después de escribir ${#2} caracteres.)"
}

# con_foco <label>: touches that field until a reading says that it has the focus, three times at most. What is typed without it
# goes to another field, or to none.
con_foco() {
    for _ in 1 2 3; do
        espera_ver cualquiera campo "$paquete" "$1"
        toca_ahi
        sleep 1
        if mira enfocado "$paquete" "$1" && [ "$DATO" = 1 ]; then return 0; fi
    done
    return 1
}

# vacia <label>: no text here is longer than 60.
vacia() {
    local borrar
    con_foco "$1" || return 1
    printf -v borrar 'KEYCODE_DEL %.0s' {1..60}
    adb_ shell "input keyevent KEYCODE_MOVE_END && input keyevent $borrar" > /dev/null 2>&1 || aqui_falla "Android no admite borrar"
    cierra_teclado
}

# teclado: the keyboard that Android has chosen, if any, and whether it is shown.
teclado() {
    local cual visible=no
    cual="$(adb_ shell settings get secure default_input_method 2> /dev/null | tr -d '\r')" || cual=""
    if [[ ! "$cual" =~ ^[A-Za-z0-9._]+/[A-Za-z0-9._]+$ ]]; then cual="ninguno"; fi
    if teclado_a_la_vista; then visible="sí"; fi
    echo "teclado: $cual; a la vista: $visible"
}

# escribe_una_vez <label> <text>: 0 if the field ends with that length. In `visto`, of escribe, what it showed.
escribe_una_vez() {
    local r
    con_foco "$1" || aqui_falla "el campo «$1» no recibe el foco ($(teclado))"
    adb_ shell input text "$2" > /dev/null 2>&1 || aqui_falla "Android no admite escribir"
    cierra_teclado
    for _ in 1 2 3 4 5; do
        r=0
        mira campo "$paquete" "$1" || r=$?
        if [ "$r" = 0 ] && [ "$DATO" = "${#2}" ]; then return 0; fi
        if [ "$r" = 0 ]; then visto="enseñaba $DATO"; elif [ "$r" = 1 ]; then visto="ya no se veía"; fi
        sleep 1
    done
    return 1
}

# --- Android and its files ---

# en <package>: from here on, the steps are in that app.
en() { paquete="$1"; }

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
busca_archivos() { echo "find /data/media/0 -path /data/media/0/Android -prune -o -type f -name '$1' ${2:-} -print"; }
# lista_archivos <name> [<condition of find>]: their paths. `find` fails if a file goes away while it reads, so it is tried three times; what was
# read by a `find` that failed is never used.
lista_archivos() {
    local rutas
    for _ in 1 2 3; do
        if rutas="$(adb_ shell "$(busca_archivos "$@")" 2> /dev/null)"; then tr -d '\r' <<< "$rutas"; return 0; fi
        sleep 1
    done
    aqui_falla "no se han podido buscar los archivos «$1» en tres intentos"
}
# espera_archivo <name>: until the app has written it: RUTA is the only file with that name, and it is not empty.
espera_archivo() {
    local inicio=$SECONDS
    while [ $((SECONDS - inicio)) -lt "$ESPERA" ]; do
        RUTA="$(lista_archivos "$1" "-size +0c")" || exit 1
        if [[ "$RUTA" =~ ^/data/media/0/[A-Za-z0-9/._-]+$ ]]; then sleep 2; return 0; fi
        sleep 1
    done
    aqui_falla "en $ESPERA s no hay un solo archivo «$1» con contenido"
}

# trae <file> <here>: as root, and the bytes that arrive are the ones there.
trae() {
    local alli aqui
    alli="$(adb_ shell "sha256sum '$1'" 2> /dev/null | tr -d '\r')" || alli=""
    adb_ exec-out "cat '$1'" > "$2" 2> /dev/null || aqui_falla "no se ha podido leer un archivo del emulador"
    aqui="$(sha256sum < "$2")"
    [[ "${alli%% *}" =~ ^[0-9a-f]{64}$ ]] && [ "${alli%% *}" = "${aqui%% *}" ] || aqui_falla "un archivo del emulador no ha llegado entero"
}

# lee_bovedas <first> <second>: the files of the two vaults of the 2.1.2, with it closed: nothing writes them.
lee_bovedas() {
    local ruta base="/data/data/$antigua/files"
    adb_ shell am force-stop "$antigua" > /dev/null 2>&1 || aqui_falla "Android no cierra la 2.1.2"
    trae "$base/vault/vault.bin" "$1"
    ruta="$(adb_ shell "find $base/vaults -type f -name vault.bin" 2> /dev/null | tr -d '\r')" || ruta=""
    [[ "$ruta" =~ ^$base/vaults/[A-Za-z0-9_-]+/vault\.bin$ ]] || aqui_falla "la 2.1.2 no tiene una sola bóveda además de la primera"
    trae "$ruta" "$2"
}

# lista_bovedas: the files of the vaults of 3.0 other than the first. lee_la_nueva <here>: the only one that was not there at
# the last call of apunta_bovedas or of this, with the app closed.
lista_bovedas() {
    adb_ shell "find /data/data/$nueva/files/vaults -type f -name vault.bin" 2> /dev/null | tr -d '\r' | sort
}
apunta_bovedas() { BOVEDAS="$(lista_bovedas)" || aqui_falla "no se han podido buscar las bóvedas de la 3.0"; }
lee_la_nueva() {
    local antes="$BOVEDAS" ruta
    adb_ shell am force-stop "$nueva" > /dev/null 2>&1 || aqui_falla "Android no cierra la 3.0"
    apunta_bovedas
    ruta="$(comm -13 <(echo "$antes") <(echo "$BOVEDAS"))"
    [[ "$ruta" =~ ^/data/data/$nueva/files/vaults/[A-Za-z0-9_-]+/vault\.bin$ ]] || aqui_falla "la 3.0 no tiene una sola bóveda nueva"
    trae "$ruta" "$1"
}

# copia_igual <name> <vault> [<folder>]: the only copy with that name, in that folder, carries that vault.
copia_igual() {
    local sale
    PASO="comparar la copia «$1» con su bóveda"
    espera_archivo "$1"
    if [ -n "${3:-}" ] && [ "$(basename "$(dirname "$RUTA")")" != "$3" ]; then aqui_falla "la copia no está en la carpeta elegida"; fi
    trae "$RUTA" "$copia"
    sale="$(sub copia "$copia" "$2" 2>&1)" || aqui_falla "$sale"
    di "$CASO, «$1»: $sale"
}

# esta <package>: whether it is installed; an answer that cannot be read is a failure.
esta() {
    local sale
    sale="$(adb_ shell "pm path $1; echo fin" 2> /dev/null | tr -d '\r')" || sale=""
    case "$sale" in
        fin) return 1 ;;
        package:*fin) return 0 ;;
        *) aqui_falla "no se sabe si $1 está instalado" ;;
    esac
}

# desde_cero: neither of the two apps, nor their copies, nor the attachments saved, nor the folder the picker remembers; then
# the published 2.1.2.
desde_cero() {
    local viejas ruta app nombre
    PASO="instalar la 2.1.2 desde cero"
    for app in "$antigua" "$nueva"; do
        adb_ uninstall "$app" > /dev/null 2>&1 || true
        if esta "$app"; then aqui_falla "$app sigue instalado"; fi
    done
    for nombre in "*.sgbak" "Vuelto-*.txt"; do
        viejas="$(lista_archivos "$nombre")"
        while read -r ruta; do
            if [[ "$ruta" =~ ^/data/media/0/[A-Za-z0-9/._-]+$ ]]; then adb_ shell "rm -f '$ruta'" < /dev/null > /dev/null 2>&1 || true; fi
        done <<< "$viejas"
        viejas="$(lista_archivos "$nombre")"
        [ -z "$viejas" ] || aqui_falla "siguen ahí archivos «$nombre» de antes"
    done
    adb_ shell pm clear "$selector" > /dev/null 2>&1 || true
    # In the three places where the picker may open. Android does not let the root of the storage nor Download be chosen.
    adb_ shell "for d in /sdcard /sdcard/Documents /sdcard/Download; do rm -rf \"\$d/$CARPETA\"; mkdir -p \"\$d/$CARPETA\" || exit 1; done" > /dev/null 2>&1 \
        || aqui_falla "no se puede crear la carpeta de las copias"
    seq 5083 5999 > "$original"
    adb_ push "$original" "/sdcard/Download/$ADJUNTO" > /dev/null 2>&1 || aqui_falla "no se puede dejar en Descargas el archivo que se adjunta"
    en "$antigua"
    pon "$publicado"
    lee_ficha
    [ "$VERSION" = 143 ] || aqui_falla "la versión instalada es la $VERSION y no la 143"
    PRIMERA_ANTIGUA="$PRIMERA"
}

# instala_al_lado: 3.0 with a plain install, as from Releases: another app, with the 2.1.2 as it was.
instala_al_lado() {
    PASO="instalar la 3.0 al lado"
    pon "$nuevo"
    en "$nueva"
    lee_ficha
    [ "$VERSION" -gt 143 ] || aqui_falla "el versionCode de la 3.0 es $VERSION"
    di "$CASO: la 3.0, con el versionCode $VERSION, se instala como otra app."
    sigue_la_antigua
    di "$CASO: las dos están instaladas a la vez, y la 2.1.2 es la misma instalación de antes."
}
sigue_la_antigua() {
    local ahora="$paquete"
    en "$antigua"
    esta "$antigua" || aqui_falla "la 2.1.2 ya no está"
    lee_ficha
    [ "$VERSION" = 143 ] && [ "$PRIMERA" = "$PRIMERA_ANTIGUA" ] || aqui_falla "la 2.1.2 instalada ya no es la misma"
    en "$ahora"
}

# The last step of the README: only the 2.1.2 goes.
desinstala_la_antigua() {
    PASO="desinstalar la 2.1.2"
    adb_ uninstall "$antigua" > /dev/null 2>&1 || aqui_falla "Android no desinstala la 2.1.2"
    if esta "$antigua"; then aqui_falla "la 2.1.2 sigue instalada"; fi
    esta "$nueva" || aqui_falla "la 3.0 ya no está"
}

# pon <arguments of install>: only Android's code of the failure leaves.
pon() {
    adb_ install "$@" > "$trabajo/instala.txt" 2>&1 || aqui_falla "no se ha podido instalar el APK ($(codigo_de_instalar))"
}
codigo_de_instalar() { grep -Eo 'INSTALL_[A-Z_]+' "$trabajo/instala.txt" | sed -n 1p | grep . || echo "sin código de Android"; }

# --- The steps in Clavero ---

# primera_vez: a new install, up to «Crea tu bóveda».
primera_vez() {
    PASO="abrir Clavero por primera vez"
    abre
    espera_ver cualquiera nodo "$paquete" "Antes de empezar"
    baja_hasta nodo "$paquete" "Entendido"
    pulsa "$paquete" "Entendido" nodo "$paquete" "$saltar"
    pulsa "$paquete" "$saltar" nodo "$paquete" "Crea tu bóveda"
}

# maestras_distintas: whether the app says that the two masters are not the same. A reading that could not be made is not a «no», and
# the notice may come a little later than the last key: «no» takes two readings.
maestras_distintas() {
    local r veces=0
    for _ in {1..20}; do
        r=0
        mira nodo "$paquete" "No coinciden" || r=$?
        if [ "$r" = 0 ]; then return 0; fi
        if [ "$r" = 1 ]; then veces=$((veces + 1)); fi
        if [ "$veces" = 2 ]; then return 1; fi
        sleep 1
    done
    aqui_falla "no se ha podido leer si las dos maestras coinciden"
}

# en_que_difieren <master>: if the app says that they are not the same, what each field has against it, shown with its «Ver» and hidden
# again: lengths, a place and a kind of character, never the text. It decides nothing and never fails.
en_que_difieren() {
    local campo dice sale=""
    MAESTRA_PUESTA=""
    mira nodo "$paquete" "No coinciden" || return 0
    for campo in "$una_maestra" "Repítela"; do
        dice="no se ha podido mirar"
        if mira ver "$paquete" "$campo"; then
            adb_ shell input tap "$X" "$Y" > /dev/null 2>&1 || true
            sleep 1
            if pantalla; then dice="$(sub difiere "$trabajo/ui.xml" "$paquete" "$campo" "$1" 2> /dev/null)" || dice="no se ha podido mirar"; fi
            if mira ver "$paquete" "$campo"; then adb_ shell input tap "$X" "$Y" > /dev/null 2>&1 || true; fi
        fi
        sale+=" «$campo»: $dice."
    done
    rm -f "$trabajo/ui.xml"
    echo "Las dos maestras no coinciden ($(teclado)).$sale"
}

# elige_maestra <master> <button>: the two fields, the notice and the button that makes a vault; it ends in the empty list. The app
# itself says if the two are not the same, which the lengths cannot tell: then both are emptied and written again, twice at most.
elige_maestra() {
    local vez una="$una_maestra"
    for vez in 1 2 3; do
        NOTA=""
        baja_hasta campo "$paquete" "$una"
        escribe "$una" "$1"
        baja_hasta campo "$paquete" "Repítela"
        escribe "Repítela" "$1"
        if ! maestras_distintas; then break; fi
        MAESTRA_PUESTA="$1"
        [ "$vez" != 3 ] || aqui_falla "las dos maestras no coinciden tras escribirlas 3 veces"
        di "$CASO, paso «$PASO»: se vacían las dos maestras y se escriben otra vez. $(en_que_difieren "$1")"
        MAESTRA_PUESTA=""
        vacia "Repítela" && vacia "$una" || aqui_falla "no se han podido vaciar los campos de la maestra"
    done
    baja_hasta nodo "$paquete" "Entiendo que si olvido la contraseña maestra nadie puede recuperar lo que guarde."
    toca_ahi
    baja_hasta nodo "$paquete" "$2"
    # Until the vault is made, a failure says in what they differ.
    MAESTRA_PUESTA="$1"
    cierra_teclado
    if maestras_distintas; then aqui_falla "las dos maestras han dejado de coincidir antes de tocar «$2»"; fi
    pulsa "$paquete" "$2" nodo "$paquete" "$crear_primera"
    MAESTRA_PUESTA=""
}

abre_bovedas() { pulsa_final "$cambiar" nodo "$paquete" "Bóvedas"; }
# The line that changes vaults starts with the name of the open one, so it is found by its end.
pulsa_final() {
    espera_ver activo acaba "$paquete" "$1"
    toca_ahi
    espera_ver cualquiera "${@:2}"
}

# crea_otra <name> <master>: one more vault, from the list of the open one, up to its empty list.
crea_otra() {
    abre_bovedas
    baja_hasta nodo "$paquete" "$boveda_nueva"
    pulsa "$paquete" "$boveda_nueva" campo "$paquete" "$nombre_boveda"
    escribe "$nombre_boveda" "$1"
    elige_maestra "$2" "$crear"
}

# crea_entrada <kind> <name> <field> <text>: the first one of a vault. «Añadir», for a second one, has no name in the 2.1.2.
crea_entrada() {
    PASO="guardar la entrada «$2»"
    pulsa "$paquete" "$crear_primera" nodo "$paquete" "$que_guardar"
    baja_hasta nodo "$paquete" "$1"
    pulsa "$paquete" "$1" nodo "$paquete" "Nueva entrada"
    escribe "Nombre (p. ej. «Correo» o «Cartera»)" "$2"
    baja_hasta campo "$paquete" "$3"
    escribe "$3" "$4"
    baja_hasta nodo "$paquete" "Guardar"
    # A name typed in a field does not count (subida.py): this is the one in the list.
    pulsa "$paquete" "Guardar" nodo "$paquete" "$2"
}

# elige_archivo <name> <what mira takes>: in the picker, from wherever it opens, that file of Downloads.
elige_archivo() {
    local inicio=$SECONDS vueltas=0
    while [ $((SECONDS - inicio)) -lt $((ESPERA * 2)) ]; do
        vueltas=$((vueltas + 1))
        if mira nodo "$selector" "$1"; then
            toca_ahi
            espera_ver cualquiera "${@:2}"
            return 0
        fi
        # The list may still be loading: Downloads is looked for in the third reading, and again if it does not come.
        if [ $((vueltas % 4)) = 3 ] && mira nodo "$selector" "${raices[@]}"; then
            toca_ahi
            sleep 2
            if mira nodo "$selector" "${descargas[@]}"; then toca_ahi; fi
        fi
        sleep 1
    done
    aqui_falla "en $((ESPERA * 2)) s no se ha visto el archivo «$1» en el selector"
}

# guarda_como <name>: in the picker, with that name in place of the one proposed, and back in Clavero.
guarda_como() {
    local borrar bien=""
    espera_ver cualquiera unico "$selector"
    toca_ahi
    sleep 1
    printf -v borrar 'KEYCODE_DEL %.0s' {1..60}
    adb_ shell "input keyevent KEYCODE_MOVE_END && input keyevent $borrar && input text '$1'" > /dev/null 2>&1 || aqui_falla "Android no admite escribir el nombre"
    cierra_teclado
    for _ in 1 2 3 4 5; do
        if mira unico "$selector" && [ "$DATO" = "${#1}" ]; then bien=1; break; fi
        sleep 1
    done
    [ -n "$bien" ] || aqui_falla "el selector no enseña un nombre de ${#1} caracteres"
    pulsa "$selector" "$(IFS='|'; echo "${guardar[*]}")" empieza "$paquete" ""
    espera_archivo "$1"
}

# exporta <file>: step 2 of the README, with a name of its own for each vault.
exporta() {
    PASO="exportar la bóveda en «$1»"
    pulsa "$paquete" "Ajustes" nodo "$paquete" "$ajustes_arriba"
    baja_hasta nodo "$paquete" "$exportar"
    pulsa "$paquete" "$exportar" nodo "$selector" "${guardar[@]}"
    guarda_como "$1"
}

adjunta() {
    PASO="añadir un adjunto"
    pulsa "$paquete" "$UNA" nodo "$paquete" "Atrás"
    baja_hasta nodo "$paquete" "Añadir adjunto"
    pulsa "$paquete" "Añadir adjunto" empieza "$selector" ""
    elige_archivo "$ADJUNTO" empieza "$paquete" ""
    baja_hasta empieza "$paquete" "📎 $ADJUNTO"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"
}

# elige_carpeta: a folder for the automatic copies of the open vault, which makes one at once.
elige_carpeta() {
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
    PASO="esperar la primera copia automática"
    baja_hasta empieza "$paquete" "Carpeta: "
    espera_archivo "$automatica*.sgbak"
}

# importa <button> <file> <master> <what mira takes>: steps 3 and 4, with the master password of that vault.
importa() {
    baja_hasta nodo "$paquete" "$1"
    pulsa "$paquete" "$1" empieza "$selector" ""
    elige_archivo "$2" nodo "$paquete" "$contrasena_de_la_copia"
    escribe "Contraseña" "$3"
    pulsa "$paquete" "Importar" "${@:4}"
}

# abre_con <master> <what mira takes>: from «Bóveda bloqueada».
abre_con() {
    local maestra="$1"
    shift
    espera_ver cualquiera nodo "$paquete" "$bloqueada"
    escribe "Contraseña maestra" "$maestra"
    pulsa "$paquete" "Desbloquear" "$@"
}

# mira_dentro <entry> <text>: from the list, what the entry keeps hidden until «Mostrar»: its name alone could be there with
# its content lost.
mira_dentro() {
    pulsa "$paquete" "$1" nodo "$paquete" "Atrás"
    baja_hasta nodo "$paquete" "Mostrar"
    pulsa "$paquete" "Mostrar" nodo "$paquete" "$2"
}

# mira_una, mira_dos and mira_tres: all there is in each vault, from its list and back to it; the name of the file too, and
# the ones given to the second and third vaults, which travel encrypted inside them.
mira_una() {
    mira_dentro "$UNA" "$TEXTO"
    baja_hasta empieza "$paquete" "📎 $ADJUNTO · "
    VECES=$((VECES + 1))
    baja_hasta nodo "$paquete" "Guardar descifrado"
    pulsa "$paquete" "Guardar descifrado" nodo "$selector" "${guardar[@]}"
    guarda_como "Vuelto-$VECES.txt"
    trae "$RUTA" "$vuelto"
    cmp -s "$original" "$vuelto" || aqui_falla "el adjunto guardado no es el que se añadió"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"
}
mira_dos() {
    espera_ver cualquiera empieza "$paquete" "$SEGUNDA"
    mira_dentro "$DOS" "$CLAVE"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"
}
mira_tres() {
    espera_ver cualquiera empieza "$paquete" "$TERCERA"
    mira_dentro "$TRES" "$TEXTO_TRES"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"
}

abre_una() { abre_con "$MAESTRA" nodo "$paquete" "$UNA"; }
abre_dos() { abre_con "$OTRA_MAESTRA" nodo "$paquete" "$DOS"; }
abre_tres() { abre_con "$TERCERA_MAESTRA" nodo "$paquete" "$TRES"; }

# comprueba_las_dos <una|dos> <when>: step 5, in a new process, which reads both vaults from the disk; first the one the app
# opens on (the last one opened), with the master password of the other refused before its own.
comprueba_las_dos() {
    local primera="$1" segunda=una ajena="$MAESTRA"
    if [ "$primera" = una ]; then segunda=dos ajena="$OTRA_MAESTRA"; fi
    PASO="mirar la bóveda «$primera», $2"
    abre
    abre_con "$ajena" nodo "$paquete" "$incorrecta"
    abre
    "abre_$primera"
    "mira_$primera"
    PASO="mirar la bóveda «$segunda», $2"
    abre_bovedas
    baja_hasta nodo "$paquete" "$elegir"
    pulsa "$paquete" "$elegir" nodo "$paquete" "$bloqueada"
    "abre_$segunda"
    "mira_$segunda"
    di "$CASO: están la nota, su adjunto byte a byte y la contraseña, cada una en su bóveda, y la contraseña maestra de otra bóveda se rechaza, $2."
}

# --- The case ---

caso_d() {
    CASO="Caso D"
    titulo "$CASO: la mudanza de la 2.1.2 a la 3.0, con las dos instaladas"
    desde_cero
    primera_vez
    PASO="crear la primera bóveda en la 2.1.2"
    elige_maestra "$MAESTRA" "Crear bóveda"
    crea_entrada "Nota" "$UNA" "Nota" "$TEXTO"
    adjunta
    exporta "$COPIA_UNA"
    PASO="crear la segunda bóveda en la 2.1.2"
    pulsa "$paquete" "Bóveda" nodo "$paquete" "$UNA"
    crea_otra "$SEGUNDA" "$OTRA_MAESTRA"
    crea_entrada "Acceso" "$DOS" "Contraseña" "$CLAVE"
    exporta "$COPIA_DOS"
    PASO="leer las dos bóvedas de la 2.1.2"
    lee_bovedas "$boveda_una" "$boveda_dos"
    copia_igual "$COPIA_UNA" "$boveda_una"
    copia_igual "$COPIA_DOS" "$boveda_dos"

    instala_al_lado
    primera_vez
    PASO="importar la primera copia en la 3.0"
    importa "$importar" "$COPIA_UNA" "$MAESTRA" nodo "$paquete" "$UNA"
    PASO="importar la segunda copia como bóveda nueva en la 3.0"
    abre_bovedas
    importa "$importar_nueva" "$COPIA_DOS" "$OTRA_MAESTRA" nodo "$paquete" "$importada"
    pulsa "$paquete" "$cerrar" nodo "$paquete" "$DOS"
    comprueba_las_dos dos "en la 3.0, tras importar"

    CASO="Caso D, la 2.1.2 después"
    PASO="ver que importar no ha cambiado nada de la 2.1.2"
    sigue_la_antigua
    lee_bovedas "$otra_vez" "$copia"
    cmp -s "$boveda_una" "$otra_vez" && cmp -s "$boveda_dos" "$copia" || aqui_falla "las bóvedas de la 2.1.2 han cambiado"
    en "$antigua"
    comprueba_las_dos dos "en la 2.1.2, con la 3.0 al lado"

    CASO="Caso D, la 3.0 sola"
    desinstala_la_antigua
    en "$nueva"
    comprueba_las_dos una "en la 3.0, tras desinstalar la 2.1.2"
    comprueba_una_copia
    la_30_por_su_cuenta
}

# comprueba_una_copia (R42-1): the release APK reads what this case does not make, a 2FA, a wallet and something in the trash. It is not
# imported: the app would delete that note thirty days after its date.
comprueba_una_copia() {
    local linea
    CASO="Caso D, comprobar una copia"
    PASO="dejar en Descargas la copia guardada"
    adb_ push "$raiz/app/src/test/resources/seguridad/$GUARDADA" "/sdcard/Download/$GUARDADA" > /dev/null 2>&1 || aqui_falla "no se puede dejar la copia"
    PASO="elegir la copia guardada en «$comprobar»"
    pulsa "$paquete" "Ajustes" nodo "$paquete" "$ajustes_arriba"
    baja_hasta nodo "$paquete" "$comprobar"
    pulsa "$paquete" "$comprobar" nodo "$paquete" "$elegir_copia"
    pulsa "$paquete" "$elegir_copia" empieza "$selector" ""
    elige_archivo "$GUARDADA" nodo "$paquete" "$GUARDADA"
    escribe "$su_maestra" "$GUARDADA_MAESTRA"
    PASO="comprobar la copia guardada"
    pulsa "$paquete" "$hazlo" nodo "$paquete" "$sin_problemas"
    # One of each kind, and nothing else: the total says so. They come in this order, and the screen only goes down.
    for linea in "Formato de la copia: versión 3" "4 entradas" "Acceso: 1" "Frase semilla: 1" "Nota: 1" "Código 2FA: 1" "1 adjunto; coincide: 1"; do
        baja_hasta nodo "$paquete" "$linea"
    done
    pulsa "$paquete" "Atrás" nodo "$paquete" "$comprobar"
    pulsa "$paquete" "Bóveda" nodo "$paquete" "Bloquear"
    di "$CASO: la 3.0 comprueba sin importarla la de la v2.1.2: 4 entradas, una por tipo, y su adjunto coincide."
}

# la_30_por_su_cuenta: with the vaults of the 2.1.2 there, one made in 3.0, its copy and the automatic one. The folder is chosen
# last: from then on, the picker would open in it.
la_30_por_su_cuenta() {
    local de_antes
    CASO="Caso D, una bóveda de la 3.0"
    PASO="crear una bóveda en la 3.0"
    apunta_bovedas
    crea_otra "$TERCERA" "$TERCERA_MAESTRA"
    crea_entrada "Nota" "$TRES" "Nota" "$TEXTO_TRES"
    exporta "$COPIA_TRES"
    PASO="leer del disco la bóveda de la 3.0"
    lee_la_nueva "$boveda_tres"
    copia_igual "$COPIA_TRES" "$boveda_tres"
    PASO="mirar la bóveda de la 3.0 en un proceso nuevo"
    abre
    abre_tres
    mira_tres
    PASO="abrir la copia exportada de la 3.0 como otra bóveda"
    abre_bovedas
    importa "$importar_nueva" "$COPIA_TRES" "$TERCERA_MAESTRA" nodo "$paquete" "$importada"
    pulsa "$paquete" "$cerrar" nodo "$paquete" "$TRES"
    mira_tres
    di "$CASO: está entera en un proceso nuevo, y también al importar su copia."
    elige_carpeta
    PASO="leer del disco la bóveda de la copia automática"
    lee_la_nueva "$boveda_tres"
    copia_igual "$automatica*.sgbak" "$boveda_tres" "$CARPETA"
    PASO="abrir la bóveda que tiene carpeta, en un proceso nuevo"
    abre
    abre_tres
    mira_tres
    # Now there is a folder where one would be made, if 3.0 took the vault for one of the 2.1.2.
    PASO="ver que no hay ninguna copia de antes de la 3.0"
    de_antes="$(lista_archivos "$prefijo*.sgbak")"
    [ -z "$de_antes" ] || aqui_falla "hay una copia de antes de la 3.0, y nada se ha actualizado en su sitio"
    di "$CASO: la copia automática está en la carpeta elegida, y no hay ninguna de antes de la 3.0."
}

titulo "De la 2.1.2 publicada a la 3.0"
sub autoprueba
[ -f "$publicado" ] || falla "No está el APK $(basename "$publicado")."
comprobar_apk "$nuevo" "$nueva"
version_nueva="$("$(herramienta aapt2)" dump badging "$nuevo" | sed -n "s/^package: name='[^']*' versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/versionCode \1, versionName \2/p")"
[ -n "$version_nueva" ] || falla "aapt2 no da la versión del APK nuevo."
suma_nueva="$(sha256sum < "$nuevo")"
di "APK probado: $version_nueva, SHA-256 ${suma_nueva%% *}."
selector="$(paquete_del_selector)" || falla "No se encuentra el selector de archivos de Android."
medida="$(adb_ shell wm size 2> /dev/null | tr -d '\r' | sed -n 's/^.* size: \([0-9]*\)x\([0-9]*\)$/\1 \2/p' | sed -n '$p')" || medida=""
[[ "$medida" =~ ^[1-9][0-9]*\ [1-9][0-9]*$ ]] || falla "Android no dice cuánto mide la pantalla."
read -r ANCHO ALTO <<< "$medida"
apaga_teclados
espera_calma
quita_la_camara
VECES=0
caso_d
di "Caso D: bien."
