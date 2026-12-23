#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.6 (RP-25): whether two APKs are the same file, byte for byte, and if not, what is different and where.
#
#   python3 -I scripts/publicar/comparar-apk.py <first.apk> <second.apk>
#   python3 -I scripts/publicar/comparar-apk.py --control <a.apk>
#
# Exit 0 if they are the same; 1 if not, with every entry that changes, the part of the .so or of the .dex it is in, the bytes
# around and the texts that only one of the two has, so one run of the CI is enough to know why; 2 if one cannot be read.
# --control changes copies of <a.apk> on purpose and asks that each change is seen and named. Only Python's standard library.
import argparse
import contextlib
import hashlib
import io
import re
import struct
import sys
import tempfile
import zipfile
import zlib
from pathlib import Path

ENTRADAS, TEXTOS, LARGO = 40, 12, 200
DEX = {0: "header", 1: "string_ids", 2: "type_ids", 3: "proto_ids", 4: "field_ids", 5: "method_ids", 6: "class_defs", 7: "call_site_ids",
       8: "method_handles", 0x1000: "map_list", 0x1001: "type_list", 0x1002: "annotation_set_ref", 0x1003: "annotation_set", 0x2000: "class_data",
       0x2001: "code", 0x2002: "string_data", 0x2003: "debug_info", 0x2004: "annotation", 0x2005: "encoded_array", 0x2006: "annotations_directory"}


class Ilegible(Exception):
    pass


class Apk:
    def __init__(self, ruta):
        try:
            self.d = Path(ruta).read_bytes()
            with zipfile.ZipFile(io.BytesIO(self.d)) as z:
                self.infos, self.indice = z.infolist(), z.start_dir
        except (OSError, zipfile.BadZipFile, ValueError) as e:
            raise Ilegible(f"{ruta}: {e}") from e
        self.locales, self.datos, self.zonas = {}, {}, []
        for i in self.infos:
            if len(self.d) < i.header_offset + 30:
                raise Ilegible(f"{ruta}: {i.filename} no cuadra")
            nombre, extra = struct.unpack("<HH", self.d[i.header_offset + 26:i.header_offset + 30])
            inicio = i.header_offset + 30 + nombre + extra
            self.locales[i.filename] = self.d[i.header_offset:inicio]
            self.datos[i.filename] = (inicio, i.compress_size, i.compress_type)
            self.zonas += [(i.header_offset, f"la cabecera de «{i.filename}»"), (inicio, f"los datos de «{i.filename}»"),
                           (inicio + i.compress_size, f"lo que va detrás de «{i.filename}»")]
        # The signing zone, if there is one, ends where the index starts, and says its size there.
        if self.d[self.indice - 16:self.indice] == b"APK Sig Block 42" and self.indice >= 32:
            inicio = self.indice - 8 - struct.unpack("<Q", self.d[self.indice - 24:self.indice - 16])[0]
            if inicio >= 0:
                self.zonas.append((inicio, "la zona de firma"))
        self.zonas += [(self.indice, "el índice del ZIP"), (max(self.d.rfind(b"PK\5\6"), 0), "el final del ZIP")]
        self.zonas.sort(key=lambda z: z[0])

    def contenido(self, nombre):
        inicio, n, metodo = self.datos[nombre]
        crudo = self.d[inicio:inicio + n]
        try:
            return zlib.decompress(crudo, -15) if metodo == zipfile.ZIP_DEFLATED else crudo
        except zlib.error:
            return crudo

    def zona(self, en):
        dentro = [z for z in self.zonas if z[0] <= en]
        return f"{dentro[-1][1]}, a {en - dentro[-1][0]} bytes de su inicio" if dentro else "lo que va antes de la primera entrada"


def primero(a, b):
    """Where two contents start to be different."""
    if a[:min(len(a), len(b))] == b[:min(len(a), len(b))]:
        return min(len(a), len(b))
    bajo, alto = 0, min(len(a), len(b))
    while alto - bajo > 1:
        medio = (bajo + alto) // 2
        bajo, alto = (medio, alto) if a[:medio] == b[:medio] else (bajo, medio)
    return bajo


def secciones(d):
    """The parts of an ELF or of a DEX: (start, end, name)."""
    try:
        if d[:4] == b"\x7fELF":
            largo = d[4] == 2
            tabla = struct.unpack_from("<Q", d, 40)[0] if largo else struct.unpack_from("<I", d, 32)[0]
            cada, cuantas, nombres = struct.unpack_from("<HHH", d, 58 if largo else 46)
            filas = []
            for i in range(cuantas):
                p = tabla + i * cada
                nombre, tipo = struct.unpack_from("<II", d, p)
                en, tam = struct.unpack_from("<QQ", d, p + 24) if largo else struct.unpack_from("<II", d, p + 16)
                filas.append((nombre, tipo, en, tam))
            base = filas[nombres][2]
            return [(en, en + tam, d[base + n:d.index(b"\0", base + n)].decode("ascii", "replace")) for n, tipo, en, tam in filas if tipo not in (0, 8)]
        if d[:4] == b"dex\n":
            mapa = struct.unpack_from("<I", d, 52)[0]
            filas = sorted((en, DEX.get(tipo, hex(tipo))) for tipo, _, _, en in struct.iter_unpack("<HHII", d[mapa + 4:mapa + 4 + 12 * struct.unpack_from("<I", d, mapa)[0]]))
            return [(en, sig, n) for (en, n), sig in zip(filas, [f[0] for f in filas[1:]] + [len(d)])]
    except (struct.error, IndexError, ValueError):
        pass
    return []


