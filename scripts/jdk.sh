#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# R72 and R74 of the director: installs the JDK pinned in sdk-versions.properties (Eclipse Temurin), for linux on x86_64 or
# aarch64, in a folder that must not exist, and prints JAVA_HOME=<folder>:
#
#   bash scripts/jdk.sh <new folder>
#
# In a job of Actions it also leaves JAVA_HOME, JAVA_HOME_21_X64 (or _ARM64) and the PATH for the next steps.
#
# One file, from the release of Adoptium in GitHub, and nothing of its API. Its SHA-256 is checked before it is unpacked: with
# another one it stops, and there is no other place to take it from. The sum accepts that file only; the signature of Adoptium
# would accept whatever they sign.
set -euo pipefail
falla() { echo "jdk: $*" >&2; exit 1; }
[ $# -eq 1 ] && [ -n "$1" ] || { echo "uso: jdk.sh <carpeta nueva>" >&2; exit 2; }
[ ! -e "$1" ] && [ ! -L "$1" ] || falla "ya existe $1."
props="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/sdk-versions.properties"

[ "$(uname -s)" = Linux ] || falla "solo hay JDK fijado para linux."
maquina="$(uname -m)"
case "$maquina" in
    x86_64) clave=jdkX64; archivo=x64; variable=JAVA_HOME_21_X64 ;;
    aarch64) clave=jdkArm64; archivo=aarch64; variable=JAVA_HOME_21_ARM64 ;;
    *) falla "no hay JDK fijado para $maquina." ;;
esac

# prop <key> <regex>: its value, which is there once and has that shape, or a failure (as in android-sdk.sh).
prop() {
    local v
    v="$(sed -n "s/^$1=//p" "$props")"
    [[ "$v" =~ ^$2$ ]] || falla "falta $1 en sdk-versions.properties, está repetido o no es válido."
    echo "$v"
}
version="$(prop jdkVersion '21([.][0-9]+)*[+][0-9]+')"
url="$(prop "${clave}Url" 'https://github[.]com/adoptium/temurin21-binaries/releases/download/[A-Za-z0-9._%/-]+[.]tar[.]gz')"
suma="$(prop "${clave}Sha256" '[0-9a-f]{64}')"
# The address says the same version and the machine of this one.
[ "$url" = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-${version/+/%2B}/OpenJDK21U-jdk_${archivo}_linux_hotspot_${version/+/_}.tar.gz" ] \
    || falla "${clave}Url no es la del JDK $version para $maquina."

mkdir -p "$(dirname "$1")"
dir="$(cd "$(dirname "$1")" && pwd -P)/$(basename "$1")"
# Beside it, so that the last step only renames.
tmp="$(mktemp -d "$(dirname "$dir")/.jdk.XXXXXX")"
trap 'rm -rf -- "$tmp"' EXIT
echo "jdk: se descarga $url" >&2
curl -fsSL --retry 3 --proto '=https' --tlsv1.2 -o "$tmp/jdk.tar.gz" "$url" || falla "no se puede descargar $url."
[ "$(sha256sum < "$tmp/jdk.tar.gz")" = "$suma  -" ] || falla "el SHA-256 de $url no es el de sdk-versions.properties: no se instala nada."
mkdir "$tmp/jdk"
tar -xzf "$tmp/jdk.tar.gz" -C "$tmp/jdk" --strip-components=1 --no-same-owner
for linea in "SEMANTIC_VERSION=\"$version\"" "OS_ARCH=\"$maquina\""; do
    grep -qxF "$linea" "$tmp/jdk/release" || falla "el archivo no es el JDK $version para $maquina."
done
[ -x "$tmp/jdk/bin/java" ] || falla "al JDK le falta bin/java."
mv -T -- "$tmp/jdk" "$dir"

if [ -n "${GITHUB_ENV:-}" ]; then printf '%s=%s\n' JAVA_HOME "$dir" "$variable" "$dir" >> "$GITHUB_ENV"; fi
if [ -n "${GITHUB_PATH:-}" ]; then echo "$dir/bin" >> "$GITHUB_PATH"; fi
echo "JAVA_HOME=$dir"
