#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P, task P.1, and R28-3: what subida.sh compares and reads. Only Python's standard library.
#
#   subida.py autoprueba                         everything below against made-up data (it must find and not find)
#   subida.py copia <x.sgbak> <vault.bin>        the copy's vault.json is that vault, byte for byte
#   subida.py nodo <ui.xml> <package> <text>...  «x y 1|0» of the first node with one of those texts (1: enabled)
#   subida.py empieza <ui.xml> <package> <text>  the same, of a text that starts so
#   subida.py acaba <ui.xml> <package> <text>    the same, of a text that ends so
#   subida.py nombra <ui.xml> <package> <word>   the same, of a text with that word in it
#   subida.py campo <ui.xml> <package> <label>   «x y length» of the text field with that label
#   subida.py enfocado <ui.xml> <package> <label>  «x y 1|0»: whether that field has the focus
#   subida.py ver <ui.xml> <package> <label>     «x y 1|0» of the button of that field that shows or hides what it has
#   subida.py difiere <ui.xml> <package> <label> <expected>  what that field shows against what it should: the lengths, the first
#                                                place that is not the same and of which kind it is. Never what there is
#   subida.py unico <ui.xml> <package>           «x y length» of the only text field of that package
#   subida.py sin_nombre <ui.xml> <package>      «x y 1|0» of its lowest button with no text of its own nor of a child
#   subida.py aviso <ui.xml>                     «x y» of «Wait», in Android's notice that an app does not respond
#   subida.py donde <ui.xml> <package> <text>... which screen it is: the packages, how many nodes and fields they have,
#                                                which of those fixed texts are there, the buttons of that package by the
#                                                texts written in the app's code (the others are only counted, and one with
#                                                no name is said by its place) and the ids of the other packages' buttons.
#                                                No other text of the window
#   subida.py instalado <dumpsys package> <package>  «versionCode firstInstallTime»
#
# Exit 0: yes. Exit 1: read well, and no. Exit 3: it could not be read, which is never a «no».
# What it says is a fixed text, a count or a position: never a title, a password or anything of a vault.
import hashlib
import io
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
import zlib
from pathlib import Path

NO, ILEGIBLE = 1, 3
CAMPO = "android.widget.EditText"


class Ilegible(Exception):
    """What was given cannot be read; its text is fixed."""


class No(Exception):
    """It was read, and the answer is no; its text is fixed."""


# --- The copy ---

def abre_zip(origen, que):
    try:
        return zipfile.ZipFile(origen)
    except (OSError, zipfile.BadZipFile) as e:
        raise Ilegible(f"{que} no se puede leer como ZIP") from e


def resumen(origen, que):
    """(name, method, SHA-256 of the content) of each entry, in the file's order. Reading it checks its CRC."""
    with abre_zip(origen, que) as z:
        try:
            lista = [(i.filename, i.compress_type, hashlib.sha256(z.read(i)).digest()) for i in z.infolist()]
        except (OSError, zipfile.BadZipFile, zlib.error, ValueError, RuntimeError, EOFError) as e:
            raise Ilegible(f"{que} tiene una entrada que no se puede leer") from e
    if len({n for n, _, _ in lista}) != len(lista):
        raise No(f"{que} tiene dos entradas con el mismo nombre")
    return lista


def copia_de(copia, boveda):
    """[copia] is a seguridad-backup copy (Backup.kt) whose vault.json is exactly [boveda]."""
    if not boveda:
        raise Ilegible("La bóveda está vacía")
    entradas = [n for n, _, _ in resumen(copia, "La copia")]
    if "seguridad-backup" not in entradas or "vault.json" not in entradas:
        raise No("El archivo no es una copia de Clavero")
    with abre_zip(copia, "La copia") as z:
        if z.read("vault.json") != boveda:
            raise No("La bóveda de la copia no es la de la app que la hizo")


# --- The screen ---

