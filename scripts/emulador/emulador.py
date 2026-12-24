#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6): what the emulator job reads on the runner's side. Only Python's standard library.
#
#   emulador.py autoprueba                       the pattern counter and the screen readers against made-up data (they must find and not find)
#   emulador.py patron <tombstone.pb> <package>  counts the harness's patterns; one line, no other content of the report
#   emulador.py centro <ui.xml> <text>           centre «x y» of the node with exactly that text; exit 1 if none
#   emulador.py empieza <ui.xml> <package> <prefix>  text of the first node of that package starting so; exit 1 if none
#   emulador.py textos <ui.xml> <package>        what is on the screen of the test app of FA0-10 (fixed texts, no data): the start of each, and the names of the other packages there
#   emulador.py mapeado <apk> <abi> < maps       whether the core's .so inside the APK is mapped as code; exit 1 if not
#   emulador.py posicion <apk> <abi>            where the core's .so begins in the APK, in hexadecimal, as ART writes it in «base.apk (offset …)»
#   emulador.py constante <name> <file.kt>       value of a string `const val`, also one joined with + over lines; exit 1 if none
#   emulador.py tecla <ui.xml> <package> <key>   centre «x y» of that key: its label, «ñ» or «borrar» (by any name in NOMBRES); 1 if none
#   emulador.py editable <ui.xml> <package>      centre «x y» of the first text field of that package; exit 1 if none
#   emulador.py borrar <ui.xml> <package>        label of the keyboard's delete key; exit 1 if none
#   emulador.py fila <ui.xml> <package> <key>    how many keys the row of that key has and the last one's name; 1 if none
#   emulador.py cuantos <ui.xml> <package>       how many nodes of that package there are, and no other content
#   emulador.py volcado <ui.xml>                 nothing: exit 1 if it is not a whole dump
#   emulador.py editor <dumpsys input_method> <package>  «inputType imeOptions» of its text field, one line per different pair
#   emulador.py lector <dumpsys accessibility> <package>  conectado, puesto, caido, apagado, otro or ilegible
#   emulador.py resumen <hex>                    «units sha256» of those UTF-16 units (four digits each), as the test screen gives them
#   emulador.py secuencias                       the steps of the contract, one per line: «row step of order units-in-hex n»
#   emulador.py juzga <answer> <field> <row> <step> [alterada]  «igual», «apunta: …» or «distinto: …», with lengths and no text
#   emulador.py quien <answer>                   which fields of the test screen have text and how many units; 1 if unreadable
#   emulador.py campo <ui.xml> <package> <n> <of>  centre «x y» of the n-th text field from the top, if they are all there or the page is at its top
#   emulador.py cual <answer> <field> <name=text>...  the name of the text that field has, or «otra cosa (n unidades)»; and what else has text
#   emulador.py menu <ui.xml>                    the names in the floating menu, only those on the list MENU («otra opción» if not)
#   emulador.py espacio <ui.xml> <package>       centre «x y» of the space bar; exit 1 if none
#   emulador.py tira <ui.xml> <package> <start>  how many texts of the keyboard have two letters or more and start so: words it suggests
#   emulador.py nodo <ui.xml> <package> <n> <of> <name> <text>  what accessibility is given of the n-th text field: «password», «focusable», its name, and «n puntos», «el texto», «vacío» or «otra cosa»
#   emulador.py eventos <uiautomator events> <package> <text>  seven counts. Of passwords: text changes, those with anything but dots, length of the last one, selections. Of the others: text changes, those with that text, selections
#   emulador.py fotogramas <dumpsys gfxinfo> <package>  «frames p50 p90 p99 slow» of its main process, in ms; exit 1 if none
#   emulador.py tapado <ui.xml> <package>        whether the text field with the focus is whole and above the test keyboard
#   emulador.py permisos <dumpsys package>       its permissions of the kind that is asked for and that it does not have, one per line
#   emulador.py trozo <hprof> <pattern>          «longest times loose»: the longest piece of the pattern in the heap dump, how many times it is whole, and the longest one among the texts of one letter; 1 if the dump is not whole
#   … | emulador.py autorrelleno <package/class>  from dumpsys autofill, the ids of the sessions of that screen in Android's history, in one line; 1 without a history
#   … | emulador.py destino <x> <y>              from dumpsys input, which window gets a tap there: its name, «ninguna», or 1 if unreadable
#   … | emulador.py servida <0xhash>             from dumpsys input_method, whom the keyboard serves in the test app and who is next: «esta», «otra» or «ninguna», each; 1 if unreadable
#   emulador.py azar <todo|letras>               «pattern units-in-hex»: 24 letters and figures, or only letters, at random and with no pair twice
#   emulador.py basura                           the pattern of «Basura», by the same formula as the test app
#   emulador.py elf <apk>                        LOAD alignment of every 64-bit .so of the APK (16 KB); exit 1 if less
import hashlib
import re
import secrets
import struct
import sys
import unicodedata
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


# The contract with a keyboard (part 0 bis of 3.0, task 0b.6, B1): what each order leaves in our field and in today's. Rows 6, 15
# and 16 have a value for each one, written before measuring (R16-15, R16-16); in row 14, today's is only written down (None).
EMOJI = "\U0001F600"
CONTRATO = [
    # row, orders (name, text, n), «Propio», «De hoy»
    (1, [("letras", "Clavero-93", 1)], "Clavero-93", "Clavero-93"),
    (2, [("letras", "año", 1)], "año", "año"),
    (3, [("compone", "canción", 1), ("termina", "", 1)], "canción", "canción"),
    (4, [("compone", "cancion", 1), ("confirma", "canción", 1)], "canción", "canción"),
    (5, [("confirma", "´", 1), ("borra", "", 1), ("confirma", "á", 1)], "á", "á"),
    (6, [("confirma", "ab", 1), ("compone", "cd", 1), ("borra", "", 1)], "acd", "abc"),
    (7, [("confirma", "x" + EMOJI, 1), ("borraPuntos", "", 1)], "x", "x"),
    (8, [("confirma", "x" + EMOJI, 1), ("borra", "", 2)], "x", "x"),
    (9, [("confirma", "n\u0303", 1)], "n\u0303", "n\u0303"),
    (10, [("confirma", "\ud83d", 1)], "\ud83d", "\ud83d"),
    (11, [("confirma", "€ß漢 ", 1)], "€ß漢 ", "€ß漢 "),
    (12, [("borra", "", 5)], "", ""),
    # In eight orders: none of them keeps the keyboard busy for long.
    (13, [("letras", "a", 512)] * 8, "a" * 4096, "a" * 4096),
    (14, [("confirma", "clave\n", 1)], "clave\n", None),
    (15, [("confirma", "x" + EMOJI, 1), ("borra", "", 1)], "x", "x\ud83d"),
    (16, [("confirma", "x" + EMOJI, 1), ("borra", "", 1), ("borra", "", 1)], "", "x"),
]
# What the review of tasks 0b.4 and 0b.5 adds: the keyboard's session changes in the middle of a composition, a batch, a paste,
# a key and a selection that ours refuses. Today's field is only written down; in the last row, ours too.
ADEMAS = [
    (17, [("confirma", "ab", 1), ("compone", "cd", 1), ("reinicia", "", 1), ("confirma", "e", 1)], "abcde", None),
    (18, [("confirma", "ab", 1), ("compone", "cd", 1), ("cambia", "", 1), ("confirma", "e", 1)], "abcde", None),
    (19, [("confirma", "ab", 1), ("compone", "cd", 1), ("lote", "ef", 1), ("confirma", "g", 1)], "abcdefg", None),
    # android.R.id.paste, with «prueba» in the clipboard.
    (20, [("confirma", "ab", 1), ("compone", "cd", 1), ("menu", "", 16908322), ("confirma", "e", 1)], "abcdpruebae", None),
    # KEYCODE_X, from adb and not from the keyboard.
    (21, [("confirma", "ab", 1), ("compone", "cd", 1), ("tecla", "", 52), ("confirma", "e", 1)], "abcdxe", None),
    (22, [("confirma", "abcd", 1), ("selecciona", "", 2), ("borra", "", 1), ("confirma", "", 1)], None, None),
]
CAMPOS = ("Propio", "Propio 2", "Propio numérico", "Propio del diálogo", "De hoy", "Buscar", "De hoy sin marca")


