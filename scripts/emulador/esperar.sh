#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), the probe, second half: the emulator of scripts/emulador/arrancar.sh finishes starting
# within a limit (EMULADOR_ARRANQUE seconds, 600 by default), `adb root` works, and the device is left ready: awake,
# unlocked, with no animations, no «app isn't responding» dialogs (the app drops taps under another window) and no
# network nor Bluetooth (whose service may crash on its own in an emulator).
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"

propiedad() { ADB_TOPE=15 adb_ shell getprop "$1" 2> /dev/null | tr -d '\r' || true; }
tope="${EMULADOR_ARRANQUE:-600}"
inicio=$SECONDS
until [ "$(propiedad sys.boot_completed)" = 1 ]; do
    if ! kill -0 "$(cat "$trabajo/emulador.pid")" 2> /dev/null; then
        falla "El emulador se ha cerrado al arrancar: $(tail -n 5 "$trabajo/emulador.txt" | tr '\n' ' ')"
    fi
    [ $((SECONDS - inicio)) -lt "$tope" ] || falla "El emulador no ha arrancado en $tope s: $(tail -n 5 "$trabajo/emulador.txt" | tr '\n' ' ')"
    sleep 3
done
di "El emulador arranca: Android $(propiedad ro.build.version.release) (API $(propiedad ro.build.version.sdk)), $(propiedad ro.product.cpu.abi), $(propiedad ro.build.type), en $((SECONDS - inicio)) s."

adb_ root > /dev/null 2>&1 || true
uid=""
for _ in $(seq 1 20); do
    uid="$(ADB_TOPE=15 adb_ shell id -u 2> /dev/null | tr -d '\r' || true)"
    if [ "$uid" = 0 ]; then break; fi
    sleep 2
done
[ "$uid" = 0 ] || falla "«adb root» no funciona en esta imagen (uid ${uid:-desconocido})."
di "«adb root» funciona (uid 0)."
pagina="$(adb_ shell getconf PAGE_SIZE 2> /dev/null | tr -d '\r')" || pagina=""
# Android 9 has no getconf: there, what the kernel says of the shell's own memory.
if [ -z "$pagina" ]; then
    kb="$(adb_ shell cat /proc/self/smaps 2> /dev/null | tr -d '\r' | awk '/^KernelPageSize:/ && !n++ { print $2 }')" || kb=""
    if [[ "$kb" =~ ^[0-9]+$ ]]; then pagina=$((kb * 1024)); fi
fi
[ "$pagina" = "$(cat "$trabajo/pagina")" ] || falla "La página de memoria del emulador es de $pagina bytes y tenía que ser de $(cat "$trabajo/pagina")."
di "Páginas de memoria de $pagina bytes."

listo=""
for _ in $(seq 1 60); do
    if [[ "$(adb_ shell pm path android 2> /dev/null || true)" == package:* ]]; then listo=1; break; fi
    sleep 2
done
[ -n "$listo" ] || falla "El gestor de paquetes del emulador no responde."
adb_ shell 'settings put global window_animation_scale 0
settings put global transition_animation_scale 0
settings put global animator_duration_scale 0
settings put global hide_error_dialogs 1
settings put secure immersive_mode_confirmations confirmed
svc power stayon true
svc wifi disable
svc data disable
svc bluetooth disable
input keyevent KEYCODE_WAKEUP
wm dismiss-keyguard' > /dev/null 2>&1 || falla "No se han podido poner los ajustes del emulador."
echo "Emulador listo."
