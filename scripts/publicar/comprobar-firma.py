#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.5 (RP-22): a signed APK is the unsigned one plus one v2 signature of the expected key, and nothing else.
#
#   ANDROID_HOME=… python3 -I scripts/publicar/comprobar-firma.py --sin-firmar <a.apk> --firmado <b.apk> --huella <64 hex>
#
# It needs no key: anyone can run it on what is published. Exit 0 if everything holds; 1, with one line per problem, if not
# (also if something could not be read); 2 if it is called wrongly. Only Python's standard library, apksigner and zipalign.
import argparse
import os
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

MAGIA = b"APK Sig Block 42"
V2, RELLENO = 0x7109871A, 0x42726577
PAGINA = 4096
# The lowest Android apksigner looks at the signature for. By itself it takes the APK's minSdk and, from 28 on, with a v3 there it
# neither checks the v2 nor speaks of it. From 26 on, the lowest of what was published before 3.0, it looks at both; what is
# asked of the later ones is asked too.
DESDE = "26"


class Ilegible(Exception):
    pass


def partes(ruta, que):
    """(what goes before the signing zone, its pairs or None, the central directory, its end) of an APK with nothing after."""
    d = Path(ruta).read_bytes()
    if len(d) < 22 or d[-22:-18] != b"PK\5\6" or d[-2:] != b"\0\0":
        raise Ilegible(f"{que} no acaba como un ZIP sin comentario")
    tam, en = struct.unpack("<II", d[-10:-2])
    if en + tam != len(d) - 22:
        raise Ilegible(f"{que} tiene algo entre su índice y su final")
    directorio, final = d[en:-22], d[-22:]
    if en < 32 or d[en - 16:en] != MAGIA:
        return d[:en], None, directorio, final
    zona = struct.unpack("<Q", d[en - 24:en - 16])[0]
    inicio = en - zona - 8
    if zona < 24 or inicio < 0 or struct.unpack("<Q", d[inicio:inicio + 8])[0] != zona:
        raise Ilegible(f"{que} tiene una zona de firma con dos tamaños")
    cuerpo, i, pares = d[inicio + 8:en - 24], 0, []
    while i < len(cuerpo):
        if i + 12 > len(cuerpo):
            raise Ilegible(f"{que} tiene una zona de firma que no cuadra")
        n, clave = struct.unpack("<QI", cuerpo[i:i + 12])
        if n < 4 or i + 8 + n > len(cuerpo):
            raise Ilegible(f"{que} tiene una zona de firma que no cuadra")
        pares.append((clave, cuerpo[i + 12:i + 8 + n]))
        i += 8 + n
    return d[:inicio], pares, directorio, final


def entradas(ruta, que):
    try:
        with zipfile.ZipFile(ruta) as z:
            return [(e.filename, e.CRC, e.file_size, e.compress_size, e.compress_type) for e in z.infolist()]
    except (OSError, zipfile.BadZipFile, ValueError) as e:
        raise Ilegible(f"{que} no se puede leer como ZIP") from e


def trozos(d, cuantos=None):
    """The pieces of d, each one after its size, and nothing after the last; None if it is not that (or not that many)."""
    lista = []
    while d:
        n = int.from_bytes(d[:4], "little")
        if len(d) < 4 or len(d) < 4 + n:
            return None
        lista.append(d[4:4 + n])
        d = d[4 + n:]
    return lista if cuantos in (None, len(lista)) else None


def una_firma(bloque):
    """Whether a v2 block is what apksigner writes for one signer and one algorithm: its fields, and not one byte more. What
    goes after the signed data, inside the block, is signed by nobody, and apksigner takes it without a word."""
    def solo(d):
        return (trozos(d, 1) or [b""])[0]

    campos = trozos(solo(solo(bloque)), 3)
    datos = trozos(campos[0], 4) if campos else None
    if not datos or not all(campos) or datos[2] or datos[3] or not solo(datos[1]):
        return False
    resumen, firma = solo(datos[0]), solo(campos[1])
    return resumen[:4] == firma[:4] != b"" and bool(solo(resumen[4:])) and bool(solo(firma[4:]))