def en_unidades(texto):
    """As Android counts: a list of UTF-16 units, also with lone surrogates."""
    b = texto.encode("utf-16-le", "surrogatepass")
    return list(struct.unpack(f"<{len(b) // 2}H", b))


def huella(unidades):
    return len(unidades), hashlib.sha256(struct.pack(f"<{len(unidades)}H", *unidades)).hexdigest()


def tras(ordenes, propio):
    """What the first [ordenes] of a row leave: the table says how each row ends, and this, how it is after each step."""
    texto, compone = [], 0
    for orden, u, n in ordenes:
        suyo, u = u, en_unidades(u)
        if orden in ("letras", "confirma"):
            texto, compone = texto[: len(texto) - compone] + u * n, 0
        elif orden == "compone":
            texto, compone = texto[: len(texto) - compone] + u, len(u)
        elif orden in ("termina", "reinicia", "cambia"):
            compone = 0
        elif orden in ("lote", "menu", "tecla"):
            texto, compone = texto + en_unidades({"lote": suyo, "menu": "prueba", "tecla": "x"}[orden]), 0
        elif orden == "selecciona":
            pass
        else:
            # Ours deletes before the composition and never half a pair; today's, from the end and by units.
            cola = texto[len(texto) - compone:] if propio else []
            texto = texto[: len(texto) - len(cola)]
            quedan = n
            while texto and quedan > 0:
                par = len(texto) > 1 and 0xDC00 <= texto[-1] < 0xE000 and 0xD800 <= texto[-2] < 0xDC00
                entero = par and (propio or orden == "borraPuntos")
                texto = texto[:-2] if entero else texto[:-1]
                quedan -= 2 if entero and orden == "borra" else 1
            texto = texto + cola
            compone = min(compone, len(texto))
    return texto


def secuencias():
    for fila, ordenes, _, _ in CONTRATO + ADEMAS:
        for i, (orden, u, n) in enumerate(ordenes, 1):
            print(fila, i, len(ordenes), orden, "".join(f"{x:04x}" for x in en_unidades(u)) or "-", n)


def lee_resumen(respuesta):
    """{field: (units, sha)} of the answer of the test screen, or None if a field is missing or closed."""
    campos = {m[1]: (int(m[2]), m[3]) for m in re.finditer(r"^(" + "|".join(CAMPOS) + r"): (\d+) ([0-9a-f]{64})\b", respuesta, re.M)}
    return campos if set(campos) == set(CAMPOS) else None


def juicio(respuesta, campo, fila, paso, alterada=False):
    campos = lee_resumen(respuesta)
    if campos is None:
        return "distinto: la pantalla no da el resumen de sus siete campos"
    otros = [f"«{c}» ({n})" for c, (n, _) in campos.items() if n and c != campo]
    if otros:
        return "distinto: hay texto en " + ", ".join(otros)
    _, ordenes, propio, hoy = next(x for x in CONTRATO + ADEMAS if x[0] == fila)
    es_propio = campo.startswith("Propio")
    medido = campos[campo]
    espera = tras(ordenes[:paso], es_propio)
    if (propio if es_propio else hoy) is None:
        if paso < len(ordenes):
            return "sin mirar"
        que = {huella([x for x in espera if x != 10]): "sin el salto de línea", huella([]): "vacío", huella(espera): "lo previsto para el propio"}
        if fila == 14:
            que[huella(espera)] = "con el salto de línea"
        return f"apunta: {medido[0]} unidades, {que.get(medido, 'otra cosa')}"
    if alterada:
        espera = [espera[0] ^ 1] + espera[1:]
    if medido == huella(espera):
        return "igual"
    # Which known mistake it is, if it is one: enough to correct it without seeing the text.
    texto = "".join(map(chr, espera))
    conocidos = [
        ("como antes de esta orden", tras(ordenes[: paso - 1], es_propio)),
        ("lo que se espera del otro campo", tras(ordenes[:paso], not es_propio)),
        ("vacío", []),
        ("la orden, hecha dos veces", tras(ordenes[:paso] + ordenes[paso - 1:paso], es_propio)),
        ("con U+FFFD en lugar del sustituto suelto", [0xFFFD if 0xD800 <= x < 0xE000 else x for x in espera]),
        ("con «?» en lugar del sustituto suelto", [0x3F if 0xD800 <= x < 0xE000 else x for x in espera]),
        ("sin el sustituto suelto", [x for x in espera if not 0xD800 <= x < 0xE000]),
        ("normalizado (NFC)", en_unidades(unicodedata.normalize("NFC", texto))),
        ("sin el salto de línea", [x for x in espera if x != 10]),
        ("con mayúscula al principio", en_unidades(texto[:1].upper() + texto[1:])),
        ("con un espacio de más", espera + [0x20]),
        ("sin el espacio del final", en_unidades(texto.rstrip(" "))),
    ]
    pista = "" if alterada else next((que for que, unidades in conocidos if huella(unidades) == medido), "")
    return f"distinto: {medido[0]} unidades y tenían que ser {len(espera)}" + (f" ({pista})" if pista else "")


def nodo_de_campo(raiz, paquete, n, cuantos_):
    """By its place: how Compose names a field for accessibility is not fixed. With all of them on the screen, or with the first
    line of the page, which says that nothing above is missing: a tall keyboard hides the last ones."""
    campos = sorted((x for x in raiz.iter("node") if x.get("package") == paquete and x.get("class") == "android.widget.EditText" and medio(x)), key=lambda x: medio(x)[::-1])
    arriba = any(x.get("package") == paquete and (x.get("text") or "").startswith("App de prueba de un campo") and medio(x) for x in raiz.iter("node"))
    if len(campos) != cuantos_ and not (arriba and n <= len(campos) < cuantos_):
        return None
    return campos[n - 1]


def busca_campo(raiz, paquete, n, cuantos_):
    x = nodo_de_campo(raiz, paquete, n, cuantos_)
    return None if x is None else medio(x)


def solo_puntos(texto):
    return not texto.strip("•")


def describe(raiz, paquete, n, cuantos_, nombre, texto):
    x = nodo_de_campo(raiz, paquete, n, cuantos_)
    if x is None:
        return None
    suyo = x.get("text") or ""
    que = "vacío" if not suyo else "el texto" if suyo == texto else f"{len(suyo)} puntos" if solo_puntos(suyo) else "otra cosa"
    # A dump without the attribute is not a node without a name: uiautomator does not write it before a late version of Android 15
    # (AccessibilityNodeInfoDumper.java: neither android-13.0.0_r83 nor android-15.0.0_r1 has it; android-15.0.0_r36 does).
    como = "el volcado no dice nombres" if x.get("hint") is None else "con su nombre" if x.get("hint") == nombre else "sin su nombre"
    return ", ".join([de for de in ("password", "focusable") if x.get(de) == "true"] + [como, que])


