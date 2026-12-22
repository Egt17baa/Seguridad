#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (task 1.9 bis; R14-2 of the director and O-7 of the Abogado): the copy of the crate twofish in
# nucleo/terceros/twofish-tablas/ is the published twofish 0.8.0 plus nucleo/terceros/twofish-tablas.patch, nothing else:
#
#   bash scripts/nucleo/comprobar-twofish.sh [--tests] [root]     (root: the repository to check; by default, this one)
#
# - git tracks exactly the eleven files listed below in nucleo/terceros, all of them regular (mode 100644), and on disk
#   there is nothing else (cargo would run a build.rs that nobody tracks).
# - The .crate of cargo's registry (fetched if it is not there) has the SHA-256 that nucleo/Cargo.lock and CAMBIOS.md give.
# - The patch only touches src/lib.rs, applies with no offset or fuzz, and the result is the copy, byte for byte; the other
#   files are the published ones. Cargo.toml and CAMBIOS.md are Clavero's: of Cargo.toml it checks that the dependencies
#   and the features are the published ones.
# - --tests also runs the crate's own tests (the official values of the Twofish paper and the chained ones) on the copy, in
#   a directory of its own under nucleo/target, with the versions of the crate's own Cargo.lock, with and without zeroize.
#
# It never writes in the copy. It fails closed: anything that is missing, does not match or cannot be read is a failure.
set -euo pipefail
export LC_ALL=C
correr_tests=0
if [ "${1:-}" = "--tests" ]; then
    correr_tests=1
    shift
fi
aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
raiz="${1:-$aqui}"
version=0.8.0
terceros="$raiz/nucleo/terceros"
copia="$terceros/twofish-tablas"
parche="$terceros/twofish-tablas.patch"
sin_cambios="CHANGELOG.md LICENSE-APACHE LICENSE-MIT README.md src/consts.rs src/tests.rs tests/mod.rs"

falla() {
    echo "comprobar-twofish: $1" >&2
    exit 1
}

esperados="$(for f in Cargo.toml CAMBIOS.md src/lib.rs $sin_cambios; do echo "nucleo/terceros/twofish-tablas/$f"; done; echo nucleo/terceros/twofish-tablas.patch)"
esperados="$(sort <<< "$esperados")"
# «mode path» of each tracked file (stage 0 only: a conflict changes the line and fails).
en_git="$(git -C "$raiz" -c core.quotePath=true ls-files -s -- nucleo/terceros | awk '{ m = $1 " " $3; sub(/^[^\t]*\t/, ""); print m " " $0 }' | sort)"
[ "$en_git" = "$(sed 's/^/100644 0 /' <<< "$esperados")" ] ||
    falla "git does not track exactly the eleven files of nucleo/terceros with mode 100644:
$(diff <(sed 's/^/100644 0 /' <<< "$esperados") <(echo "$en_git") || true)"
en_disco="$(cd "$raiz" && find nucleo/terceros ! -type d | sort)"
[ "$en_disco" = "$esperados" ] || falla "nucleo/terceros has other files on disk:
$(diff <(echo "$esperados") <(echo "$en_disco") || true)"
while IFS= read -r f; do
    [ -f "$raiz/$f" ] && [ ! -L "$raiz/$f" ] || falla "$f is not a regular file on disk"
done <<< "$esperados"

suma="$(awk '/^\[\[package\]\]$/ { n = v = "" } /^name = /{ n = $3 } /^version = /{ v = $3 } /^checksum = /{ if (n == "\"twofish\"" && v == "\"'"$version"'\"") print $3 }' "$raiz/nucleo/Cargo.lock" | tr -d '"')"
[[ "$suma" =~ ^[0-9a-f]{64}$ ]] || falla "nucleo/Cargo.lock has no single checksum of twofish $version"
grep -qF "\`$suma\`" "$copia/CAMBIOS.md" || falla "CAMBIOS.md does not give the checksum of nucleo/Cargo.lock ($suma)"

