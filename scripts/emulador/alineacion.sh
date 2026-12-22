#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): 16 KB pages, in the APK (zipalign -c -P 16: where each uncompressed .so starts) and in
# every 64-bit .so (its LOAD segments; comprobar-so.sh checks only the core's). Needs no emulator:
#
#   bash scripts/emulador/alineacion.sh Clavero.apk
#
# First the control: a copy of its .so files, stored and not aligned, must be refused.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: alineacion.sh <apk>}"
[ -f "$apk" ] || falla "No está el APK $apk."
zipalign="$(herramienta zipalign)"
# Its help exits with an error.
ayuda="$("$zipalign" 2>&1 || true)"
[[ "$ayuda" == *"-P <pagesize"* ]] || falla "Este zipalign no conoce -P (hace falta build-tools 35 o más)."

titulo "Páginas de 16 KB"
# One byte at the start moves every .so off its page.
python3 -I - "$apk" "$trabajo/mal.apk" << 'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as a, zipfile.ZipFile(sys.argv[2], "w", zipfile.ZIP_STORED) as b:
    b.writestr("x", "x")
    for n in a.namelist():
        if n.endswith(".so"):
            b.writestr(zipfile.ZipInfo(n), a.read(n))
PY
if "$zipalign" -c -P 16 4 "$trabajo/mal.apk" > /dev/null; then falla "Control: zipalign acepta un APK con las .so sin alinear."; fi
rm -f "$trabajo/mal.apk"
"$zipalign" -c -P 16 4 "$apk" > "$trabajo/zipalign.txt" 2>&1 || { tail -n 20 "$trabajo/zipalign.txt"; falla "zipalign -c -P 16 rechaza el APK."; }
di "zipalign -c -P 16 acepta el APK (y rechaza una copia sin alinear)."
py elf "$apk" || falla "Hay .so de 64 bits con segmentos LOAD alineados a menos de 16 KB."
di "Las .so de 64 bits tienen sus segmentos LOAD alineados a 16 KB."
