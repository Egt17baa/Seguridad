#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (task 1.7 bis, L-2, RB-9 of the director's brief): every own file of code or configuration that git tracks
# starts with the licence header, the same as EgtKorin's, byte for byte:
#
#   bash scripts/check-cabeceras.sh [root]     (root: the repository to check; by default, this one)
#
# - con_barras (.kt, .kts, .rs, .java, .aidl, .gradle, .c, .h, .cpp, .js): «// SPDX-License-Identifier: GPL-3.0-only»
#   and, below it, «// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.», in lines 1
#   and 2 (2 and 3 after a «#!» line).
# - con_almohadilla (.py, .sh, .bash, .yml, .yaml, .toml, .properties, .pro), and any other file whose line 1 starts
#   with «#!»: the same two lines with «# », after the «#!» line if there is one.
# - con_xml (.xml): the same two lines, each inside «<!-- » and « -->», after the «<?xml …?>» line if there is one.
# - sin_cabecera_ext and sin_cabecera_nombre: the kinds of file that carry no header (documents, data, assets, test
#   resources, Cargo.lock, .gitignore…); LICENSE and NOTICE cover them (CLAUDE.md).
# - Any other kind fails, so a new kind of file is classified before it enters (the review of the 1.7 bis, M-1).
#   Extensions and names are compared without case, each one whole against each word of a list (Info-1 of the round
#   of the 1.7 bis: «x.md txt» or «license notice» is not two kinds of the lists).
# - In every own file, each «SPDX-License-Identifier:» in the first five lines, in any case (Info-3), must say exactly
#   GPL-3.0-only (M-3).
# - A file that carries the header fails with a NUL in its first five lines (Info-2): the header is compared without the
#   NULs, so a NUL in the middle of it would not be seen otherwise.
# - A symbolic link, a gitlink and a path of the index that is not a regular file on disk fail (M-2).
#
# The exceptions, by name (`exceptuado` below), are left as they are, with or without a header. The CI runs this in
# jvm-check, and a second step checks that it catches a file without the header; LicenciaGplTest tests it on a
# temporary repository. It only reads: it never adds a header. Exit 0 if every file passes, 1 otherwise.
set -euo pipefail
raiz="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
spdx="SPDX-License-Identifier: GPL-3.0-only"
copia="Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE."
# The SPDX tag in lower case, to look for it in any case (Info-3).
etiqueta="spdx-license-identifier:"
# The kinds, in lower case. LicenciaGplTest checks that CLAUDE.md names exactly the three lists that carry the header.
con_barras="kt kts rs java aidl gradle c h cpp js"
con_almohadilla="py sh bash yml yaml toml properties pro"
con_xml="xml"
# What the repository has today without a header, outside the exceptions.
sin_cabecera_ext="md txt json csv pem 2fas sha256 sgbak cpenc lock keystore jar bin"
sin_cabecera_nombre=".gitignore license notice"

