#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 bis (H-4 of the review of task 0b.3): the published app has no code of the test variant pruebaCampo, the
# prototype of the password field and its keyboard (package app.seguridad.pruebacampo), nor (part 3, task 3.4) of canario, the one
# that reads its own memory (app.seguridad.canario).
#
#   bash scripts/comprobar-dex.sh path/to.apk [path/to/mapping.txt]
#
# It looks for each package in every dex of the APK and, when R8 has renamed the classes, in R8's mapping.txt, which has the
# original name of each class it keeps: without it, a renamed class would not be seen in the dex. So an APK that went through R8
# needs its mapping.txt, and it has to be the one of that very run: both carry the same identifier (H-7 of the review of 0b.5).
# Each file must also have NucleoNativo, which is always there, so a dex or a mapping that cannot be read never passes as one
# without the package. It looks only at the dex files Android loads, not inside the assets.
set -euo pipefail

[ $# -ge 1 ] && [ $# -le 2 ] || { echo "Uso: bash scripts/comprobar-dex.sh ruta/al.apk [ruta/al/mapping.txt]" >&2; exit 2; }
apk="$1"
[ -f "$apk" ] || { echo "comprobar-dex: no existe $apk" >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf -- "${tmp:?}"' EXIT
unzip -q -j "$apk" 'classes*.dex' -d "$tmp" || { echo "comprobar-dex: no se puede sacar el dex de $apk" >&2; exit 2; }

mira() { # file, the package as it is written there, what must be there, name for the message, the variant
  if ! grep -a -q -F -- "$3" "$1"; then
    echo "comprobar-dex: $4 no tiene $3: no se ha podido leer" >&2
    exit 2
  fi
  if grep -a -q -F -- "$2" "$1"; then
    echo "comprobar-dex: $4 lleva código de la variante de prueba $5 ($2): nunca se publica" >&2
    exit 1
  fi
}

# All the dex together: only one of them has NucleoNativo.
cat "$tmp"/classes*.dex > "$tmp/todos"
mira "$tmp/todos" 'Lapp/seguridad/pruebacampo/' 'Lapp/seguridad/nucleo/NucleoNativo;' "el dex de $apk" pruebaCampo
mira "$tmp/todos" 'Lapp/seguridad/canario/' 'Lapp/seguridad/nucleo/NucleoNativo;' "el dex de $apk" canario
# R8 writes ~~R8{… "pg-map-id":"<id>" …} in the dex and «# pg_map_id: <id>» in the mapping. Two of them in one APK are two runs.
r8="$({ grep -a -o -E '~~R8\{[^}]*\}' "$tmp/todos" || true; } | sed -n 's/.*"pg-map-id":"\([0-9a-f]*\)".*/\1/p' | sort -u)"
if [ $# -eq 1 ] && grep -a -q -F -- '~~R8{' "$tmp/todos"; then
  echo "comprobar-dex: $apk ha pasado por R8 y se comprueba sin su mapping.txt: una clase renombrada no se vería" >&2
  exit 2
fi
if [ $# -eq 2 ]; then
  [ -f "$2" ] || { echo "comprobar-dex: no existe $2" >&2; exit 2; }
  suyo="$(sed -n 's/^# pg_map_id: \([0-9a-f]*\)$/\1/p' "$2")"
  if [ -z "$r8" ] || [ "$suyo" != "$r8" ]; then
    echo "comprobar-dex: $2 no es el de este APK (no llevan el mismo identificador de R8)" >&2
    exit 2
  fi
  mira "$2" 'app.seguridad.pruebacampo.' 'app.seguridad.nucleo.NucleoNativo -> ' "$2" pruebaCampo
  mira "$2" 'app.seguridad.canario.' 'app.seguridad.nucleo.NucleoNativo -> ' "$2" canario
fi
echo "comprobar-dex: OK $apk"
