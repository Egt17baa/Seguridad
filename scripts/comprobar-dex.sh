#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (H-4 of the review of task 0b.3): the published app has no code of the test variant pruebaCampo, the
# prototype of the password field and its keyboard (package app.seguridad.pruebacampo).
#
#   bash scripts/comprobar-dex.sh path/to.apk [path/to/mapping.txt]
#
# It looks for the package in every dex of the APK and, when R8 has renamed the classes, in R8's mapping.txt, which has the
# original name of each class it keeps: without it, a renamed class would not be seen in the dex. Each file must also have
# NucleoNativo, which is always there, so a dex or a mapping that cannot be read never passes as one without the package.
set -euo pipefail

[ $# -ge 1 ] && [ $# -le 2 ] || { echo "Uso: bash scripts/comprobar-dex.sh ruta/al.apk [ruta/al/mapping.txt]" >&2; exit 2; }
apk="$1"
[ -f "$apk" ] || { echo "comprobar-dex: no existe $apk" >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf -- "${tmp:?}"' EXIT
unzip -q -j "$apk" 'classes*.dex' -d "$tmp" || { echo "comprobar-dex: no se puede sacar el dex de $apk" >&2; exit 2; }

mira() { # file, the package as it is written there, what must be there, name for the message
  if ! grep -a -q -F -- "$3" "$1"; then
    echo "comprobar-dex: $4 no tiene $3: no se ha podido leer" >&2
    exit 2
  fi
  if grep -a -q -F -- "$2" "$1"; then
    echo "comprobar-dex: $4 lleva código de la variante de prueba pruebaCampo ($2): nunca se publica" >&2
    exit 1
  fi
}

# All the dex together: only one of them has NucleoNativo.
cat "$tmp"/classes*.dex > "$tmp/todos"
mira "$tmp/todos" 'Lapp/seguridad/pruebacampo/' 'Lapp/seguridad/nucleo/NucleoNativo;' "el dex de $apk"
if [ $# -eq 2 ]; then
  [ -f "$2" ] || { echo "comprobar-dex: no existe $2" >&2; exit 2; }
  mira "$2" 'app.seguridad.pruebacampo.' 'app.seguridad.nucleo.NucleoNativo -> ' "$2"
fi
echo "comprobar-dex: OK $apk"
