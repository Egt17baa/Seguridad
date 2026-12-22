#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): what the emulator job reads on the runner's side. Only Python's standard library.
#
#   emulador.py autoprueba                       the pattern counter and the screen readers against made-up data (they must find and not find)
#   emulador.py patron <tombstone.pb> <package>  counts the harness's patterns; one line, no other content of the report
#   emulador.py centro <ui.xml> <text>           centre «x y» of the node with exactly that text; exit 1 if none
#   emulador.py empieza <ui.xml> <package> <prefix>  text of the first node of that package starting so; exit 1 if none
#   emulador.py mapeado <apk> <abi> < maps       whether the core's .so inside the APK is mapped as code; exit 1 if not
#   emulador.py constante <name> <file.kt>       value of a string `const val`, also one joined with + over lines; exit 1 if none
#   emulador.py tecla <ui.xml> <package> <key>   centre «x y» of that key: its label, «ñ» or «borrar» (by any name in NOMBRES); 1 if none
#   emulador.py editable <ui.xml> <package>      centre «x y» of the first text field of that package; exit 1 if none
#   emulador.py borrar <ui.xml> <package>        label of the keyboard's delete key; exit 1 if none
#   emulador.py fila <ui.xml> <package> <key>    how many keys the row of that key has and the last one's name; 1 if none
#   emulador.py cuantos <ui.xml> <package>       how many nodes of that package there are, and no other content
#   emulador.py editor <dumpsys input_method> <package>  «inputType imeOptions» of its text field, one line per different pair
#   emulador.py lector <dumpsys accessibility> <package>  conectado, puesto, caido, apagado, otro or ilegible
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
    autoprueba_de_pantallas()


# Two invented windows as `uiautomator dump --windows` writes them: the app, with its own «ñ», and the keyboard.
VENTANAS = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><displays><display id="0">
<window index="0" title="" bounds="[0,1500][1080,2400]" active="false" type="2"><hierarchy rotation="0">
<node text="" content-desc="" package="app.teclado" class="android.widget.FrameLayout" bounds="[0,1500][1080,2400]">
<node text="" content-desc="ñ" package="app.teclado" class="android.widget.FrameLayout" bounds="[900,1700][1000,1800]" />
<node text="p" content-desc="" package="app.teclado" class="android.widget.TextView" bounds="[0,0][0,0]" />
<node text="p" content-desc="" package="app.teclado" class="android.widget.TextView" bounds="[800,1600][900,1700]" />
<node text="" content-desc="Eliminar" package="app.teclado" class="android.widget.FrameLayout" bounds="[950,2000][1080,2100]" /></node></hierarchy></window>
<window index="1" title="" bounds="[0,0][1080,2400]" active="true" type="1"><hierarchy rotation="0">
<node text="ñ" content-desc="" package="app.prueba" class="android.widget.Button" bounds="[0,100][200,200]" />
<node text="" content-desc="" package="app.prueba" class="android.widget.EditText" bounds="[100,300][300,400]" />
<node text="" content-desc="" package="app.prueba" class="android.widget.EditText" bounds="[100,500][300,600]" /></hierarchy></window></display></displays>"""
# The delete key under a label not on the list, found by its id.
OTRA = """<hierarchy><node text="" content-desc="Quitar" resource-id="app.teclado:id/key_pos_del" package="app.teclado" class="x" bounds="[0,0][10,10]" />
<node text="" content-desc="Quitar otra" resource-id="app.teclado:id/key_pos_del_2" package="app.teclado" class="x" bounds="[0,0][10,10]" /></hierarchy>"""
# The Spanish layout as Gboard names it in the CI (run #179): «ñ» is «N, tilde».
GBOARD_ES = """<hierarchy><node text="" content-desc="N, tilde" package="app.prueba" class="x" bounds="[0,0][10,10]" />
<node text="" content-desc="n" package="app.teclado" class="x" bounds="[600,200][700,300]" />
<node text="" content-desc="N, tilde" package="app.teclado" class="x" bounds="[900,100][1000,200]" />
<node text="" content-desc="Eliminar" package="app.teclado" class="x" bounds="[900,200][1000,300]" /></hierarchy>"""
# A row of keys: one of them twice (the key and its text), a container with no label, another row and another app.
FILA = """<hierarchy><node text="" content-desc="" package="app.teclado" bounds="[0,100][1000,200]" />
<node text="" content-desc="eñe" package="app.teclado" bounds="[200,100][290,200]" /><node text="a" content-desc="" package="app.teclado" bounds="[20,110][70,190]" />
<node text="" content-desc="a" package="app.teclado" bounds="[0,100][90,200]" /><node text="" content-desc="l" package="app.teclado" bounds="[100,100][190,200]" />
<node text="" content-desc="z" package="app.teclado" bounds="[400,210][490,310]" /><node text="Otra" content-desc="" package="app.prueba" bounds="[500,100][590,200]" /></hierarchy>"""
# Lines as EditorInfo.dump writes them, between others.
EDITOR = """      curEditorInfo:
        inputType=0x81 imeOptions=0x1000005 privateImeOptions=null
        actionLabel=null actionId=0
        initialSelStart=0 initialSelEnd=0 initialToolType=1 initialCapsMode=0x0
        hintText=null label=null
        packageName=app.prueba autofillId=null fieldId=0 fieldName=null
      curEditorInfo:
        inputType=0x0 imeOptions=0x0 privateImeOptions=null
        packageName=app.prueba autofillId=null fieldId=0 fieldName=null
        inputType=0x1 imeOptions=0x3 privateImeOptions=null
        packageName=app.prueba.otra autofillId=null fieldId=0 fieldName=null
        inputType=0x81 imeOptions=0x1000005 privateImeOptions=null
        packageName=app.prueba autofillId=null fieldId=0 fieldName=null
