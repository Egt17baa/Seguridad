#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P (task P.7, AD-13, O-7): publishes a release on GitHub, whole or not at all. The v2.1.3 was published
# before its APK was attached and, being immutable, stayed empty for ever. Only Python's standard library.
#
#   GITHUB_TOKEN=… python3 -I publicar.py --api https://api.github.com --repo owner/repo --etiqueta vX.Y.Z \
#       --commit <40 hex> --notas <file> --bloque <file> --archivos <folder>
#   GITHUB_TOKEN=… python3 -I publicar.py --solo-mirar --api … --repo … --etiqueta vX.Y.Z      (only step 1; read token)
#   GITHUB_TOKEN=… python3 -I publicar.py --ya-publicada --api … --repo … --etiqueta vX.Y.Z --commit <40 hex>  (read token)
#   GITHUB_TOKEN=… python3 -I publicar.py --mirar-entorno <name> --api … --repo …               (read token)
#
#   1. no release has that tag, published or draft;       5. uploads the six files;
#   2. the tag exists and is that commit;                 6. reads the draft back and compares every file;
#   3. the six files are there, whole; the notes, filled; 7. repeats 1 and 2;
#   4. creates the draft, titled «INCOMPLETO…»;           8. one single request publishes, and is the last that writes;
#                                                         9. reads it back: published, whole, immutable and at
#                                                            that commit, with those notes.
#
# - Before 8, any failure or cancellation deletes the draft this run made, and only that one (by its id, after reading
#   that it is still a draft), so the job can be run again. From 8 on, nothing is ever deleted or sent again.
# - Only reads, and deleting that draft, are tried again. What is uploaded is what was checked: each file is read once.
# - The token comes only in GITHUB_TOKEN, goes only to the API's own server (no redirect is followed) and is never
#   printed. The bloque takes {etiqueta}, {version} and {sumas} (lines «sha256  name», as sha256sum writes them).
# Exit 0 only if it ended published, whole and immutable (with --solo-mirar, if there is no release); 1 otherwise.
# --ya-publicada writes nothing: 0 if that tag is published, immutable, at that commit and with the names of the six files and
# no other; 3 if it is not published; 4 if it is and something of that does not hold; 1 if it could not find out.
# --mirar-entorno writes nothing: 0 only if that environment exists, someone has to approve it and it is limited to some branches
# and tags. GitHub makes one that does not exist when a job first names it, with no protection (H-1 of the review of P.10).
# In the workflow it runs with `exec`: a cancellation only signals the step's first process.
import argparse
import hashlib
import http.client
import json
import os
import re
import secrets
import signal
import ssl
import stat
import sys
import time
import urllib.parse
from pathlib import Path

LECTURAS = 6  # how many times it reads something that may take a moment to show
INTENTOS = 4  # how many times one read is tried when GitHub or the network fails
TIEMPO = 120  # seconds without a byte before giving a connection up
PLAZO = 8  # seconds for the clean-up after a cancellation: Actions kills the process 10 s after its first signal
ESPERA_MAXIMA = 60  # seconds it accepts to wait for a rate limit
TOPE_ARCHIVO = 200 * 1024 * 1024
TOPE_RESPUESTA = 32 * 1024 * 1024
TIPOS = {".apk": "application/vnd.android.package-archive", ".gz": "application/gzip"}

testigo = ""


class Fallo(Exception):
    codigo = 1


class FalloHttp(Fallo):
    """`estado` is None when no answer arrived, so it is not known whether the request was applied."""

    def __init__(self, texto, estado=None):
        super().__init__(texto)
        self.estado = estado

    def rechazada(self):
        """Whether GitHub said for certain that it did not do it. A 408 does not say it."""
        return self.estado is not None and 400 <= self.estado < 500 and self.estado != 408


class SinTiempo(Fallo):
    pass


class NoPublicada(Fallo):
    codigo = 3


class PublicadaMal(Fallo):
    codigo = 4


class NoSeBorra(Fallo):
    pass


class Cancelado(BaseException):
    pass


def en_una_linea(texto, tope=300):
    """What comes from GitHub, safe for the log: no token, one line (so no workflow command) and short."""
    texto = str(texto)
    if testigo:
        texto = texto.replace(testigo, "***")
    return "".join(c if c.isprintable() else " " for c in texto)[:tope]


def di(texto):
    print(en_una_linea(texto, 2000), flush=True)


