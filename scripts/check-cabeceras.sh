#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (task 1.7 bis, L-2, RB-9 of the director's brief): every own file of code or configuration that git tracks
# starts with the licence header, the same as EgtKorin's, byte for byte:
#
#   bash scripts/check-cabeceras.sh [root]     (root: the repository to check; by default, this one)
#
# - .kt, .kts, .rs, .java: «// SPDX-License-Identifier: GPL-3.0-only» and, below it, «// Copyright (C) 2026 Egt17baa.
#   Additional terms (GNU GPL v3, section 7): see NOTICE.», in lines 1 and 2.
# - .py, .sh, .yml, .yaml, .toml, .properties, .pro: the same two lines with «# ». After the «#!» line, if there is one.
# - .xml: the same two lines, each inside «<!-- » and « -->». After the «<?xml …?>» line, if there is one.
# - Any other own file with «SPDX-License-Identifier:» in its first three lines must say GPL-3.0-only there, so a file
#   cannot bring another licence back. The rest (assets, test data, Cargo.lock, documents) is not looked at.
#
# The exceptions, by name (`exceptuado` below), are left as they are, with or without a header. The CI runs this in
# jvm-check, and a second step checks that it catches a file without the header; LicenciaGplTest tests it on a
# temporary repository. It only reads: it never adds a header. Exit 0 if every file passes, 1 otherwise.
set -euo pipefail
raiz="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
spdx="SPDX-License-Identifier: GPL-3.0-only"
copia="Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE."

exceptuado() {
    case "$1" in
        # The oracle: the copy of the v2.1.2 code that scripts/nucleo/copiar-oraculo.sh makes. It never changes
        # (OraculoTest checks its sums; RP-17); its licence is a question for the Abogado (RB-15).
        app/src/test/java/app/seguridad/oraculo/*) return 0 ;;
        # Gradle's files (Apache-2.0, Gradle's, not relicensed): the wrapper scripts and its properties.
        gradlew | gradlew.bat | gradle/wrapper/gradle-wrapper.properties) return 0 ;;
        # Written by Gradle (--write-verification-metadata), not by hand.
        gradle/verification-metadata.xml | jvm-check/gradle/verification-metadata.xml) return 0 ;;
        # The record of the process (designs, plans, reports and their evidence); it is not changed afterwards.
        docs/*) return 0 ;;
        # The tools of the process, not part of the app; whether they carry the header is for the Abogado (§3 of the brief).
        .claude/*) return 0 ;;
        # Third-party files with these extensions: none today. Each one is added here by name, with its licence.
        *) return 1 ;;
    esac
}

fallos=0
con=0
fuera=0
falla() {
    echo "check-cabeceras: $1: $2" >&2
    fallos=$((fallos + 1))
}

while IFS= read -r -d '' ruta; do
    archivo="$raiz/$ruta"
    [ -f "$archivo" ] && [ ! -L "$archivo" ] || continue
    if exceptuado "$ruta"; then
        fuera=$((fuera + 1))
        continue
    fi
    l1="" l2="" l3=""
    { IFS= read -r l1 || true; IFS= read -r l2 || true; IFS= read -r l3 || true; } < "$archivo"
    case "$ruta" in
        *.kt | *.kts | *.rs | *.java) antes="// " despues="" primera="" ;;
        *.py | *.sh | *.yml | *.yaml | *.toml | *.properties | *.pro) antes="# " despues="" primera="#!" ;;
        *.xml) antes="<!-- " despues=" -->" primera="<?xml" ;;
        *)
            for l in "$l1" "$l2" "$l3"; do
                if [[ "$l" == *"SPDX-License-Identifier:"* && "$l" != *"$spdx"* ]]; then
                    falla "$ruta" "its SPDX-License-Identifier is not GPL-3.0-only"
                fi
            done
            continue
            ;;
    esac
    a="$l1" b="$l2"
    if [ -n "$primera" ] && [[ "$l1" == "$primera"* ]]; then
        a="$l2" b="$l3"
    fi
    if [ "$a" = "$antes$spdx$despues" ] && [ "$b" = "$antes$copia$despues" ]; then
        con=$((con + 1))
    else
        falla "$ruta" "it does not start with «$antes$spdx$despues» and «$antes$copia$despues»"
    fi
done < <(git -C "$raiz" ls-files -z)

if [ "$fallos" -ne 0 ]; then
    echo "check-cabeceras: $fallos file(s) without the licence header (CLAUDE.md, «Licencia de la app y de sus dependencias»)" >&2
    exit 1
fi
[ "$con" -gt 0 ] || { echo "check-cabeceras: no file with the header: the check is broken, not clean" >&2; exit 1; }
echo "check-cabeceras: $con files with the GPL-3.0-only header; $fuera tracked files left out by name (the oracle, Gradle's files, docs/ and .claude/)"
