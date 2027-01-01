#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.12 (M-1 of its review): the SHA-256 of the .text of the three .so, in one line, to compare the ones of the APK (job
# build) with the ones that comprobar-pila-so.sh examined (job nucleo). Only the .text: it is what was read there.
#
#   bash scripts/nucleo/suma-text.sh <directory with arm64-v8a/, armeabi-v7a/ and x86_64/>
set -euo pipefail
dir="${1:?uso: suma-text.sh <directorio>}"
objcopy="${ANDROID_NDK_HOME:?}/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-objcopy"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
sale=""
for abi in arm64-v8a armeabi-v7a x86_64; do
    "$objcopy" --dump-section ".text=$tmp/$abi" "$dir/$abi/libclavero_nucleo.so" /dev/null
    [ -s "$tmp/$abi" ] || { echo "suma-text: $abi no tiene .text" >&2; exit 1; }
    suma="$(sha256sum < "$tmp/$abi")"
    sale="$sale $abi=${suma%% *}"
done
echo "${sale# }"