"""
# As AccessibilityUserState.dump writes it.
SERVICIOS = """     Bound services:{%s}
     Enabled services:{%s}
     Binding services:{%s}
     Crashed services:{%s}
     Client list info:{ Service[label=no}
"""


def autoprueba_de_pantallas():
    raiz, otra, lector = ET.fromstring(VENTANAS.partition("?>")[2]), ET.fromstring(OTRA), "{app.lector/app.lector.Servicio}"
    casos = [
        ("tecla, la del teclado y no la de la app", busca_tecla(raiz, "app.teclado", "ñ"), (950, 1750)),
        ("tecla, por content-desc", busca_tecla(raiz, "app.teclado", "Eliminar"), (1015, 2050)),
        ("tecla, no una sin tamaño", busca_tecla(raiz, "app.teclado", "p"), (850, 1650)),
        ("tecla que no está", busca_tecla(raiz, "app.teclado", "q"), None),
        ("tecla, solo la etiqueta entera", busca_tecla(raiz, "app.teclado", "Elimina"), None),
        ("la «ñ» de Gboard en español", busca_tecla(ET.fromstring(GBOARD_ES), "app.teclado", "ñ"), (950, 150)),
        ("la «n», que no es la «ñ»", busca_tecla(ET.fromstring(GBOARD_ES), "app.teclado", "n"), (650, 250)),
        # Altered copies: near names are other keys.
        *((f"la «ñ», llamada «{otro}»", busca_tecla(ET.fromstring(GBOARD_ES.replace("N, tilde", otro)), "app.teclado", "ñ"), None)
          for otro in ("N", "Ñ", "O, tilde", "N, tilde, O", "tilde")),
        ("borrar, en español", busca_tecla(ET.fromstring(GBOARD_ES), "app.teclado", "borrar"), (950, 250)),
        ("borrar, en inglés", busca_tecla(ET.fromstring(GBOARD_ES.replace("Eliminar", "Delete")), "app.teclado", "borrar"), (950, 250)),
        ("borrar, por su identificador, su sitio", busca_tecla(otra, "app.teclado", "borrar"), (5, 5)),
        ("borrar, con otro nombre y sin identificador", busca_tecla(ET.fromstring(GBOARD_ES.replace("Eliminar", "Eliminar todo")), "app.teclado", "borrar"), None),
        ("editable", busca_editable(raiz, "app.prueba"), (200, 350)),
        ("editable, en el teclado", busca_editable(raiz, "app.teclado"), None),
        ("borrar, por su etiqueta", etiqueta_de_borrar(raiz, "app.teclado"), "Eliminar"),
        ("borrar, por su identificador", etiqueta_de_borrar(otra, "app.teclado"), "Quitar"),
        ("borrar que no está", etiqueta_de_borrar(raiz, "app.prueba"), None),
        ("fila, sus teclas y la última", busca_fila(ET.fromstring(FILA), "app.teclado", "a"), (3, "eñe")),
        ("fila de una tecla que no está", busca_fila(ET.fromstring(FILA), "app.teclado", "q"), None),
        ("cuantos", cuenta_nodos(raiz, "app.teclado"), 5),
        ("cuantos, ninguno", cuenta_nodos(raiz, "app"), 0),
        ("editor", lee_editor(EDITOR, "app.prueba"), ["0x81 0x1000005"]),
        ("editor, otro paquete", lee_editor(EDITOR, "app"), []),
        ("lector conectado", estado_del_lector(SERVICIOS % ("Service[label=Lector, x]", lector, "", ""), "app.lector"), "conectado"),
        ("lector puesto", estado_del_lector(SERVICIOS % ("", lector, lector, ""), "app.lector"), "puesto"),
        ("lector caído", estado_del_lector(SERVICIOS % ("", lector, "", lector), "app.lector"), "caido"),
        ("lector apagado", estado_del_lector(SERVICIOS % ("", "", "", ""), "app.lector"), "apagado"),
        ("otro servicio conectado", estado_del_lector(SERVICIOS % ("Service[label=Otro]", "{app.otro/x}", "", ""), "app.lector"), "otro"),
        ("lector, sin esas líneas", estado_del_lector("nada", "app.lector"), "ilegible"),
    ]
    for que, sale, esperado in casos:
        if sale != esperado:
            sys.exit(f"emulador.py: «{que}» da {sale!r} y tenía que dar {esperado!r}")
    print("Las teclas, los campos y los estados se encuentran donde están y no donde no están.")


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


def medio(n):
    """The node's centre, or None if it has no size on the screen."""
    x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
    return ((x1 + x2) // 2, (y1 + y2) // 2) if x2 > x1 and y2 > y1 else None


# The only list of the names a keyboard gives to a key. Seen in the CI: «N, tilde», «Eliminar» and «Delete»; the others are
# guesses. No «Ñ»: it is the capital letter. Every other key goes by its own label.
NOMBRES = {
    "ñ": ("ñ", "N, tilde", "n, tilde", "N con tilde", "n con tilde", "eñe", "Eñe"),
    "borrar": ("Delete", "Backspace", "Eliminar", "Borrar", "Retroceso", "Suprimir"),
}


def nodo_de_tecla(raiz, paquete, tecla_):
    """The node of that key and its name; the delete key also by the end of its id, if its name is not on the list."""
    suyos = [n for n in raiz.iter("node") if n.get("package") == paquete and medio(n)]
    for nombre in NOMBRES.get(tecla_, (tecla_,)):
        for n in suyos:
            if nombre in (n.get("text"), n.get("content-desc")):
                return n, nombre
    for n in suyos if tecla_ == "borrar" else ():
        nombre = n.get("content-desc") or ""
        if (n.get("resource-id") or "").endswith(":id/key_pos_del") and nombre.isprintable() and 0 < len(nombre) <= 40:
            return n, nombre
    return None, None


def busca_tecla(raiz, paquete, tecla_):
    n, _ = nodo_de_tecla(raiz, paquete, tecla_)
    return None if n is None else medio(n)


def busca_editable(raiz, paquete):
    for n in raiz.iter("node"):
        if n.get("package") == paquete and n.get("class") == "android.widget.EditText" and medio(n):
            return medio(n)
    return None


def etiqueta_de_borrar(raiz, paquete):
    """A key's name, never what is typed."""
    return nodo_de_tecla(raiz, paquete, "borrar")[1]


def busca_fila(raiz, paquete, etiqueta):
    """How many keys the row of that key has, and the name of the last one: a key's name, never what is typed."""
    en = busca_tecla(raiz, paquete, etiqueta)
    fila = {}
    for n in raiz.iter("node"):
        nombre = n.get("content-desc") or n.get("text") or ""
        if en and n.get("package") == paquete and nombre and medio(n) and abs(medio(n)[1] - en[1]) <= 10:
            fila[medio(n)[0]] = nombre
    if not fila:
        return None
    ultima = fila[max(fila)]
    return len(fila), ultima if ultima.isprintable() and len(ultima) <= 40 else "sin nombre"


def cuenta_nodos(raiz, paquete):
    return sum(n.get("package") == paquete for n in raiz.iter("node"))


def lee_editor(volcado, paquete):
    """EditorInfo.dump writes the two numbers and, a few lines below, the package. 0x0 is a window with no text field."""
    pares, par = [], None
    for linea in volcado.splitlines():
        if m := re.match(r"\s*inputType=(0x[0-9a-f]+) imeOptions=(0x[0-9a-f]+)\b", linea):
            par = m.groups()
        elif (m := re.match(r"\s*packageName=(\S+)", linea)) and par:
            if m.group(1) == paquete and par[0] != "0x0" and " ".join(par) not in pares:
                pares.append(" ".join(par))
            par = None
    return pares


def estado_del_lector(volcado, paquete):
    """Android names a bound service by its label and an enabled one by its component (AccessibilityUserState.dump)."""
    m = re.search(r"Bound services:\{(.*?)\}\s*Enabled services:\{(.*?)\}\s*Binding services:\{(.*?)\}\s*Crashed services:\{(.*?)\}\s*Client list", volcado, re.S)
    if not m:
        return "ilegible"
    unidos, puestos, _, caidos = m.groups()
    if "Service[" in unidos:
        return "conectado" if f"{paquete}/" in puestos else "otro"
    if f"{paquete}/" in caidos:
        return "caido"
    return "puesto" if f"{paquete}/" in puestos else "apagado"


def imprime(que):
    """One line per result; exit 1 with nothing to say."""
    if que is None or que == []:
        sys.exit(1)
    print(*que, sep=" " if isinstance(que, tuple) else "\n") if isinstance(que, (tuple, list)) else print(que)


def tecla(ruta, paquete, etiqueta):
    imprime(busca_tecla(ET.parse(ruta).getroot(), paquete, etiqueta))


def editable(ruta, paquete):
    imprime(busca_editable(ET.parse(ruta).getroot(), paquete))


def borrar(ruta, paquete):
    imprime(etiqueta_de_borrar(ET.parse(ruta).getroot(), paquete))


def fila(ruta, paquete, etiqueta):
    imprime(busca_fila(ET.parse(ruta).getroot(), paquete, etiqueta))


def cuantos(ruta, paquete):
    imprime(cuenta_nodos(ET.parse(ruta).getroot(), paquete))


def lee(ruta):
    with open(ruta, encoding="utf-8", errors="replace") as f:
        return f.read().replace("\r", "")


def editor(ruta, paquete):
    imprime(lee_editor(lee(ruta), paquete))


def lector(ruta, paquete):
    imprime(estado_del_lector(lee(ruta), paquete))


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


ORDENES = {"autoprueba": (autoprueba, 0), "centro": (centro, 2), "empieza": (empieza, 3), "mapeado": (mapeado, 2), "elf": (elf, 1), "constante": (constante, 2),
           "tecla": (tecla, 3), "editable": (editable, 2), "borrar": (borrar, 2), "fila": (fila, 3), "cuantos": (cuantos, 2), "editor": (editor, 2), "lector": (lector, 2)}


def main(args):
    if args[:1] == ["patron"] and len(args) == 3:
        with open(args[1], "rb") as f:
            pila, monton, registro, app = recuento(f.read(), args[2])
        print(f"pila={pila} monton={monton} registro={registro} app={app}")
        return
    if not args or args[0] not in ORDENES or len(args) - 1 != ORDENES[args[0]][1]:
        sys.exit("uso: emulador.py autoprueba|patron|centro|empieza|mapeado|constante|tecla|editable|borrar|fila|cuantos|editor|lector|elf … (véase la cabecera)")
    ORDENES[args[0]][0](*args[1:])


main(sys.argv[1:])
