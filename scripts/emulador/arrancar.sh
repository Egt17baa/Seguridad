#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), the probe, first half: /dev/kvm is there and usable, and the emulator starts.
#
#   ANDROID_HOME=… RUNNER_TEMP=… bash scripts/emulador/arrancar.sh [4k|4k33|16k|google|google33|aosp|aosp33]
#
# Google's own tools only (sdkmanager, avdmanager, emulator). The image is AOSP's for automated tests (aosp_atd, userdebug):
# it allows `adb root`, which a Play image refuses, and starts with fewer services. API 36 is the app's targetSdk;
# with 4k33 (R34-4), the same image with Android 13, the app's minSdk.
# With 16k (R6-7 of director-1.6-cierre.md), Google's image with 16 KB pages, also userdebug.
# With google (task S of 3.0), Google's image with Gboard, TalkBack and the file picker, userdebug too; it is downloaded every
# time and kept nowhere (O-6 of the Abogado for part 0 bis). With google33 (R34-3), the same with
# Android 13, the lowest one of 3.0, for the one reduced run of task 0b.10. With aosp (task 3.6 of
# part 3), AOSP's whole image, userdebug too: the one with AOSP's own search, which copias-2x.sh needs; with aosp33,
# the same with Android 13. Then scripts/emulador/esperar.sh.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
case "${1:-4k}" in
    4k) IMAGEN="system-images;android-36;aosp_atd;x86_64"; pagina=4096 ;;
    4k33) IMAGEN="system-images;android-33;aosp_atd;x86_64"; pagina=4096 ;;
    16k) IMAGEN="system-images;android-36;google_apis_ps16k;x86_64"; pagina=16384 ;;
    google) IMAGEN="system-images;android-36;google_apis;x86_64"; pagina=4096 ;;
    google33) IMAGEN="system-images;android-33;google_apis;x86_64"; pagina=4096 ;;
    aosp) IMAGEN="system-images;android-36;default;x86_64"; pagina=4096 ;;
    aosp33) IMAGEN="system-images;android-33;default;x86_64"; pagina=4096 ;;
    *) falla "uso: arrancar.sh [4k|4k33|16k|google|google33|aosp|aosp33]" ;;
esac
# esperar.sh checks it: the 16 KB run would prove nothing on 4 KB pages.
echo "$pagina" > "$trabajo/pagina"

titulo "Sonda del emulador"
[ -e /dev/kvm ] || falla "No hay /dev/kvm en este runner: sin aceleración no se prueba nada."
if [ ! -r /dev/kvm ] || [ ! -w /dev/kvm ]; then
    # GitHub's documented rule: the runner's user is not in the kvm group.
    echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules > /dev/null
    sudo udevadm control --reload-rules
    sudo udevadm trigger --name-match=kvm
    for _ in 1 2 3 4 5 6 7 8 9 10; do if [ -w /dev/kvm ]; then break; fi; sleep 1; done
fi
[ -r /dev/kvm ] && [ -w /dev/kvm ] || falla "Hay /dev/kvm, pero sin permiso para usarlo."
di "/dev/kvm: está y se puede usar ($(nproc) procesadores, $(free -m | awk '/^Mem:/ { print $2 }') MB, $(df -m --output=avail "$trabajo" | tail -n 1 | tr -d ' ') MB libres en disco)."

export ANDROID_AVD_HOME="$trabajo/avd"
mkdir -p "$ANDROID_AVD_HOME"
bin="$SDK/cmdline-tools/latest/bin"
# `yes` ends with SIGPIPE: only sdkmanager's own result counts.
set +o pipefail
yes 2> /dev/null | "$bin/sdkmanager" "platform-tools" "emulator" "$IMAGEN" > "$trabajo/sdk.txt" 2>&1 \
    || falla "sdkmanager no ha instalado el emulador o la imagen: $(tail -n 3 "$trabajo/sdk.txt" | tr '\n' ' ')"
set -o pipefail
version() { sed -n 's/^Pkg.Revision *= *//p' "$1/source.properties"; }
di "Emulador $(version "$SDK/emulator"), imagen $IMAGEN r$(version "$SDK/${IMAGEN//;//}"), adb $(version "$SDK/platform-tools")."
"$SDK/emulator/emulator" -accel-check > "$trabajo/accel.txt" 2>&1 || falla "El emulador no acepta KVM: $(tail -n 2 "$trabajo/accel.txt" | tr '\n' ' ')"

echo no | "$bin/avdmanager" create avd --force --name clavero --package "$IMAGEN" --device pixel_6 > "$trabajo/avd.txt" 2>&1 \
    || falla "avdmanager no ha creado el dispositivo: $(tail -n 3 "$trabajo/avd.txt" | tr '\n' ' ')"

# 10 GB by default, more than the runner may have free.
sed -i 's/^disk.dataPartition.size=.*/disk.dataPartition.size=4G/' "$ANDROID_AVD_HOME/clavero.avd/config.ini"

"$SDK/platform-tools/adb" start-server > /dev/null 2>&1
nohup "$SDK/emulator/emulator" -avd clavero -port 5554 -accel on -no-window -no-audio -no-boot-anim -no-snapshot \
    -no-metrics -gpu swiftshader_indirect -camera-back none -camera-front none -memory 4096 -cores 4 \
    > "$trabajo/emulador.txt" 2>&1 < /dev/null &
echo $! > "$trabajo/emulador.pid"
echo "Emulador lanzado."
