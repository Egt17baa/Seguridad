#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): what the emulator job reads on the runner's side. Only Python's standard library.
#
#   emulador.py autoprueba                       the pattern counter against made-up reports (it must find and not find)
#   emulador.py patron <tombstone.pb> <package>  counts the harness's patterns; one line, no other content of the report
#   emulador.py centro <ui.xml> <text>           centre «x y» of the node with exactly that text; exit 1 if none
#   emulador.py empieza <ui.xml> <package> <prefix>  text of the first node of that package starting so; exit 1 if none
#   emulador.py mapeado <apk> <abi> < maps       whether the core's .so inside the APK is mapped as code; exit 1 if not
#   emulador.py constante <name> <file.kt>       value of a string `const val`, also one joined with + over lines; exit 1 if none
#   emulador.py elf <apk>                        LOAD alignment of every 64-bit .so of the APK (16 KB); exit 1 if less
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile

SO = "libclavero_nucleo.so"
PAGINA = 0x4000
# The invented patterns of nucleo/src/prueba_abort.rs, as InformeDeCierreTest and the core's test fix them.
PILA = bytes.fromhex("95ce0344b9f23768ade6db1c518acf00")
MONTON = bytes.fromhex("ea2f60a59ed3144982c7387db6eb2c61")
VALOR_REGISTRO = 0xAE7530FFBA410CCB


def varint(v):
    salida = bytearray()
    while v > 0x7F:
        salida.append(v & 0x7F | 0x80)
        v >>= 7
    salida.append(v)
    return bytes(salida)


REGISTRO = varint(VALOR_REGISTRO)


def recuento(informe, paquete):
    return (informe.count(PILA), informe.count(MONTON), informe.count(REGISTRO), int(paquete.encode() in informe))


def autoprueba():
    paquete = "app.prueba"
    con = b"\x00" * 7 + PILA * 3 + b"x" + MONTON * 2 + b"app.prueba" + REGISTRO
    casos = [
        (con, (3, 2, 1, 1)),
        (b"", (0, 0, 0, 0)),
        (bytes(range(256)) * 64, (0, 0, 0, 0)),
        # One bit off is not a pattern.
        (bytes([PILA[0] ^ 1]) + PILA[1:] + MONTON[:-1] + REGISTRO[:-1], (0, 0, 0, 0)),
    ]
    for datos, esperado in casos:
        if recuento(datos, paquete) != esperado:
            sys.exit(f"emulador.py: el contador da {recuento(datos, paquete)} y tenía que dar {esperado}")
    print("El contador de patrones encuentra los que hay y no encuentra los que no hay.")


def nodos(ruta):
    return ET.parse(ruta).getroot().iter("node")


def centro(ruta, texto):
    for n in nodos(ruta):
        if n.get("text") == texto:
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            if x2 > x1 and y2 > y1:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                return
    sys.exit(1)


def empieza(ruta, paquete, prefijo):
    for n in nodos(ruta):
        if n.get("package") == paquete and (n.get("text") or "").strip() and n.get("text").startswith(prefijo):
            print(n.get("text").replace("\n", " "))
            return
    sys.exit(1)


def mapeado(apk, abi):
    """The .so is stored uncompressed and mapped from base.apk, so its name is not in maps: its offsets are."""
    nombre = f"lib/{abi}/{SO}"
    with zipfile.ZipFile(apk) as z, open(apk, "rb") as f:
        info = z.getinfo(nombre)
        if info.compress_type != zipfile.ZIP_STORED:
            sys.exit(f"{nombre} va comprimida en el APK")
        f.seek(info.header_offset + 26)
        n, extra = struct.unpack("<HH", f.read(4))
        inicio = info.header_offset + 30 + n + extra
        fin = inicio + info.file_size
    for linea in sys.stdin:
        partes = linea.split()
        if len(partes) >= 6 and partes[5].endswith("/base.apk") and "x" in partes[1] and inicio <= int(partes[2], 16) < fin:
            print(f"El código de {nombre} está en la memoria del proceso.")
            return
    sys.exit(f"El código de {nombre} no está en la memoria del proceso")


def constante(nombre, ruta):
    with open(ruta, encoding="utf-8") as f:
        m = re.search(rf'^(?:\w+ )?const val {re.escape(nombre)} =((?:\s*\+?\s*"(?:[^"\\$]|\\")*")+)[ \t]*$', f.read(), re.M)
    if not m:
        sys.exit(1)
    print("".join(re.findall(r'"((?:[^"\\]|\\")*)"', m.group(1))).replace('\\"', '"'))


def elf(apk):
    """64-bit only: Android's 16 KB pages exist only on 64-bit processors."""
    vistas = malas = 0
    with zipfile.ZipFile(apk) as z:
        for nombre in sorted(z.namelist()):
            if not re.fullmatch(r"lib/(arm64-v8a|x86_64)/[^/]+\.so", nombre):
                continue
            d = z.read(nombre)
            if d[:6] != b"\x7fELF\x02\x01":
                sys.exit(f"{nombre} no es un ELF de 64 bits little endian")
            phoff = struct.unpack_from("<Q", d, 32)[0]
            tam, num = struct.unpack_from("<HH", d, 54)
            loads = []
            for i in range(num):
                if struct.unpack_from("<I", d, phoff + i * tam)[0] == 1:
                    loads.append(struct.unpack_from("<Q", d, phoff + i * tam + 48)[0])
            bien = bool(loads) and min(loads) >= PAGINA
            vistas += 1
            malas += not bien
            print(f"{'OK ' if bien else 'MAL'} {nombre}: {len(loads)} LOAD, alineación mínima {hex(min(loads, default=0))}")
    if not vistas or malas:
        sys.exit(f"{malas} de {vistas} .so de 64 bits sin alinear a 16 KB")


ORDENES = {"autoprueba": (autoprueba, 0), "centro": (centro, 2), "empieza": (empieza, 3), "mapeado": (mapeado, 2), "elf": (elf, 1), "constante": (constante, 2)}


def main(args):
    if args[:1] == ["patron"] and len(args) == 3:
        with open(args[1], "rb") as f:
            pila, monton, registro, app = recuento(f.read(), args[2])
        print(f"pila={pila} monton={monton} registro={registro} app={app}")
        return
    if not args or args[0] not in ORDENES or len(args) - 1 != ORDENES[args[0]][1]:
        sys.exit("uso: emulador.py autoprueba|patron|centro|empieza|mapeado|constante|elf … (véase la cabecera)")
    ORDENES[args[0]][0](*args[1:])


main(sys.argv[1:])
