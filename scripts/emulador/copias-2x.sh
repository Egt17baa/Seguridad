#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.6, step 2 (R28-5, point 3): one real copy of each published 2.x, made by its own APK as downloaded from Releases,
# with invented data. It is run by hand, in an emulator; no job of the CI does it. The copies kept in app/src/test/resources/seguridad, which
# CopiasReales2xTest reads, were made with it. What the oracle of the JVM's tests cannot see is R8 and Android writing them.
#
#   ANDROID_HOME=… RUNNER_TEMP=… bash scripts/emulador/copias-2x.sh <2.0.0|2.1.0|2.1.1|2.1.2> <folder> [rota]
#
# With «rota», only on Android 13: the note has three files and the copy has to come out broken, as the 2.x wrote it there (R81).
#
# The steps are the ones of case D: its functions are subida.sh's own, read from it. The vault has a contact and an identity (R42-1), a note
# with a file, a login whose password was changed (its history), a wifi, a note in the trash and a 2FA, which goes last: its code changes every second and that screen cannot
# be read any more, so «Ajustes» is touched where it was.
#
# The image has to be AOSP's whole one (`arrancar.sh aosp`): com.android.quicksearchbox is where the card is copied from.
set -euo pipefail
version="${1:?uso: copias-2x.sh <2.0.0|2.1.0|2.1.1|2.1.2> <carpeta>}"
destino="${2:?falta la carpeta}"
rota="${3:-}"
[[ "$rota" =~ ^(rota)?$ ]] || { echo "Lo tercero solo puede ser «rota»." >&2; exit 2; }
# Each release's own: SHA-256 (its .sha256 too), versionCode and commit of its tag.
case "$version" in
    2.0.0) suma=c0850444b82ef434794fbd704ce08c760400a270fb85bf3e8dafea8d3c6798f2 codigo=130 commit=10dbdb79723b1c8a82a4953503c3e666d0a644f4 ;;
    2.1.0) suma=0c436dc73a574d2c361f57117031bb3c67e88bdc3e6114221175d6efafd174b5 codigo=135 commit=a29d88c3f258fb98597b2b4fe63bb1f9c5a17419 ;;
    2.1.1) suma=e9764371fcc5a91768d3a3870bacb2f94ad1a169cfb386bec9ca837274a11ff0 codigo=139 commit=0a0862910529abfd3a4dabc3e40c88abc9f51f92 ;;
    2.1.2) suma=3ab35808454d3525c44506e1070a241080b5774408be4bed333b33942fe3dd4c codigo=143 commit=9a994b07262e31f128fe89b81099019e16964451 ;;
    *) echo "No hay ninguna 2.x publicada que sea la $version." >&2; exit 2 ;;
esac
aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/emulador/comun.sh
source "$aqui/comun.sh"
# Everything of subida.sh but its last part, which runs the case; and its 143, which is the versionCode of the 2.1.2.
partes="$(sed -e '/^titulo "De la 2.1.2 publicada a la 3.0"$/,$d' -e '/^source /d' -e "s/ = 143 \]/ = $codigo ]/" -e "s/no la 143/no la $codigo/" "$aqui/subida.sh")"
grep -q '^caso_d() {$' <<< "$partes" || falla "subida.sh ya no se puede leer por partes."
set -- "$trabajo/publicado.apk" /ninguno
eval "$partes"
# di_donde: a command that fails by itself ends this without a word (set -e), and the time limit of the CI too: the step is said always.
di_donde() {
    local codigo_de_salida=$?
    if [ "$codigo_de_salida" != 0 ]; then echo "Copia de la $version${rota:+, rota}: termina con el código $codigo_de_salida, en el paso «$PASO»." >&2; fi
    borra
}
trap di_donde EXIT

titulo "Una copia hecha por la $version publicada"
PASO="comprobar el APK publicado"
[ -d "$destino" ] || falla "No está la carpeta $destino."
curl -q --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --retry 3 --max-time 300 -o "$publicado" \
    "https://github.com/Egt17baa/Seguridad/releases/download/v$version/Clavero-v$version.apk" || falla "No se ha podido descargar el APK de la $version."
