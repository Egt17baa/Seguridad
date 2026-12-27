#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.5: what a measure of the stack through the bridge has to say to be believed. scripts/emulador/pila.sh (ART) and
# scripts/nucleo/pila-puente.sh (without it) read it with `source`. No figure of an entry is judged here.

# The lines that must come, each one once: PilaDelPuente.kt and pila-puente.c write them.
nombres_de_la_pila() {
    local n que
    printf '%s\n' "Control de 64 KiB" "Control disperso" "Entrada vacía" "Versión" "Autoprueba, que no borra" "SHA-1 de una contraseña" \
        "Argon2id" "Argon2id en crudo" "scrypt" "PBKDF2 con SHA-256" "PBKDF2 con SHA-512" \
        "Bóveda, envolver su clave" "Bóveda, abrir su clave" "Bóveda, sellar sus datos" "Bóveda, abrir sus datos" \
        "Texto con contraseña, cifrar" "Texto con contraseña, abrir" "Texto, firmar" "Texto, comprobar su firma" \
        "Identidad nueva" "Identidad, soltar" "Identidad, firmar" "Comprobar una firma" \
        "Tarjeta, escribir" "Tarjeta, leer" "Tarjeta, su nombre" "Huella" "Mensaje, cifrar" "Mensaje, abrir" \
        "Archivo firmado, nuevo" "Archivo firmado, sus datos" "Archivo firmado, firmar" "Archivo firmado, empezar a comprobar" \
        "Archivo firmado, comprobar" "Archivo firmado, soltar" \
        "Archivo para un contacto, cerrarlo" "Archivo para un contacto, comprobar el final"
    for n in 1 2 3 4 5 6; do
        printf '%s\n' "Resumen $n" "Cifrado $n, cifrar" "Cifrado $n, abrir" "Texto con el cifrado $n, cifrar" "Texto con el cifrado $n, abrir"
    done
    for que in "Archivo con el cifrado "{1..6} "Archivo con contraseña" "Archivo para un contacto"; do
        printf "$que, %s\n" "nuevo" "empezar a abrir" "cifrar el nombre" "abrir el nombre" "cifrar un lote" "abrir un lote" "soltar"
    done
}

# mal_la_pila <lines> [more names…]: why they cannot be believed, or nothing. The controls go down 64 KiB: one writes them all and the
# other, a word at the end, which only the measure without the filter sees (medida_pila.rs). Four KiB more is room for
# the frames above, and 64 bytes less for those of `pintar`, where the height is taken.
mal_la_pila() {
    local lineas="$1" distintos nombre cifra
    shift
    if grep -q -v -x -E '[[:alnum:] ,áéíóúñ-]+: [0-9]+ a [0-9]+; sin filtro, [0-9]+' <<< "$lineas"; then echo "hay una línea que no se espera"; return; fi
    distintos="$(diff <({ nombres_de_la_pila; [ "$#" = 0 ] || printf '%s\n' "$@"; } | LC_ALL=C sort) <(sed 's/: .*//' <<< "$lineas" | LC_ALL=C sort) | sed -n 's/^< /falta /p; s/^> /sobra /p' | paste -s -d ';' -)" || true # diff says 1 when they differ
    [ -z "$distintos" ] || { echo "la lista de entradas no es la que tiene que ser: $distintos"; return; }
    for nombre in "Control de 64 KiB" "Control disperso"; do
        cifra="$(sed -n "s/^$nombre: .*sin filtro, //p" <<< "$lineas")"
        if [ "$cifra" -lt 65472 ] || [ "$cifra" -ge 69632 ]; then echo "$nombre: sin filtro, $cifra bytes"; return; fi
    done
    cifra="$(sed -n 's/^Control de 64 KiB: \([0-9]*\) a .*/\1/p' <<< "$lineas")"
    if [ "$cifra" -lt 65472 ] || [ "$cifra" -ge 69632 ]; then echo "Control de 64 KiB: $cifra bytes"; fi
}
