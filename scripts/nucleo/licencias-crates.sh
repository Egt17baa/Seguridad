#!/usr/bin/env bash
# 3.0, part 0 (task 0.8, O-4): the crates that the core's .so links, one per line: «name version licence».
#
#   bash scripts/nucleo/licencias-crates.sh
#
# From `cargo metadata` for aarch64-linux-android (the three ABIs have the same dependencies): the normal dependencies
# of clavero_nucleo, transitively, without the procedural macros and what only they use (they run at compile time and
# are not in the .so). When a crate offers several licences, the one Clavero uses is chosen: Apache-2.0 if it is one of
# them (the app's own), otherwise MIT. checkCrateLicenses compares this list with the «--- crates ---» block of NOTICE.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cargo metadata --locked --format-version 1 --filter-platform aarch64-linux-android \
    --manifest-path "$raiz/nucleo/Cargo.toml" | python3 -I -c '
import json, sys

meta = json.load(sys.stdin)
paquetes = {p["id"]: p for p in meta["packages"]}
nodos = {n["id"]: n for n in meta["resolve"]["nodes"]}

def es_macro(pid):
    return any("proc-macro" in t["kind"] for t in paquetes[pid]["targets"])

def elegir(licencia):
    alternativas = [a.strip().strip("()") for a in licencia.replace("/", " OR ").split(" OR ")]
    if " AND " in licencia:
        return licencia
    for preferida in ("Apache-2.0", "MIT"):
        if preferida in alternativas:
            return preferida
    return licencia

raiz = next(pid for pid, p in paquetes.items() if p["name"] == "clavero_nucleo")
vistos, pendientes = set(), [raiz]
while pendientes:
    pid = pendientes.pop()
    for dep in nodos[pid]["deps"]:
        normal = any(k["kind"] is None for k in dep["dep_kinds"])
        if normal and not es_macro(dep["pkg"]) and dep["pkg"] not in vistos:
            vistos.add(dep["pkg"])
            pendientes.append(dep["pkg"])

for pid in sorted(vistos, key=lambda i: (paquetes[i]["name"], paquetes[i]["version"])):
    p = paquetes[pid]
    print(p["name"], p["version"], elegir(p.get("license") or "SIN-LICENCIA"))
'