echo "$suma  $publicado" | sha256sum --check --status || falla "El APK no tiene la suma de la $version publicada."
huella="$("$(herramienta apksigner)" verify --print-certs "$publicado" | awk '/certificate SHA-256 digest:/ { print toupper($NF) }')"
[ "$huella" = 746398EA37065CF0F3B2ACA223FB8CDB79167CB4C53B8D21EFE3C0711793DF9E ] || falla "El APK no está firmado con la clave de subida de entonces."
ficha="$("$(herramienta aapt2)" dump badging "$publicado")"
grep -q "^package: name='$antigua' versionCode='$codigo' versionName='$version' " <<< "$ficha" || falla "El APK no es Clavero $version."
grep -Eq "^ *revision: \"$commit\"\$" <<< "$(unzip -p "$publicado" META-INF/version-control-info.textproto)" || falla "El APK no sale del commit de la v$version."
di "Publicado: suma, huella de subida de entonces, versionCode $codigo y commit de la v$version."

PASO="mirar la imagen de Android"
buscador=com.android.quicksearchbox
esta_en_la_imagen="$(adb_ shell pm path "$buscador" 2> /dev/null | tr -d '\r')" || esta_en_la_imagen=""
[[ "$esta_en_la_imagen" == package:* ]] || falla "Esta imagen no tiene el buscador de AOSP, de donde se copia la tarjeta: hace falta la de «arrancar.sh aosp»."
selector="$(paquete_del_selector)" || falla "No se encuentra el selector de archivos de Android."
medida="$(adb_ shell wm size | tr -d '\r' | sed -n 's/^.* size: \([0-9]*\)x\([0-9]*\)$/\1 \2/p' | sed -n '$p')"
[[ "$medida" =~ ^[1-9][0-9]*\ [1-9][0-9]*$ ]] || falla "Android no dice cuánto mide la pantalla."
read -r ANCHO ALTO <<< "$medida"
apaga_teclados
CASO="Copia de la $version"
espera_calma
quita_la_camara
papelera="$(texto_de MOVE_TO_TRASH app/src/main/java/app/seguridad/vault/TrashTexts.kt)"
# The card of «Ana», the invented contact of app/src/test/resources/formatos/boveda-v4-contactos.json.
TARJETA="SGK1:U0cCAQG36RBCK22CwC_3IUSGL9TFXwig42Qufx_7lNGmNIXZnipQyhIIRelor1kUiT_3jUgRMv8nQpRSKPZ1Ax8KT08RMC42jSewRGqkqKmqClSHzoyVlPMphFSrEIMDE5i6JE9sswbDLK0iZv2llTz7HLBXaxzBXMRSuHaSEcLCpNRZoa7KRZ44P4z6pmnruFT7AfY6vQ0Myx71UIqTPAerVCUycKjknGO5BiGiggL6y3JQfiWMNeEghu20B0rHHRlysygCPc-ydossW9rZTjqHdWXERbpqzQSAyYA1WEWZN5bqWAcoSIWzZghyPOlIdkwBq_HAADNByV1bG00VQxtgLeTmhWPCoOjRnyQZjvf5i1RFKoljRn0jYOi8fZmsXlKQwquIvcxsY59XM3PnlwfGbe_LXEksCmIJzPgAbjLyZZI2Aa7pHmaiPtEGayAMcAUkxAFxM2wnavpksgCgq1Z0B0S8FaHki2P6rCHLeVbTxFcJO_gZi5e1PFvXihMDd98WsOFCUZNpt332Roz5PuZKQvJqW8FxjHcLcdwxpZPifz2SWnJxxN5zXqaKRj5pjbULObdke1gyGo7xmNqgCdZDQwvqVagpQBWsLjrAyGUCoNLBhmp0JGZ7iuukLq_6bmOmu-IbIWUXmVaggmO0FDa7HXYaETosV4HGctSDeQzqL40yvPoZFSxVyN3VfgVUz1IgJfEMlFWpCd7FQloDYMX5Z_wDmk2qxEpFiMW4lXxQsyTDTaE6exIMiDrSUWZWMfqZUZBUn5XMfP0cjJTWRDQmNR3YXy4TQlicUaHKCn9Uy-R1b6MEy3o6ZxYzFfVrNvpSl-cTlr-AnXIxm8IVntiQI8klDm-mYLiVoJBSkqBwVPYcRNUnVoi3atViPfHJg6AFpewBPNIpIc3XjY0MYXiXFVGic8Q5mkfSg8sbclhLDJtDMOwBXP_DjoSGNV0ixpP0FN_3iRE2BvgXh7jVbLikBNwcbI_Vg9m7TCLcuCH6fnRjaycJkNA1nYglsvAUMpDJzl1VK-IwMqdXRVFmPMRKu4yEMSi0jF4Wb0cxHrGZjyHjpH53ZdkpW3gol5akgJcMO6dFOGarBz5Yr_gDY4q4ybxlcWZyfdXExNgFLXAaN2snXQxkcvOqVjjWTpwaCmhkEjL4zIysOxC1otwaGU4HKC4pVHVBY0yGS7t1QODQiihCX_BTlTTajqsmoNlFjkQbDoCSS29pWHZWBZKZubCgBjXArYfIV2WWJ-dcVYr8GQS4H-tIPp7ZXuYlsdVaQFCRphbbcaD3fdX0Z335xZvRwBsqNHeTTGokKdr3tm7AMzLVvqfof1o8U3exYCwgJ6z0bZdXF_9xPvGIfyOzGHzqsm9FuHiUegElxziLOZ-Sm8gpHGjEHjlzSL-JnoM4cVTQT5hIIvDsRQSsMEU1B8vyNpT2ba7oRXToxE3Fk6L4Kah2sYSnJz65gAmWQTGXDYA3YKKrBb-LxQrmSI9xT8Lxkw-VgDoRTvV3yIsjoXESYvoTQb-RZ6p0xAk0FS2qOnICSbRpj1lClEPbbBd6IOQKSW6QZoCGR1_pGtvhX4H6bJoqVkbxF8cKyWl0lwWMoGsAoi1KWFRTife2dJNWlIE7QeacZnu-a-VlZLouyHy2f2TobEIk-OzTwic3AzH9YglGcAMDQW5hpH8MF6-IlEprVxeIGoaXDoX-C54YqNrbvXlq5WhzuD6LpGVcAkOEd8tHfq3fo92ipws1HyBp2LleQE8GaztzAA"