def lee_ventana(datos):
    try:
        raiz = ET.fromstring(datos)
    except (ET.ParseError, ValueError) as e:
        raise Ilegible("El volcado de la pantalla no se puede leer") from e
    if next(raiz.iter("node"), None) is None:
        raise Ilegible("El volcado de la pantalla está vacío")
    return raiz


def caja(n):
    m = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None


def medio(c):
    return (c[0] + c[2]) // 2, (c[1] + c[3]) // 2


def recorre(n, activo=True):
    """Every node and whether it is enabled: in Compose, the text of a disabled button is a child of it."""
    if n.tag == "node":
        activo = activo and n.get("enabled") != "false"
        yield n, activo
    for hijo in n:
        yield from recorre(hijo, activo)


def textos(n):
    return [t.casefold() for t in (n.get("text"), n.get("content-desc")) if t]


def busca(raiz, paquete, vale):
    """What is typed in a field is never the answer: only a text of the screen."""
    for n, activo in recorre(raiz):
        if n.get("package") == paquete and n.get("class") != CAMPO and caja(n) and any(vale(t) for t in textos(n)):
            return *medio(caja(n)), int(activo)
    raise No("No está")


def nodo(raiz, paquete, *cuales):
    # Android draws some of its buttons in capitals: the case does not count.
    return busca(raiz, paquete, lambda t: t in [c.casefold() for c in cuales])


def empieza(raiz, paquete, prefijo):
    return busca(raiz, paquete, lambda t: t.startswith(prefijo.casefold()))


def acaba(raiz, paquete, final):
    return busca(raiz, paquete, lambda t: t.endswith(final.casefold()))


def nombra(raiz, paquete, palabra):
    return busca(raiz, paquete, lambda t: palabra.casefold() in re.split(r"[^\w-]+", t))


def halla_campo(raiz, paquete, etiqueta):
    """The field that says so itself or in a child or, if the label is a node of its own, the one it is drawn on."""
    buscada = etiqueta.casefold()
    campos = [n for n, _ in recorre(raiz) if n.get("package") == paquete and n.get("class") == CAMPO and caja(n)]
    for n in campos:
        if (n.get("hint") or "").casefold() == buscada or any(buscada in textos(h) for h in n.iter("node")):
            return n
    for n, _ in recorre(raiz):
        if n.get("package") == paquete and buscada in textos(n) and caja(n):
            x, y = medio(caja(n))
            for c in campos:
                x1, y1, x2, y2 = caja(c)
                if x1 <= x <= x2 and y1 <= y <= y2:
                    return c
    raise No("No está")


def campo(raiz, paquete, etiqueta):
    n = halla_campo(raiz, paquete, etiqueta)
    return *medio(caja(n)), len(n.get("text") or "")


def enfocado(raiz, paquete, etiqueta):
    n = halla_campo(raiz, paquete, etiqueta)
    return *medio(caja(n)), int(n.get("focused") == "true")


def ver(raiz, paquete, etiqueta):
    x1, y1, x2, y2 = caja(halla_campo(raiz, paquete, etiqueta))
    for n, activo in recorre(raiz):
        if n.get("package") == paquete and n.get("class") != CAMPO and caja(n) and any(t in ("ver", "ocultar") for t in textos(n)):
            x, y = medio(caja(n))
            if x1 <= x <= x2 and y1 <= y <= y2:
                return x, y, int(activo)
    raise No("No está")


def clase(c):
    return "nada" if not c else "una mayúscula" if c.isupper() else "una minúscula" if c.islower() else "una cifra" if c.isdigit() else "otro signo"


def difiere(raiz, paquete, etiqueta, esperado):
    visto = halla_campo(raiz, paquete, etiqueta).get("text") or ""
    largos = f"{len(visto)} caracteres de {len(esperado)}"
    if visto == esperado:
        return f"{largos}, todos iguales",
    if visto and set(visto) == {"\u2022"}:
        return f"{largos}, tapados",
    i = next((i for i, (a, b) in enumerate(zip(visto, esperado)) if a != b), min(len(visto), len(esperado)))
    return f"{largos}; el primero distinto, el {i + 1}: {clase(visto[i:i + 1])} en vez de {clase(esperado[i:i + 1])}",


