#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.8 (AD-13; I-3 of the review of P.5): what can be refused before the owner is asked to approve the signing.
#
#   GITHUB_TOKEN=… exec bash scripts/publicar/puerta.sh
#
# The job puerta runs it in every trusted run, with full history in the checkout and a token that only reads. The commit is on
# main. On a v* tag, also: it is a version that can go up (check-tag-order.sh), it is the versionName, it still is that commit in
# GitHub, its notes are inside it and it has no release (publicar.py --solo-mirar; that token does not see drafts, publicar
# does). What the notes say is checked by NotasDeVersionTest, which firma waits for too. It needs the variables of Actions. Exit
# 0 only if everything holds.
#
# Signing only from main (audit 1.3.0, CADENAS-6) stops an honest mistake, a tag on another branch. It does not stop someone
# who can rewrite this file on main or merge into main: that is up to the GitHub settings (README, «Entorno de firma»).
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
falla() { echo "::error::puerta: $*"; exit 1; }

sha="${GITHUB_SHA:-}"
ref="${GITHUB_REF:-}"
[[ "$sha" =~ ^[0-9a-f]{40}$ ]] || falla "GITHUB_SHA no es un commit entero"
[ "$(git rev-parse HEAD)" = "$sha" ] || falla "el código descargado no es el commit $sha"
# With no origin/main it fails too.
git merge-base --is-ancestor "$sha" origin/main || falla "el commit $sha no está en main: solo se firma lo que ya está en main"

case "$ref" in
    refs/heads/main) echo "puerta: $sha está en main. Sin etiqueta: se firma y no se publica nada."; exit 0 ;;
    refs/tags/v*) tag="${ref#refs/tags/}" ;;
    *) falla "$ref no es ni main ni una etiqueta v*" ;;
esac

# The checkout already has every tag; this makes sure, and a failure stops the job.
git fetch --quiet --tags --force origin
GITHUB_REF_NAME="$tag" bash scripts/check-tag-order.sh
[ "$(git rev-parse --verify --quiet "refs/tags/$tag^{commit}")" = "$sha" ] || falla "la etiqueta $tag ya no es el commit $sha en GitHub"

version="$(git cat-file blob "$sha:app/build.gradle.kts" | sed -n 's/^ *versionName = "\(.*\)"$/\1/p')"
[ "$version" = "${tag#v}" ] || falla "la etiqueta $tag no es el versionName de app/build.gradle.kts ($version)"

notas="docs/versiones/$tag.md"
[[ "$(git ls-tree "$sha" -- "$notas")" == 100644\ blob\ * ]] || falla "falta $notas en el commit"
[ "$(git cat-file -s "$sha:$notas")" -gt 0 ] || falla "$notas está vacío"

# The documentation of the API: a token without the permission of the workflows (the one of a run never has it) may not make a
# release of a commit whose .github/workflows is not that of the main branch.
if ! git diff --quiet "$sha" origin/main -- .github/workflows; then
    echo "::warning::puerta: main ha cambiado .github/workflows después de $sha. GitHub podría no dejar crear la release: si pasa, no se publica nada."
fi

exec python3 -I scripts/publicar/publicar.py --solo-mirar --api "${GITHUB_API_URL:?}" --repo "${GITHUB_REPOSITORY:?}" --etiqueta "$tag"