# What an event may say besides circles: what is written on the screen, in the dialog and in the test keyboard.
FIJOS = {"", "null", "Propio del diálogo", "De Android", "Cerrar", "Prueba del campo de Clavero", "Teclado de prueba de Clavero (no usar)"}


def cuenta_eventos(eventos_, paquete, texto):
    """Of what the app sends while one field is written in: its changes of text, how many events of any kind say something that is
    neither circles nor a fixed name (or are a change without the mark of a password, or cannot be read), how long the last change
    is, its changes of selection, how many changes have [texto], and the kinds of the bad ones. It takes one field at a time: with
    two, what one of them leaks would pass for the other's."""
    cambios = malos = largo = elige = con = 0
    tipos = []
    for linea in eventos_.splitlines():
        m = re.search(r"EventType: ([A-Z_]+); .*?PackageName: ([^;]*);", linea)
        if not m or m[2] != paquete:
            continue
        dice = re.search(r" \[ ClassName: .*?; Text: \[(.*)\]; ContentDescription: (.*?); ItemCount: .*?; BeforeText: (.*?); FromIndex: .* \]; recordCount: 0$", linea)
        clave = "; Password: true" in linea
        cambia = m[1] == "TYPE_VIEW_TEXT_CHANGED"
        if dice is None or not all(x in FIJOS or solo_puntos(x) for x in (*dice[1].split(", "), dice[2], dice[3])) or (cambia and not clave):
            malos += 1
            tipos += [m[1]] * (m[1] not in tipos)
        elige += m[1] == "TYPE_VIEW_TEXT_SELECTION_CHANGED"
        if cambia:
            cambios += 1
            largo = len(dice[1]) if dice else 0
            con += bool(dice) and texto in dice[1]
    return cambios, malos, largo, elige, con, ",".join(tipos) or "-"


# LocalLog, one line per session (AutofillManagerServiceImpl.java, Android 16).
SESIONES = """Requests history:

2025-12-22T10:00:02 - id=9 uid=10200 a={app.prueba/app.prueba.Pantalla} s=com.otra.app u=0 i=1:i2 b=null hc=true f=0 aa=false
2025-12-22T10:00:01 - id=8 uid=10201 a={com.otra/.Pantalla} s=app.prueba u=0 i=1 b=null hc=true f=0 aa=false
2025-12-22T10:00:00 - id=7 uid=10200 a={app.prueba/app.prueba.Pantalla} s=null u=0 i=1 b=null hc=true f=0 aa=true
2025-12-22T09:59:59 - id=6 uid=10200 a={app.prueba/app.prueba.Control} s=null u=0 i=1 b=null hc=true f=0 aa=false
"""


def sesiones(volcado, pantalla_):
    """The ids of the autofill sessions of that screen (package/class) in Android's history, which keeps only the last 20 of all: the
    new ones count. None if there is no history."""
    return set(re.findall(rf"\bid=(-?\d+) uid=\d+ a=\{{{re.escape(pantalla_)}\}}", volcado)) if "Requests history:" in volcado else None


VENTANA_DE_TOQUES = re.compile(r"^ *\d+: name='([^']*)', .*?inputConfig=([A-Z0-9_x| ]*), .*?touchableRegion=((?:\[-?\d+,-?\d+\]\[-?\d+,-?\d+\]\|?)+|<empty>)", re.M)


