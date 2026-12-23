#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 2.1.2, R-30 (and its fix round 1: I-1, m-1, m-2, m-3): the CI signs a v* tag only if it is a version that can go up.
#
#   GITHUB_REF_NAME=v2.1.2 GITHUB_SHA=<commit> bash scripts/check-tag-order.sh
#
# Run by scripts/publicar/puerta.sh (the job puerta of .github/workflows/build-apk.yml), on a pushed v* tag, before the
# signing is approved. The tags must already be in the checkout (fetch-depth 0, then git fetch --tags --force there).
#
# Fails (exit 1) if:
#   - the tag is not exactly vX.Y.Z (lower-case v, three numbers without leading zeros, round 2, m-A): vprueba,
#     v2.1.2-rc1, v2.01.1 or V2.1.0 are never signed;
#   - another vX.Y.Z tag is as new or newer (sort -V, as git's v:refname);
#   - the commit is not a descendant of the commit of every earlier vX.Y.Z tag (final review, B2-1).
# Only vX.Y.Z tags count as earlier versions: a V2.1.0 in upper case, a v2.1.2-rc1 or a v2.01.1 is ignored, so none
# blocks the next version. With no earlier vX.Y.Z tag, the first one passes.
set -euo pipefail

tag="${GITHUB_REF_NAME:-}"
sha="${GITHUB_SHA:-}"
[ -n "$tag" ] && [ -n "$sha" ] || { echo "::error::check-tag-order: faltan GITHUB_REF_NAME o GITHUB_SHA."; exit 1; }

re='^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'
if ! [[ "$tag" =~ $re ]]; then
  echo "::error::La etiqueta $tag no es de la forma vX.Y.Z: no se firma."
  exit 1
fi

# The earlier versions: every vX.Y.Z tag but this one (fixed string, whole line), newest first. Read whole, without
# head in a pipe, so that pipefail never sees a SIGPIPE.
all="$(git tag -l --sort=-v:refname)"
earlier="$(printf '%s\n' "$all" | { grep -E "$re" || true; } | { grep -vxF -- "$tag" || true; })"
prev="${earlier%%$'\n'*}"

if [ -z "$prev" ]; then
  echo "La etiqueta $tag es mayor que la anterior (ninguna)."
  exit 0
fi

if [ "$(printf '%s\n%s\n' "$prev" "$tag" | sort -V | tail -1)" != "$tag" ]; then
  echo "::error::La etiqueta $tag no es mayor que $prev: no se firma."
  exit 1
fi

# Final review of 2.1.2, B2-1: the commit descends from the commit of every earlier vX.Y.Z, not only the newest one. A
# wrong tag that its own run refused stays in the repository; with only the newest as reference, a second wrong tag on
# an old commit of main would pass. The tags match $re, so splitting $earlier on blanks is safe (no blank, no glob).
for t in $earlier; do
  if ! git merge-base --is-ancestor "refs/tags/$t^{commit}" "$sha"; then
    echo "::error::El commit $sha de $tag no desciende del de $t: no se firma."
    exit 1
  fi
done

echo "La etiqueta $tag es mayor que la anterior ($prev) y su commit desciende del de $prev."