def contenido(sin_firmar, firmado):
    """The problems of what the two files carry, the signature aside."""
    males = []
    antes, pares, directorio, final = partes(sin_firmar, "el APK sin firmar")
    if pares is not None:
        males.append("el APK sin firmar ya tiene una zona de firma")
    antes_f, pares_f, directorio_f, final_f = partes(firmado, "el APK firmado")
    una, otra = entradas(sin_firmar, "el APK sin firmar"), entradas(firmado, "el APK firmado")
    v1 = [n for n, *_ in una + otra if re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]*\.(SF|RSA|DSA|EC))", n, re.IGNORECASE)]
    if v1:
        males.append("hay entradas de una firma v1: " + ", ".join(sorted(set(v1))))
    if [e[0] for e in una] != [e[0] for e in otra]:
        males.append("los dos APK no tienen las mismas entradas, en el mismo orden")
    elif una != otra:
        males.append("cambian estas entradas: " + ", ".join(a[0] for a, b in zip(una, otra) if a != b))
    # apksigner fills with zeros up to a page before its zone, and moves the central directory. Everything else is the same.
    hueco = antes_f[len(antes):]
    if antes_f[:len(antes)] != antes or hueco.strip(b"\0") or len(hueco) >= PAGINA or directorio_f != directorio \
            or final_f[:-6] != final[:-6]:
        males.append("los dos APK tienen bytes distintos fuera de la zona de firma")
    # Nothing signs the other pairs of the zone: what somebody adds there passes apksigner.
    claves = [c for c, _ in pares_f or []]
    if claves not in ([V2], [V2, RELLENO]):
        males.append("la zona de firma no es solo v2 y el relleno: " + (", ".join(f"{c:#010x}" for c in claves) or "no hay"))
    if not all(una_firma(v) for c, v in pares_f or [] if c == V2):
        males.append("el bloque v2 lleva algo más que una firma")
    if any(c == RELLENO and v.strip(b"\0") for c, v in pares_f or []):
        males.append("el relleno de la zona de firma lleva datos")
    return males


def firma(firmado, huella, herramientas):
    """The problems of the signature, as apksigner and zipalign see them."""
    males = []
    p = subprocess.run([str(herramientas / "apksigner"), "verify", "--verbose", "--print-certs", "--min-sdk-version", DESDE, firmado], capture_output=True, text=True, check=False)
    if p.returncode != 0:
        males.append("apksigner no da por buena la firma")
    esquemas = dict(re.findall(r"^Verified using v([\d.]+) scheme .*: (true|false)$", p.stdout, re.MULTILINE))
    if not {"1", "2", "3", "4"} <= esquemas.keys():
        males.append("apksigner no dice con qué esquemas está firmado")
    elif [v for v, si in esquemas.items() if si == "true"] != ["2"]:
        males.append("tiene que estar firmado solo con v2, y lo está con: " + (", ".join(f"v{v}" for v, si in esquemas.items() if si == "true") or "ninguno"))
    if re.findall(r"^Number of signers: (\d+)$", p.stdout, re.MULTILINE) != ["1"]:
        males.append("no tiene un solo firmante")
    certificados = re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})$", p.stdout, re.MULTILINE)
    if len(certificados) != 1:
        males.append("apksigner no da una sola huella")
    elif certificados[0] != huella.lower():
        males.append(f"no es la clave de subida: la huella es {certificados[0]}, y se esperaba {huella.lower()}")
    if subprocess.run([str(herramientas / "zipalign"), "-c", "-P", "16", "4", firmado], capture_output=True, check=False).returncode != 0:
        males.append("no está alineado a 16 KB")
    return males


def main():
    a = argparse.ArgumentParser(allow_abbrev=False)
    a.add_argument("--sin-firmar", required=True)
    a.add_argument("--firmado", required=True)
    a.add_argument("--huella", required=True)
    o = a.parse_args()
    if not re.fullmatch(r"[0-9A-Fa-f]{64}", o.huella):
        a.error("--huella son 64 cifras hexadecimales")
    if not os.environ.get("ANDROID_HOME"):
        a.error("hace falta ANDROID_HOME")
    versiones = (Path(__file__).resolve().parents[2] / "sdk-versions.properties").read_text(encoding="utf-8")
    herramientas = Path(os.environ["ANDROID_HOME"]) / "build-tools" / re.search(r"(?m)^buildTools=(\S+)$", versiones)[1]
    males = []
    for mira in (lambda: contenido(o.sin_firmar, o.firmado), lambda: firma(o.firmado, o.huella, herramientas)):
        try:
            males += mira()
        except Ilegible as e:
            males.append(str(e))
        except OSError as e:
            males.append(f"no se puede leer {e.filename}")
    for mal in males:
        print(f"comprobar-firma: {mal}", file=sys.stderr)
    if males:
        return 1
    print(f"comprobar-firma: es el APK sin firmar más una firma v2 de {o.huella.lower()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