class GitHub:
    def __init__(self, api, repo, espera):
        self.api, self.base, self.espera = api, f"{api}/repos/{repo}", espera
        self.hasta = None  # after a cancellation, when it has to have finished

    def date_prisa(self):
        if self.hasta is None:
            self.hasta, self.espera = time.monotonic() + PLAZO, min(1, self.espera)

    def queda(self):
        """Seconds a connection may stay silent."""
        if self.hasta is None:
            return TIEMPO
        if (queda := self.hasta - time.monotonic()) <= 0:
            raise SinTiempo("no ha dado tiempo")
        return min(3, queda)

    def duerme(self, segundos):
        """In short steps, so that a cancellation that arrives meanwhile shortens it."""
        inicio = time.monotonic()
        while (pasado := time.monotonic() - inicio) < (segundos if self.hasta is None else min(segundos, self.espera)):
            self.queda()
            time.sleep(min(0.1, segundos - pasado))

    def pide(self, metodo, url, datos=None, tipo="application/json", al_enviar=None):
        """One request. Its JSON (None if empty), or FalloHttp. `al_enviar` runs once connected, just before sending."""
        partes = urllib.parse.urlsplit(url)
        que = f"{metodo} /{partes.path.split('/', 4)[4]}"  # without /repos/owner/repo
        if partes.scheme == "https":
            con = http.client.HTTPSConnection(partes.netloc, timeout=self.queda(), context=ssl.create_default_context())
        else:
            con = http.client.HTTPConnection(partes.netloc, timeout=self.queda())
        cabeceras = {"Authorization": f"Bearer {testigo}", "Accept": "application/vnd.github+json",
                     "User-Agent": "clavero-publicar", "X-GitHub-Api-Version": "2022-11-28"}
        if datos is not None:
            cabeceras["Content-Type"] = tipo
        try:
            con.connect()
            if al_enviar:
                al_enviar()
                con.sock.settimeout(self.queda())
            con.request(metodo, partes.path + (f"?{partes.query}" if partes.query else ""), datos, cabeceras)
            r = con.getresponse()
            cuerpo = r.read(TOPE_RESPUESTA + 1)
        except (OSError, http.client.HTTPException) as x:
            raise FalloHttp(f"{que}: sin respuesta de GitHub ({type(x).__name__})") from None
        finally:
            con.close()
        if len(cuerpo) > TOPE_RESPUESTA:
            raise FalloHttp(f"{que}: respuesta demasiado grande")
        try:
            valor = json.loads(cuerpo, object_pairs_hook=sin_repetidas) if cuerpo else None
            entendida = True
        except (ValueError, RecursionError):
            valor, entendida = None, False
        if not 200 <= r.status < 300:
            fallo = FalloHttp(f"{que}: GitHub responde {r.status}{detalle(valor)}", r.status)
            fallo.pausa = pausa(r)
            raise fallo
        if not entendida:
            raise FalloHttp(f"{que}: la respuesta de GitHub no se entiende")
        return valor

    def lee(self, ruta):
        """A read, tried again if GitHub or the network fails. Never used to write."""
        for intento in range(1, INTENTOS + 1):
            try:
                return self.pide("GET", self.base + ruta)
            except FalloHttp as x:
                limite = getattr(x, "pausa", None)
                if limite is not None and limite > ESPERA_MAXIMA:
                    raise FalloHttp(f"{x}. Es el límite de peticiones: hay que esperar {limite} s", x.estado) from None
                if intento == INTENTOS or self.hasta is not None or (x.rechazada() and limite is None):
                    raise
            self.duerme(self.espera * intento if limite is None else limite)

    def releases(self):
        """Every release, over all the pages: until one is empty, however few the others hold."""
        todas = []
        for pagina in range(1, 101):
            trozo = self.lee(f"/releases?per_page=100&page={pagina}")
            if not isinstance(trozo, list) or not all(isinstance(r, dict) and isinstance(r.get("id"), int) for r in trozo):
                raise Fallo("la lista de releases de GitHub no se entiende")
            if not trozo:
                return todas
            todas += trozo
        raise Fallo("hay demasiadas releases para mirarlas todas")

    def release(self, ident):
        r = self.lee(f"/releases/{ident}")
        if not isinstance(r, dict) or r.get("id") != ident or not isinstance(r.get("draft"), bool):
            raise Fallo("la release que devuelve GitHub no se entiende")
        return r