def textos(d):
    return set(re.findall(rb"[\x20-\x7e]{6,}", d))


def corta(t):
    t = t.decode("ascii", "replace") if isinstance(t, bytes) else t
    return t if len(t) <= LARGO else t[:LARGO] + "…"


def compara_entrada(a, b, nombre):
    """What is different in an entry that both have."""
    lineas = []
    x, y = next(i for i in a.infos if i.filename == nombre), next(i for i in b.infos if i.filename == nombre)
    for que, u, v in (("fecha", x.date_time, y.date_time), ("compresión", x.compress_type, y.compress_type), ("atributos", x.external_attr, y.external_attr),
                      ("sistema", (x.create_system, x.create_version), (y.create_system, y.create_version)), ("banderas", x.flag_bits, y.flag_bits),
                      ("campo extra del índice", x.extra.hex(), y.extra.hex())):
        if u != v:
            lineas.append(f"{que}: {u} y {v}")
    if a.locales[nombre] != b.locales[nombre] and not lineas and (x.CRC, x.compress_size) == (y.CRC, y.compress_size):
        lineas.append(f"cabecera local: {a.locales[nombre].hex()} y {b.locales[nombre].hex()}")
    c, d = a.contenido(nombre), b.contenido(nombre)
    if c == d:
        if (a.datos[nombre][1], x.CRC) != (b.datos[nombre][1], y.CRC):
            lineas.append(f"el mismo contenido, comprimido de otra forma: {x.compress_size} y {y.compress_size} bytes")
        return lineas
    en = primero(c, d)
    cuantos = f", {sum(p != q for p, q in zip(c, d))} bytes distintos" if len(c) == len(d) else ""
    donde = "".join(f", en {que} (a {en - ini} bytes de su inicio)" for ini, fin, que in secciones(c) if ini <= en < fin)
    lineas.append(f"contenido: {len(c)} y {len(d)} bytes{cuantos}; empiezan a ser distintos en {en:#x}{donde}")
    desde = max(en - 16, 0)
    lineas += [f"  desde {desde:#x}, {cual}: {t[desde:desde + 48].hex(' ', 4)}  {re.sub(rb'[^ -~]', b'.', t[desde:desde + 48]).decode()}" for cual, t in (("primero", c), ("segundo", d))]
    if len(c) == len(d):
        toca = {}
        for ini, fin, que in secciones(c):
            n = sum(p != q for p, q in zip(c[ini:fin], d[ini:fin])) if c[ini:fin] != d[ini:fin] else 0
            if n:
                toca[que] = n
        if toca:
            lineas.append("bytes distintos por parte: " + ", ".join(f"{q} {n}" for q, n in toca.items()))
    s, t = textos(c), textos(d)
    for cual, solo in (("primero", s - t), ("segundo", t - s)):
        if solo:
            # The paths first: they are what tells one machine from another.
            orden = sorted(solo, key=lambda v: (b"/" not in v, v))
            lineas.append(f"textos solo en el {cual} ({len(solo)}): " + " | ".join(corta(v) for v in orden[:TEXTOS]))
    return lineas


def informe(una, otra):
    """The differences between two APKs, or nothing if they are the same file."""
    a, b = Apk(una), Apk(otra)
    if a.d == b.d:
        return []
    en = primero(a.d, b.d)
    lineas = [f"{cual}: {len(x.d)} bytes, SHA-256 {hashlib.sha256(x.d).hexdigest()}" for cual, x in (("primero", a), ("segundo", b))]
    zonas = list(dict.fromkeys((a.zona(en), b.zona(en))))
    lineas.append(f"empiezan a ser distintos en {en:#x}: {zonas[0]}" + "".join(f" (en el segundo, {z})" for z in zonas[1:]))
    con_firma = [any(z == "la zona de firma" for _, z in x.zonas) for x in (a, b)]
    if con_firma[0] != con_firma[1]:
        lineas.append(f"solo el {'primero' if con_firma[0] else 'segundo'} lleva la zona de firma")
    na, nb = [i.filename for i in a.infos], [i.filename for i in b.infos]
    for cual, solo in (("primero", [n for n in na if n not in set(nb)]), ("segundo", [n for n in nb if n not in set(na)])):
        if solo:
            lineas.append(f"solo en el {cual}: " + ", ".join(solo[:ENTRADAS]) + (f" y {len(solo) - ENTRADAS} más" if len(solo) > ENTRADAS else ""))
    for cual, x in (("primero", na), ("segundo", nb)):
        lineas += [f"«{n}» está {x.count(n)} veces en el {cual}" for n in dict.fromkeys(x) if x.count(n) > 1][:ENTRADAS]
    comunes = [n for n in na if n in set(nb)]
    orden = [n for n in nb if n in set(na)]
    if comunes != orden:
        # With an entry that is there twice, one list can be the start of the other.
        i = next((i for i, (x, y) in enumerate(zip(comunes, orden)) if x != y), None)
        if i is not None:
            lineas.append(f"las entradas van en otro orden: la primera que cambia es «{comunes[i]}» y «{orden[i]}»")
    distintas = [(n, l) for n, l in ((n, compara_entrada(a, b, n)) for n in dict.fromkeys(comunes)) if l]
    lineas.append(f"entradas en común: {len(comunes)}; distintas: {len(distintas)}")
    for n, l in distintas[:ENTRADAS]:
        lineas += [f"«{n}»:"] + [f"  {x}" for x in l]
    if len(distintas) > ENTRADAS:
        lineas.append("y también: " + ", ".join(n for n, _ in distintas[ENTRADAS:]))
    return lineas


