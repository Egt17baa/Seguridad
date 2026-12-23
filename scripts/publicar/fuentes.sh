#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.6 (O-7, RP-25): the source code that is published with each version, as files.
#
#   bash scripts/publicar/fuentes.sh <commit> <X.Y.Z> <folder>    writes the four files in <folder>
#   bash scripts/publicar/fuentes.sh --control [<commit>]         proves that a bad archive is refused; writes nothing
#
# Clavero-X.Y.Z-source.tar.gz (git archive of the commit), its .sha256, LICENSE.txt and NOTICE.txt, all of them from the
# commit and never from the working tree. The same commit always gives the same bytes. Before it is given, the archive is read
# again: exactly the files of the commit, each with its content and its mode, owned by root, with the date of the commit, and
# nothing else (no name or path of the machine that makes it). Exits 1, with no archive, if something does not hold.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
falla() { echo "fuentes: $*" >&2; exit 1; }

# What the licence asks for (O-7; O-1 of the Abogado for the start of parts P and 0 bis) and what says how to build it. With a
# final «/», a folder with something in it.
exigidos=(
    LICENSE NOTICE LICENSES/Apache-2.0.txt app/src/main/assets/licenses/
    nucleo/terceros/twofish-tablas/LICENSE-APACHE nucleo/terceros/twofish-tablas/LICENSE-MIT
    nucleo/Cargo.toml nucleo/Cargo.lock nucleo/rust-toolchain.toml nucleo/src/
    gradlew gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties gradle/verification-metadata.xml
    settings.gradle.kts app/build.gradle.kts sdk-versions.properties
)

# The settings of whoever runs it change nothing: neither the modes, nor the line ends, nor the attributes.
g() { git -C "$raiz" -c tar.umask=0022 -c core.autocrlf=false -c core.eol=lf -c core.attributesFile=/dev/null "$@"; }

# comprueba <commit> <X.Y.Z> <archive>: the problems of the archive, one per line; 1 if there is any.
comprueba() {
    g ls-tree -r -z --full-tree "$1" > "$t/lista"
    python3 -I - "$3" "$t/lista" "$1" "$(g show -s --format=%ct "$1")" "Clavero-$2/" "${exigidos[@]}" << 'PY'
import hashlib
import sys
import tarfile
import zlib

ruta, lista, commit, fecha, prefijo, *exigidos = sys.argv[1:]
males, git, leidos = [], {}, {}
for linea in open(lista, "rb").read().split(b"\0")[:-1]:
    datos, nombre = linea.split(b"\t", 1)
    modo, _, huella = datos.decode().split()
    nombre = nombre.decode()
    if modo not in ("100644", "100755"):
        males.append(f"{nombre} no es un archivo normal en Git ({modo})")
    git[nombre] = (modo == "100755", huella)
for e in exigidos:
    if not any(n.startswith(e) for n in git) if e.endswith("/") else e not in git:
        males.append(f"falta {e}")
if open(ruta, "rb").read(9)[3:8] != b"\0" * 5:
    males.append("el gzip lleva un nombre o una fecha")
try:
    with tarfile.open(ruta, "r:gz") as tar:
        carpetas = {prefijo.rstrip("/")} | {prefijo + n[:i] for n in git for i, c in enumerate(n) if c == "/"}
        if tar.pax_headers != {"comment": commit}:
            males.append(f"la cabecera del archivo no es solo su commit: {tar.pax_headers}")
        for m in tar:
            if (m.uid, m.gid, m.uname, m.gname, m.mtime) != (0, 0, "root", "root", int(fecha)):
                males.append(f"{m.name} lleva un dueño o una fecha que no son los del commit")
            if set(m.pax_headers) - {"comment", "path"}:
                males.append(f"{m.name} lleva datos de más: {sorted(m.pax_headers)}")
            if m.isdir() and m.name in carpetas:
                continue
            nombre = m.name[len(prefijo):]
            if not m.isreg() or not m.name.startswith(prefijo) or nombre in leidos:
                males.append(f"{m.name} no es un archivo del commit")
                continue
            datos = tar.extractfile(m).read()
            leidos[nombre] = (m.mode == 0o755, hashlib.sha1(b"blob %d\0" % len(datos) + datos).hexdigest())
            if m.mode not in (0o644, 0o755):
                males.append(f"{nombre} tiene otros permisos: {m.mode:o}")
        final = tar.offset
    # tarfile stops at the first empty block, and gzip goes on with whatever comes after: nothing of that is in the lists.
    z = zlib.decompressobj(31)
    if z.decompress(open(ruta, "rb").read())[final:].strip(b"\0"):
        males.append("lleva algo detrás de su final")
    if not z.eof or z.unused_data:
        males.append("lleva algo detrás del gzip")
except (tarfile.TarError, OSError, EOFError, zlib.error) as e:
    males.append(f"no se puede leer: {e}")
males += [f"{n} está en el commit y no en el archivo" for n in sorted(git.keys() - leidos.keys())]
males += [f"{n} está en el archivo y no en el commit" for n in sorted(leidos.keys() - git.keys())]
males += [f"{n} no es como en el commit" for n in sorted(git.keys() & leidos.keys()) if git[n] != leidos[n]]
for m in males[:40]:
    print(f"fuentes: {m}", file=sys.stderr)
if len(males) > 40:
    print(f"fuentes: y {len(males) - 40} más", file=sys.stderr)
sys.exit(1 if males else 0)
PY
}

