#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P, task P.1 (R6-8): the 2.1.2 the update is tested from is the published one, not one compiled again.
#
#   ANDROID_HOME=… bash scripts/emulador/apk-2.1.2.sh <folder>
#
# Leaves publicado.apk (as downloaded) and clavero-2.1.2.apk (the same entries, signed with the public test key, so that the
# APK of build can update it: Android asks for the same key). Downloaded from the public release with no credential, and
# checked before anything uses it: the sum fixed here, the old upload key's certificate, versionCode 143 and the commit of v2.1.2.
set -euo pipefail
destino="${1:?uso: apk-2.1.2.sh <carpeta>}"
export RUNNER_TEMP="${RUNNER_TEMP:-$destino}"
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
URL="https://github.com/Egt17baa/Seguridad/releases/download/v2.1.2/Clavero-v2.1.2.apk"
SUMA="3ab35808454d3525c44506e1070a241080b5774408be4bed333b33942fe3dd4c"
# The certificate of the old upload key, the one of everything published up to the 2.1.2. It is not the one of build-apk.yml,
# which is the key of 3.0 onwards (decision of the owner, 23-12-2026): this one is a fact of the 2.1.2 and never changes.
HUELLA_ANTIGUA_DE_SUBIDA="746398EA37065CF0F3B2ACA223FB8CDB79167CB4C53B8D21EFE3C0711793DF9E"
COMMIT="9a994b07262e31f128fe89b81099019e16964451"
mkdir -p "$destino"
publicado="$destino/publicado.apk"
firmado="$destino/clavero-2.1.2.apk"
alterado="$destino/alterado.apk"
rm -f "$publicado" "$firmado" "$alterado"
sub() { python3 -I "$raiz/scripts/emulador/subida.py" "$@"; }

suma_bien() {
    echo "$SUMA  $1" | sha256sum --check --status
}
# The one certificate of an APK; more than one signer, or none, is a failure.
certificado() {
    local certs huella
    certs="$("$(herramienta apksigner)" verify --print-certs "$1")" || falla "apksigner no da por buena la firma de $(basename "$1")."
    huella="$(awk '/certificate SHA-256 digest:/ { print toupper($NF) }' <<< "$certs")"
    [[ "$huella" =~ ^[0-9A-F]{64}$ ]] || falla "$(basename "$1") no tiene un solo firmante."
    echo "$huella"
}

# -q: not even a .curlrc of the machine, so no credential can go with it.
curl -q --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --retry 3 --max-time 300 -o "$publicado" "$URL" \
    || falla "No se ha podido descargar el APK publicado de la 2.1.2."
suma_bien "$publicado" || falla "El APK descargado no tiene la suma SHA-256 de la 2.1.2 publicada."
huella="$(certificado "$publicado")"
[ "$huella" = "$HUELLA_ANTIGUA_DE_SUBIDA" ] || falla "El APK publicado no está firmado con la clave de subida de entonces."
ficha="$("$(herramienta aapt2)" dump badging "$publicado")" || falla "aapt2 no lee el APK publicado."
grep -q "^package: name='io.github.egt17baa.seguridad' versionCode='143' versionName='2.1.2' " <<< "$ficha" || falla "El APK publicado no es Clavero 2.1.2 con versionCode 143."
control="$(unzip -p "$publicado" META-INF/version-control-info.textproto)" || falla "El APK publicado no dice de qué commit sale."
grep -Eq "^ *revision: \"$COMMIT\"\$" <<< "$control" || falla "El APK publicado no sale del commit de la v2.1.2."
di "Publicado: suma, huella de subida de entonces, versionCode 143 y commit de la v2.1.2."

"$(herramienta apksigner)" sign --ks "$raiz/app/debug.keystore" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled false --v4-signing-enabled false --out "$firmado" "$publicado"
huella="$(certificado "$firmado")"
[ "$huella" = "$HUELLA_DE_PRUEBA" ] || falla "La copia no está firmada con la clave pública de prueba."
iguales="$(sub entradas "$publicado" "$firmado")" || falla "La copia firmada de nuevo no tiene las entradas del APK publicado."
di "Firmado de nuevo con la clave de prueba: $iguales"

# The two checks must refuse an altered copy, and for that reason: one byte of the file, and one entry of the APK.
cp "$publicado" "$alterado"
tam="$(stat -c %s "$alterado")"
byte="$(od -An -tu1 -j $((tam / 2)) -N 1 "$alterado" | tr -d ' ')"
# shellcheck disable=SC2059
printf "\\x$(printf %02x $((byte ^ 1)))" | dd of="$alterado" bs=1 seek=$((tam / 2)) conv=notrunc status=none
[ "$(stat -c %s "$alterado")" = "$tam" ] || falla "Control: la copia alterada no tiene el mismo tamaño."
if suma_bien "$alterado"; then falla "Control: la suma acepta un APK con un byte cambiado."; fi
cp "$firmado" "$alterado"
unzip -p "$firmado" classes.dex > "$trabajo/classes.dex"
printf x >> "$trabajo/classes.dex"
(cd "$trabajo" && zip -q "$(realpath "$alterado")" classes.dex)
salida=0
motivo="$(sub entradas "$firmado" "$alterado" 2>&1)" || salida=$?
if [ "$salida" != 1 ] || [[ "$motivo" != "1 de "*" entradas son distintas" ]]; then falla "Control: las entradas no distinguen un APK con otro classes.dex."; fi
rm -f "$alterado" "$trabajo/classes.dex"
di "Control: una copia alterada se rechaza."