def detalle(valor):
    if not isinstance(valor, dict):
        return ""
    partes = [valor.get("message")]
    if isinstance(valor.get("errors"), list):
        partes += [" ".join(str(v) for v in x.values()) if isinstance(x, dict) else x for x in valor["errors"][:3]]
    return ": " + en_una_linea("; ".join(str(p) for p in partes if p))


def pausa(r):
    """Seconds GitHub asks to wait, if this is a rate limit; None if it is not."""
    if r.status not in (403, 429):
        return None
    for valor, menos in ((r.getheader("Retry-After"), 0),
                         (r.getheader("X-RateLimit-Reset") if r.getheader("X-RateLimit-Remaining") == "0" else None, time.time())):
        if valor and re.fullmatch(r"[0-9]{1,12}", valor):
            return max(0, int(int(valor) - menos) + (1 if menos else 0))
    return 60 if r.status == 429 else None


# ---- Steps 1 to 3: nothing is written ----
def sin_release(gh, etiqueta, propia=None):
    """Step 1. Returns our own draft as the list shows it, if `propia` is its id."""
    mia = None
    for r in gh.releases():
        if r["id"] == propia:
            mia = r
        elif r.get("tag_name") == etiqueta:
            cual = f"(id {r['id']}, «{en_una_linea(r.get('name'), 80)}»)"
            if r.get("draft"):
                raise Fallo(f"ya hay un borrador con la etiqueta {etiqueta} {cual}. No se toca. Si es el resto de una "
                            "ejecución que se cortó, bórralo a mano en Releases y repite el trabajo")
            cuantos = len(r.get("assets") or [])
            raise Fallo(f"ya hay una release publicada con la etiqueta {etiqueta} {cual}, "
                        f"{f'con {cuantos} archivos' if cuantos else 'vacía'}. No se toca. "
                        "Si la publicó esta misma ejecución, mira antes si está bien: lo dice el trabajo comprobar-publicada. "
                        "Si no lo está y es inmutable, ese nombre ya no sirve: hace falta otra versión")
    return mia


def comprueba_etiqueta(gh, etiqueta, commit):
    """Step 2: the tag, followed to its commit."""
    try:
        ref = gh.lee(f"/git/ref/tags/{etiqueta}")
    except FalloHttp as x:
        if x.estado == 404:
            raise Fallo(f"la etiqueta {etiqueta} no existe en GitHub") from None
        raise
    if not isinstance(ref, dict) or ref.get("ref") != f"refs/tags/{etiqueta}":
        raise Fallo(f"la etiqueta {etiqueta} que devuelve GitHub no se entiende")
    for _ in range(5):
        objeto = ref.get("object") if isinstance(ref, dict) else None
        if not isinstance(objeto, dict) or not re.fullmatch(r"[0-9a-f]{40}", str(objeto.get("sha"))):
            break
        if objeto.get("type") == "commit":
            if objeto["sha"] != commit:
                raise Fallo(f"la etiqueta {etiqueta} apunta a {objeto['sha']} y no a {commit}")
            return
        if objeto.get("type") != "tag":
            break
        ref = gh.lee(f"/git/tags/{objeto['sha']}")
    raise Fallo(f"la etiqueta {etiqueta} no lleva a un commit")


def nombres_de(etiqueta):
    apk, fuentes = f"Clavero-{etiqueta}.apk", f"Clavero-{etiqueta[1:]}-source.tar.gz"
    return [apk, apk + ".sha256", fuentes, fuentes + ".sha256", "LICENSE.txt", "NOTICE.txt"]


def que_nombres(nombres, esperados):
    """What is not exactly the six, or None."""
    if sorted(nombres) != sorted(esperados):
        faltan, sobran = set(esperados) - set(nombres), [n for n in nombres if n not in esperados]
        return f"no tiene los seis archivos (faltan: {', '.join(sorted(faltan)) or 'ninguno'}; sobran: {', '.join(sobran) or 'ninguno'})"
    return None


def sin_repetidas(pares):
    """The same key twice in an answer: json would keep the last one without a word."""
    if len(dict(pares)) != len(pares):
        raise ValueError("clave repetida")
    return dict(pares)


def es_revisor(x):
    return isinstance(x, dict) and x.get("type") in ("User", "Team") and isinstance(x.get("reviewer"), dict) and x["reviewer"] != {}