# archiva <commit> <X.Y.Z> <archive>
archiva() { g archive --format=tar --prefix="Clavero-$2/" "$1" | gzip -n -9 > "$3"; }

version_de() { g show "$1:app/build.gradle.kts" | sed -n 's/^ *versionName = "\(.*\)"$/\1/p'; }

t="$(mktemp -d)"
trap 'rm -rf -- "$t"' EXIT

if [ "${1:-}" != --control ]; then
    [ $# -eq 3 ] || falla "uso: fuentes.sh <commit> <X.Y.Z> <carpeta> | --control [<commit>]"
    commit="$(g rev-parse --verify --quiet "$1^{commit}")" || falla "no hay ningún commit $1"
    [[ "$2" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || falla "$2 no es X.Y.Z"
    [ "$(version_de "$commit")" = "$2" ] || falla "$2 no es la versión de ese commit ($(version_de "$commit"))"
    nombre="Clavero-$2-source.tar.gz"
    archiva "$commit" "$2" "$t/$nombre"
    comprueba "$commit" "$2" "$t/$nombre" || falla "el archivo de fuentes no es el commit $commit entero: no se da"
    (cd "$t" && sha256sum "$nombre" > "$nombre.sha256")
    g cat-file blob "$commit:LICENSE" > "$t/LICENSE.txt"
    g cat-file blob "$commit:NOTICE" > "$t/NOTICE.txt"
    mkdir -p "$3"
    cp -- "$t/$nombre" "$t/$nombre.sha256" "$t/LICENSE.txt" "$t/NOTICE.txt" "$3/"
    echo "fuentes: $3/$nombre, de $commit, con $(tr -cd '\0' < "$t/lista" | wc -c) archivos"
    exit 0
fi

commit="$(g rev-parse --verify --quiet "${2:-HEAD}^{commit}")" || falla "no hay ningún commit ${2:-HEAD}"
version="$(version_de "$commit")"
casos=0
mal=0
# rechaza <case> <reason> <commit> <archive>: comprueba has to refuse it, and for that reason.
rechaza() {
    casos=$((casos + 1))
    local salida
    if salida="$(comprueba "$3" "$version" "$4" 2>&1)"; then
        echo "  $1: MAL. Lo acepta." >&2
        mal=$((mal + 1))
    elif ! grep -qF -- "$2" <<< "$salida"; then
        echo "  $1: MAL. Lo rechaza, pero no por «$2»: $salida" >&2
        mal=$((mal + 1))
    else
        echo "  $1: bien"
    fi
}

archiva "$commit" "$version" "$t/uno"
comprueba "$commit" "$version" "$t/uno" || falla "el archivo de $commit no pasa su propia comprobación"

# The same bytes, whatever the settings of who runs it.
casos=$((casos + 1))
(umask 077; cd /; export TZ=Asia/Tokyo LC_ALL=C GIT_CONFIG_COUNT=2 GIT_CONFIG_KEY_0=tar.umask GIT_CONFIG_VALUE_0=0077 GIT_CONFIG_KEY_1=core.autocrlf GIT_CONFIG_VALUE_1=true
    archiva "$commit" "$version" "$t/dos")
if cmp -s "$t/uno" "$t/dos"; then echo "  dos_veces: bien"; else echo "  dos_veces: MAL. El mismo commit da dos archivos distintos." >&2; mal=$((mal + 1)); fi

# Commits without something the archive must have. They live in objects that are thrown away: the repository is not touched.
export GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_OBJECT_DIRECTORY GIT_INDEX_FILE
GIT_ALTERNATE_OBJECT_DIRECTORIES="$(cd "$raiz" && realpath "$(git rev-parse --git-path objects)")"
GIT_OBJECT_DIRECTORY="$t/objetos"
GIT_INDEX_FILE="$t/indice"
mkdir "$t/objetos"
sin() {
    g read-tree "$commit"
    g rm -r -q --cached -- "${1%/}"
    g -c user.name=x -c user.email=x@example.invalid commit-tree -m x "$(g write-tree)"
}
for e in "${exigidos[@]}"; do
    [ "$e" != app/build.gradle.kts ] || continue
    otro="$(sin "$e")"
    archiva "$otro" "$version" "$t/tres"
    rechaza "sin_$e" "falta $e" "$otro" "$t/tres"
done

# Archives that are not the commit.
python3 -I - "$t/uno" "$t" "Clavero-$version/" << 'PY'
import copy
import gzip
import io
import sys
import tarfile

uno, t, prefijo = sys.argv[1:]


def otro(caso, cambia):
    with tarfile.open(uno, "r:gz") as a, gzip.GzipFile("", "wb", 1, open(f"{t}/{caso}.gz", "wb"), 0) as z, \
            tarfile.open(fileobj=z, mode="w", format=tarfile.PAX_FORMAT, pax_headers=a.pax_headers) as b:
        for m in a:
            datos = a.extractfile(m).read() if m.isreg() else None
            m = copy.copy(m)
            m.pax_headers = {}
            r = cambia(m, datos)
            for m, datos in r if isinstance(r, list) else [r] if r else []:
                b.addfile(m, None if datos is None else io.BytesIO(datos))


def es(m, nombre):
    return m.name == prefijo + nombre


def de_mas(m, datos):
    if not es(m, "NOTICE"):
        return m, datos
    n = copy.copy(m)
    n.name, n.size = prefijo + "notas.txt", 1
    return [(m, datos), (n, b"x")]


def cambiado(m, datos):
    return (m, bytes([datos[0] ^ 1]) + datos[1:]) if es(m, "NOTICE") else (m, datos)


def con_usuario(m, datos):
    if es(m, "NOTICE"):
        m.uname = "alguien"
    return m, datos


otro("sin_nucleo", lambda m, d: None if m.name.startswith(prefijo + "nucleo/") else (m, d))
otro("de_mas", de_mas)
otro("cambiado", cambiado)
otro("con_usuario", con_usuario)
with gzip.open(uno) as a, gzip.GzipFile("", "wb", 1, open(f"{t}/detras.gz", "wb"), 0) as z:
    z.write(a.read() + b"notas" + bytes(507))
with open(uno, "rb") as a, open(f"{t}/detras_del_gzip.gz", "wb") as b:
    b.write(a.read() + gzip.compress(bytes(512), mtime=0))
PY
rechaza archivo_sin_nucleo "nucleo/Cargo.toml está en el commit y no en el archivo" "$commit" "$t/sin_nucleo.gz"
rechaza archivo_con_algo_de_mas "notas.txt está en el archivo y no en el commit" "$commit" "$t/de_mas.gz"
rechaza archivo_cambiado "NOTICE no es como en el commit" "$commit" "$t/cambiado.gz"
rechaza archivo_con_un_usuario "NOTICE lleva un dueño" "$commit" "$t/con_usuario.gz"
rechaza archivo_con_algo_detras_del_final "lleva algo detrás de su final" "$commit" "$t/detras.gz"
rechaza archivo_con_algo_detras_del_gzip "lleva algo detrás del gzip" "$commit" "$t/detras_del_gzip.gz"
[ "$mal" -eq 0 ] || falla "$mal de $casos casos, mal"
echo "Control del archivo de fuentes: $casos casos, bien."
