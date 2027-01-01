#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 3, task 3.12: how comprobar-pila-so.sh reads what `llvm-objdump -d -C` says of a .so of the core, on its input. It is used with
# `source`, also by WorkflowHardeningTest, which gives it the functions that have to be refused. Any awk.

# saltos_de: for each function, «name<TAB>what it calls or jumps to, in order, with |». Besides a name:
#   *        by a register or a table, or anything that writes pc on armv7 and is not a return;
#   dentro   to a place of the same function;
#   ?        before a name, only if a condition holds; alone, a condition that is not a jump (the `it` of Thumb, a return with one).
# 0xd4d4 is what the linker of armv7 fills with, and also a `bmi`: it is not read only after what never goes on (a return, a jump with no
# condition) or after another one.
saltos_de() {
    sed -E 's/ \(?\.llvm\.[0-9]+\)?//; s/clavero_nucleo:://g' | awk -F '\t' '
        function acaba() { if (quien != "") print quien "\t" dice }
        function apunta(a) { dice = dice (dice == "" ? "" : "|") a }
        BEGIN { cc = "(eq|ne|hs|cs|lo|cc|mi|pl|vs|vc|hi|ls|ge|lt|gt|le)" }
        /^[0-9a-f]+ <.*>:$/ { acaba(); quien = $0; sub(/^[0-9a-f]+ </, "", quien); sub(/>:$/, "", quien); dice = ""; fin = 0; next }
        NF < 2 || ($1 ~ /: d4d4 *$/ && fin) { next }
        {
            fin = 0
            m = $2; gsub(/ /, "", m); sub(/\.[wn]$/, "", m); o = $3
            if (m ~ /^it[te]*$/) { apunta("?"); next }
            if (m !~ /^(str|stm|push|cmp|cmn|tst|teq)/ && (o ~ /^pc(,|$)/ || (m ~ /^(pop|ldm)/ && o ~ /[{ -]pc}/))) {
                if (m == "pop" || (m ~ /^ldm(ia|fd)?$/ && o ~ /^sp!/) || (m == "ldr" && o ~ /^pc, \[sp\], #/) || (m == "mov" && o ~ /^pc, lr *$/)) { fin = 1; next }
                apunta("*"); next
            }
            si = m ~ ("^(b|bl|blx|bx|bxj)" cc "$") || m ~ /^(bc?\.[a-z]+|cbn?z|tbn?z|loopn?e?)$/ || (m ~ /^j[a-z]+$/ && m !~ /^jmp[ql]?$/)
            if (!si && m !~ /^(b|bl|blx|bx|bxj|blr|br|blra[ab]z?|bra[ab]z?|tbb|tbh|l?call[ql]?|l?jmp[ql]?|notrack)$/) next
            if (m ~ /^bx/ && o ~ /^lr/) { if (si) apunta("?"); else fin = 1; next }
            if (m == "notrack" || o ~ /^\*/ || o !~ /</) a = "*"
            else {
                a = o; sub(/^[^<]*</, "", a); sub(/>[^>]*$/, "", a); sub(/\+0x[0-9a-f]+$/, "", a)
                if (a == quien) a = "dentro"
            }
            apunta((si ? "?" : "") a)
            fin = m ~ /^(b|bx|br|jmp[ql]?)$/
        }
        END { acaba() }'
}

# no_borra <file of saltos_de> <function>: why that entry does not wipe as it has to, or nothing.
no_borra() {
    local dice
    dice="$(awk -F '\t' -v f="$2" '$1 == f { print $2; n++ } END { if (n != 1) print "veces que está: " n + 0 }' "$1")"
    case "$dice" in
        *"|"*"|"*) echo "llama a más: $dice" ;;
        "pila::trabajo::<"*"$2::{closure"*"|pila::borrar_pila") ;;
        *) echo "no es «trabajo y borrar_pila»: $dice" ;;
    esac
}

# no_pone_a_cero <bytes of the zone>: why poner_a_cero does not wipe them, or nothing. Its frame is what it gives back to sp at the end and, on
# x86_64, the 128 bytes of the red zone if it writes below sp; so it has only one way out, or the frame would be added twice. The store in a
# loop is not the one to (sp), which is how a big frame touches its new pages. How far that loop goes is not read here: tests/pila.rs wants
# the whole zone at zero.
no_pone_a_cero() {
    awk -F '\t' -v zona="$1" '
        function hex(s,   i, n) { s = tolower(s); sub(/^0x/, "", s); n = 0; for (i = 1; i <= length(s); i++) n = n * 16 + index("0123456789abcdef", substr(s, i, 1)) - 1; return n }
        /^[0-9a-f]+ <.*>:$/ { dentro = $0 ~ /[<:]pila::poner_a_cero( \(?\.llvm\.[0-9]+\)?)?>:$/; veces += dentro; next }
        !dentro || NF < 2 { next }
        {
            aqui = $1; sub(/^ */, "", aqui); sub(/:.*/, "", aqui); aqui = hex(aqui)
            m = $2; gsub(/ /, "", m); sub(/\.w$/, "", m); o = $3; sub(/ *(\/\/|@|# imm).*$/, "", o)
            if (m ~ /^(add|addw|addq)$/ && (o ~ /^sp, (sp, )?#0x[0-9a-f]+(, lsl #12)?$/ || o ~ /^\$0x[0-9a-f]+, %rsp$/)) {
                n = o; sub(/^[^0]*0x/, "", n); sub(/,.*/, "", n); n = hex(n)
                marco += o ~ /lsl #12$/ ? n * 4096 : n
            }
            if (m ~ /^v?mov/ && o ~ /[ ,]-0x[0-9a-f]+\(%rsp[^()]*\)$/) roja = 128
            if (m ~ /^ret[ql]?$/ || (m ~ /^bx/ && o ~ /^lr/) || o ~ /^pc(,|$)/ || (m ~ /^(pop|ldm)/ && o ~ /[{ -]pc}/)) salidas++
            if ((m ~ /^st/ && o !~ /\[sp[],]/) || (m ~ /^v?mov/ && o ~ /\)$/ && o !~ /[ ,]\(%rsp\)$/)) guarda[++g] = aqui
            if (m ~ /^(b(eq|ne|hs|cs|lo|cc|mi|pl|hi|ls|ge|lt|gt|le)|b\.[a-z]+|cbnz|jn?[a-z]+)$/ && m !~ /^jmp/ && match(o, /0x[0-9a-f]+ </)) {
                a = hex(substr(o, RSTART, RLENGTH - 2))
                for (i = 1; i <= g; i++) if (a <= guarda[i] && guarda[i] < aqui) bucle = 1
            }
        }
        END {
            if (veces != 1) print "veces que está: " veces + 0
            else if (salidas != 1) print "salidas que tiene: " salidas + 0
            else if (marco + roja < zona) print "su marco es de " marco + roja " bytes y la zona, de " zona
            else if (!bucle) print "no escribe en un bucle"
        }'
}
