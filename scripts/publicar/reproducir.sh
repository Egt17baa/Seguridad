#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.6 (RP-25): the published source code gives the published APK.
#
#   ANDROID_HOME=… bash scripts/publicar/reproducir.sh <Clavero-X.Y.Z-source.tar.gz> <unsigned.apk> <new folder> [--otro-jdk]
#
# Unpacks the source archive in the folder, which must not exist and should have a path of another length, compiles from
# there with an empty CARGO_HOME, an empty GRADLE_USER_HOME and no build cache, and asks for the same bytes as <unsigned.apk>.
# If they differ, comparar-apk.py says what and where, also in the summary of the job, and <new folder>/Clavero-recompilado.apk
# stays to be looked at. It also asks for the three .so without any path of this machine, and proves both checks on something
# that must fail. The SDK, the NDK, rustup and cargo-ndk are the ones of
# whoever runs it. The JDK too, but it has to be the one of sdk-versions.properties in the source archive (scripts/jdk.sh
# installs it). With --otro-jdk it has to be another: it is for the gate of the tag (R72 of the director), which compares the
# APK of two JDKs of different origin. Either way it says which one compiled.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
falla() { echo "reproducir: $*" >&2; exit 1; }
otro=
[ $# -ne 4 ] || [ "$4" != --otro-jdk ] || { otro=1; set -- "$1" "$2" "$3"; }
[ $# -eq 3 ] || falla "uso: reproducir.sh <fuentes.tar.gz> <sin-firmar.apk> <carpeta nueva> [--otro-jdk]"
fuentes="$(realpath -e -- "$1")" && sin="$(realpath -e -- "$2")" || falla "no existe $1 o $2"
[ ! -e "$3" ] || falla "ya existe $3"
mkdir -p "$3"
carpeta="$(cd "$3" && pwd)"

mkdir "$carpeta/codigo" "$carpeta/cargo" "$carpeta/gradle"
tar -xzf "$fuentes" -C "$carpeta/codigo" --strip-components=1
export CARGO_HOME="$carpeta/cargo" GRADLE_USER_HOME="$carpeta/gradle"
cd "$carpeta/codigo"
resumen="${GITHUB_STEP_SUMMARY:-/dev/null}"

# The java that gradlew takes, asked itself. Only the one of Adoptium has this java.vendor.version.
fijado="$(sed -n 's/^jdkVersion=//p' sdk-versions.properties)"
[[ "$fijado" =~ ^[0-9.]+[+][0-9]+$ ]] || falla "el archivo de fuentes no dice con qué JDK se compila (jdkVersion en sdk-versions.properties)"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
ajustes="$("$java" -XshowSettings:properties -version 2>&1)" || falla "no se puede ejecutar $java"
dice() { sed -n "s/^ *$1 = //p" <<< "$ajustes"; }
jdk="$(dice java.vendor) $(dice java.runtime.version)"
if [ "$(dice java.vendor.version)" = "Temurin-$fijado" ]; then
    [ -z "$otro" ] || falla "--otro-jdk pide un JDK distinto del fijado, y este es el fijado ($jdk)"
elif [ -z "$otro" ]; then
    falla "el JDK es $jdk, y el fijado es Temurin $fijado: lo instala scripts/jdk.sh. Para compilar adrede con otro, --otro-jdk al final"
else
    jdk="$jdk, pedido con --otro-jdk (el fijado es Temurin $fijado)"
fi
echo "reproducir: se compila con el JDK $jdk."
echo "JDK: $jdk" >> "$resumen"
# Only a failed download is tried again; the compilation, never.
bash scripts/gradle-complementos.sh
./gradlew :app:assembleRelease --no-daemon --no-build-cache
cp app/build/outputs/apk/release/app-release-unsigned.apk "$carpeta/Clavero-recompilado.apk"

codigo=0
python3 -I "$raiz/scripts/publicar/comparar-apk.py" "$sin" "$carpeta/Clavero-recompilado.apk" | tee "$carpeta/comparacion.txt" || codigo=1
{
    echo "### Desde el archivo de fuentes, en otra carpeta"
    echo
    echo '```'
    cat "$carpeta/comparacion.txt"
    echo '```'
} >> "$resumen"
python3 -I "$raiz/scripts/publicar/comparar-apk.py" --control "$sin" || falla "comparar-apk.py no ve lo que tiene que ver"

mkdir "$carpeta/so"
unzip -q "$carpeta/Clavero-recompilado.apk" 'lib/*/libclavero_nucleo.so' -d "$carpeta/so"
for abi in arm64-v8a armeabi-v7a x86_64; do
    bash "$raiz/scripts/nucleo/comprobar-so.sh" "$carpeta/so/lib/$abi/libclavero_nucleo.so" || codigo=1
done
# Without --remap-path-prefix the paths of the crates get in, and the check has to say so.
(
    cd nucleo
    CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
        cargo ndk --platform 33 -t arm64-v8a -o "$carpeta/con-rutas" build --release --locked --target-dir "$carpeta/target-con-rutas"
)
if salida="$(bash "$raiz/scripts/nucleo/comprobar-so.sh" "$carpeta/con-rutas/arm64-v8a/libclavero_nucleo.so" 2>&1)" \
    || ! grep -qF "carries the path of CARGO_HOME" <<< "$salida"; then
    falla "comprobar-so.sh no rechaza una .so con las rutas de esta máquina: $salida"
fi
echo "reproducir: comprobar-so.sh rechaza una .so con las rutas de esta máquina, como debe."
[ "$codigo" -eq 0 ] || falla "el archivo de fuentes no da el mismo APK con el JDK $jdk (arriba, qué cambia y dónde)"
echo "reproducir: el archivo de fuentes da el mismo APK con el JDK $jdk."
