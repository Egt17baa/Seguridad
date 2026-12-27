#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.5, step 2: how deep the stack goes in the entries of the bridge on x86_64 and, under qemu, on arm64 and armv7. By
# hand; the CI measures the same on ART (scripts/emulador/pila.sh).
#
#   bash scripts/nucleo/pila-puente.sh
#
# It needs what the run under qemu of the job nucleo needs (qemu-user and the two cross gcc) and the headers of a JDK, for jni.h.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../../nucleo"
# shellcheck source=scripts/nucleo/pila-entradas.sh
source ../scripts/nucleo/pila-entradas.sh
jdk="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
export CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=aarch64-linux-gnu-gcc CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_LINKER=arm-linux-gnueabihf-gcc
# mide <target of cargo> <gcc> <what runs it>
mide() {
    cargo build --quiet --locked --release --features canario --target "$1" --target-dir target/pila-puente
    "$2" -Wall -Wextra -Werror -O1 -I"$jdk/include" -I"$jdk/include/linux" ../scripts/nucleo/pila-puente.c -o "$tmp/$1" -ldl -lpthread
    echo "== $1"
    # shellcheck disable=SC2086
    $3 "$tmp/$1" "target/pila-puente/$1/release/libclavero_nucleo.so" | tee "$tmp/sale"
    [ "$(tail -n 1 "$tmp/sale")" = FIN ] || { echo "no acaba bien" >&2; exit 1; }
    mal="$(mal_la_pila "$(sed '$d' "$tmp/sale")")"
    [ -z "$mal" ] || { echo "$1: $mal" >&2; exit 1; }
}
mide x86_64-unknown-linux-gnu gcc ""
mide aarch64-unknown-linux-gnu aarch64-linux-gnu-gcc "qemu-aarch64 -cpu max -L /usr/aarch64-linux-gnu"
mide armv7-unknown-linux-gnueabihf arm-linux-gnueabihf-gcc "qemu-arm -cpu max -L /usr/arm-linux-gnueabihf"