exceptuado() {
    case "$1" in
        # The oracle: the copy of the v2.1.2 code that scripts/nucleo/copiar-oraculo.sh makes. It never changes
        # (OraculoTest checks its sums; RP-17). GPL-3.0-only like the rest of the repository; the same code at tag v2.1.2
        # stays available under Apache-2.0 (Abogado, abogado-3.0-cabeceras.md).
        app/src/test/java/app/seguridad/oraculo/*) return 0 ;;
        # Gradle's files (Apache-2.0, Gradle's, not relicensed): the wrapper scripts and its properties.
        gradlew | gradlew.bat | gradle/wrapper/gradle-wrapper.properties) return 0 ;;
        # Written by Gradle (--write-verification-metadata), not by hand.
        gradle/verification-metadata.xml | jvm-check/gradle/verification-metadata.xml) return 0 ;;
        # The record of the process (designs, plans, reports and their evidence); it is not changed afterwards.
        docs/*) return 0 ;;
        # Third-party files, each one by name, never a directory: a new file there fails until it is classified.
        # The modified copy of the crate twofish 0.8.0 of RustCrypto and its patch: MIT OR Apache-2.0, attributed in NOTICE
        # (Abogado, abogado-1.9bis-twofish.md, O-7). scripts/nucleo/comprobar-twofish.sh checks their content and mode.
        nucleo/terceros/twofish-tablas.patch | \
        nucleo/terceros/twofish-tablas/Cargo.toml | \
        nucleo/terceros/twofish-tablas/LICENSE-APACHE | \
        nucleo/terceros/twofish-tablas/LICENSE-MIT | \
        nucleo/terceros/twofish-tablas/src/consts.rs | \
        nucleo/terceros/twofish-tablas/src/lib.rs | \
        nucleo/terceros/twofish-tablas/src/tests.rs | \
        nucleo/terceros/twofish-tablas/tests/mod.rs) return 0 ;;
        # Any other third-party file is added here by name, with its licence (and attributed).
        *) return 1 ;;
    esac
}

# Whether $1 is one of the words of the list $2, whole (Info-1): never a substring, so a value with a space never matches.
en() {
    local palabra
    for palabra in $2; do
        [ "$1" = "$palabra" ] && return 0
    done
    return 1
}

fallos=0
con=0
fuera=0
falla() {
    echo "check-cabeceras: $1: $2" >&2
    fallos=$((fallos + 1))
}

while IFS= read -r -d '' entrada; do
    meta="${entrada%%$'\t'*}"
    ruta="${entrada#*$'\t'}"
    modo="${meta%% *}"
    if exceptuado "$ruta"; then
        fuera=$((fuera + 1))
        continue
    fi
    archivo="$raiz/$ruta"
    case "$modo" in
        120000) falla "$ruta" "it is a symbolic link"; continue ;;
        160000) falla "$ruta" "it is a gitlink (a submodule)"; continue ;;
    esac
    if [ ! -f "$archivo" ] || [ -L "$archivo" ]; then
        falla "$ruta" "it is in the index but not a regular file on disk"
        continue
    fi
    cabeza=()
    mapfile -t -n 5 cabeza < <(head -n 5 "$archivo" | tr -d '\000')
    while [ "${#cabeza[@]}" -lt 5 ]; do cabeza+=(""); done

    # M-3: every SPDX line in the first five says exactly GPL-3.0-only. The tag is looked for in any case (Info-3).
    otra=""
    for l in "${cabeza[@]}"; do
        minusculas="${l,,}"
        [[ "$minusculas" == *"$etiqueta"* ]] || continue
        antes_de_la_etiqueta="${minusculas%%"$etiqueta"*}"
        resto="${l:$((${#antes_de_la_etiqueta} + ${#etiqueta}))}"
        valor="${resto#"${resto%%[! ]*}"}"
        valor="${valor%" -->"}"
        valor="${valor%" */"}"
        if [[ "${resto,,}" == *"$etiqueta"* ]] || [ "$valor" != "GPL-3.0-only" ]; then
            otra="$l"
        fi
    done
    if [ -n "$otra" ]; then
        falla "$ruta" "an SPDX line that is not exactly GPL-3.0-only in its first five lines: «$otra»"
        continue
    fi

    nombre="${ruta##*/}"
    nombre="${nombre,,}"
    ext=""
    [[ "${nombre#.}" == *.* ]] && ext="${nombre##*.}"
    tiene_shebang=0
    [[ "${cabeza[0]}" == '#!'* ]] && tiene_shebang=1
    if [ -n "$ext" ] && en "$ext" "$con_barras"; then
        antes="// " despues=""
    elif [ -n "$ext" ] && en "$ext" "$con_almohadilla"; then
        antes="# " despues=""
    elif [ -n "$ext" ] && en "$ext" "$con_xml"; then
        antes="<!-- " despues=" -->"
    elif [ "$tiene_shebang" = 1 ]; then
        antes="# " despues=""
    elif { [ -n "$ext" ] && en "$ext" "$sin_cabecera_ext"; } || en "$nombre" "$sin_cabecera_nombre"; then
        continue
    else
        falla "$ruta" "a kind of file this check does not know: add it to a list that carries the header, or to one that does not"
        continue
    fi
    # Info-2: the header is read without its NULs (above), so a NUL in the first five lines fails here.
    nul="$(head -n 5 "$archivo" | tr -dc '\000' | wc -c)"
    if [ "$nul" -ne 0 ]; then
        falla "$ruta" "a NUL in its first five lines"
        continue
    fi
    a="${cabeza[0]}" b="${cabeza[1]}"
    if [ "$tiene_shebang" = 1 ] || { [ "$despues" = " -->" ] && [[ "${cabeza[0]}" == '<?xml'* ]]; }; then
        a="${cabeza[1]}" b="${cabeza[2]}"
    fi
    if [ "$a" = "$antes$spdx$despues" ] && [ "$b" = "$antes$copia$despues" ]; then
        con=$((con + 1))
    else
        falla "$ruta" "it does not start with «$antes$spdx$despues» and «$antes$copia$despues»"
    fi
done < <(git -C "$raiz" ls-files -s -z)

if [ "$fallos" -ne 0 ]; then
    echo "check-cabeceras: $fallos file(s) without the licence header (CLAUDE.md, «Licencia de la app y de sus dependencias»)" >&2
    exit 1
fi
[ "$con" -gt 0 ] || { echo "check-cabeceras: no file with the header: the check is broken, not clean" >&2; exit 1; }
echo "check-cabeceras: $con files with the GPL-3.0-only header; $fuera tracked files left out by name (the oracle, Gradle's files, the copy of twofish and docs/)"
