#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 0 (task 0.9, M-11): the oracle. Copies the Kotlin core of v2.1.2 into the tests, under the package
# app.seguridad.oraculo, so every part of 3.0 can compare the Rust core with what 2.1.2 did (differential tests).
#
#   bash scripts/nucleo/copiar-oraculo.sh
#
# What it copies, from `git show v2.1.2:`: crypto/, vault/, imports/, health/, tools/, core/ and settings/ (with their
# *Texts.kt), and the transitive closure of what they import from other packages of the app. A file that imports
# Android (android.* or androidx.*), or something that is left out, is left out too, and listed. Only the package line
# and the references to the copied packages change (app.seguridad.X → app.seguridad.oraculo.X). It writes the SHA-256
# of each copied file in app/src/test/resources/oraculo.sha256, which OraculoTest checks: the oracle never changes.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$raiz"
git rev-parse -q --verify "v2.1.2^{commit}" > /dev/null || { echo "copiar-oraculo: no tag v2.1.2 (git fetch origin tag v2.1.2)" >&2; exit 1; }
python3 -I - "$raiz" <<'PY'
import hashlib, os, re, shutil, subprocess, sys

raiz = sys.argv[1]
TAG = "v2.1.2"
BASE = "app/src/main/java/app/seguridad/"
DESTINO = os.path.join(raiz, "app/src/test/java/app/seguridad/oraculo")
SUMAS = os.path.join(raiz, "app/src/test/resources/oraculo.sha256")
INICIO = ["crypto", "vault", "imports", "health", "tools", "core", "settings"]

def git(*args):
    return subprocess.run(["git", *args], cwd=raiz, check=True, capture_output=True).stdout

todos = [p for p in git("ls-tree", "-r", "--name-only", TAG, BASE).decode().split("\n") if p.endswith(".kt")]
fuente = {p: git("show", f"{TAG}:{p}").decode("utf-8") for p in todos}

def paquete(p):
    rel = p[len(BASE):]
    return os.path.dirname(rel).replace("/", ".")  # "" for the top level

def importa_android(t):
    return re.search(r"(?m)^import androidx?\.", t) is not None

# `fun interface Foo` declares Foo: it goes before `fun`, which would read `interface` as the name (code-review).
TOP = re.compile(r"(?m)^(?:(?:private|internal|public|data|sealed|enum|abstract|open|inline|value|const|annotation)\s+)*"
                 r"(?:fun\s+interface|class|object|interface|fun|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[A-Za-z_][\w.]*\.)?([A-Za-z_]\w*)")

def declara(t):
    return set(TOP.findall(t))

def referencias(t):
    """(package, symbol) of each import of the app. Only imports: a name written in full in the code is not followed
    (v2.1.2 has none that leads out of the copied packages; the oracle compiles, which proves it)."""
    imps = set()
    for m in re.finditer(r"(?m)^import app\.seguridad\.([\w.]+)", t):
        partes = m.group(1).split(".")
        pk = ".".join(p for p in partes if p[:1].islower())
        sim = next((p for p in partes if p[:1].isupper()), partes[-1])
        if not any(p[:1].isupper() for p in partes):  # a top-level function or value: package.name
            pk, sim = ".".join(partes[:-1]), partes[-1]
        imps.add((pk, sim))
    return imps

# 1. The closure of packages: the start ones plus every package of the app their files import.
paquetes = set(INICIO)
while True:
    nuevos = set()
    for p, t in fuente.items():
        if paquete(p).split(".")[0] in paquetes:
            for pk, _ in referencias(t):
                if pk and pk.split(".")[0] not in paquetes and pk.split(".")[0] not in ("ui", "android"):
                    nuevos.add(pk.split(".")[0])
    if not nuevos:
        break
    paquetes |= nuevos

dentro = {p for p in fuente if paquete(p).split(".")[0] in paquetes}
fuera = {}  # file → why
for p in sorted(dentro):
    if importa_android(fuente[p]):
        fuera[p] = "importa Android"

# 2. Leave out, until nothing changes, every file that imports from a package that is not copied (ui, android, the
# top level) or from a left-out file's package and name. Package-level and import-level: the same-package uses of a
# left-out file are caught by the compiler (jvm-check), and the list below would then name it.
while True:
    quedan = dentro - set(fuera)
    cambio = False
    for p in sorted(quedan):
        for pk, sim in referencias(fuente[p]):
            raiz_pk = pk.split(".")[0] if pk else ""
            fuera_de = [q for q in fuera if paquete(q) == pk and sim in declara(fuente[q])]
            if raiz_pk not in paquetes or fuera_de:
                fuera[p] = f"importa {pk or '(raíz)'}.{sim}, que queda fuera"
                cambio = True
                break
    if not cambio:
        break

copiados = sorted(dentro - set(fuera))
pk_copiados = sorted({paquete(p).split(".")[0] for p in copiados}, key=len, reverse=True)
patron = re.compile(r"\bapp\.seguridad\.(" + "|".join(map(re.escape, pk_copiados)) + r")\b")

if os.path.isdir(DESTINO):
    shutil.rmtree(DESTINO)
lineas = []
for p in copiados:
    t = patron.sub(r"app.seguridad.oraculo.\1", fuente[p])
    t = "// Oráculo (3.0, M-11): copia de " + TAG + ":" + p + " (scripts/nucleo/copiar-oraculo.sh). No se edita.\n" + t
    destino = os.path.join(DESTINO, p[len(BASE):])
    os.makedirs(os.path.dirname(destino), exist_ok=True)
    with open(destino, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)
    lineas.append(hashlib.sha256(t.encode("utf-8")).hexdigest() + "  " + p[len(BASE):])
os.makedirs(os.path.dirname(SUMAS), exist_ok=True)
with open(SUMAS, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(lineas) + "\n")

print(f"copiar-oraculo: {len(copiados)} archivos de {TAG} (paquetes: {', '.join(sorted(paquetes))})")
print(f"copiar-oraculo: quedan fuera {len(fuera)}:")
for p, por in sorted(fuera.items()):
    print(f"  {p[len(BASE):]}: {por}")
PY