registro="${CARGO_HOME:-$HOME/.cargo}/registry/cache"
buscar() { [ ! -d "$registro" ] || find "$registro" -mindepth 2 -maxdepth 2 -name "twofish-$version.crate" -type f; }
crates="$(buscar)"
if [ -z "$crates" ]; then
    (cd "$aqui/nucleo" && cargo fetch --locked >&2)
    crates="$(buscar)"
fi
[ -n "$crates" ] || falla "no twofish-$version.crate in $registro"
crate="$(head -n 1 <<< "$crates")"
[ "$(sha256sum < "$crate" | cut -d ' ' -f 1)" = "$suma" ] || falla "$crate does not have the checksum of nucleo/Cargo.lock"

mkdir -p "$aqui/nucleo/target"
tmp="$(mktemp -d "$aqui/nucleo/target/twofish.XXXXXX")"
trap 'rm -rf "$tmp"' EXIT
tar -xzf "$crate" -C "$tmp"
original="$tmp/twofish-$version"

tocados="$(grep -E '^(---|\+\+\+|diff |rename |deleted |new file|GIT binary)' "$parche" || true)"
[ "$tocados" = "$(printf -- '--- a/src/lib.rs\n+++ b/src/lib.rs')" ] || falla "the patch does not touch exactly src/lib.rs: $tocados"
aplicado="$(patch --batch --forward --fuzz=0 --no-backup-if-mismatch --reject-file="$tmp/rechazado" -d "$original" -p1 < "$parche" 2>&1)" ||
    falla "the patch does not apply to twofish $version: $aplicado"
[ "$aplicado" = "patching file src/lib.rs" ] || falla "the patch does not apply cleanly to twofish $version: $aplicado"
cmp -s "$original/src/lib.rs" "$copia/src/lib.rs" || falla "src/lib.rs is not the published one plus the patch"
for f in $sin_cambios; do
    cmp -s "$original/$f" "$copia/$f" || falla "$f is not the published one"
done
# From [dependencies] to the end of [features]: the same in the crate as its authors wrote it and in the copy.
secciones() { awk '/^\[/{ dentro = ($0 ~ /^\[(dependencies|dev-dependencies|features)\]$/); if (!dentro && $0 !~ /^\[(package|lib|package\.metadata\.docs\.rs)\]$/) print } dentro && NF' "$1"; }
[ -n "$(secciones "$original/Cargo.toml.orig")" ] || falla "the published Cargo.toml.orig has no dependencies: the check is broken"
[ "$(secciones "$original/Cargo.toml.orig")" = "$(secciones "$copia/Cargo.toml")" ] ||
    falla "the dependencies or the features of Cargo.toml are not the published ones"
! grep -qE '^[[:space:]]*(build|links)[[:space:]]*=' "$copia/Cargo.toml" || falla "Cargo.toml has a build script"

if [ "$correr_tests" = 1 ]; then
    cp -r "$copia" "$tmp/copia"
    # The crate's own lock, with the name of the copy: the test dependencies stay pinned and never enter nucleo/Cargo.lock.
    sed 's/^name = "twofish"$/name = "twofish-tablas"/' "$original/Cargo.lock" > "$tmp/copia/Cargo.lock"
    for features in "" zeroize; do
        # As twofish 0.8.0 has them: three with the intermediate values of the paper and three chained (tests/mod.rs).
        # In $tmp, under nucleo/, so rustup uses the toolchain of nucleo/rust-toolchain.toml.
        salida="$(cd "$tmp/copia" && cargo test --locked --features "$features" --target-dir "$aqui/nucleo/target/twofish-tests" 2>&1)" ||
            falla "the crate's own tests fail on the copy (features: «$features»):
$salida"
        for t in tests::intermediate128 tests::intermediate192 tests::intermediate256 twofish_128bit_key twofish_192bit_key twofish_256bit_key; do
            grep -qxF "test $t ... ok" <<< "$salida" || falla "the test $t did not run on the copy (features: «$features»)"
        done
    done
    echo "comprobar-twofish: the crate's own tests pass on the copy (6 tests, with and without zeroize)"
fi
echo "comprobar-twofish: OK (twofish $version, SHA-256 $suma, plus twofish-tablas.patch)"