def unico(raiz, paquete):
    campos = [n for n, _ in recorre(raiz) if n.get("package") == paquete and n.get("class") == CAMPO and caja(n)]
    if len(campos) != 1:
        raise No("No hay un solo campo")
    return *medio(caja(campos[0])), len(campos[0].get("text") or "")


def fijos_de(fuente):
    """The whole texts written in the app's code, without those with a part put in at run time."""
    return {t for t in re.findall(r'"((?:[^"\\\n]|\\.)*)"', fuente) if t.strip() and "$" not in t and "\\" not in t}


def textos_fijos():
    fijos = set()
    for f in (Path(__file__).resolve().parents[2] / "app/src/main/java").rglob("*.kt"):
        fijos |= fijos_de(f.read_text(encoding="utf-8"))
    return fijos


def rotulos(boton):
    """What names a button: its texts and those of its children, up to another button or a field."""
    todos = [t for t in (boton.get("text"), boton.get("content-desc")) if t]
    for h in boton:
        if h.get("clickable") != "true" and h.get("class") != CAMPO:
            todos += rotulos(h)
    return todos


def botones_propios(raiz, propio, fijos):
    """The app's buttons by its own fixed texts; the others only counted, and one with no name at all by its place."""
    dichos, ajenos = [], 0
    for n, activo in recorre(raiz):
        if n.get("package") != propio or n.get("clickable") != "true" or n.get("class") == CAMPO or not caja(n):
            continue
        todos = rotulos(n)
        apagado = "" if activo else " (desactivado)"
        # A text with no box is under something or out of what uiautomator reads: «nodo» does not find it.
        con_caja = {t for h in n.iter("node") if caja(h) or h.get("bounds") is None for t in (h.get("text"), h.get("content-desc")) if t}
        suyos = [f"«{t}»" + ("" if t in con_caja else " (su texto no se ve)") for t in todos if t in fijos]
        if suyos:
            dichos.append(" ".join(suyos) + apagado)
        elif todos:
            ajenos += 1
        else:
            dichos.append("sin nombre en {},{}".format(*medio(caja(n))) + apagado)
    dichos = list(dict.fromkeys(dichos))[:40]
    if not dichos and not ajenos:
        return ""
    return "; botones de Clavero: " + (", ".join(dichos) or "ninguno conocido") + (f"; y {ajenos} con un texto que no es fijo" if ajenos else "")


def sin_nombre(raiz, paquete):
    suyos = [(caja(n), activo) for n, activo in recorre(raiz) if n.get("package") == paquete and n.get("clickable") == "true" and n.get("class") != CAMPO and caja(n) and not rotulos(n)]
    if not suyos:
        raise No("No está")
    mas_bajo, activo = max(suyos, key=lambda s: medio(s[0])[1])
    return *medio(mas_bajo), int(activo)


def aviso(raiz):
    # AnrController's own window, whatever the language: only Android's own package can have that id.
    for n, _ in recorre(raiz):
        if n.get("package") == "android" and n.get("resource-id") == "android:id/aerr_wait" and caja(n):
            return medio(caja(n))
    raise No("No está")


def donde(raiz, propio, *conocidos, fijos=frozenset()):
    cuenta, vistos, botones = {}, [], []
    for n, activo in recorre(raiz):
        p = n.get("package") or ""
        if not re.fullmatch(r"[\w.]+", p):
            continue
        nodos, campos = cuenta.get(p, (0, 0))
        cuenta[p] = nodos + 1, campos + (n.get("class") == CAMPO)
        apagado = "" if activo else " (desactivado)"
        if caja(n) and n.get("class") != CAMPO:
            vistos += [f"«{c}»{apagado}" for c in conocidos if c.casefold() in textos(n)]
        ident = n.get("resource-id") or ""
        if p != propio and n.get("clickable") == "true" and re.fullmatch(r"[\w.:/]+", ident):
            botones.append(ident.removeprefix(p + ":id/") + apagado)
    ventana = ", ".join(f"{p} ({n} nodos, {c} campos)" for p, (n, c) in sorted(cuenta.items()))
    texto = f"En la ventana: {ventana}; de los textos conocidos: {', '.join(dict.fromkeys(vistos)) or 'ninguno'}"
    return texto + botones_propios(raiz, propio, fijos) + (f"; botones: {', '.join(list(dict.fromkeys(botones))[:20])}" if botones else ""),


