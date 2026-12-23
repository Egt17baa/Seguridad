#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.5 (RP-22): signs an APK that is already compiled and checked. It is the only thing that runs with the key.
#
#   ANDROID_HOME=… bash scripts/publicar/firmar.sh <unsigned.apk> <signed.apk>
#
# In the environment: CLAVE_BASE64 (the keystore in base64), CLAVE_ALMACEN (its password), CLAVE_ALIAS and CLAVE_ENTRADA (the
# password of the key). The arguments of apksigner have only the alias, which is not a secret by itself. Only v2, as everything published so far (DP-3): apksigner adds v3 by itself, so
# the others are turned off by name. With --alignment-preserved, what the signed APK has outside the signing zone is byte for
# byte the unsigned one: comprobar-firma.py asks for that. Exits 1, with no APK and without any of the values, if it cannot sign.
set -euo pipefail
umask 077
falla() { echo "firmar: $*" >&2; exit 1; }

[ $# -eq 2 ] || falla "uso: firmar.sh <sin-firmar.apk> <salida.apk>"
[ -f "$1" ] || falla "no existe $1"
for variable in CLAVE_BASE64 CLAVE_ALMACEN CLAVE_ALIAS CLAVE_ENTRADA; do
    [ -n "${!variable:-}" ] || falla "falta $variable"
done
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
version="$(sed -n 's/^buildTools=//p' "$raiz/sdk-versions.properties")"
apksigner="${ANDROID_HOME:?hace falta ANDROID_HOME}/build-tools/$version/apksigner"
[ -x "$apksigner" ] || falla "no está $apksigner (scripts/android-sdk.sh <carpeta> --solo build-tools)"

rm -f -- "$2"
# The workflow deletes clavero-firma.* again in its next step, whatever happens here.
carpeta="$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/clavero-firma.XXXXXX")"
trap 'rm -rf -- "$carpeta"' EXIT
# printf is of bash: the keystore is in the arguments of no process.
printf '%s' "$CLAVE_BASE64" | base64 --decode > "$carpeta/almacen" 2> /dev/null || falla "CLAVE_BASE64 no es un almacén en base64"
unset CLAVE_BASE64
export CLAVE_ALMACEN CLAVE_ENTRADA

# What apksigner says can quote the alias: only the kind of its errors is shown.
"$apksigner" sign --ks "$carpeta/almacen" --ks-pass env:CLAVE_ALMACEN --ks-key-alias "$CLAVE_ALIAS" --key-pass env:CLAVE_ENTRADA \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled false --v4-signing-enabled false \
    --alignment-preserved true --out "$carpeta/firmado.apk" "$1" > "$carpeta/registro" 2>&1 \
    || falla "apksigner no ha podido firmar ($({ grep -oE '[A-Za-z]+(Exception|Error)' "$carpeta/registro" || true; } | sort -u | paste -sd ' '))"
mv -- "$carpeta/firmado.apk" "$2"
chmod 644 "$2"
echo "firmar: $2, solo con v2"
