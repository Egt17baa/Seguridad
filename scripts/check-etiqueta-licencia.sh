#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (task 1.7 bis, RB-3 of the director's brief): the tag apache-2.0-final is in origin, annotated, on the
# commit that NOTICE names as the last one published under Apache-2.0 («including commit <hash> (tag
# apache-2.0-final)»). The Abogado's addendum (O-10) asks for the tag in origin before the PR of the licence change is
# merged; this check turns that into a red required job until the owner pushes it. It keeps running on every later PR,
# so a tag that is deleted or moved is seen.
#
#   bash scripts/check-etiqueta-licencia.sh
#
# It needs git and network to origin (the CI job has both through its checkout). For its own test only
# (LicenciaGplTest), with ETIQUETA_PRUEBA=1, ETIQUETA_NOTICE is read instead of the repository's NOTICE and
# ETIQUETA_REMOTO is asked instead of origin; without ETIQUETA_PRUEBA=1 both are ignored.
set -euo pipefail

raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
notice="$raiz/NOTICE"
remoto="origin"
if [ "${ETIQUETA_PRUEBA:-}" = "1" ]; then
    notice="${ETIQUETA_NOTICE:-$notice}"
    remoto="${ETIQUETA_REMOTO:-$remoto}"
fi
etiqueta="apache-2.0-final"

falla() {
    echo "check-etiqueta-licencia: $*" >&2
    exit 1
}

[ -r "$notice" ] || falla "cannot read NOTICE ($notice)"

# The hash may be wrapped onto the next line: every run of spacing counts as one space.
hashes="$(tr -s '[:space:]' ' ' < "$notice" \
    | grep -oE "commit [0-9a-f]{40} \(tag $etiqueta\)" \
    | awk '{ print $2 }' | sort -u)" || true
cuantos="$(printf '%s' "$hashes" | grep -c . || true)"
[ "$cuantos" = "1" ] || falla "NOTICE must name exactly one commit as «commit <40 hex> (tag $etiqueta)»; it names $cuantos"
esperado="$hashes"

# The annotated tag, peeled to its commit. A lightweight tag has no «^{}» line.
pelada="$(git -C "$raiz" ls-remote --tags "$remoto" "refs/tags/$etiqueta^{}")" \
    || falla "cannot ask $remoto for its tags"
if [ -z "$pelada" ]; then
    ligera="$(git -C "$raiz" ls-remote --tags "$remoto" "refs/tags/$etiqueta")" \
        || falla "cannot ask $remoto for its tags"
    if [ -n "$ligera" ]; then
        falla "the tag $etiqueta in $remoto is not an annotated tag; it must be (RB-3)"
    fi
    falla "the tag $etiqueta is not in $remoto yet. It goes on commit $esperado, which NOTICE names, and is pushed by the owner (RB-3)"
fi
[ "$(printf '%s\n' "$pelada" | wc -l)" = "1" ] || falla "$remoto has more than one ref named $etiqueta"
real="$(printf '%s' "$pelada" | awk '{ print $1 }')"
[ "$real" = "$esperado" ] \
    || falla "the tag $etiqueta in $remoto points to $real, but NOTICE names $esperado"

echo "check-etiqueta-licencia: OK, the tag $etiqueta in $remoto is annotated and on $esperado, the commit NOTICE names"