# --- Android's record of the app ---

def instalado(volcado, paquete):
    trozos = re.split(r"(?m)^  Package \[", volcado)[1:]
    suyos = [t for t in trozos if t.startswith(paquete + "]")]
    if len(suyos) != 1:
        raise Ilegible("Android no da una sola ficha de Clavero")
    version = set(re.findall(r"(?m)^\s*versionCode=(\d+)\b", suyos[0]))
    primera = set(re.findall(r"\bfirstInstallTime=(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d)", suyos[0]))
    if len(version) != 1 or len(primera) != 1:
        raise Ilegible("La ficha de Clavero no trae una versión y una fecha de instalación")
    return version.pop(), primera.pop().replace(" ", "T")


# --- The self-test ---

APP = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation="0">
<node text="" content-desc="" package="app.prueba" class="android.view.View" enabled="true" bounds="[0,0][1000,2000]">
<node text="••••" focused="true" content-desc="" package="app.prueba" class="android.widget.EditText" enabled="true" bounds="[100,100][900,200]">
<node text="Clave" content-desc="" package="app.prueba" class="android.widget.TextView" enabled="true" bounds="[120,90][300,110]" /></node>
<node text="Repítela" content-desc="" package="app.prueba" class="android.widget.TextView" enabled="true" bounds="[120,340][300,360]" />
<node text="" content-desc="" package="app.prueba" class="android.widget.EditText" enabled="true" bounds="[100,300][900,400]" />
<node text="Correo" content-desc="" package="app.prueba" class="android.widget.EditText" enabled="true" bounds="[100,500][900,600]" />
<node text="" content-desc="" package="app.prueba" class="android.view.View" enabled="false" bounds="[100,700][900,800]">
<node text="Crear" content-desc="" package="app.prueba" class="android.widget.TextView" enabled="true" bounds="[400,720][600,780]" /></node>
<node text="Tapado" content-desc="" package="app.prueba" class="android.widget.TextView" enabled="true" bounds="[0,0][0,0]" />
<node text="" content-desc="Añadir" package="app.prueba" class="android.view.View" enabled="true" bounds="[800,1800][900,1900]" />
<node text="USE THIS FOLDER" content-desc="" package="app.selector" resource-id="android:id/button1" clickable="true" class="android.widget.Button" enabled="false" bounds="[0,1900][1000,2000]" />
<node text="Allow Prueba to access files in Copias-1?" content-desc="" package="app.selector" class="android.widget.TextView" enabled="true" bounds="[0,900][1000,1000]" />
</node></hierarchy>"""
# Two tabs as Android 13 gives them, with its made-up camera: cut at 2146, the text of the first one, from 2179 to 2216, is left with no box.
CORTADA = ET.fromstring("""<h><node package="app.prueba" clickable="true" bounds="[409,2074][597,2146]">
<node package="app.prueba" text="Contactos" bounds="[0,0][0,0]" /></node><node package="app.prueba" clickable="true" bounds="[800,2054][1000,2146]">
<node package="app.prueba" text="Ajustes" bounds="[800,2080][1000,2120]" /></node></h>""")


def maestras(una, otra):
    campo_de = lambda y, e, t: (f'<node package="app.prueba" class="{CAMPO}" text="{t}" hint="{e}" bounds="[0,{y}][1000,{y + 100}]"><node package="app.prueba" '
                                f'class="android.view.View" clickable="true" bounds="[800,{y}][1000,{y + 100}]"><node package="app.prueba" text="Ver" bounds="[800,{y}][1000,{y + 100}]" /></node></node>')
    return ET.fromstring(f'<h>{campo_de(100, "Maestra", una)}{campo_de(300, "Repítela", otra)}</h>')


AVISO = """<h><node package="android" class="android.widget.FrameLayout" bounds="[0,700][1000,1000]">
<node package="android" resource-id="android:id/aerr_close" text="Close app" clickable="true" bounds="[0,800][1000,900]" />
<node package="android" resource-id="android:id/aerr_wait" text="Wait" clickable="true" bounds="[0,900][1000,1000]" /></node></h>"""
BOTONES = """<h><node package="app.prueba" clickable="true" bounds="[0,0][9,9]"><node package="app.prueba" text="Bloquear" /></node>
<node package="app.prueba" clickable="true" enabled="false" bounds="[0,0][9,9]"><node package="app.prueba" content-desc="Más" /></node>
<node package="app.prueba" clickable="true" bounds="[700,1800][900,1900]"><node package="app.prueba" /></node>
<node package="app.prueba" clickable="true" bounds="[0,0][9,9]"><node package="app.prueba" text="un título" /></node>
<node package="app.prueba" clickable="true" class="android.widget.EditText" text="escrito" bounds="[0,0][9,9]"><node package="app.prueba" text="Etiqueta" /></node>
<node package="app.prueba" text="Guardar" bounds="[0,0][9,9]" /></h>"""
FICHA = """Packages:
  Package [app.prueba] (abc):
    versionCode=143 minSdk=26 targetSdk=36
    versionName=1.0
    User 0: ceDataInode=1 installed=true
      firstInstallTime=2026-01-02 03:04:05
  Package [app.prueba.otra] (def):
    versionCode=7 minSdk=26 targetSdk=36
      firstInstallTime=2025-01-02 03:04:05