# copia_la_tarjeta: to the clipboard, from Android's own search, which opens with the text given: typing 1 767 characters in Clavero is so
# slow that the vault locks. Android 13 clears the clipboard after an hour.
# en_el_buscador <abrir|cortar|pegar>: does it and waits until the search has what it should: the card, nothing and the card. A key that
# another window took is lost: it is done again, twice at most. All three can be repeated: pasting goes over everything.
en_el_buscador() {
    local hay debe=1 tecla inicio buenas=0
    if [ "$1" = cortar ]; then debe=0; fi
    for _ in 1 2 3; do
        case "$1" in
            abrir) adb_ shell am start -W -a android.search.action.GLOBAL_SEARCH --es query "$TARJETA" > /dev/null 2>&1 || aqui_falla "Android no abre su buscador" ;;
            *)
                for tecla in KEYCODE_A "$([ "$1" = cortar ] && echo KEYCODE_X || echo KEYCODE_V)"; do
                    adb_ shell input keycombination KEYCODE_CTRL_LEFT "$tecla" > /dev/null 2>&1 || aqui_falla "Android no admite copiar"
                done ;;
        esac
        inicio=$SECONDS
        while [ $((SECONDS - inicio)) -lt $((ESPERA / 3)) ]; do
            sleep "$((ESPERA / 30))"
            # The field being empty is believed only if it is the search that was read.
            if pantalla_sin_avisos && grep -qF "package=\"$buscador\"" "$trabajo/ui.xml"; then
                buenas=$((buenas + 1))
                hay="$(grep -cF "\"$TARJETA\"" "$trabajo/ui.xml" || true)"
                if [ "$hay" = "$debe" ]; then return 0; fi
            fi
        done
    done
    aqui_falla "el buscador no tiene lo que se esperaba al $1 la tarjeta ($buenas lecturas suyas)"
}