def busca_destino(volcado, x, y):
    """The first window from the top whose touchable region has that point, by its class or its name and nothing else of it."""
    ventanas = VENTANA_DE_TOQUES.findall(volcado)
    if not ventanas:
        return None
    for nombre, modo, region in ventanas:
        if {"NOT_TOUCHABLE", "NOT_VISIBLE", "SPY"} & set(modo.replace("|", " ").split()):
            continue
        for a, b, c, d in re.findall(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", region):
            if int(a) <= x < int(c) and int(b) <= y < int(d):
                nombre = nombre.split(" ")[-1]
                return nombre if re.fullmatch(r"[A-Za-z0-9._/$:#-]{1,120}", nombre) else "una sin nombre"
    return "ninguna"


def busca_servida(volcado, huella_):
    """Whom the keyboard serves, and who is next. Read here because InputMethodManager.isActive() is not only a look: it calls
    checkFocus(), which may start the keyboard again."""
    salida = []
    for que in ("mServedView", "mNextServedView"):
        vistas = re.findall(rf"^ *{que}=(.*)$", volcado, re.M)
        if not vistas:
            return None
        if any(re.search(rf"\.CampoSecretoView\{{{huella_} ", v) for v in vistas):
            salida.append("esta")
        elif any("CampoSecretoView{" in v or "AndroidComposeView{" in v for v in vistas):
            salida.append("otra")
        else:
            salida.append("ninguna")
    return tuple(salida)


def cuenta_cierres(volcado):
    """How many closes Android has on record, and how many of them were a crash, a native crash or an ANR (4, 5 and 6)."""
    return volcado.count("ApplicationExitInfo #"), len(re.findall(r" reason=[456] ", volcado))


def lee_fotogramas(volcado, paquete):
    _, hay, suyo = volcado.partition(f" [{paquete}] **")
    suyo = suyo.partition("** Graphics info")[0]
    n = [re.search(rf"^{que}: (\d+)", suyo, re.M) for que in ("Total frames rendered", "50th percentile", "90th percentile", "99th percentile", "Janky frames")]
    return tuple(int(m[1]) for m in n) if hay and all(n) else None


# 56 dp in the emulator (420 dpi) are 147 px: with less, a part of the field is out of the screen.
ENTERO = 140


def mira_tapado(raiz, paquete):
    suyos = [x for x in raiz.iter("node") if x.get("package") == paquete and medio(x)]
    def borde(x, i):
        return int(re.findall(r"-?\d+", x.get("bounds"))[i])
    campo_ = next((x for x in suyos if x.get("class") == "android.widget.EditText" and x.get("focused") == "true"), None)
    teclado = next((x for x in suyos if (x.get("text") or "").startswith("Teclado de prueba")), None)
    if campo_ is None:
        return "ningún campo tiene el foco"
    if teclado is None:
        return "no se ve el teclado"
    if borde(campo_, 3) > borde(teclado, 1):
        return "tapado"
    return "a la vista" if borde(campo_, 3) - borde(campo_, 1) >= ENTERO else "cortado"


def lee_permisos(volcado):
    return sorted(set(re.findall(r"^\s*([A-Za-z0-9_.]+): granted=false\b", volcado, re.M)))


def con_escapes(texto):
    """\\ud83d in an order of the shell: half a pair has no UTF-8."""
    return re.sub(r"\\u([0-9a-f]{4})", lambda m: chr(int(m[1], 16)), texto)


def cual_es(respuesta, campo, nombres):
    """[nombres]: (name, text). The first one that is what the field has; and which others have something, as a stray key would leave."""
    campos = lee_resumen(respuesta)
    if campos is None:
        return "la pantalla no da el resumen de sus siete campos"
    nombre = next((que for que, texto in nombres if huella(en_unidades(texto)) == campos[campo]), f"otra cosa ({campos[campo][0]} unidades)")
    otros = [f"«{c}» ({n})" for c, (n, _) in campos.items() if n and c != campo]
    return nombre + (", y hay texto en " + ", ".join(otros) if otros else "")


# Android's floating menu, ours and Compose's: the names that may be said. In any other, «otra opción».
MENU = ("Pegar", "Vaciar", "Copiar", "Cortar", "Seleccionar todo", "Compartir", "Autocompletar", "Paste", "Copy", "Cut", "Select all", "Share", "Autofill")


def ventanas(nodo, vistas):
    """The nodes of each window once, by its id: two menus at the same time are still two."""
    for n in nodo:
        if n.tag == "window" and n.get("id"):
            if n.get("id") in vistas:
                continue
            vistas.add(n.get("id"))
        if n.tag == "node":
            yield n
        yield from ventanas(n, vistas)


def lee_menu(raiz):
    suyos = [n for n in ventanas(raiz, set()) if (n.get("resource-id") or "").endswith(":id/floating_toolbar_menu_item_text") and n.get("text")]
    return [n.get("text") if n.get("text") in MENU else "otra opción" for n in suyos]


def busca_espacio(raiz, paquete):
    """By name, or the widest key at the height of the last row or below the delete key: its name changes with the language."""
    if (en := busca_tecla(raiz, paquete, "espacio")) or not (borrar := busca_tecla(raiz, paquete, "borrar")):
        return en
    anchos = []
    for n in raiz.iter("node"):
        if n.get("package") == paquete and n.get("clickable") == "true" and medio(n) and medio(n)[1] > borrar[1] + 20:
            x1, _, x2, _ = map(int, re.findall(r"-?\d+", n.get("bounds")))
            anchos.append((x2 - x1, medio(n)))
    return max(anchos)[1] if anchos else None


def cuenta_tira(raiz, paquete, principio):
    vistos = {n.get(que) or "" for n in raiz.iter("node") if n.get("package") == paquete for que in ("text", "content-desc")}
    return sum(len(x) > 1 and x.lower().startswith(principio) for x in vistos)


PAGINA_ARRIBA = """<hierarchy><node text="App de prueba de un campo de contraseña." package="app.prueba" bounds="[0,0][400,40]" />
<node class="android.widget.EditText" package="app.prueba" bounds="[0,300][400,400]" /><node class="android.widget.EditText" package="app.prueba" bounds="[0,500][400,600]" /></hierarchy>"""
MENU_FLOTANTE = """<hierarchy><node text="Pegar" resource-id="android:id/floating_toolbar_menu_item_text" bounds="[0,0][9,9]" />
<node text="Secreto" resource-id="android:id/floating_toolbar_menu_item_text" bounds="[0,0][9,9]" /><node text="Vaciar todo" bounds="[0,0][9,9]" /></hierarchy>"""
# uiautomator dump --windows writes a popup twice: inside its parent's window and on its own (AccessibilityNodeInfoDumper).
MENU_REPETIDO = """<displays><display id="0"><window id="7">%s<hierarchy /></window>%s</display></displays>"""
VENTANA_DEL_MENU = '<window id="%d">' + MENU_FLOTANTE + "</window>"
FILA_DE_ABAJO = """<hierarchy><node content-desc="Eliminar" clickable="true" package="app.teclas" bounds="[900,1700][1000,1800]" />
<node text="Casa" package="app.teclas" bounds="[0,1500][90,1590]" /><node text="c" package="app.teclas" bounds="[100,1500][190,1590]" />
<node content-desc="?" clickable="true" package="app.teclas" bounds="[200,1850][800,1950]" /><node content-desc="%s" clickable="true" package="app.teclas" bounds="[850,1850][950,1950]" /></hierarchy>"""

# As View and Compose give them to accessibility, in the dump: ours hidden, and «Buscar».
NODOS = """<hierarchy><node text="App de prueba de un campo de contraseña." package="app.prueba" bounds="[0,0][400,40]" />
<node class="android.widget.EditText" text="••" hint="Propio" password="true" focusable="true" focused="true" package="app.prueba" bounds="[0,300][400,447]" />
<node class="android.widget.EditText" text="Clavero-93" password="false" focusable="true" focused="false" package="app.prueba" bounds="[0,500][400,600]" />
<node text="Teclado de prueba de Clavero" package="app.prueba" bounds="[0,%d][400,900]" /></hierarchy>"""
# AccessibilityEvent.toString.
EVENTO = ("12-22 10:00:00.000 EventType: TYPE_VIEW_TEXT_%s; EventTime: 1; PackageName: %s; MovementGranularity: 0; Action: 0; ContentChangeTypes: []; WindowChangeTypes: [] "
          "[ ClassName: android.widget.EditText; Text: [%s]; ContentDescription: null; ItemCount: -1; CurrentItemIndex: -1; Enabled: true; Password: %s; Checked: false; "
          "BeforeText: %s; FromIndex: 0; ToIndex: -1; AddedCount: 1 ]; recordCount: 0\n")
DEL_PROPIO = (EVENTO % ("CHANGED", "app.prueba", "•••", "true", "••") + EVENTO % ("CHANGED", "app.otra", "Clavero-93", "false", "null")
              + (EVENTO % ("CHANGED", "app.prueba", "De Android, Cerrar", "false", "null")).replace("TYPE_VIEW_TEXT_CHANGED", "TYPE_WINDOW_STATE_CHANGED"))
DE_ANDROID = EVENTO % ("CHANGED", "app.prueba", "Clavero-93", "false", "Clavero-9") + EVENTO % ("SELECTION_CHANGED", "app.prueba", "Clavero-93", "false", "null")
ANUNCIO = (EVENTO % ("CHANGED", "app.prueba", "%s", "false", "null")).replace("TYPE_VIEW_TEXT_CHANGED", "TYPE_ANNOUNCEMENT")
# As ApplicationExitInfo.dump writes it (android-16.0.0_r1).
CIERRES = "".join(f"""        ApplicationExitInfo #{n}:
          timestamp=2026-12-23 06:32:21.000 pid=1 realUid=10201 packageUid=10201 definingUid=10201 user=0
           process=app.prueba reason=%d (OTHER) subreason=0 (UNKNOWN) status=0
""" for n in (0, 1))
GFX = """** Graphics info for pid 12 [app.prueba:teclado] **
Total frames rendered: 7
50th percentile: 1ms
** Graphics info for pid 11 [app.prueba] **

Stats since: 1ns
Total frames rendered: 61
Janky frames: 3 (4.92%)
Janky frames (legacy): 9 (14.75%)
50th percentile: 9ms
90th percentile: 13ms
95th percentile: 14ms
99th percentile: 20ms
"""
PERMISOS = """    requested permissions:
      android.permission.INTERNET
    runtime permissions:
      android.permission.READ_PHONE_STATE: granted=true, flags=[ USER_SET ]
      android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SENSITIVE ]
      android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SENSITIVE ]
"""


def autoprueba_del_contrato():
    # Fixed by hand: printf Año | iconv -f UTF-8 -t UTF-16LE | sha256sum.
    ano = (3, "4e2060afd81d73c4b629e24835738e1c8f9fc5f97654c9657d4f1593b771fa38")
    def respuesta(**con):
        return "".join(f"\n{c}: {n} {h}" for c in CAMPOS for n, h in [huella(con.get(c.replace(" ", "_"), []))])
    bien = [("resumen de «Año»", huella(en_unidades("Año")), ano), ("el mismo, con una unidad cambiada", huella(en_unidades("Añp")) == ano, False),
            ("un sustituto suelto es una unidad", huella(en_unidades("\ud83d"))[0], 1), ("las filas", [x[0] for x in CONTRATO + ADEMAS], list(range(1, 23)))]
    for fila, ordenes, propio, hoy in CONTRATO + ADEMAS:
        if propio is not None:
            bien.append((f"fila {fila}, el propio", tras(ordenes, True), en_unidades(propio)))
        if hoy is not None:
            bien.append((f"fila {fila}, el de hoy", tras(ordenes, False), en_unidades(hoy)))
    clave, otra = en_unidades("Clavero-93"), en_unidades("Clavero-92")
    bien += [
        ("juzga, igual", juicio(respuesta(Propio=clave), "Propio", 1, 1), "igual"),
        ("juzga, otra última letra", juicio(respuesta(Propio=otra), "Propio", 1, 1), "distinto: 10 unidades y tenían que ser 10"),
        ("juzga, lo esperado alterado", juicio(respuesta(Propio=clave), "Propio", 1, 1, True), "distinto: 10 unidades y tenían que ser 10"),
        ("juzga, en otro campo", juicio(respuesta(De_hoy=clave), "Propio", 1, 1), "distinto: hay texto en «De hoy» (10)"),
        ("juzga, sin respuesta", juicio("nada", "Propio", 1, 1), "distinto: la pantalla no da el resumen de sus siete campos"),
        ("juzga, la fila 6 en el propio", juicio(respuesta(Propio=en_unidades("abc")), "Propio", 6, 3), "distinto: 3 unidades y tenían que ser 3 (lo que se espera del otro campo)"),
        ("juzga, la fila 6 en el de hoy", juicio(respuesta(De_hoy=en_unidades("abc")), "De hoy", 6, 3), "igual"),
        ("juzga, una orden perdida", juicio(respuesta(Propio=en_unidades("´")), "Propio", 5, 2), "distinto: 1 unidades y tenían que ser 0 (como antes de esta orden)"),
        ("juzga, la fila 14 en el de hoy", juicio(respuesta(De_hoy=en_unidades("clave")), "De hoy", 14, 1), "apunta: 5 unidades, sin el salto de línea"),
        ("juzga, a mitad de una fila que solo se apunta", juicio(respuesta(), "De hoy", 17, 2), "sin mirar"),
        ("juzga, la fila 17 en el propio", juicio(respuesta(Propio=en_unidades("abe")), "Propio", 17, 4), "distinto: 3 unidades y tenían que ser 5"),
        ("juzga, la fila 14 en el propio", juicio(respuesta(Propio=en_unidades("clave")), "Propio", 14, 1), "distinto: 5 unidades y tenían que ser 6 (sin el salto de línea)"),
        ("campo, el segundo", busca_campo(ET.fromstring(VENTANAS.partition("?>")[2]), "app.prueba", 2, 2), (200, 550)),
        ("campo, con la página en lo más alto", busca_campo(ET.fromstring(PAGINA_ARRIBA), "app.prueba", 2, 3), (200, 550)),
        ("campo, tapado por el teclado", busca_campo(ET.fromstring(PAGINA_ARRIBA), "app.prueba", 3, 3), None),
        ("cual, el esperado", cual_es(respuesta(Propio=clave), "Propio", [("vacío", ""), ("bien", "Clavero-93")]), "bien"),
        ("cual, ninguno", cual_es(respuesta(Propio=otra), "Propio", [("vacío", ""), ("bien", "Clavero-93")]), "otra cosa (10 unidades)"),
        ("cual, y en otro campo", cual_es(respuesta(De_hoy=clave), "Propio", [("vacío", "")]), "vacío, y hay texto en «De hoy» (10)"),
        ("cual, medio par", con_escapes("x\\ud83d"), "x\ud83d"),
        ("cual, sin respuesta", cual_es("nada", "Propio", []), "la pantalla no da el resumen de sus siete campos"),
        ("menú", lee_menu(ET.fromstring(MENU_FLOTANTE)), ["Pegar", "otra opción"]),
        ("menú, escrito dos veces", lee_menu(ET.fromstring(MENU_REPETIDO % ((VENTANA_DEL_MENU % 9,) * 2))), ["Pegar", "otra opción"]),
        ("menú, dos de verdad", lee_menu(ET.fromstring(MENU_REPETIDO % (VENTANA_DEL_MENU % 9, VENTANA_DEL_MENU % 10))), ["Pegar", "otra opción"] * 2),
        ("menú, si no hay", lee_menu(ET.fromstring(PAGINA_ARRIBA)), []),
        ("nodo, el propio", describe(ET.fromstring(NODOS % 500), "app.prueba", 1, 2, "Propio", "x"), "password, focusable, con su nombre, 2 puntos"),
        ("nodo, el de comparar", describe(ET.fromstring(NODOS % 500), "app.prueba", 2, 2, "Buscar", "Clavero-93"), "focusable, el volcado no dice nombres, el texto"),
        ("nodo, con el nombre vacío", describe(ET.fromstring((NODOS % 500).replace('hint="Propio"', 'hint=""')), "app.prueba", 1, 2, "Propio", "x"), "password, focusable, sin su nombre, 2 puntos"),
        ("nodo, con el nombre de otro", describe(ET.fromstring((NODOS % 500).replace('hint="Propio"', 'hint="Propio 2"')), "app.prueba", 1, 2, "Propio", "x"), "password, focusable, sin su nombre, 2 puntos"),
        ("nodo, si enseña una letra", describe(ET.fromstring((NODOS % 500).replace("••", "•3")), "app.prueba", 1, 2, "Propio", "Clavero-93"), "password, focusable, con su nombre, otra cosa"),
        ("nodo, si no está", describe(ET.fromstring(NODOS % 500), "app.prueba", 3, 3, "Propio", "x"), None),
        ("eventos, el propio", cuenta_eventos(DEL_PROPIO, "app.prueba", "Clavero-93"), (1, 0, 3, 0, 0, "-")),
        ("eventos, el de comparar", cuenta_eventos(DE_ANDROID, "app.prueba", "Clavero-93"), (1, 2, 10, 1, 1, "TYPE_VIEW_TEXT_CHANGED,TYPE_VIEW_TEXT_SELECTION_CHANGED")),
        ("eventos, con la última letra", cuenta_eventos(DEL_PROPIO.replace("•••", "••3"), "app.prueba", "Clavero-93")[1], 1),
        ("eventos, con lo que había antes", cuenta_eventos(DEL_PROPIO.replace("BeforeText: ••;", "BeforeText: C•;"), "app.prueba", "Clavero-93")[1], 1),
        ("eventos, con la descripción", cuenta_eventos(DEL_PROPIO.replace("ContentDescription: null", "ContentDescription: C"), "app.prueba", "Clavero-93")[1], 2),
        ("eventos, sin la marca de contraseña", cuenta_eventos(DEL_PROPIO.replace("Password: true", "Password: false"), "app.prueba", "Clavero-93")[1], 1),
        ("eventos, uno que filtra sin la marca", cuenta_eventos(DEL_PROPIO + EVENTO % ("CHANGED", "app.prueba", "Clavero-93", "false", "null"), "app.prueba", "Clavero-93")[1:5], (1, 10, 0, 1)),
        ("eventos, uno de otra clase", cuenta_eventos(DEL_PROPIO + ANUNCIO % "Clavero-93", "app.prueba", "Clavero-93"), (1, 1, 3, 0, 0, "TYPE_ANNOUNCEMENT")),
        ("eventos, uno que no se entiende", cuenta_eventos(DEL_PROPIO.replace("; Text: ", "; Otro: "), "app.prueba", "Clavero-93")[1], 2),
        ("eventos, ninguno", cuenta_eventos("", "app.prueba", "x"), (0, 0, 0, 0, 0, "-")),
        ("cierres", cuenta_cierres(CIERRES % (13, 10)), (2, 0)),
        ("cierres, uno por un fallo", [cuenta_cierres(CIERRES % (10, uno))[1] for uno in (4, 5, 6)], [1, 1, 1]),
        ("cierres, ninguno apuntado", cuenta_cierres(""), (0, 0)),
        ("sesiones de autorrelleno", sesiones(SESIONES, "app.prueba/app.prueba.Pantalla"), {"7", "9"}),
        ("sesiones, otra pantalla", sesiones(SESIONES, "app.prueba/app.prueba.Control"), {"6"}),
        ("sesiones, otra app", sesiones(SESIONES, "app/app.prueba.Pantalla"), set()),
        ("sesiones, sin historial", sesiones("Can't find service: autofill", "app.prueba/app.prueba.Pantalla"), None),
        ("fotogramas", lee_fotogramas(GFX, "app.prueba"), (61, 9, 13, 20, 3)),
        ("fotogramas, otra app", lee_fotogramas(GFX, "app"), None),
        ("tapado, no", mira_tapado(ET.fromstring(NODOS % 447), "app.prueba"), "a la vista"),
        ("tapado, por un punto", mira_tapado(ET.fromstring(NODOS % 446), "app.prueba"), "tapado"),
        ("tapado, a medias", mira_tapado(ET.fromstring((NODOS % 500).replace("[400,447]", "[400,420]")), "app.prueba"), "cortado"),
        ("tapado, sin teclado", mira_tapado(ET.fromstring((NODOS % 500).replace("Teclado", "Otro")), "app.prueba"), "no se ve el teclado"),
        ("tapado, sin foco", mira_tapado(ET.fromstring((NODOS % 500).replace('focused="true"', "")), "app.prueba"), "ningún campo tiene el foco"),
        ("permisos", lee_permisos(PERMISOS), ["android.permission.POST_NOTIFICATIONS"]),
        ("espacio, por su ancho", busca_espacio(ET.fromstring(FILA_DE_ABAJO % "raro"), "app.teclas"), (500, 1900)),
        ("espacio, por su nombre", busca_espacio(ET.fromstring(FILA_DE_ABAJO % "Espacio"), "app.teclas"), (900, 1900)),
        ("espacio, sin teclado", busca_espacio(ET.fromstring(PAGINA_ARRIBA), "app.teclas"), None),
        ("tira", cuenta_tira(ET.fromstring(FILA_DE_ABAJO % "raro"), "app.teclas", "cas"), 1),
        ("campo, si falta alguno", busca_campo(ET.fromstring(VENTANAS.partition("?>")[2]), "app.prueba", 2, 3), None),
    ]
    for que, sale, esperado in bien:
        if sale != esperado:
            sys.exit(f"emulador.py: «{que}» da {sale!r} y tenía que dar {esperado!r}")
    print("El contrato: las 16 secuencias dan lo escrito a mano, y una unidad cambiada se ve.")


# --- The heap dumps (part 0 bis of 3.0, task 0b.9, B6) ---

LETRAS = "abcdefghijklmnopqrstuvwxyz0123456789"
LARGO_DEL_PATRON = 24


def patron_de_la_basura():
    """The formula of letraDeLaBasura (CamposViewModel.kt), where the whole pattern is not written either."""
    return "".join(LETRAS[(i * 7 + 3) % len(LETRAS)] for i in range(LARGO_DEL_PATRON))


def al_azar(alfabeto):
    """No pair twice: a piece of it is in one place of it only. Nor the same letter twice in a row (sueltas_en_orden)."""
    while True:
        uno = "".join(secrets.choice(alfabeto) for _ in range(LARGO_DEL_PATRON))
        if len({uno[i:i + 2] for i in range(len(uno) - 1)}) == len(uno) - 1 and seguidas_una_vez(uno) == uno:
            return uno


def esta_entero(d):
    """The records of ART's hprof.cc one after another, with objects among them, up to its last one and nothing after."""
    fin = d.find(b"\0", 0, 32)
    if not d.startswith(b"JAVA PROFILE ") or fin < 0:
        return False
    pos, etiqueta, objetos = fin + 13, None, False
    while pos + 9 <= len(d):
        etiqueta, _, n = struct.unpack_from(">BII", d, pos)
        objetos |= etiqueta == 0x1C and n > 0
        pos += 9 + n
    return pos == len(d) and etiqueta == 0x2C and objetos


def busca_trozo(d, patron):
    """«longest times loose»: the longest piece of the pattern that is in the dump, and how many times it is whole. None if the dump is not
    whole. ART keeps a text in Latin-1 if it can, and writes a char in big endian; without the byte of zeros of its edge, UTF-16
    is the same text in both orders, so none is counted twice. The third figure is the longest piece that comes out of the texts
    of one letter, in their order in the dump: a keyboard gives them one by one, and they are not a piece. It is only a clue."""
    if not esta_entero(d):
        return None
    mayor = veces = 0
    for codifica in (lambda t: t.encode("latin-1"), lambda t: t.encode("utf-16-le")[:-1]):
        veces += d.count(codifica(patron))
        for i in range(len(patron)):
            while i + mayor < len(patron) and codifica(patron[i:i + mayor + 1]) in d:
                mayor += 1
    return mayor, veces, sueltas_en_orden(d, patron)


def seguidas_una_vez(t):
    return re.sub(r"(.)\1+", r"\1", t)


def sueltas_en_orden(d, patron):
    """hprof.cc: 0x23, id, trace, length 1 and byte (8) or char (5), for a text too. A letter may be there twice in a row."""
    unas = seguidas_una_vez("".join((m[1] or m[2]).decode() for m in re.finditer(rb"\x23.{8}\0\0\0\x01(?:\x08([a-z0-9])|\x05\0([a-z0-9]))", d, re.S)))
    patron, mayor = seguidas_una_vez(patron), 0
    for i in range(len(patron)):
        while i + mayor < len(patron) and patron[i:i + mayor + 1] in unas:
            mayor += 1
    return mayor


def volcado_de(contenido):
    """An invented dump with that inside, as hprof.cc writes them."""
    return b"JAVA PROFILE 1.0.3\0" + bytes(12) + b"".join(struct.pack(">BII", e, 0, len(c)) + c for e, c in ((0x01, b"nombre"), (0x1C, contenido), (0x2C, b"")))


def autoprueba_del_volcado():
    clave = "q7w2e9r4t1y8u3i6o5p0a2sd"
    ruido = bytes(range(256)) * 64
    casos = [("sin el patrón", volcado_de(ruido), 0, 2)]
    for cod in ("latin-1", "utf-16-le", "utf-16-be"):
        entero = clave.encode(cod)
        casos += [(f"entero, {cod}", volcado_de(ruido + entero + b"\0\0" + ruido), 1, 24), (f"los 7 primeros, {cod}", volcado_de(ruido + clave[:7].encode(cod) + ruido), 0, 7),
                  (f"nueve de en medio, {cod}", volcado_de(clave[10:19].encode(cod) + ruido), 0, 9), (f"dos veces, {cod}", volcado_de(entero + ruido + entero), 2, 24)]
    for que, datos, veces, largo in casos:
        sale = busca_trozo(datos, clave)
        if sale is None or sale[1] != veces or (sale[0] != largo if largo > 2 else sale[0] > largo):
            sys.exit(f"emulador.py: el volcado inventado «{que}» da {sale} y tenía que dar {(largo, veces)}")
    # Letters one by one, each in a text of its own (U-2 of the review of task 0b.9): no piece, but in their order they are seen.
    suelta = lambda c, tipo=8: b"\x23" + bytes(8) + struct.pack(">IB", 1, tipo) + c.encode("latin-1" if tipo == 8 else "utf-16-be")
    for que, letras, esperado in (("en su orden", [suelta(c) for c in clave], 24), ("en char[], y cada una dos veces", [suelta(c, 5) * 2 for c in clave], 24), ("al revés", [suelta(c) for c in clave[::-1]], 1),
                                  ("las nueve primeras, y otras", [suelta(c) for c in clave[:9] + "zzkx"], 9), ("ninguna", [ruido], 0)):
        sale = busca_trozo(volcado_de(b"\x21\0\0".join(letras)), clave)
        if sale is None or sale[2] != esperado or sale[1]:
            sys.exit(f"emulador.py: las letras sueltas, {que}: da {sale} y tenían que ser {esperado}")
    # One that is cut would say «nothing» of what it does not have.
    bien = volcado_de(clave.encode())
    for que, datos in (("cortado", bien[:-20]), ("sin su final", bien[:-9]), ("vacío", b""), ("otra cosa", ruido), ("sin objetos", bien.replace(b"\x1c", b"\x01", 1))):
        if busca_trozo(datos, clave) is not None:
            sys.exit(f"emulador.py: se acepta un volcado {que}")
    # CamposViewModel.kt, letraDeLaBasura; by hand: 3, 10, 17, 24, 31, 38 - 36…
    if len(set(patron_de_la_basura())) != 24 or not patron_de_la_basura().startswith("dkry5cjq"):
        sys.exit("emulador.py: el patrón de «Basura» no es el de la app")
    for alfabeto in (LETRAS, LETRAS[:26]):
        for _ in range(200):
            uno = al_azar(alfabeto)
            if seguidas_una_vez(uno) != uno:
                sys.exit("emulador.py: el patrón al azar tiene dos letras iguales seguidas, y sueltas no se contarían las 24")
            if len(uno) != 24 or not set(uno) <= set(alfabeto) or len({uno[i:i + 2] for i in range(23)}) != 23:
                sys.exit("emulador.py: un patrón al azar repite un par o no mide 24")
    print("El volcado: el patrón se encuentra en las tres codificaciones, entero o a trozos, y uno cortado no vale.")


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
    autoprueba_del_contrato()
    autoprueba_del_volcado()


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


# As InputDispatcher.cpp of Android 13 prints them, from the top.
TOQUES = """    Windows:
      0: name='[Gesture Monitor] swipe-up', id=1, displayId=0, inputConfig=NOT_FOCUSABLE | TRUSTED_OVERLAY | SPY, alpha=1.00, frame=[0,0][1080,2400], globalScale=1.0, applicationInfo.name=, applicationInfo.token=<null>, touchableRegion=[0,0][1080,2400], ownerPid=1
      1: name='7a ScreenDecorOverlay', id=2, displayId=0, inputConfig=NOT_FOCUSABLE | NOT_TOUCHABLE, alpha=1.00, frame=[0,0][1080,128], globalScale=1.0, applicationInfo.name=, applicationInfo.token=<null>, touchableRegion=[0,0][1080,128], ownerPid=1
      2: name='7b InputMethod', id=3, displayId=0, inputConfig=NOT_FOCUSABLE, alpha=1.00, frame=[0,128][1080,2400], globalScale=1.0, applicationInfo.name=, applicationInfo.token=<null>, touchableRegion=[0,1749][1080,2400], ownerPid=1
      3: name='7c app.prueba/app.prueba.Pantalla', id=4, displayId=0, inputConfig=0x0, alpha=1.00, frame=[0,0][1080,2400], globalScale=1.0, applicationInfo.name=x, applicationInfo.token=0x1, touchableRegion=[0,0][500,2400]|[600,0][1080,2400], ownerPid=1
"""
SERVIDAS = """  mServedView=app.prueba.CampoSecretoView{1a2b VFED..CL. .F...... 0,0-988,147}
  mNextServedView=androidx.compose.ui.platform.AndroidComposeView{99 VFED..... 0,0-1080,2209}
  mServedView=null
  mNextServedView=null
"""


def autoprueba_de_pantallas():
    raiz, otra, lector = ET.fromstring(VENTANAS.partition("?>")[2]), ET.fromstring(OTRA), "{app.lector/app.lector.Servicio}"
    casos = [
        ("quién recibe el toque, la app", busca_destino(TOQUES, 300, 900), "app.prueba/app.prueba.Pantalla"),
        ("quién recibe el toque, el teclado", busca_destino(TOQUES, 300, 1749), "InputMethod"),
        ("quién recibe el toque, el teclado con todo", busca_destino(TOQUES.replace("[0,1749][1080,2400]", "[0,128][1080,2400]"), 300, 900), "InputMethod"),
        ("quién recibe el toque, entre dos trozos", busca_destino(TOQUES, 550, 900), "ninguna"),
        ("quién recibe el toque, sin ventanas", busca_destino("Windows: <none>", 1, 1), None),
        ("a quién sirve el teclado", busca_servida(SERVIDAS, "1a2b"), ("esta", "otra")),
        ("a quién sirve el teclado, otra", busca_servida(SERVIDAS, "1a2"), ("otra", "otra")),
        ("a quién sirve el teclado, nadie", busca_servida("  mServedView=null\n  mNextServedView=null\n", "1a2b"), ("ninguna", "ninguna")),
        ("a quién sirve el teclado, sin leer", busca_servida("", "1a2b"), None),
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
        ("volcado", es_volcado(VENTANAS.encode()), True),
        ("volcado, sin nodos", es_volcado('<hierarchy rotation="0" />'), True),
        ("volcado cortado", es_volcado(VENTANAS.encode()[:-20]), False),
        ("volcado, el error de cat", es_volcado("cat: /data/local/tmp/ui.xml: No such file or directory"), False),
        ("volcado, vacío", es_volcado(""), False),
        ("textos, los suyos y el nombre de los demás", ve_textos(raiz, "app.prueba"), "ñ; de otros paquetes: app.teclado"),
        ("textos, sin la app", ve_textos(raiz, "app.otra"), "nada de la app; de otros paquetes: app.prueba, app.teclado"),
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
    "espacio": ("Space", "Espacio", "Space bar", "Barra espaciadora", "Barra de espacio"),
    "símbolos": ("?123", "Symbol keyboard", "Symbols", "Símbolos", "Teclado de símbolos"),
    "letras": ("ABC", "Letter keyboard", "Letters", "Letras", "Teclado de letras"),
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


def es_volcado(texto):
    try:
        return ET.fromstring(texto).tag in ("hierarchy", "displays")
    except ET.ParseError:
        return False


def volcado(ruta):
    with open(ruta, "rb") as f:
        if not es_volcado(f.read()):
            sys.exit(1)


def lee(ruta):
    with open(ruta, encoding="utf-8", errors="replace") as f:
        return f.read().replace("\r", "")


def editor(ruta, paquete):
    imprime(lee_editor(lee(ruta), paquete))


def lector(ruta, paquete):
    imprime(estado_del_lector(lee(ruta), paquete))


def resumen(hex_):
    if len(hex_) % 4 or not re.fullmatch("[0-9a-f]*", hex_):
        sys.exit(1)
    print(*huella([int(hex_[i:i + 4], 16) for i in range(0, len(hex_), 4)]))


def juzga(ruta, campo_, fila_, paso, *alterada):
    print(juicio(lee(ruta), campo_, int(fila_), int(paso), alterada == ("alterada",)))


def quien(ruta):
    campos = lee_resumen(lee(ruta))
    if campos is None:
        sys.exit(1)
    print(", ".join(f"{c} {campos[c][0]}" for c in CAMPOS if campos[c][0]) or "nadie")


def campo(ruta, paquete, n, cuantos_):
    imprime(busca_campo(ET.parse(ruta).getroot(), paquete, int(n), int(cuantos_)))


def menu(ruta):
    print(", ".join(lee_menu(ET.parse(ruta).getroot())) or "ninguna opción")


def espacio(ruta, paquete):
    imprime(busca_espacio(ET.parse(ruta).getroot(), paquete))


def nodo(ruta, paquete, n, cuantos_, nombre, texto):
    imprime(describe(ET.parse(ruta).getroot(), paquete, int(n), int(cuantos_), nombre, texto))


def eventos(ruta, paquete, texto):
    imprime(cuenta_eventos(lee(ruta), paquete, texto))


def trozo(ruta, patron):
    with open(ruta, "rb") as f:
        imprime(busca_trozo(f.read(), patron))


def autorrelleno(pantalla_):
    """From its input: the dump is written nowhere."""
    suyas = sesiones(sys.stdin.read(), pantalla_)
    if suyas is None:
        sys.exit(1)
    print(*sorted(suyas))


def destino(x, y):
    imprime(busca_destino(sys.stdin.read(), int(x), int(y)))


def servida(huella_):
    imprime(busca_servida(sys.stdin.read(), huella_.removeprefix("0x")))


def azar(cual_):
    uno = al_azar({"letras": LETRAS[:26], "todo": LETRAS}[cual_])
    print(uno, uno.encode("utf-16-be").hex())


def basura():
    print(patron_de_la_basura())


def cierres(ruta):
    imprime(cuenta_cierres(lee(ruta)))


def fotogramas(ruta, paquete):
    imprime(lee_fotogramas(lee(ruta), paquete))


def tapado(ruta, paquete):
    print(mira_tapado(ET.parse(ruta).getroot(), paquete))


def permisos(ruta):
    print("\n".join(lee_permisos(lee(ruta))))


def tira(ruta, paquete, principio):
    print(cuenta_tira(ET.parse(ruta).getroot(), paquete, principio))


def empieza(ruta, paquete, prefijo):
    for n in nodos(ruta):
        if n.get("package") == paquete and (n.get("text") or "").strip() and n.get("text").startswith(prefijo):
            print(n.get("text").replace("\n", " "))
            return
    sys.exit(1)


def ve_textos(raiz, paquete):
    vistos = [n for n in raiz.iter("node") if (n.get("text") or "").strip()]
    suyos = [n.get("text").replace("\n", " ")[:40] for n in vistos if n.get("package") == paquete]
    otros = sorted({n.get("package") or "?" for n in vistos} - {paquete})
    return f"{' | '.join(suyos) or 'nada de la app'}; de otros paquetes: {', '.join(otros) or 'nada'}"


def textos(ruta, paquete):
    print(ve_textos(ET.parse(ruta).getroot(), paquete))


def sitio_de_la_so(apk, abi):
    """The first byte of the .so in the APK and the one after its last. Compressed, it has no place there."""
    nombre = f"lib/{abi}/{SO}"
    with zipfile.ZipFile(apk) as z, open(apk, "rb") as f:
        info = z.getinfo(nombre)
        if info.compress_type != zipfile.ZIP_STORED:
            sys.exit(f"{nombre} va comprimida en el APK")
        f.seek(info.header_offset + 26)
        n, extra = struct.unpack("<HH", f.read(4))
        inicio = info.header_offset + 30 + n + extra
        return nombre, inicio, inicio + info.file_size


def posicion(apk, abi):
    print(f"{sitio_de_la_so(apk, abi)[1]:x}")


def mapeado(apk, abi):
    """The .so is stored uncompressed and mapped from base.apk, so its name is not in maps: its offsets are."""
    nombre, inicio, fin = sitio_de_la_so(apk, abi)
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


ORDENES = {"autoprueba": (autoprueba, 0), "centro": (centro, 2), "empieza": (empieza, 3), "textos": (textos, 2), "mapeado": (mapeado, 2), "posicion": (posicion, 2), "elf": (elf, 1), "constante": (constante, 2),
           "tecla": (tecla, 3), "editable": (editable, 2), "borrar": (borrar, 2), "fila": (fila, 3), "cuantos": (cuantos, 2), "volcado": (volcado, 1), "editor": (editor, 2), "lector": (lector, 2),
           "resumen": (resumen, 1), "secuencias": (secuencias, 0), "quien": (quien, 1), "campo": (campo, 4), "menu": (menu, 1),
           "espacio": (espacio, 2), "tira": (tira, 3), "nodo": (nodo, 6), "eventos": (eventos, 3), "cierres": (cierres, 1), "fotogramas": (fotogramas, 2), "tapado": (tapado, 2), "permisos": (permisos, 1),
           "trozo": (trozo, 2), "autorrelleno": (autorrelleno, 1), "destino": (destino, 2), "servida": (servida, 1), "azar": (azar, 1), "basura": (basura, 0)}


def main(args):
    if args[:1] == ["patron"] and len(args) == 3:
        with open(args[1], "rb") as f:
            pila, monton, registro, app = recuento(f.read(), args[2])
        print(f"pila={pila} monton={monton} registro={registro} app={app}")
        return
    if args[:1] == ["juzga"] and (len(args) == 5 or len(args) == 6 and args[5] == "alterada"):
        juzga(*args[1:])
        return
    if args[:1] == ["cual"] and len(args) > 3 and all("=" in x for x in args[3:]):
        print(cual_es(lee(args[1]), args[2], [tuple(con_escapes(x).split("=", 1)) for x in args[3:]]))
        return
    if not args or args[0] not in ORDENES or len(args) - 1 != ORDENES[args[0]][1]:
        sys.exit("uso: emulador.py autoprueba|patron|centro|empieza|mapeado|posicion|constante|tecla|editable|borrar|fila|cuantos|volcado|editor|lector|resumen|secuencias|juzga|quien|campo|cual|menu|espacio|tira|nodo|eventos|fotogramas|tapado|permisos|trozo|autorrelleno|destino|servida|azar|basura|elf … (véase la cabecera)")
    ORDENES[args[0]][0](*args[1:])


main(sys.argv[1:])
