#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), FA0-08: the release APK (R8, public test key) starts on Android, its core loads and
# the core's self-test passes:
#
#   bash scripts/emulador/fa0-08.sh Clavero.apk
#
# SeguridadApp.nucleoListo is true only if the .so loads and autoprueba() passes; otherwise MainActivity shows a single
# text (NUCLEO_NO_CARGA, NUCLEO_ABI or NUCLEO_AUTOPRUEBA) and nothing else. So the first screen is the answer. First the control: the same APK
# without its x86_64 core must show that text, or not seeing it would prove nothing; and, as it has no guard, SIGABRT must
# leave a report that the three detectors of comun.sh see. Then the real one: «Antes de empezar»,
# «Crea tu bóveda», the core's code in the process's memory, and no crash. Last, the core's guard in the release APK (R6-4
# of director-1.6-cierre.md): SIGABRT sent as root closes it with the guard's mark and no report, and it opens again.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: fa0-08.sh <apk de release>}"
paquete="io.github.egt17baa.clavero"
textos="app/src/main/java/app/seguridad/nucleo/NucleoTexts.kt"
no_carga="$(texto_de NUCLEO_NO_CARGA "$textos")"
sin_abi="$(texto_de NUCLEO_ABI "$textos")"
autoprueba="$(texto_de NUCLEO_AUTOPRUEBA "$textos")"
primera="Antes de empezar"

titulo "FA0-08: el APK de release arranca con su núcleo"
comprobar_apk "$apk" "$paquete"
# R8 leaves its marker in the dex: «~~R8{…"compilation-mode":"release"…}».
unzip -p "$apk" 'classes*.dex' > "$trabajo/dex"
grep -a -q '~~R8{[^}]*"compilation-mode":"release"' "$trabajo/dex" || falla "El APK no está pasado por R8 en modo release."
rm -f "$trabajo/dex"

abre() { adb_ shell am start -W -n "$paquete/app.seguridad.MainActivity" > /dev/null 2>&1 || falla "Android no abre Clavero."; }

# movido <x y> <x y>: how much a text has moved between two readings of the screen. For information only (R67).
movido() { if [[ "$1 $2" =~ ^(-?[0-9]+)\ (-?[0-9]+)\ (-?[0-9]+)\ (-?[0-9]+)$ ]]; then echo "$((BASH_REMATCH[3] - BASH_REMATCH[1])) px a lo ancho y $((BASH_REMATCH[4] - BASH_REMATCH[2])) a lo alto"; else echo "no se sabe"; fi; }

sin="$trabajo/sin-nucleo.apk"
cp "$apk" "$trabajo/sin.zip"
zip -q -d "$trabajo/sin.zip" lib/x86_64/libclavero_nucleo.so
"$(herramienta zipalign)" -f -P 16 4 "$trabajo/sin.zip" "$sin"
"$(herramienta apksigner)" sign --ks "$raiz/app/debug.keystore" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android "$sin"
instala "$sin" "$paquete"
abre
espera_texto "$no_carga" || falla "Control: sin el núcleo x86_64 no sale la pantalla de fallo del núcleo, así que no verla no probaría nada."
if se_ve "$primera"; then falla "Control: sin el núcleo sale la primera pantalla de Clavero."; fi
di "Control: el mismo APK sin su núcleo enseña la pantalla de fallo del núcleo."
# Task P.2 (RB-4): the same screen with the light and the dark theme; its colours are Material's (NucleoAbiSourceTest).
for modo in no yes; do
    adb_ shell cmd uimode night "$modo" > /dev/null
    [ "$(adb_ shell cmd uimode night | tr -d '\r')" = "Night mode: $modo" ] || falla "Control: Android no cambia de tema (night $modo)."
    adb_ shell am force-stop "$paquete"
    abre
    espera_texto "$no_carga" || falla "Control: la pantalla de fallo del núcleo no sale con el tema night $modo."