def compara(una, otra):
    try:
        lineas = informe(una, otra)
    except Ilegible as e:
        print(f"comparar-apk: no se puede leer {e}", file=sys.stderr)
        return 2
    if lineas:
        print("comparar-apk: NO son el mismo archivo.")
        for l in lineas:
            print(f"  {l}")
        return 1
    print(f"comparar-apk: son el mismo archivo, byte a byte ({hashlib.sha256(Path(una).read_bytes()).hexdigest()})")
    return 0


def control(ruta):
    """Each change made on purpose to a copy of the APK has to be seen, and named."""
    try:
        with zipfile.ZipFile(ruta) as z:
            todo = [(i, z.read(i)) for i in z.infolist()]
    except (OSError, zipfile.BadZipFile) as e:
        print(f"comparar-apk: no se puede leer {ruta}: {e}", file=sys.stderr)
        return 2
    so = next((k for k, (i, _) in enumerate(todo) if i.filename.endswith("/libclavero_nucleo.so")), len(todo) - 1)
    nombre = todo[so][0].filename
    casos = mal = 0
    with tempfile.TemporaryDirectory() as t:
        def escribe(cual, entradas):
            with zipfile.ZipFile(f"{t}/{cual}", "w") as z:
                for i, d in entradas:
                    n = zipfile.ZipInfo(i.filename, i.date_time)
                    n.compress_type, n.external_attr = i.compress_type, i.external_attr
                    z.writestr(n, d)
            return f"{t}/{cual}"

        def con(d):
            return todo[:so] + [(todo[so][0], d)] + todo[so + 1:]

        d = todo[so][1]
        medio = len(d) // 2
        otra_fecha = zipfile.ZipInfo(nombre, (2001, 2, 3, 4, 5, 6))
        otra_fecha.compress_type, otra_fecha.external_attr = todo[so][0].compress_type, todo[so][0].external_attr
        base = escribe("base", todo)
        cola = Path(f"{t}/cola")
        cola.write_bytes(Path(base).read_bytes()[:-2] + b"\1\0x")
        for caso, u, v, espera in (
            ("el_mismo", ruta, ruta, None),
            ("un_byte", base, escribe("b", con(d[:medio] + bytes([d[medio] ^ 1]) + d[medio + 1:])), [f"«{nombre}»", f"{medio:#x}", "1 bytes distintos"]),
            ("una_ruta", base, escribe("r", con(d[:medio] + b"/otra/carpeta/x.rs" + d[medio + 18:])), [f"«{nombre}»", "/otra/carpeta/x.rs"]),
            ("una_fecha", base, escribe("f", todo[:so] + [(otra_fecha, d)] + todo[so + 1:]), [f"«{nombre}»", "fecha"]),
            ("una_menos", base, escribe("m", todo[:so] + todo[so + 1:]), [f"solo en el primero: {nombre}"]),
            ("una_mas", base, escribe("s", todo + [(zipfile.ZipInfo("de-mas.txt"), b"x")]), ["solo en el segundo: de-mas.txt"]),
            ("otro_orden", base, escribe("o", todo[1:] + todo[:1]), ["en otro orden"]),
            ("algo_al_final", base, str(cola), ["el final del ZIP"]),
        ):
            casos += 1
            salida = io.StringIO()
            with contextlib.redirect_stdout(salida):
                codigo = compara(u, v)
            faltan = [e for e in espera or [] if e not in salida.getvalue()]
            if codigo != (0 if espera is None else 1) or faltan:
                mal += 1
                print(f"  {caso}: MAL. Sale con {codigo}; no dice {faltan}:\n{salida.getvalue()}", file=sys.stderr)
            else:
                print(f"  {caso}: bien")
    print(f"Control de comparar-apk: {casos} casos, {'bien' if not mal else f'{mal} mal'}.")
    return 1 if mal else 0


def main():
    a = argparse.ArgumentParser(allow_abbrev=False)
    a.add_argument("--control", action="store_true")
    a.add_argument("apk", nargs="+")
    o = a.parse_args()
    if len(o.apk) != (1 if o.control else 2):
        a.error("dos APK, o --control y uno")
    return control(o.apk[0]) if o.control else compara(*o.apk)


if __name__ == "__main__":
    sys.exit(main())
