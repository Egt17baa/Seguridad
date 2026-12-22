#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.4: writes the two verification-metadata.xml again from nothing and compares them with those of the last commit.
#
#   ANDROID_HOME=… bash scripts/regenerar-metadatos.sh [folder]
#
# By hand, before a version (R15-1, point 6): the CI does not run it. It works on a clone of HEAD, with the commands of the
# README («Verificación de dependencias»; RegenerarMetadatosTest keeps them equal), JDK 21 and an empty Gradle cache for each
# project. Gradle only ever adds sums: without emptying the files first, one that nothing uses any more would stay for ever.
# Exits 1 if a sum is missing, left over or different, and 2 if it could not compare (another JDK, or Gradle failed: with an
# empty cache, a server that refuses is enough). The new files stay in the folder, to be reviewed as a security change.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
falla() { echo "regenerar-metadatos: $*" >&2; exit 2; }
destino="${1:-$(mktemp -d)}"
mkdir -p "$destino"
destino="$(cd "$destino" && pwd)"
clon="$destino/clon"
[ ! -e "$clon" ] || falla "ya existe $clon"
version="$("${JAVA_HOME:+$JAVA_HOME/bin/}java" -version 2>&1)"
grep -qE 'version "21[."]' <<< "$version" || falla "hace falta el JDK 21, el de la CI."
trap 'rm -rf -- "$clon" "$destino/cache-app" "$destino/cache-jvm"' EXIT
git clone -q --no-hardlinks "$raiz" "$clon"
git -C "$clon" checkout -q --detach "$(git -C "$raiz" rev-parse HEAD)"

archivos=(gradle/verification-metadata.xml jvm-check/gradle/verification-metadata.xml)
vacia() {
    python3 -I - "$1" << 'PY'
import re, sys
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
new, n = re.subn(r"(?s)<components>.*</components>", "<components>\n   </components>", s)
if n != 1:
    sys.exit(f"{p}: no tiene un solo <components>")
open(p, "w", encoding="utf-8").write(new)
PY
}
for f in "${archivos[@]}"; do
    cp "$clon/$f" "$destino/${f//\//_}.antes"
    vacia "$clon/$f"
done

# compara <file>: against the one of the commit; each project as soon as it ends, so a failure in the second loses nothing.
iguales=true
compara() {
    local nuevo="$destino/${1//\//_}"
    cp "$clon/$1" "$nuevo"
    if ! diff -u "$nuevo.antes" "$nuevo"; then
        echo "regenerar-metadatos: $1 no es el que sale de cero; el nuevo está en $nuevo" >&2
        iguales=false
    fi
}

cd "$clon"
GRADLE_USER_HOME="$destino/cache-app" ./gradlew --write-verification-metadata sha256 help :app:assembleRelease :app:lintRelease \
  :app:testDebugUnitTest :app:checkLicense :app:bundleRelease :app:assembleDebug :app:lintDebug -PfirmaDePrueba=true \
  --no-daemon --max-workers=1 || falla "Gradle ha fallado en la app: no se ha comparado nada."
compara "${archivos[0]}"
GRADLE_USER_HOME="$destino/cache-jvm" ./gradlew -p jvm-check --write-verification-metadata sha256 help test --no-daemon --max-workers=1 || falla "Gradle ha fallado en jvm-check: su archivo no se ha comparado."
compara "${archivos[1]}"

[ "$iguales" = true ] || exit 1
echo "regenerar-metadatos: los dos archivos son los que salen de cero."
