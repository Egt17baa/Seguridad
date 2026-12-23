#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.8 (AD-13; I-3 of the review of P.5): what can be refused before the owner is asked to approve the signing.
#
#   GITHUB_TOKEN=… exec bash scripts/publicar/puerta.sh [--resumen]
#
# The job puerta runs it in every trusted run, with full history in the checkout and a token that only reads; and firma and
# publicar again, as their first step, because an approval may come late, with a newer version out (P8-1 of the review of P.8).
# --resumen, only in puerta: writes in the summary, the page with the button, what each approval does. The commit is on
# main, and the environments firma and publicacion exist, ask for a reviewer and are limited to some branches and tags: GitHub
# makes one that is missing with no protection. On a v* tag, also: it is a version that can go up (check-tag-order.sh), it is
# the versionName, it still is that commit in GitHub, its notes are inside it and it has no release (publicar.py --solo-mirar;
# that token does not see drafts, publicar does). What the notes say is checked by NotasDeVersionTest, which firma waits for
# too. It needs the variables of Actions. Exit 0 only if everything holds.
#
# Signing only from main (audit 1.3.0, CADENAS-6) stops an honest mistake, a tag on another branch. It does not stop someone
# who can rewrite this file on main or merge into main: that is up to the GitHub settings (README, «Entorno de firma»).
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
falla() { echo "::error::puerta: $*"; exit 1; }
case "$*" in "") resumen=/dev/null ;; --resumen) resumen="${GITHUB_STEP_SUMMARY:?}" ;; *) falla "uso: puerta.sh [--resumen]" ;; esac

sha="${GITHUB_SHA:-}"
ref="${GITHUB_REF:-}"
[[ "$sha" =~ ^[0-9a-f]{40}$ ]] || falla "GITHUB_SHA no es un commit entero"
[ "$(git rev-parse HEAD)" = "$sha" ] || falla "el código descargado no es el commit $sha"
# The whole name (AP-1 of the audit of part P): git reads the short origin/main as a tag of that name first. With no such branch it
# fails too.
git merge-base --is-ancestor "$sha" refs/remotes/origin/main || falla "el commit $sha no está en main: solo se firma lo que ya está en main"

# H-1 of the review of P.10: approving firma must not publish. Before the exit of main, so it is seen by hand and not on the day
# of the tag.
for entorno in firma publicacion; do
    python3 -I scripts/publicar/publicar.py --mirar-entorno "$entorno" --api "${GITHUB_API_URL:?}" --repo "${GITHUB_REPOSITORY:?}"
done

case "$ref" in
    refs/heads/main)
        echo "puerta: $sha está en main. Sin etiqueta: se firma y no se publica nada."
        printf '### Una aprobación: firmar\n\nCommit `%s`, de `main`. Se firma y no se publica nada. Aprueba solo lo que hayas lanzado tú.\n' "$sha" >> "$resumen"
        exit 0 ;;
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
if ! git diff --quiet "$sha" refs/remotes/origin/main -- .github/workflows; then
    echo "::warning::puerta: main ha cambiado .github/workflows después de $sha. GitHub podría no dejar crear la release: si pasa, no se publica nada."
fi

python3 -I scripts/publicar/publicar.py --solo-mirar --api "${GITHUB_API_URL:?}" --repo "${GITHUB_REPOSITORY:?}" --etiqueta "$tag"

cat >> "$resumen" << FIN
### Clavero $version: dos aprobaciones

Commit \`$sha\`, etiqueta \`$tag\`. Aprueba solo lo que hayas lanzado tú.

1. **firma**: firma el APK de Clavero $version. No publica nada.
2. **publicacion**: publica Clavero $version en *Releases*. No tiene vuelta atrás.

El SHA-256 del APK sin firmar está en el resumen de **build**, y el del firmado, en el de **comprobar-firma**.
FIN