"""


def hace_zip(*entradas):
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w", zipfile.ZIP_DEFLATED) as z:
        for nombre, datos in entradas:
            z.writestr(nombre, datos)
    return b.getvalue()


def sale(f, *args):
    try:
        return f(*args)
    except No:
        return "no"
    except Ilegible:
        return "ilegible"


def autoprueba():
    app = lee_ventana(APP.encode())
    marca = ("seguridad-backup", b"1\n")
    copia = hace_zip(marca, ("vault.json", b"{boveda}"))
    contenido = hashlib.sha512(b"inventado").digest() * 4
    danada = bytearray(hace_zip(marca, ("vault.json", contenido)))
    danada[danada.index(b"vault.json") + 20] ^= 0xFF

    def z(datos):
        return io.BytesIO(bytes(datos))

    casos = [
        ("copia igual", sale(copia_de, z(copia), b"{boveda}"), None),
        ("copia, otra bóveda", sale(copia_de, z(copia), b"{boveda} "), "no"),
        ("copia, sin la marca", sale(copia_de, z(hace_zip(("vault.json", b"{boveda}"))), b"{boveda}"), "no"),
        ("copia, bóveda vacía", sale(copia_de, z(copia), b""), "ilegible"),
        ("copia cortada", sale(copia_de, z(copia[:-30]), b"{boveda}"), "ilegible"),
        ("copia dañada", sale(copia_de, z(danada), contenido), "ilegible"),
        ("el aviso de que una app no responde", sale(aviso, lee_ventana(AVISO.encode())), (500, 950)),
        ("ese aviso, pintado por otra app", sale(aviso, lee_ventana(AVISO.replace('package="android"', 'package="app.prueba"').encode())), "no"),
        ("ningún aviso", sale(aviso, app), "no"),
        ("el botón sin nombre", sale(sin_nombre, lee_ventana(BOTONES.encode()), "app.prueba"), (800, 1850, 1)),
        ("ningún botón sin nombre", sale(sin_nombre, app, "app.prueba"), "no"),
        ("nodo desactivado por su botón", sale(nodo, app, "app.prueba", "Crear"), (500, 750, 0)),
        ("nodo por su descripción", sale(nodo, app, "app.prueba", "Añadir"), (850, 1850, 1)),
        ("nodo, en mayúsculas", sale(nodo, app, "app.selector", "Usar esta carpeta", "Use this folder"), (500, 1950, 0)),
        ("nodo, de otra app", sale(nodo, app, "app.selector", "Crear"), "no"),
        ("nodo sin tamaño", sale(nodo, app, "app.prueba", "Tapado"), "no"),
        ("nodo, solo el texto entero", sale(nodo, app, "app.prueba", "Cre"), "no"),
        ("nodo, no lo escrito en un campo", sale(nodo, app, "app.prueba", "Correo"), "no"),
        ("empieza", sale(empieza, app, "app.selector", "Allow "), (500, 950, 1)),
        ("empieza, no", sale(empieza, app, "app.prueba", "Allow "), "no"),
        ("acaba", sale(acaba, app, "app.selector", " in Copias-1?"), (500, 950, 1)),
        ("acaba, no a medias", sale(acaba, app, "app.selector", "Allow"), "no"),
        ("nombra", sale(nombra, app, "app.selector", "Copias-1"), (500, 950, 1)),
        ("nombra, la palabra entera", sale(nombra, app, "app.selector", "Copias"), "no"),
        ("campo, la etiqueta dentro", sale(campo, app, "app.prueba", "Clave"), (500, 150, 4)),
        ("campo, la etiqueta encima", sale(campo, app, "app.prueba", "Repítela"), (500, 350, 0)),
        ("campo que no está", sale(campo, app, "app.prueba", "Usuario"), "no"),
        ("campo, no un botón", sale(campo, app, "app.prueba", "Crear"), "no"),
        ("unico, varios", sale(unico, app, "app.prueba"), "no"),
        ("unico, ninguno", sale(unico, app, "app.selector"), "no"),
        ("unico", sale(unico, ET.fromstring(BOTONES), "app.prueba"), (4, 4, 7)),
        ("enfocado", sale(enfocado, app, "app.prueba", "Clave"), (500, 150, 1)),
        ("enfocado, no", sale(enfocado, app, "app.prueba", "Repítela"), (500, 350, 0)),
        ("ver, el de su campo", [sale(ver, maestras("ab", "ab"), "app.prueba", e) for e in ("Maestra", "Repítela")], [(900, 150, 1), (900, 350, 1)]),
        ("ver, sin él", sale(ver, app, "app.prueba", "Clave"), "no"),
        ("difiere, iguales", sale(difiere, maestras("ab-1", ""), "app.prueba", "Maestra", "ab-1"), ("4 caracteres de 4, todos iguales",)),
        ("difiere, tapado", sale(difiere, maestras("\u2022\u2022", ""), "app.prueba", "Maestra", "ab"), ("2 caracteres de 2, tapados",)),
        ("difiere, uno de más", sale(difiere, maestras("ab-1x", ""), "app.prueba", "Maestra", "ab-1"), ("5 caracteres de 4; el primero distinto, el 5: una minúscula en vez de nada",)),
        ("difiere, una tecla perdida", sale(difiere, maestras("ab1", ""), "app.prueba", "Maestra", "ab-1"), ("3 caracteres de 4; el primero distinto, el 3: una cifra en vez de otro signo",)),
        ("difiere, una mayúscula", sale(difiere, maestras("Ab-1", ""), "app.prueba", "Maestra", "ab-1"), ("4 caracteres de 4; el primero distinto, el 1: una mayúscula en vez de una minúscula",)),
        ("difiere, sin el campo", sale(difiere, app, "app.prueba", "Maestra", "ab"), "no"),
        ("donde", donde(app, "app.prueba", "Crear", "Correo", "Use this folder", "Allow"), ("En la ventana: app.prueba (10 nodos, 3 campos), app.selector (2 nodos, 0 campos); "
         "de los textos conocidos: «Crear» (desactivado), «Use this folder» (desactivado); botones: android:id/button1 (desactivado)",)),
        ("donde, los botones propios", donde(ET.fromstring(BOTONES), "app.prueba", "x", fijos={"Bloquear", "Más", "Guardar", "Etiqueta"})[0].partition("ninguno; ")[2],
         "botones de Clavero: «Bloquear», «Más» (desactivado), sin nombre en 800,1850; y 1 con un texto que no es fijo"),
        ("donde, un botón cortado por abajo", donde(CORTADA, "app.prueba", "x", fijos={"Contactos", "Ajustes"})[0].partition("ninguno; ")[2], "botones de Clavero: «Contactos» (su texto no se ve), «Ajustes»"),
        ("nodo, un botón cortado por abajo", [sale(nodo, CORTADA, "app.prueba", t) for t in ("Contactos", "Ajustes")], ["no", (900, 2100, 1)]),
        ("los textos fijos", sorted(fijos_de('a("Uno", "Dos $x") // "\\"Tres\\""\n"${y} z"')), ["Uno"]),
        ("donde, nada conocido", donde(ET.fromstring('<h><node package="app.prueba" text="secreto" /></h>'), "app.prueba", "Crear"),
         ("En la ventana: app.prueba (1 nodos, 0 campos); de los textos conocidos: ninguno",)),
        ("volcado cortado", sale(lee_ventana, APP.encode()[:300]), "ilegible"),
        ("volcado vacío", sale(lee_ventana, b""), "ilegible"),
        ("volcado sin nodos", sale(lee_ventana, b"<hierarchy rotation='0' />"), "ilegible"),
        ("instalado", sale(instalado, FICHA, "app.prueba"), ("143", "2026-01-02T03:04:05")),
        ("instalado, otra app", sale(instalado, FICHA, "app"), "ilegible"),
        ("instalado, sin fecha", sale(instalado, FICHA.replace("firstInstallTime", "otra"), "app.prueba"), "ilegible"),
    ]
    for que, da, esperado in casos:
        if da != esperado:
            raise No(f"Autoprueba: «{que}» da {da!r} y tenía que dar {esperado!r}")
    print("subida.py distingue lo que es, lo que no es y lo que no se puede leer.")


def lee(ruta):
    try:
        with open(ruta, "rb") as f:
            return f.read()
    except OSError as e:
        raise Ilegible("No está el archivo que hay que leer") from e


def pantalla(f):
    return lambda ruta, *args: print(*f(lee_ventana(lee(ruta)), *args))


def copia(archivo, boveda):
    copia_de(archivo, lee(boveda))
    print("La copia lleva la bóveda de la app que la hizo, byte a byte.")


def ficha(ruta, paquete):
    print(*instalado(lee(ruta).decode(errors="replace").replace("\r", ""), paquete))


ORDENES = {
    "autoprueba": (autoprueba, 0, 0), "copia": (copia, 2, 2),
    "nodo": (pantalla(nodo), 3, 9), "empieza": (pantalla(empieza), 3, 3), "acaba": (pantalla(acaba), 3, 3), "nombra": (pantalla(nombra), 3, 3),
    "campo": (pantalla(campo), 3, 3), "enfocado": (pantalla(enfocado), 3, 3), "ver": (pantalla(ver), 3, 3), "difiere": (pantalla(difiere), 4, 4), "unico": (pantalla(unico), 2, 2), "sin_nombre": (pantalla(sin_nombre), 2, 2), "aviso": (pantalla(aviso), 1, 1), "donde": (pantalla(lambda *args: donde(*args, fijos=textos_fijos())), 3, 99), "instalado": (ficha, 2, 2),
}


def main(args):
    orden, menos, mas = ORDENES.get(args[0] if args else "", (None, 0, 0))
    if not orden or not menos <= len(args) - 1 <= mas:
        print("uso: subida.py autoprueba|copia|nodo|empieza|acaba|nombra|campo|enfocado|ver|difiere|unico|sin_nombre|aviso|donde|instalado … (véase la cabecera)", file=sys.stderr)
        sys.exit(2)
    try:
        orden(*args[1:])
    except No as e:
        print(e, file=sys.stderr)
        sys.exit(NO)
    except Ilegible as e:
        print(e, file=sys.stderr)
        sys.exit(ILEGIBLE)


main(sys.argv[1:])