def mira_entorno(gh, nombre):
    """--mirar-entorno. Who approves is not printed."""
    try:
        entorno = gh.lee(f"/environments/{nombre}")
    except FalloHttp as x:
        if x.estado == 404:
            raise Fallo(f"el entorno {nombre} no existe en GitHub. Se crearía solo, sin protección, y no pediría ninguna aprobación: "
                        "créalo antes a mano (README, «Entorno de firma»)") from None
        raise Fallo(f"no se ha podido leer el entorno {nombre} ({x}), así que no se sabe si pide aprobación") from None
    reglas = entorno.get("protection_rules") if isinstance(entorno, dict) else None
    ramas = entorno.get("deployment_branch_policy", "") if isinstance(entorno, dict) else ""
    if not isinstance(reglas, list) or not all(isinstance(r, dict) for r in reglas) or not (ramas is None or isinstance(ramas, dict)):
        raise Fallo(f"lo que GitHub dice del entorno {nombre} no se entiende")
    if entorno.get("name") != nombre:
        raise Fallo(f"GitHub ha respondido con otro entorno, y no con {nombre}")
    listas = [r["reviewers"] for r in reglas if r.get("type") == "required_reviewers" and r.get("reviewers") is not None]
    if not all(isinstance(revisores, list) for revisores in listas) or any(not all(es_revisor(x) for x in revisores) for revisores in listas):
        raise Fallo(f"lo que GitHub dice de los revisores del entorno {nombre} no se entiende")
    if not any(listas):
        raise Fallo(f"el entorno {nombre} no pide ningún revisor, así que nadie tendría que aprobarlo: ponlo (README, «Entorno de firma»)")
    if not ramas or ramas.get("custom_branch_policies") is not True:
        raise Fallo(f"el entorno {nombre} no limita sus ramas y etiquetas: elige Selected branches and tags (README, «Entorno de firma»)")


def mira_publicada(gh, etiqueta, commit):
    """--ya-publicada, once."""
    try:
        r = next((r for r in gh.releases() if r.get("tag_name") == etiqueta and r.get("draft") is False), None)
    except Fallo as x:
        raise Fallo(f"no se ha podido mirar si {etiqueta} está publicada ({x}). Míralo en Releases") from None
    if r is None:
        raise NoPublicada(f"{etiqueta} no está publicada")
    if r.get("immutable") is not True:
        raise PublicadaMal(f"{etiqueta} está publicada, pero no es inmutable: mirar el ajuste «Enable release immutability»")
    assets = r.get("assets")
    problema = que_nombres([str(a.get("name")) if isinstance(a, dict) else "?" for a in assets] if isinstance(assets, list) else [], nombres_de(etiqueta))
    if problema:
        raise PublicadaMal(f"{etiqueta} está publicada, pero {problema}")
    try:
        comprueba_etiqueta(gh, etiqueta, commit)
    except FalloHttp:
        raise PublicadaMal(f"{etiqueta} está publicada, pero no se ha podido mirar su etiqueta") from None
    except Fallo as x:
        raise PublicadaMal(f"está publicada, pero {x}") from None


def ya_publicada(gh, etiqueta, commit):
    """GitHub may take a moment to show what it has just published."""
    for vez in range(LECTURAS):
        if vez:
            gh.duerme(gh.espera)
        try:
            return mira_publicada(gh, etiqueta, commit)
        except (NoPublicada, PublicadaMal) as x:
            ultimo = x
    raise ultimo


