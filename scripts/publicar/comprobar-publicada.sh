#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.8: what anyone downloads of a version, checked against what the other jobs checked.
#
#   FIRMADO=<sha256> FUENTES=<sha256> GH_TOKEN=… bash scripts/publicar/comprobar-publicada.sh <unsigned.apk> <certificate, 64 hex> <new folder>
#
# FIRMADO is the sum of the signed APK (comprobar-firma) and FUENTES that of the source archive (reproducible). First it asks
# whether the version is published, with the six files and no other (publicar.py --ya-publicada). Then it downloads the
# six files from their public address, without any token; compares them; repeats comprobar-firma.py; and asks for GitHub's own
# attestation, which is what needs GH_TOKEN (only to read). It looks at everything before it ends. Nothing here can undo a
# release: exit 1 is a warning. It needs ANDROID_HOME with the pinned build-tools, gh and the variables of Actions.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
[ $# -eq 3 ] || { echo "uso: comprobar-publicada.sh <sin-firmar.apk> <huella> <carpeta nueva>" >&2; exit 2; }
sin_firmar="$1"
huella="$2"
carpeta="$3"
tag="${GITHUB_REF_NAME:?}"
apk="Clavero-$tag.apk"
fuentes="Clavero-${tag#v}-source.tar.gz"
sitio="${GITHUB_SERVER_URL:?}/${GITHUB_REPOSITORY:?}/releases/download/$tag"
case "$sitio" in http://127.0.0.1:*) protocolo="=http" ;; *) protocolo="=https" ;; esac

males=0
mal() { echo "::error::$tag: $*"; males=$((males + 1)); }
# GitHub may take a moment to show what it has just published.
intenta() {
    local i
    for i in 1 2 3 4 5 6; do
        [ "$i" = 1 ] || sleep "${ESPERA:-10}"
        if "$@"; then return 0; fi
    done
    return 1
}
baja() { env -u GH_TOKEN curl -q -fsSL --proto "$protocolo" --proto-redir "$protocolo" --max-time 180 --max-filesize 209715200 -o "$carpeta/$1" "$sitio/$1"; }
# compara <sum> <name>: the file, and its .sha256 with the exact line of sha256sum.
compara() {
    [[ "$1" =~ ^[0-9a-f]{64}$ ]] || return 1
    [ "$(sha256sum < "$carpeta/$2")" = "$1  -" ] && [ "$(cat "$carpeta/$2.sha256")" = "$1  $2" ]
}

publicada="ya está publicada y esto no la deshace"
codigo=0
GITHUB_TOKEN="${GH_TOKEN:?}" python3 -I scripts/publicar/publicar.py --ya-publicada --api "${GITHUB_API_URL:?}" --repo "$GITHUB_REPOSITORY" \
    --etiqueta "$tag" --commit "${GITHUB_SHA:?}" --espera "${ESPERA:-10}" || codigo=$?
case "$codigo" in
    0) ;;
    3) echo "::error::$tag no está publicada: no hay nada que comprobar. Mira en qué se paró el trabajo publicar."; exit 1 ;;
    4) mal "la release no es la que tiene que ser (arriba, por qué)" ;;
    *) mal "no se sabe si $tag está publicada: míralo en Releases"; publicada="puede estar publicada, y esto no la deshace" ;;
esac

mkdir -p "$carpeta"
for nombre in "$apk" "$apk.sha256" "$fuentes" "$fuentes.sha256" LICENSE.txt NOTICE.txt; do
    intenta baja "$nombre" || { mal "no se puede descargar $nombre"; : > "$carpeta/$nombre"; }
done
compara "$FIRMADO" "$apk" || mal "$apk o su .sha256 no son los que se comprobaron"
compara "$FUENTES" "$fuentes" || mal "$fuentes o su .sha256 no son los que se comprobaron"
cmp -s LICENSE "$carpeta/LICENSE.txt" || mal "LICENSE.txt no es el del commit"
cmp -s NOTICE "$carpeta/NOTICE.txt" || mal "NOTICE.txt no es el del commit"
python3 -I scripts/publicar/comprobar-firma.py --sin-firmar "$sin_firmar" --firmado "$carpeta/$apk" --huella "$huella" || mal "la firma de $apk no es la que tiene que ser"

intenta gh release verify "$tag" -R "$GITHUB_REPOSITORY" || mal "gh release verify no la da por buena"
for nombre in "$apk" "$apk.sha256" "$fuentes" "$fuentes.sha256" LICENSE.txt NOTICE.txt; do
    intenta gh release verify-asset "$tag" "$carpeta/$nombre" -R "$GITHUB_REPOSITORY" || mal "gh release verify-asset no da por bueno $nombre"
done

if [ "$males" -ne 0 ]; then
    echo "::error::$tag $publicada: $males comprobaciones, mal. Mira las líneas de arriba antes de anunciarla. Si algo no cuadra de verdad, avisa en el README y saca otra versión."
    exit 1
fi
echo "$tag: lo que se descarga es lo que se comprobó, con la firma de esa clave y la atestación de GitHub."