copia_la_tarjeta() {
    local que
    PASO="copiar la tarjeta del contacto"
    # What is seen after cutting and pasting is what the clipboard has.
    for que in abrir cortar pegar; do en_el_buscador "$que"; done
    adb_ shell am force-stop "$buscador" > /dev/null 2>&1 || aqui_falla "Android no cierra su buscador"
}

# contacto_e_identidad: «Añadir contacto» has no name for uiautomator either.
contacto_e_identidad() {
    PASO="guardar el contacto"
    pulsa "$paquete" "Contactos" nodo "$paquete" "Abrir lo recibido"
    espera_ver activo sin_nombre "$paquete"
    toca_ahi
    espera_ver cualquiera nodo "$paquete" "Pegar tarjeta"
    pulsa "$paquete" "Pegar tarjeta" empieza "$paquete" "Huella de la tarjeta"
    baja_hasta campo "$paquete" "Nombre del contacto"
    if [ "$DATO" = 0 ]; then escribe "Nombre del contacto" "Prueba-contacto"; fi
    baja_hasta nodo "$paquete" "Guardar contacto"
    pulsa "$paquete" "Guardar contacto" nodo "$paquete" "Mi identidad"
    PASO="crear la identidad"
    pulsa "$paquete" "Mi identidad" campo "$paquete" "Tu nombre en la tarjeta (opcional)"
    escribe "Tu nombre en la tarjeta (opcional)" "Usuaria-inventada"
    baja_hasta nodo "$paquete" "Crear mi identidad"
    pulsa "$paquete" "Crear mi identidad" empieza "$paquete" "Tu huella"
    pulsa "$paquete" "Atrás" nodo "$paquete" "Abrir lo recibido"
    pulsa "$paquete" "Bóveda" nodo "$paquete" "$UNA"
}