done
di "Control: esa pantalla sale con el tema claro y con el oscuro."
pid="$(pid_de "$paquete")"
[[ "$pid" =~ ^[0-9]+$ ]] || falla "Control: Clavero sin su núcleo no tiene un proceso."
adb_ shell 'rm -f /data/tombstones/*'
dropbox="$(en_dropbox)"
adb_ shell kill -ABRT "$pid"
detectores_ven "Control" "$paquete" "$pid" "$dropbox"
di "Control: SIGABRT sin la guarda deja un informe; lo ven los tres detectores (tombstones, registro y DropBox)."
# Android copies each tombstone to DropBox twice (text and protobuf): both must be there before counting again.
sleep 10
rm -f "$sin" "$trabajo/sin.zip"

instala "$apk" "$paquete"
adb_ shell 'rm -f /data/tombstones/*'
abre
fin=$((SECONDS + ESPERA))
while :; do
    if pantalla; then
        if se_ve "$autoprueba"; then falla "Clavero enseña que la autoprueba del núcleo ha fallado."; fi
        if se_ve "$no_carga" || se_ve "$sin_abi"; then falla "Clavero enseña la pantalla de fallo del núcleo: no carga."; fi
        if se_ve "$primera"; then break; fi
    fi
    [ "$SECONDS" -lt "$fin" ] || falla "No sale «$primera» en $ESPERA s."
    sleep 1
done
estaba="$(py centro "$trabajo/ui.xml" "$primera")" || estaba=""
pid="$(pid_de "$paquete")"
[[ "$pid" =~ ^[0-9]+$ ]] || falla "Clavero no tiene un proceso."
di "Clavero arranca y enseña «$primera»: el núcleo carga y su autoprueba pasa."
adb_ exec-out cat "/proc/$pid/maps" > "$trabajo/maps"
mapeado="$(py mapeado "$apk" x86_64 < "$trabajo/maps")" || falla "El código del núcleo no está en la memoria de Clavero."
di "$mapeado"
rm -f "$trabajo/maps"

# One step further, to the screen that uses the store: the notice's button may be below the fold.
aceptado=""
for n in 1 2 3 4 5 6; do
    if pantalla; then
        if toca "Entendido"; then aceptado=1; fi
        if [ "$n" = 1 ]; then di "Lo que se ha movido «$primera» entre las dos primeras lecturas: $(movido "$estaba" "$(py centro "$trabajo/ui.xml" "$primera" || true)")."; fi
        if [ -n "$aceptado" ]; then break; fi
    fi
    adb_ shell input swipe 500 1500 500 600 300
done
[ -n "$aceptado" ] || falla "No se encuentra el botón «Entendido»."
# A new install shows the short guide next.
saltar="$(texto_de GUIDE_SKIP app/src/main/java/app/seguridad/settings/Guide.kt)"
espera_texto "$saltar" || falla "No sale la guía corta tras aceptar el aviso."
toca "$saltar"
espera_texto "Crea tu bóveda" || falla "No sale «Crea tu bóveda» tras saltar la guía."
sleep 5
[ "$(pid_de "$paquete")" = "$pid" ] || falla "Clavero se ha cerrado después de arrancar."
# Only Clavero's: a service of the emulator may crash on its own.
suyos="$(tombstones_de "$paquete")"
[ "$suyos" = 0 ] || falla "Android guarda un cierre nativo de Clavero."
di "Clavero llega a «Crea tu bóveda» y sigue abierto, sin ningún cierre."

adb_ shell 'rm -f /data/tombstones/*'
dropbox="$(en_dropbox)"
adb_ shell kill -ABRT "$pid"
sin_informe "Clavero, con SIGABRT" "$paquete" "$pid" 6 "$dropbox"
abre
espera_texto "Crea tu bóveda" || falla "Clavero no vuelve a abrir después del cierre."
nuevo="$(pid_de "$paquete")"
sleep 10
[[ "$nuevo" =~ ^[0-9]+$ ]] && [ "$(pid_de "$paquete")" = "$nuevo" ] || falla "Clavero no sigue abierto después del cierre."
di "Clavero vuelve a abrir después del cierre y sigue abierto."
adb_ uninstall "$paquete" > /dev/null
