#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.5, step 3 (R40-3): runs a whole `cargo test` of the core, in nucleo/, and fails if a binary ran no test, or if one
# of nucleo/tests did not run at all: an empty binary is green too. The CI has it in the 32-bit run under qemu, where every test but
# those of `canario` runs, and in the run with the feature `canario`.
#
#   bash ../scripts/nucleo/todos-con-tests.sh cargo test --locked --release --target armv7-unknown-linux-gnueabihf
#
# The binaries without the harness (`harness = false`) write no «test result», so each has its own line here, and a new one fails until
# it has one. Allowed with none: tests/canario.rs without its feature, tests/direcciones.rs out of armv7 (it only measures in 32 bits), and
# the documentation tests: there are none.
set -euo pipefail
[ "$#" -gt 0 ] || { echo "uso: todos-con-tests.sh <orden de cargo test>" >&2; exit 2; }
registro="$(mktemp)"
trap 'rm -f "$registro"' EXIT
"$@" 2>&1 | tee "$registro"
vacios=" "
[[ " $* " == *" --features canario "* ]] || vacios+="tests/canario.rs "
[[ " $* " == *" --target armv7-"* ]] || vacios+="tests/direcciones.rs "
esperados="$(printf 'src/lib.rs\n'; printf '%s\n' tests/*.rs)"
awk -v esperados="$esperados" -v vacios="$vacios" '
    function acaba() {
        if (quien == "") return
        if (hechos == 0 && index(vacios, " " quien " ") == 0) { print "::error::" quien ": ningún test"; mal = 1 }
        else print "  " quien ": " hechos
    }
    /^ +Running / { acaba(); quien = $2 == "unittests" ? $3 : $2; hechos = 0; visto[quien] = 1; next }
    /^ +Doc-tests / { acaba(); quien = ""; next }
    /^test result: ok\. [0-9]+ passed;/ { hechos += $4 }
    quien == "tests/pila.rs" && /^pila: [0-9]+ casos, / { hechos += $2 }
    quien == "tests/semillas.rs" && /^semillas: [0-9]+, sin fallos$/ { hechos += $2 }
    quien == "tests/direcciones.rs" && /^direcciones: cabe en un hueco de / { hechos += 1 }
    END {
        acaba()
        n = split(esperados, e, "\n")
        for (i = 1; i <= n; i++) if (!(e[i] in visto)) { print "::error::" e[i] ": no se ha ejecutado"; mal = 1 }
        exit mal
    }' "$registro"
echo "Todos los binarios han ejecutado algún test."