# otra_entrada <kind> <name> [<field> <text>]...: one more, with «Añadir», which has no name: it is the last button without one.
otra_entrada() {
    local clase="$1" nombre="$2"
    shift 2
    PASO="guardar la entrada «$nombre»"
    espera_ver activo sin_nombre "$paquete"
    toca_ahi
    espera_ver cualquiera nodo "$paquete" "$que_guardar"
    baja_hasta nodo "$paquete" "$clase"
    pulsa "$paquete" "$clase" nodo "$paquete" "Nueva entrada"
    escribe "Nombre (p. ej. «Correo» o «Cartera»)" "$nombre"
    while [ $# -gt 0 ]; do
        baja_hasta campo "$paquete" "$1"
        escribe "$1" "$2"
        shift 2
    done
    baja_hasta nodo "$paquete" "Guardar"
}

desde_cero
# Again: by now Android has finished starting.
apaga_teclados
copia_la_tarjeta
primera_vez
PASO="crear la bóveda"
elige_maestra "$MAESTRA" "Crear bóveda"
crea_entrada "Nota" "$UNA" "Nota" "$TEXTO"
adjunta
if [ -n "$rota" ]; then
    [ "$(adb_ shell getprop ro.build.version.release | tr -d '\r')" = 13 ] || aqui_falla "solo Android 13 estropea las copias"
    # Each one different: which of the three breaks is known by its bytes.
    for n in 2 3; do
        ADJUNTO="Adjunto-inventado-$n.txt"
        seq "$((n * 10000))" "$((n * 10000 + 900))" > "$original"
        adb_ push "$original" "/sdcard/Download/$ADJUNTO" > /dev/null 2>&1 || aqui_falla "no se puede dejar en Descargas el archivo que se adjunta"
        adjunta
    done
fi
contacto_e_identidad

otra_entrada "Acceso" "$DOS" "Usuario o correo" "usuaria-inventada" "Contraseña" "$CLAVE"
pulsa "$paquete" "Guardar" nodo "$paquete" "$DOS"
PASO="cambiar la contraseña del acceso"
pulsa "$paquete" "$DOS" nodo "$paquete" "Atrás"
baja_hasta nodo "$paquete" "Editar"
pulsa "$paquete" "Editar" campo "$paquete" "Usuario o correo"
baja_hasta campo "$paquete" "Contraseña"
espera_ver cualquiera campo "$paquete" "Contraseña"
toca_ahi
sleep 1
printf -v borrar 'KEYCODE_DEL %.0s' {1..40}
adb_ shell "input keyevent KEYCODE_MOVE_END && input keyevent $borrar" > /dev/null 2>&1 || aqui_falla "Android no admite borrar"
espera_ver cualquiera campo "$paquete" "Contraseña"
[ "$DATO" = 0 ] || aqui_falla "el campo de la contraseña no se ha vaciado"
escribe "Contraseña" "$CLAVE-2"
baja_hasta nodo "$paquete" "Guardar"
pulsa "$paquete" "Guardar" nodo "$paquete" "Editar"
pulsa "$paquete" "Atrás" nodo "$paquete" "Bloquear"

otra_entrada "Red WiFi" "Prueba-wifi" "Nombre de la red" "Red-inventada" "Contraseña" "Clave-inventada-4471"
pulsa "$paquete" "Guardar" nodo "$paquete" "Prueba-wifi"

otra_entrada "Nota" "$TRES" "Nota" "$TEXTO_TRES"
pulsa "$paquete" "Guardar" nodo "$paquete" "$TRES"
PASO="mandar la nota a la papelera"
pulsa "$paquete" "$TRES" nodo "$paquete" "Atrás"
baja_hasta nodo "$paquete" "$papelera"
pulsa "$paquete" "$papelera" empieza "$paquete" "¿Mover «$TRES»"
pulsa "$paquete" "$papelera" nodo "$paquete" "Bloquear"
if mira nodo "$paquete" "$TRES"; then aqui_falla "la nota sigue en la lista"; fi

PASO="apuntar dónde está «Ajustes»"
espera_ver activo nodo "$paquete" "Ajustes"
donde_ajustes="$X $Y"
# The public example secret of the format's documentation.
otra_entrada "Código 2FA" "Prueba-codigo" "Servicio" "Ejemplo" "Cuenta" "usuaria-inventada" "Clave secreta (Base32)" "JBSWY3DPEHPK3PXP"
espera_ver activo nodo "$paquete" "Guardar"
toca_ahi
sleep "$((ESPERA / 10))"
read -r X Y <<< "$donde_ajustes"
toca_ahi
PASO="exportar la bóveda"
espera_ver cualquiera nodo "$paquete" "$ajustes_arriba"
baja_hasta nodo "$paquete" "$exportar"
pulsa "$paquete" "$exportar" nodo "$selector" "${guardar[@]}"
guarda_como "$COPIA_UNA"
PASO="traer la copia"
adb_ shell am force-stop "$antigua" > /dev/null 2>&1 || aqui_falla "Android no cierra Clavero"
trae "/data/data/$antigua/files/vault/vault.bin" "$boveda_una"
nombre="apk-$version.sgbak"
if [ -z "$rota" ]; then
    copia_igual "$COPIA_UNA" "$boveda_una"
else
    nombre="apk-$version-android13.sgbak"
    espera_archivo "$COPIA_UNA"
    trae "$RUTA" "$copia"
    lectura=0
    sale="$(sub copia "$copia" "$boveda_una" 2>&1)" || lectura=$?
    [ "$lectura" != 0 ] || aqui_falla "la copia ha salido entera: $sale"
    # 3: something in the copy cannot be read. Which, CopiasReales2xTest says of the one that is kept.
    [ "$lectura" = 3 ] || aqui_falla "la copia no está dañada como se esperaba (código $lectura): $sale"
fi
mv "$copia" "$destino/$nombre"
(cd "$destino" && sha256sum "$nombre" > "$nombre.sha256")
# The copy is made already: what is left in the emulator does not matter.
adb_ uninstall "$antigua" > /dev/null 2>&1 || true
di "$nombre: $(stat -c %s "$destino/$nombre") bytes, SHA-256 $(sha256sum < "$destino/$nombre" | cut -d ' ' -f 1). $(adb_ shell getprop ro.build.version.release | tr -d '\r' | sed 's/^/Android /')."
