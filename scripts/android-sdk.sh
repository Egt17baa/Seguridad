#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# Using the SDK means accepting its licence: https://developer.android.com/studio/terms. Nothing from it is republished here.
#
# 3.0, task P.3 (AD-11): installs the Android platform, the build-tools and the NDK pinned in sdk-versions.properties, for
# linux, and prints ANDROID_HOME=<directory>:
#
#   bash scripts/android-sdk.sh <directory> [--solo build-tools]
#
# No sdkmanager: the zips come from dl.google.com and the SHA-256 of each one is checked before it is unpacked. All of them
# are downloaded, checked and unpacked aside first and only then moved to their place: with one that fails, nothing is
# installed. Idempotent: what this script already installed with that sum is not downloaded again. The same version put there
# by anything else is replaced; other versions and the rest of the directory are not touched.
# From EgtKorin (commit 093ad8b6eb1f867de06cebe40409fb6b3ce385061f3e31aecc8863b0b66810d3), adapted.
set -euo pipefail

falla() { echo "android-sdk: $*" >&2; exit 1; }
uso() { echo "uso: android-sdk.sh <carpeta> [--solo build-tools]" >&2; exit 2; }

solo=""
case "$#" in
    1) ;;
    3) [ "$2" = --solo ] && [ "$3" = build-tools ] || uso; solo=1 ;;
    *) uso ;;
esac
[ -n "$1" ] || uso
props="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/sdk-versions.properties"

# prop <key> <regex>: its value, which is there once and has that shape, or a failure. Always in an assignment of its own:
# inside the arguments of a command, a failure would not stop the script.
prop() {
    local v
    v="$(sed -n "s/^$1=//p" "$props")"
    [[ "$v" =~ ^$2$ ]] || falla "falta $1 en sdk-versions.properties, está repetido o no es válido."
    echo "$v"
}
version='[A-Za-z0-9-]+([.][A-Za-z0-9-]+)*'
url='https://dl[.]google[.]com/android/repository/[A-Za-z0-9._-]+[.]zip'
suma='[0-9a-f]{64}'
platform="$(prop platformPackage "$version")"
platform_url="$(prop platformUrl "$url")"
platform_suma="$(prop platformSha256 "$suma")"
build_tools="$(prop buildTools "$version")"
build_tools_url="$(prop buildToolsUrl "$url")"
build_tools_suma="$(prop buildToolsSha256 "$suma")"
ndk="$(prop ndk "$version")"
ndk_url="$(prop ndkUrl "$url")"
ndk_suma="$(prop ndkSha256 "$suma")"

mkdir -p "$1"
dir="$(cd "$1" && pwd -P)"
# In the same directory, so that the last step only renames.
tmp="$(mktemp -d "$dir/.android-sdk.XXXXXX")"
trap 'rm -rf -- "$tmp"' EXIT