def lee_archivo(ruta):
    """The bytes of a regular file, not empty, read once."""
    try:
        descriptor = os.open(ruta, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    except FileNotFoundError:
        raise Fallo(f"falta {ruta.name}") from None
    except OSError:
        raise Fallo(f"{ruta.name} no es un archivo normal que se pueda leer") from None
    with os.fdopen(descriptor, "rb") as f:
        if not stat.S_ISREG(os.fstat(descriptor).st_mode):
            raise Fallo(f"{ruta.name} no es un archivo normal que se pueda leer")
        datos = f.read(TOPE_ARCHIVO + 1)
    if not datos:
        raise Fallo(f"{ruta.name} está vacío")
    if len(datos) > TOPE_ARCHIVO:
        raise Fallo(f"{ruta.name} es demasiado grande")
    return datos


def lee_seis(carpeta, etiqueta):
    """Step 3: {name: (bytes, sha256)}, exactly the six."""
    apk, fuentes = f"Clavero-{etiqueta}.apk", f"Clavero-{etiqueta[1:]}-source.tar.gz"
    nombres = nombres_de(etiqueta)
    try:
        hay = os.listdir(carpeta)
    except OSError:
        raise Fallo("la carpeta de --archivos no se puede leer") from None
    if sobran := sorted(set(hay) - set(nombres)):
        raise Fallo(f"en la carpeta sobra {', '.join(sobran)}")
    archivos = {}
    for nombre in nombres:
        datos = lee_archivo(carpeta / nombre)
        archivos[nombre] = (datos, hashlib.sha256(datos).hexdigest())
    for nombre in (apk, fuentes):
        if archivos[nombre + ".sha256"][0] != f"{archivos[nombre][1]}  {nombre}\n".encode():
            raise Fallo(f"{nombre}.sha256 no cuadra con {nombre}")
    return archivos


def redacta(notas, bloque, etiqueta, archivos):
    """The body of the release: the notes and, after them, the bloque filled in."""
    try:
        texto, plantilla = (lee_archivo(ruta).decode("utf-8").strip() for ruta in (notas, bloque))
    except UnicodeDecodeError:
        raise Fallo("las notas o el bloque no son UTF-8") from None
    if not texto or not plantilla:
        raise Fallo("las notas o el bloque están vacías")
    sumas = "\n".join(f"{suma}  {nombre}" for nombre, (_, suma) in archivos.items() if not nombre.endswith(".sha256"))
    valores = {"{etiqueta}": etiqueta, "{version}": etiqueta[1:], "{sumas}": sumas}
    if faltan := [hueco for hueco in valores if hueco not in plantilla]:
        raise Fallo(f"al bloque le falta {', '.join(faltan)}")
    cuerpo = texto + "\n\n" + re.sub("|".join(map(re.escape, valores)), lambda m: valores[m[0]], plantilla) + "\n"
    if hueco := re.search(r"\{[^{}\n]*\}", cuerpo):
        raise Fallo(f"en las notas queda sin rellenar {hueco[0]}")
    return cuerpo


# ---- Steps 4 to 9 ----
# GitHub asks for this both to create a release and to publish it, and its answer does not say it.
PISTA = ("Puede faltar el permiso contents: write, o el commit cambia .github/workflows respecto a la rama principal "
         "(por ejemplo, porque la rama principal ha avanzado)")


def mismas_notas(una, otra):
    """Without counting blanks: GitHub does not document whether it changes the line ends."""
    return str(una).split() == str(otra).split()


class Publicacion:
    def __init__(self, gh, etiqueta, commit, archivos, cuerpo):
        self.gh, self.etiqueta, self.commit, self.archivos = gh, etiqueta, commit, archivos
        self.titulo = f"Clavero {etiqueta[1:]}"
        self.provisional = f"INCOMPLETO, no publicar: {self.titulo}"
        # An HTML comment, not shown on the page: it tells our draft from anyone else's if the answer that brought its id
        # is lost.
        self.marca = f"<!-- publicar.py {secrets.token_hex(16)} -->"
        self.cuerpo = cuerpo + "\n" + self.marca + "\n"
        self.ident = None
        self.crear_enviado = self.publicar_enviado = False
        self.releido = self.quiza_borrado = self.borrado = False  # of the draft, while cleaning up

    def crea(self):
        def enviado():
            self.crear_enviado = True
        datos = {"tag_name": self.etiqueta, "target_commitish": self.commit, "name": self.provisional,
                 "body": self.cuerpo, "draft": True, "prerelease": False}
        try:
            r = self.gh.pide("POST", f"{self.gh.base}/releases", json.dumps(datos).encode(), al_enviar=enviado)
        except FalloHttp as x:
            if x.rechazada():
                self.crear_enviado = False
            if x.estado in (403, 404):
                raise Fallo(f"{x}. {PISTA}") from None
            raise
        # If it is not certainly ours, its id is not taken: the clean-up looks for the mark.
        if (not isinstance(r, dict) or type(r.get("id")) is not int or r.get("draft") is not True
                or r.get("tag_name") != self.etiqueta or self.marca not in str(r.get("body"))):
            raise Fallo("la respuesta al crear el borrador no se entiende")
        self.ident = r["id"]
        di(f"Borrador creado (id {self.ident}).")
        self.subida = self.direccion_de_subida(r.get("upload_url"))

    def direccion_de_subida(self, plantilla):
        """GitHub says where to upload; the token goes there only if it is GitHub's own upload server, and this release."""
        base = self.gh.base.replace("https://api.github.com/", "https://uploads.github.com/", 1)
        esperada = f"{base}/releases/{self.ident}/assets"
        if not isinstance(plantilla, str) or plantilla.split("{")[0] != esperada:
            raise Fallo("la dirección de subida que da GitHub no es la suya")
        return esperada

    def sube(self):
        for nombre, (datos, _) in self.archivos.items():
            self.gh.duerme(min(1, self.gh.espera))  # GitHub asks for a second between requests that write
            tipo = TIPOS.get(Path(nombre).suffix, "text/plain; charset=utf-8")
            self.gh.pide("POST", f"{self.subida}?name={urllib.parse.quote(nombre)}", datos, tipo)
            di(f"Subido {nombre} ({len(datos)} bytes).")

    def diferencias(self, r):
        """What of the release's files is not exactly what was uploaded; None if nothing."""
        assets = r.get("assets")
        if not isinstance(assets, list) or not all(isinstance(a, dict) for a in assets):
            return "la lista de archivos no se entiende"
        if problema := que_nombres([str(a.get("name")) for a in assets], list(self.archivos)):
            return problema
        for a in assets:
            datos, suma = self.archivos[a["name"]]
            if a.get("state") != "uploaded":
                return f"{a['name']} está en estado {a.get('state')}"
            if a.get("size") != len(datos):
                return f"{a['name']} tiene otro tamaño"
            if not a.get("digest"):
                return f"{a['name']} no trae digest"
            if a["digest"] != "sha256:" + suma:
                return f"{a['name']} no es el que se subió: su digest es otro"
        return None

    def problema_del_borrador(self, r):
        if r.get("draft") is not True:
            return "la release ya no es un borrador: alguien la ha publicado"
        if r.get("tag_name") != self.etiqueta or r.get("name") != self.provisional or r.get("prerelease") or not mismas_notas(r.get("body"), self.cuerpo):
            return "alguien ha cambiado el borrador"
        return self.diferencias(r)

    def hasta_que_cuadre(self, mira):
        """Calls `mira` until it returns None; what it says may take GitHub a moment. The last problem, a Fallo."""
        for vez in range(LECTURAS):
            if vez:
                self.gh.duerme(self.gh.espera)
            problema = mira()
            if problema is None:
                return
        raise Fallo(problema)

    def relee_el_borrador(self):
        self.hasta_que_cuadre(lambda: self.problema_del_borrador(self.gh.release(self.ident)))
        di("Releído: los seis archivos, enteros.")

    def repite_1_y_2(self):
        def mira():
            mia = sin_release(self.gh, self.etiqueta, self.ident)
            # If the list does not show our own draft, it would not show another one either.
            return "la lista de releases no enseña el borrador" if mia is None else self.problema_del_borrador(mia)
        self.hasta_que_cuadre(mira)
        comprueba_etiqueta(self.gh, self.etiqueta, self.commit)

    def publica(self):
        """Step 8: the only request that publishes, sent once. It sets everything, whatever the draft says by now."""
        def enviado():
            sin_sennales()  # from here on, a cancellation would only hide the result
            self.publicar_enviado = True
        datos = json.dumps({"tag_name": self.etiqueta, "target_commitish": self.commit, "name": self.titulo, "body": self.cuerpo,
                            "draft": False, "prerelease": False, "make_latest": "true"}).encode()
        try:
            self.gh.pide("PATCH", f"{self.gh.base}/releases/{self.ident}", datos, al_enviar=enviado)
        except FalloHttp as x:
            if not self.publicar_enviado:
                raise
            if x.estado in (403, 404):
                x = FalloHttp(f"{x}. {PISTA}", x.estado)
            di(f"{x}. Se relee para saber si se ha publicado.")
            return x
        return None

    def problema_de_la_etiqueta(self):
        try:
            comprueba_etiqueta(self.gh, self.etiqueta, self.commit)
        except Fallo as x:
            return str(x)
        return None

    def relee_lo_publicado(self, fallo):
        """Step 9. Only reads."""
        for vez in range(LECTURAS):
            if vez:
                self.gh.duerme(self.gh.espera)
            try:
                r = self.gh.release(self.ident)
            except Fallo as x:
                r, problema = None, x
                continue
            if r["draft"]:
                problema = "sigue en borrador"
                if fallo and fallo.rechazada():
                    break
            elif problema := self.diferencias(r):
                pass
            elif (r.get("tag_name") != self.etiqueta or r.get("name") != self.titulo or r.get("prerelease")
                  or not mismas_notas(r.get("body"), self.cuerpo)):
                problema = "su etiqueta, su título, sus notas o su marca de prerelease no son los pedidos"
            elif r.get("immutable") is not True:
                problema = "no inmutable"
            elif problema := self.problema_de_la_etiqueta():
                pass
            else:
                di(f"Publicada: {self.titulo}, inmutable y con los seis archivos. {r.get('html_url')}")
                return
        if r is None:
            raise Fallo(f"se ha pedido publicar y no se sabe si se ha hecho ({problema}). Míralo en Releases antes de repetir nada")
        if r["draft"]:
            raise Fallo(f"se ha pedido publicar y la release (id {self.ident}) sigue en borrador"
                        f"{f' ({fallo})' if fallo else ''}. No se ha borrado, por si la petición llega tarde. "
                        "Si pasados unos minutos sigue igual, borra ese borrador a mano y repite el trabajo")
        if problema == "no inmutable":
            raise Fallo("publicada, pero no inmutable: mirar el ajuste «Enable release immutability»")
        raise Fallo(f"publicada, pero {problema}. No se borra nada: míralo en Releases")

    def relee_para_borrar(self):
        """Runs with the connection of the DELETE already open: as little as possible between reading and deleting."""
        r = self.gh.pide("GET", f"{self.gh.base}/releases/{self.ident}")
        if not isinstance(r, dict) or r.get("id") != self.ident:
            raise Fallo("la release que devuelve GitHub no se entiende")
        if r.get("draft") is not True:
            raise NoSeBorra(f"La release (id {self.ident}) ya no es un borrador: alguien la ha publicado a mano y no se borra. Míralo en Releases")
        if self.marca not in str(r.get("body")):
            raise NoSeBorra(f"El borrador (id {self.ident}) no lleva la marca de esta ejecución y no se borra. "
                            f"Si en Releases hay uno llamado «{self.provisional}», bórralo a mano antes de repetir el trabajo")
        self.releido = True

    def borra(self):
        """One try. A 404 alone proves nothing: GitHub also answers it when it is late or when the token cannot see drafts."""
        self.releido, recibido = False, 204
        try:
            self.gh.pide("DELETE", f"{self.gh.base}/releases/{self.ident}", al_enviar=self.relee_para_borrar)
            self.borrado = True
        except FalloHttp as x:
            if self.releido and not x.rechazada():
                self.quiza_borrado = True  # the DELETE was sent and GitHub did not refuse it
            if x.estado != 404:
                raise
            recibido = 404
        if any(r["id"] == self.ident for r in self.gh.releases()):
            raise Fallo(f"GitHub responde {recibido}, pero sigue en la lista")
        # Gone: GitHub said so, or a DELETE that may have been applied was followed by not finding it.
        if not self.borrado and (self.releido or not self.quiza_borrado):
            raise Fallo("GitHub no lo enseña y no se puede saber si sigue ahí")

    def limpia(self):
        """Deletes the draft this run made, and only that one, while it is a draft. Never after asking to publish."""
        if self.publicar_enviado or not (self.ident or self.crear_enviado):
            return
        problema = "no aparece"
        for vez in range(LECTURAS):
            try:
                if vez:
                    self.gh.duerme(self.gh.espera)
                if self.ident is None:
                    self.ident = next((r["id"] for r in self.gh.releases() if self.marca in str(r.get("body"))), None)
                    if self.ident is None:
                        continue
                self.borra()
                di(f"El borrador de esta ejecución (id {self.ident}) está borrado: se puede repetir el trabajo.")
                return
            except NoSeBorra as x:
                di(f"::error::{x}.")
                return
            except SinTiempo:
                problema += "; no ha dado tiempo a más"
                break
            except Fallo as x:
                problema = str(x)
        if self.ident is None:
            di(f"::error::No se sabe si se llegó a crear el borrador ({problema}). Si en Releases hay uno llamado «{self.provisional}», bórralo a mano antes de repetir el trabajo.")
        else:
            di(f"::error::No se ha podido borrar el borrador de esta ejecución (id {self.ident}): {problema}. Míralo en Releases y, si sigue ahí, bórralo a mano antes de repetir el trabajo.")

    def ejecuta(self):
        try:
            self.crea()
            self.sube()
            self.relee_el_borrador()
            self.repite_1_y_2()
            fallo = self.publica()
        except BaseException as x:
            for s in (signal.SIGINT, signal.SIGTERM):  # a cancellation from now on hurries the clean-up, never cuts it
                signal.signal(s, lambda *_: self.gh.date_prisa())
            if isinstance(x, Cancelado):
                self.gh.date_prisa()
                di(f"Cancelado: se intenta borrar el borrador, si se llegó a crear. Si no sale «está borrado», bórralo a mano en Releases (se llama «{self.provisional}»).")
            self.limpia()
            raise
        self.relee_lo_publicado(fallo)


def sin_sennales():
    for s in (signal.SIGINT, signal.SIGTERM):
        signal.signal(s, signal.SIG_IGN)


def cancela(*_):
    raise Cancelado()


def argumentos():
    p = argparse.ArgumentParser(allow_abbrev=False)
    modo = p.add_mutually_exclusive_group()
    modo.add_argument("--solo-mirar", action="store_true")
    modo.add_argument("--ya-publicada", action="store_true")
    modo.add_argument("--mirar-entorno", metavar="NOMBRE")
    for nombre in ("api", "repo"):
        p.add_argument("--" + nombre, required=True)
    p.add_argument("--etiqueta", default="")
    p.add_argument("--commit", default="")
    for nombre in ("notas", "bloque", "archivos"):
        p.add_argument("--" + nombre, type=Path)
    p.add_argument("--espera", type=float, default=5, help="seconds between two reads")
    a = p.parse_args()
    # The token goes to GitHub's API over TLS, or to the rehearsal's server on this same machine; nowhere else.
    if not re.fullmatch(r"https://api\.github\.com|http://127\.0\.0\.1:[0-9]{1,5}", a.api):
        raise Fallo("--api tiene que ser https://api.github.com (o http://127.0.0.1:<puerto>, en el ensayo)")
    if not re.fullmatch(r"[A-Za-z0-9-]+/(?!\.{1,2}$)[A-Za-z0-9._-]+", a.repo):
        raise Fallo("--repo no es <dueño/repo>")
    if a.mirar_entorno is not None:
        if not re.fullmatch(r"[a-z][a-z0-9-]{0,63}", a.mirar_entorno):
            raise Fallo("--mirar-entorno no es el nombre de un entorno")
        return a
    if not re.fullmatch(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)", a.etiqueta):
        raise Fallo("--etiqueta no es de la forma vX.Y.Z")
    if not a.solo_mirar:
        if not re.fullmatch(r"[0-9a-f]{40}", a.commit):
            raise Fallo("--commit no es un commit entero (40 cifras hexadecimales)")
        if not a.ya_publicada and not (a.notas and a.bloque and a.archivos):
            raise Fallo("faltan --notas, --bloque o --archivos")
    return a


def trabaja():
    global testigo
    a = argumentos()
    valor = os.environ.get("GITHUB_TOKEN", "")
    # Checked here: http.client would put a malformed one in its error.
    if not re.fullmatch(r"[\x21-\x7e]+", valor):
        raise Fallo("GITHUB_TOKEN falta o no tiene forma de testigo")
    testigo = valor
    gh = GitHub(a.api, a.repo, a.espera)
    if a.mirar_entorno is not None:
        mira_entorno(gh, a.mirar_entorno)
        di(f"GitHub: el entorno {a.mirar_entorno} pide un revisor y limita sus ramas y etiquetas.")
        return
    if a.ya_publicada:
        ya_publicada(gh, a.etiqueta, a.commit)
        di(f"{a.etiqueta}: publicada, inmutable, en su commit y con los seis archivos.")
        return
    sin_release(gh, a.etiqueta)
    if a.solo_mirar:
        di(f"Ninguna release con la etiqueta {a.etiqueta}. Con un testigo de solo lectura no se ven los borradores.")
        return
    comprueba_etiqueta(gh, a.etiqueta, a.commit)
    archivos = lee_seis(a.archivos, a.etiqueta)
    cuerpo = redacta(a.notas, a.bloque, a.etiqueta, archivos)
    di(f"{a.etiqueta}: sin release, en su commit y con los seis archivos.")
    Publicacion(gh, a.etiqueta, a.commit, archivos, cuerpo).ejecuta()


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="backslashreplace")
    for s in (signal.SIGINT, signal.SIGTERM):
        signal.signal(s, cancela)
    try:
        trabaja()
        return 0
    except Fallo as x:
        di(f"::error::publicar: {x}.")
        return x.codigo
    except Cancelado:
        di("::error::publicar: cancelado.")
    except Exception as x:  # its text might carry anything: only its type and where
        traza = x.__traceback__
        while traza.tb_next:
            traza = traza.tb_next
        di(f"::error::publicar: error inesperado ({type(x).__name__}, línea {traza.tb_lineno}).")
    return 1


if __name__ == "__main__":
    sys.exit(main())
