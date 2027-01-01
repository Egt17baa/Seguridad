#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.5: what a measure of the stack through the bridge has to say to be believed. scripts/emulador/pila.sh (ART) and
# scripts/nucleo/pila-puente.sh (without it) read it with `source`. Since task 3.12 it is also the gate of the wiping of the stack: what an
# entry that wipes may go down (R74), and that the wiping leaves none of the copies left on purpose.

# The entries of the published .so that do not wipe the stack, by the name of their native method, each with its reason. Every other one
# does. The same list is checked in the Rust (NucleoFuenteTest), in the .so (comprobar-pila-so.sh) and in the measures (below).
entradas_que_no_borran() {
    cat << 'FIN'
version: solo da el número de la versión
autoprueba: solo usa vectores públicos (R74)
huella: solo recibe dos claves públicas
firmaArchivoNueva: no recibe nada
firmaArchivoNuevaVerificar: solo recibe una firma, que es pública
sesionBloquear: corre en el hilo principal (D3-1); solo recibe un número y pone la clave a cero en su sitio, sin copiarla
FIN
}

# The measures of those six: their figure does not count for the zone.
medidas_que_no_borran() {
    printf '%s\n' "Versión" "Autoprueba, que no borra" "Huella" "Archivo firmado, nuevo" "Archivo firmado, empezar a comprobar" \
        "Sesión, bloquear"
}

# The bytes that the core wipes, as src/pila.rs says it.
zona_de_la_pila() {
    local kib
    kib="$(sed -n 's/^pub(crate) const ZONA: usize = \([0-9]*\) \* 1024;$/\1/p' "$(dirname "${BASH_SOURCE[0]}")/../../nucleo/src/pila.rs")"
    [[ "$kib" =~ ^[1-9][0-9]*$ ]] || { echo "no se sabe la ZONA de nucleo/src/pila.rs" >&2; return 1; }
    echo $((kib * 1024))
}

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
    printf 'Sesión, %s\n' "cabecera de un archivo" "reservar" "crear" "abrir con la maestra" "abrir con la clave" \
        "importar" "dar el borrador" "confirmar" "descartar" "bloquear" \
        "soltar" "su estado" "sus textos" "copiar la clave" "comprobar la maestra" \
        "nombre con la maestra" "cambiar la maestra" "es lo guardado" "sellar" "sus adjuntos" \
        "cambiar" "la lista temporal" "reemplazar los datos"
    for n in 1 2 3 4 5 6; do
        printf '%s\n' "Resumen $n" "Cifrado $n, cifrar" "Cifrado $n, abrir" "Texto con el cifrado $n, cifrar" "Texto con el cifrado $n, abrir"
    done
    for que in "Archivo con el cifrado "{1..6} "Archivo con contraseña" "Archivo para un contacto"; do
        printf "$que, %s\n" "nuevo" "empezar a abrir" "cifrar el nombre" "abrir el nombre" "cifrar un lote" "abrir un lote" "soltar"
    done
}

# mal_la_pila <lines> [more names…]: why they cannot be believed, or which entry does not leave its margin, or nothing. The controls go down
# 64 KiB: one writes them all and the other, a word at the end, which only the measure without the filter sees (medida_pila.rs). Four KiB
# more is room for the frames above, and 64 bytes less for those of `pintar`, where the height is taken. Before them come the three lines of
# the wiping: the copies that are left on purpose, all seen without wiping and none after it, and the times that the zone did not fit.
mal_la_pila() {
    local lineas="$1" distintos nombre cifra zona hondas
    shift
    for nombre in "Copias sin borrar: 4" "Copias tras borrar: 0" "No cabe: 0"; do
        if [ "$(grep -c -x -F "$nombre" <<< "$lineas")" != 1 ]; then echo "el borrado: falta «$nombre»; dice «$(grep -F "${nombre%%:*}" <<< "$lineas" | paste -s -d ';' -)»"; return; fi
        lineas="$(grep -v -x -F "$nombre" <<< "$lineas")" || true # no line left is for the list below to say
    done
    if grep -q -v -x -E '[[:alnum:] ,áéíóúñ-]+: [0-9]+ a [0-9]+; sin filtro, [0-9]+' <<< "$lineas"; then echo "hay una línea que no se espera"; return; fi
    distintos="$(diff <({ nombres_de_la_pila; [ "$#" = 0 ] || printf '%s\n' "$@"; } | LC_ALL=C sort) <(sed 's/: .*//' <<< "$lineas" | LC_ALL=C sort) | sed -n 's/^< /falta /p; s/^> /sobra /p' | paste -s -d ';' -)" || true # diff says 1 when they differ
    [ -z "$distintos" ] || { echo "la lista de entradas no es la que tiene que ser: $distintos"; return; }
    for nombre in "Control de 64 KiB" "Control disperso"; do
        cifra="$(sed -n "s/^$nombre: .*sin filtro, //p" <<< "$lineas")"
        if [ "$cifra" -lt 65472 ] || [ "$cifra" -ge 69632 ]; then echo "$nombre: sin filtro, $cifra bytes"; return; fi
    done
    cifra="$(sed -n 's/^Control de 64 KiB: \([0-9]*\) a .*/\1/p' <<< "$lineas")"
    if [ "$cifra" -lt 65472 ] || [ "$cifra" -ge 69632 ]; then echo "Control de 64 KiB: $cifra bytes"; return; fi
    zona="$(zona_de_la_pila)" || { echo "no se sabe la zona"; return; }
    # Times 3 over 2 is the 1.5 of R74, in whole numbers: what has to fit in the zone.
    hondas="$(grep -v -F -f <(medidas_que_no_borran | sed 's/$/: /') <<< "$lineas" | sed -n 's/^\(.*\): [0-9]* a \([0-9]*\); .*/\2 \1/p' | awk -v zona="$zona" '$1 * 3 > zona * 2' | sort -rn | paste -s -d ';' -)"
    [ -z "$hondas" ] || echo "pasan de la zona ($zona bytes) entre 1,5: $hondas"
}

# la_mas_honda <lines>: of the entries that wipe, the one that goes down the most, and the zone that comes from it.
la_mas_honda() {
    grep -v -F -f <(medidas_que_no_borran | sed 's/$/: /'; printf 'Control ') <<< "$1" | sed -n 's/^\(.*\): [0-9]* a \([0-9]*\); .*/\2 \1/p' | sort -rn |
        awk 'NR == 1 { n = $1; $1 = ""; printf "La más honda de las que borran:%s, %d bytes; por 1,5, a 4 KiB: %d KiB\n", $0, n, int((n * 3 + 8191) / 8192) * 4 }'
}