# de <directory> <key>: a value of the package's source.properties («key=value» or «key = value»).
de() {
    local v
    v="$(sed -n "s/^${2//./[.]}[[:space:]]*=[[:space:]]*//p" "$1/source.properties" | tr -d '\r')"
    [[ "$v" =~ ^[A-Za-z0-9.]+$ ]] || falla "el source.properties del zip no tiene un $2 válido."
    echo "$v"
}

# prepara <place in the SDK> <url> <sum>: the zip, checked and unpacked in $tmp/<place>; nothing if it is already installed.
listos=()
prepara() {
    local sitio="$1" zip="$tmp/zip" dentro
    if [ -f "$dir/$sitio/source.properties" ] && [ -f "$dir/$sitio/.sha256" ] && [ "$(cat "$dir/$sitio/.sha256")" = "$3" ]; then
        echo "android-sdk: $sitio ya está." >&2
        return 0
    fi
    echo "android-sdk: se descarga $2" >&2
    curl -fsSL --retry 3 --proto '=https' --tlsv1.2 -o "$zip" "$2" || falla "no se puede descargar $2."
    [ "$(sha256sum < "$zip")" = "$3  -" ] || falla "el SHA-256 de $2 no es el de sdk-versions.properties: no se instala nada."
    mkdir -p "$tmp/x" "$(dirname "$tmp/$sitio")"
    unzip -q "$zip" -d "$tmp/x"
    rm -f "$zip"
    # The zip has one directory, whatever its name.
    dentro="$(ls -A "$tmp/x")"
    [ -n "$dentro" ] && [ -f "$tmp/x/$dentro/source.properties" ] || falla "$2 no tiene la forma de un paquete del SDK."
    mv "$tmp/x/$dentro" "$tmp/$sitio"
    listos+=("$sitio")
    echo "$3" > "$tmp/$sitio/.sha256"
}

# es <place> <key> <value>: the zip is the version its place says.
es() {
    local v
    v="$(de "$tmp/$1" "$2")"
    [ "$v" = "$3" ] || falla "el zip de $1 es la versión $v."
}

# ficha <place> <revision> <name> <type-details>: the package.xml sdkmanager would write, without the text of the licence. AGP
# needs it to recognise a platform with a minor version (37.0); without it, it would try to download the platform itself.
ficha() {
    local rev="$2" partes i xml=""
    IFS=. read -ra partes <<< "$rev"
    local nombres=(major minor micro)
    for i in "${!partes[@]}"; do xml+="<${nombres[$i]}>${partes[$i]}</${nombres[$i]}>"; done
    cat > "$tmp/$1/package.xml" << XML
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<ns2:repository xmlns:ns2="http://schemas.android.com/repository/android/common/02" xmlns:ns5="http://schemas.android.com/repository/android/generic/02" xmlns:ns6="http://schemas.android.com/sdk/android/repo/repository2/04" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <localPackage path="${1//\//;}" obsolete="false">
    $4
    <revision>$xml</revision>
    <display-name>$3</display-name>
  </localPackage>
</ns2:repository>
XML
}
generico='<type-details xsi:type="ns5:genericDetailsType"/>'

prepara "build-tools/$build_tools" "$build_tools_url" "$build_tools_suma"
if [ -d "$tmp/build-tools/$build_tools" ]; then
    es "build-tools/$build_tools" Pkg.Revision "$build_tools"
    ficha "build-tools/$build_tools" "$build_tools" "Android SDK Build-Tools $build_tools" "$generico"
fi
if [ -z "$solo" ]; then
    prepara "platforms/$platform" "$platform_url" "$platform_suma"
    p="$tmp/platforms/$platform"
    if [ -d "$p" ]; then
        api="${platform#android-}"
        es "platforms/$platform" AndroidVersion.ApiLevel "$api"
        revision="$(de "$p" Pkg.Revision)"
        extension="$(de "$p" AndroidVersion.ExtensionLevel)"
        base="$(de "$p" AndroidVersion.IsBaseSdk)"
        layoutlib="$(de "$p" Layoutlib.Api)"
        ficha "platforms/$platform" "$revision" "Android SDK Platform $api" \
            "<type-details xsi:type=\"ns6:platformDetailsType\"><api-level>$api</api-level><codename></codename><extension-level>$extension</extension-level><base-extension>$base</base-extension><layoutlib api=\"$layoutlib\"/></type-details>"
    fi
    prepara "ndk/$ndk" "$ndk_url" "$ndk_suma"
    if [ -d "$tmp/ndk/$ndk" ]; then
        es "ndk/$ndk" Pkg.Revision "$ndk"
        [ -d "$tmp/ndk/$ndk/toolchains/llvm" ] || falla "al NDK le falta toolchains/llvm."
        ficha "ndk/$ndk" "$ndk" "NDK (Side by side) $ndk" "$generico"
    fi
fi

# Everything is checked: from here, only renames.
for sitio in ${listos[@]+"${listos[@]}"}; do
    mkdir -p "$dir/$(dirname "$sitio")"
    rm -rf -- "${dir:?}/$sitio"
    mv "$tmp/$sitio" "$dir/$sitio"
done
echo "ANDROID_HOME=$dir"
