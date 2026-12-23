#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P (task P.7, AD-13): the rehearsal of publicar.py against github_de_mentira.py. Only Python's standard
# library, no network beyond 127.0.0.1, no secret and no real release.
#
#   python3 -I scripts/publicar/ensayo-publicar.py [--publicador <file>] [case …]
#   ANDROID_HOME=… python3 -I scripts/publicar/ensayo-publicar.py --sin-firmar <unsigned.apk> --fuentes <…-source.tar.gz>
#
# Every case runs publicar.py as the workflow does, in its own process, and after each run `revisa` checks what must hold
# always: only the six files, whole, were ever published; nothing was written after publishing; no release of others
# changed; the token is in no output. Without arguments it also runs the controls: altered copies of publicar.py (one
# that publishes before uploading, one that does not read back…), and each has to make its case fail.
# The second form is the whole chain with the real files (P.11, step 3) and nothing invented but the key, made here and thrown
# away: firmar.sh signs, publicar.py publishes, and comprobar-publicada.sh downloads and compares. It has to accept what was
# published with the certificate of that key and refuse it with the real one's, only for that. The attestation of GitHub is
# not rehearsed: `gh` is a stand-in that says yes.
# Exit 0 only if every case passes and every control is caught.
import argparse
import base64
import contextlib
import hashlib
import http.client
import importlib.util
import io
import json
import os
import re
import secrets
import signal
import ssl
import subprocess
import sys
import tarfile
import tempfile
import threading
import time
import types
import urllib.request
from pathlib import Path

AQUI = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(AQUI))  # -I leaves it out
from github_de_mentira import ESCRITURA, LECTURA, REPO, Corta, Fallo, GitHubDeMentira, Manejador, Responde, corta, responde  # noqa: E402

RAIZ = AQUI.parent.parent
COMMIT, OTRO = "a" * 40, "b" * 40


def nombra(version):
    global VERSION, ETIQUETA, APK, FUENTES, SEIS, TIPOS
    VERSION, ETIQUETA = version, "v" + version
    APK, FUENTES = f"Clavero-{ETIQUETA}.apk", f"Clavero-{VERSION}-source.tar.gz"
    SEIS = [APK, APK + ".sha256", FUENTES, FUENTES + ".sha256", "LICENSE.txt", "NOTICE.txt"]
    TIPOS = {APK: "application/vnd.android.package-archive", FUENTES: "application/gzip"}


nombra("3.0.0")
BLOQUE = "**Código:** la etiqueta {etiqueta} y `Clavero-{version}-source.tar.gz`.\n\n```\n{sumas}\n```\n"

CREAR = ("POST", r"/releases$")
SUBIR = ("POST", r"/assets\?")
RELEER = ("GET", r"/releases/\d+$")
LISTAR = ("GET", r"/releases\?")
MIRAR_ETIQUETA = ("GET", r"/git/ref/")
PUBLICAR = ("PATCH", r"/releases/\d+$")
BORRAR = ("DELETE", r"/releases/\d+$")

# The whole sentence: «borrado» alone is also in «No se ha podido borrar el borrador».
BORRADO = "está borrado: se puede repetir el trabajo"

CASOS = {}


class NoCuadra(Exception):
    pass


def exige(condicion, texto):
    if not condicion:
        raise NoCuadra(texto)


def caso(f):
    CASOS[f.__name__] = f
    return f


class Ensayo:
    def __init__(self, publicador, carpeta):
        self.publicador, self.carpeta = publicador, Path(carpeta)
        self.s = GitHubDeMentira()
        self.s.etiqueta(ETIQUETA, COMMIT)
        self.archivos = self.carpeta / "archivos"
        self.archivos.mkdir()
        for nombre, datos in ((APK, b"PK\3\4 un APK inventado " * 5000), (FUENTES, b"\x1f\x8b unas fuentes " * 3000),
                              ("LICENSE.txt", b"licencia\n"), ("NOTICE.txt", b"avisos\n")):
            (self.archivos / nombre).write_bytes(datos)
        for nombre in (APK, FUENTES):
            self.suma(nombre)
        self.notas, self.bloque = self.carpeta / "notas.md", self.carpeta / "bloque.md"
        self.notas.write_text("Clavero 3.0.0\n\n- Una novedad, con eñe.\n", encoding="utf-8")
        self.bloque.write_text(BLOQUE, encoding="utf-8")
        self.proceso, self.salida, self.ajenas = None, "", {}

    def suma(self, nombre):
        huella = hashlib.sha256((self.archivos / nombre).read_bytes()).hexdigest()
        (self.archivos / (nombre + ".sha256")).write_text(f"{huella}  {nombre}\n")

    def ajena(self, borrador, etiqueta=ETIQUETA, **mas):
        r = self.s.pon_release(etiqueta, borrador, **mas)
        self.ajenas[r["id"]] = repr(r)
        return r

    def falla(self, que, vez=1, antes=None, despues=None):
        self.s.fallos.append(Fallo(*que, vez=vez, antes=antes, despues=despues))

    def argumentos(self, **cambios):
        a = {"api": self.s.raiz, "repo": REPO, "etiqueta": ETIQUETA, "commit": COMMIT, "notas": str(self.notas),
             "bloque": str(self.bloque), "archivos": str(self.archivos), "espera": "0.01"}
        a.update(cambios)
        return [x for k, v in a.items() if v is not None for x in ("--" + k, v)]

    def corre(self, codigo, *textos, args=None, testigo=ESCRITURA):
        """Runs it once and checks its exit code, that its output has every text, and the invariants."""
        entorno = {"PATH": "/usr/bin:/bin"}
        if testigo is not None:
            entorno["GITHUB_TOKEN"] = testigo
        self.s.peticiones.clear()
        self.proceso = subprocess.Popen(
            [sys.executable, "-I", str(self.publicador), *(self.argumentos() if args is None else args)],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=entorno)
        try:
            self.salida = self.proceso.communicate(timeout=60)[0].decode("utf-8", "replace")
        except subprocess.TimeoutExpired:
            self.proceso.kill()
            self.proceso.communicate()
            raise NoCuadra("no acaba en 60 s") from None
        visto = self.salida.strip() or "(nada)"
        exige(self.proceso.returncode == codigo, f"sale {self.proceso.returncode} y se esperaba {codigo}: {visto}")
        for t in textos:
            exige(t in self.salida, f"no dice «{t}»: {visto}")
        self.revisa(testigo)

    def revisa(self, testigo):
        exige(not testigo or testigo not in self.salida, "el testigo sale en el registro")
        exige("Traceback" not in self.salida, f"un error sin tratar: {self.salida}")
        for _, archivos in self.s.publicaciones:
            exige([(n, e) for n, e, _ in archivos] == [(n, "uploaded") for n in sorted(SEIS)], "publicó sin los seis archivos enteros")
            for nombre, _, datos in archivos:
                exige(datos == (self.archivos / nombre).read_bytes(), f"publicó otro contenido en {nombre}")
        escrituras = [m for m in self.escrituras()]
        exige("PATCH" not in escrituras[:-1], f"escribe después de publicar: {escrituras}")
        for ident, antes in self.ajenas.items():
            ahora = next((repr(r) for r in self.s.releases if r["id"] == ident), None)
            exige(ahora == antes, "tocó una release que no es suya")

    def escrituras(self):
        return [m for m, _, _ in self.s.peticiones if m != "GET"]

    def propias(self):
        return [r for r in self.s.releases if r["id"] not in self.ajenas]

    def nada_creado(self):
        exige(not self.escrituras(), f"escribió algo: {self.escrituras()}")

    def sin_publicar(self):
        exige(not self.s.publicaciones, "publicó")
        exige(not self.propias(), "dejó un borrador")

    def publicada(self):
        exige(len(self.s.publicaciones) == 1 and len(self.propias()) == 1, "no hay una sola release publicada")
        r = self.propias()[0]
        exige(r["tag_name"] == ETIQUETA and not r["draft"] and not r["prerelease"], "no está publicada en su etiqueta")
        exige(r["name"] == f"Clavero {VERSION}", f"título «{r['name']}»")
        for a in r["assets"]:
            exige(a["content_type"] == TIPOS.get(a["name"], "text/plain; charset=utf-8"), f"{a['name']} subió como {a['content_type']}")
        return r

    def se_puede_repetir(self):
        """After a failure before publishing, running it again, with GitHub well, publishes."""
        self.sin_publicar()
        self.s.fallos.clear()
        self.corre(0)
        self.publicada()


# ---- The case of the v2.1.3, first ----
@caso
def etiqueta_con_release_vacia(e):
    e.ajena(False, titulo="Clavero v3.0.0")
    e.corre(1, "ya hay una release publicada con la etiqueta v3.0.0", "vacía")
    e.nada_creado()
    e.sin_publicar()


@caso
def normal(e):
    e.corre(0, "Publicada: Clavero 3.0.0")
    r = e.publicada()
    exige(r["immutable"], "no es inmutable")
    exige(e.escrituras() == ["POST"] * 7 + ["PATCH"], f"las escrituras: {e.escrituras()}")
    exige(r["target_commitish"] == COMMIT, "no apunta a su commit")
    exige(e.s.cambios == [{"tag_name": ETIQUETA, "target_commitish": COMMIT, "name": "Clavero 3.0.0", "body": r["body"], "draft": False,
                           "prerelease": False, "make_latest": "true"}], f"la petición que publica no lo fija todo: {e.s.cambios}")
    for nombre in (APK, FUENTES, "LICENSE.txt", "NOTICE.txt"):
        exige(f"{hashlib.sha256((e.archivos / nombre).read_bytes()).hexdigest()}  {nombre}\n" in r["body"], f"falta la suma de {nombre}")
    exige(r["body"].startswith("Clavero 3.0.0\n\n- Una novedad, con eñe.\n\n**Código:** la etiqueta v3.0.0 y `Clavero-3.0.0-source.tar.gz`."), "las notas no son las suyas")
    for nombre in SEIS:  # as anyone would download it
        with urllib.request.urlopen(f"{e.s.raiz}/{REPO}/releases/download/{ETIQUETA}/{nombre}") as x:
            exige(x.read() == (e.archivos / nombre).read_bytes(), f"{nombre} no se descarga igual")
    # The same tag, again: refused, and what is published stays.
    e.corre(1, "ya hay una release publicada")
    e.nada_creado()


@caso
def el_borrador_avisa_de_que_esta_incompleto(e):
    vistos = []
    e.falla(SUBIR, vez=0, antes=lambda m: vistos.extend((r["name"], r["draft"]) for r in e.s.releases))
    e.corre(0)
    exige(set(vistos) == {("INCOMPLETO, no publicar: Clavero 3.0.0", True)}, f"mientras sube: {set(vistos)}")


@caso
def etiqueta_anotada(e):
    e.s.etiqueta(ETIQUETA, COMMIT, anotada=True)
    e.corre(0)
    e.publicada()


# ---- Step 1: another release with that tag ----
@caso
def borrador_de_otro(e):
    r = e.ajena(True)
    e.corre(1, "ya hay un borrador", f"id {r['id']}")
    e.nada_creado()


@caso
def release_en_otra_pagina(e):
    e.ajena(True)
    for n in range(230):
        e.s.pon_release(f"v1.0.{n}", False)
    e.corre(1, "ya hay un borrador")
    e.nada_creado()


@caso
def otras_etiquetas_no_molestan(e):
    e.ajena(False, etiqueta="v2.1.3")
    e.ajena(True, etiqueta="v3.0.01")
    e.corre(0)
    e.publicada()


@caso
def solo_mirar(e):
    solo = ["--solo-mirar", "--api", e.s.raiz, "--repo", REPO, "--etiqueta", ETIQUETA, "--espera", "0.01"]
    e.corre(0, "no se ven los borradores", args=solo, testigo=LECTURA)
    e.nada_creado()
    e.ajena(False)
    e.corre(1, "ya hay una release publicada", args=solo, testigo=LECTURA)
    e.nada_creado()


@caso
def ya_publicada(e):
    """P8-3 and P8-4 of the review of P.8: what comprobar-publicada asks, with a token that only reads. Each answer, its code."""
    def pregunta(codigo, *textos):
        e.corre(codigo, *textos, args=["--ya-publicada", "--api", e.s.raiz, "--repo", REPO, "--etiqueta", ETIQUETA, "--commit", COMMIT, "--espera", "0.01"], testigo=LECTURA)
        e.nada_creado()
    e.ajena(True)
    e.ajena(False, etiqueta="v2.1.3")
    pregunta(3, "no está publicada")  # a draft is not one, and that token does not see it
    e.s.releases.clear()
    e.ajenas.clear()
    e.corre(0)
    pregunta(0, "publicada, inmutable")
    r = e.propias()[0]
    r["immutable"] = False
    pregunta(4, "no es inmutable")
    e.falla(LISTAR, vez=5, antes=lambda m: r.update(immutable=True))  # it may take a moment
    pregunta(0)
    otro = e.s.asset(f"Clavero-{ETIQUETA}-otro.apk", b"x")
    r["assets"].append(otro)
    pregunta(4, "sobran: Clavero-v3.0.0-otro.apk")
    r["assets"].remove(otro)
    quitado = r["assets"].pop()
    pregunta(4, "faltan: " + quitado["name"])
    r["assets"].append(quitado)
    e.s.etiqueta(ETIQUETA, OTRO)
    pregunta(4, "apunta a " + OTRO)
    e.s.etiqueta(ETIQUETA, COMMIT)
    e.falla(LISTAR, vez=0, antes=responde(500))
    pregunta(1, "no se ha podido mirar")


@caso
def el_entorno_protegido(e):
    """R24-2 of the director and H-1 of the review of P.10: GitHub makes an environment that does not exist, with no protection,
    and publicar would not ask. A token that only reads is enough."""
    def mira(codigo, *textos):
        e.corre(codigo, *textos, args=["--mirar-entorno", "publicacion", "--api", e.s.raiz, "--repo", REPO, "--espera", "0.01"], testigo=LECTURA)
        e.nada_creado()

    def con(**cambios):
        e.s.entornos["publicacion"] = {**bueno, **cambios}
    bueno = e.s.entornos["publicacion"]
    mira(0, "el entorno publicacion pide un revisor y limita sus ramas y etiquetas")
    exige("quien-aprueba" not in e.salida, "escribe quién es el revisor")
    for reglas in ([], [{"id": 1, "type": "branch_policy"}, {"id": 2, "type": "wait_timer", "wait_timer": 30}],
                   [{"id": 1, "type": "required_reviewers", "reviewers": []}], [{"id": 1, "type": "required_reviewers"}]):
        con(protection_rules=reglas)
        mira(1, "el entorno publicacion no pide ningún revisor")
    for ramas in (None, {"protected_branches": True, "custom_branch_policies": False}, {}):
        con(deployment_branch_policy=ramas)
        mira(1, "el entorno publicacion no limita sus ramas y etiquetas")
    # N-1 of the review of P.11: a list with something in it is not a list with a reviewer in it.
    bien = {"type": "User", "reviewer": {"login": "quien-aprueba"}}
    raros = [[None], [{}], "x", True, {"a": 1}, [bien, None], [{"type": "User", "reviewer": None}], [{"type": "User", "reviewer": {}}], [{"type": "User"}],
             [{"reviewer": {"login": "quien-aprueba"}}], [{**bien, "type": "Otro"}], [{**bien, "type": ["User"]}]]
    for revisores in raros:
        con(protection_rules=[{"id": 1, "type": "required_reviewers", "reviewers": revisores}])
        mira(1, "lo que GitHub dice de los revisores del entorno publicacion no se entiende")
    con(protection_rules=[{"id": 1, "type": "required_reviewers", "reviewers": [{"type": "Team", "reviewer": {"slug": "quien-aprueba"}}]}])
    mira(0)
    for nombre in ("firma", None, ["publicacion"]):
        con(name=nombre)
        mira(1, "GitHub ha respondido con otro entorno, y no con publicacion")
    # The same key twice: which one counts depends on who reads it.
    con()
    repetida = json.dumps(bueno)[:-1] + ', "name": "publicacion"}'
    e.falla(("GET", r"/environments/"), vez=0, antes=lambda m: responde_bytes(repetida.encode()))
    mira(1, "no se ha podido leer el entorno publicacion")
    e.s.fallos.clear()
    # GitHub's description does not list either among what always comes.
    for falta in ("protection_rules", "deployment_branch_policy"):
        e.s.entornos["publicacion"] = {k: v for k, v in bueno.items() if k != falta}
        mira(1, "no se entiende")
    del e.s.entornos["publicacion"]
    mira(1, "el entorno publicacion no existe")
    con()
    # Not knowing is not «it does not exist»: another message, and refused too.
    for estado in (403, 502):
        e.falla(("GET", r"/environments/"), vez=0, antes=responde(estado))
        mira(1, "no se ha podido leer el entorno publicacion", f"GitHub responde {estado}")
        exige("no existe" not in e.salida, "dice que no existe sin saberlo")
        e.s.fallos.clear()
    e.falla(("GET", r"/environments/"), vez=0, antes=corta)
    mira(1, "no se ha podido leer el entorno publicacion", "sin respuesta de GitHub")
    e.s.fallos.clear()
    e.falla(("GET", r"/environments/"), antes=responde(502))
    mira(0)


# ---- Step 2: the tag ----
@caso
def etiqueta_que_no_existe(e):
    e.s.refs.clear()
    e.corre(1, "la etiqueta v3.0.0 no existe")
    e.nada_creado()


@caso
def etiqueta_en_otro_commit(e):
    e.s.etiqueta(ETIQUETA, OTRO, anotada=True)
    e.corre(1, "apunta a " + OTRO)
    e.nada_creado()


# ---- Step 3: the files and the notes ----
@caso
def falta_uno(e):
    for nombre in SEIS:
        datos = (e.archivos / nombre).read_bytes()
        (e.archivos / nombre).unlink()
        e.corre(1, "falta " + nombre)
        e.nada_creado()
        (e.archivos / nombre).write_bytes(datos)
    e.se_puede_repetir()


@caso
def uno_vacio(e):
    for nombre in SEIS:
        datos = (e.archivos / nombre).read_bytes()
        (e.archivos / nombre).write_bytes(b"")
        e.corre(1, nombre + " está vacío")
        e.nada_creado()
        (e.archivos / nombre).write_bytes(datos)


@caso
def sobra_uno(e):
    for nombre in ("mapping.txt", ".oculto"):
        (e.archivos / nombre).write_text("x")
        e.corre(1, "sobra " + nombre)
        e.nada_creado()
        (e.archivos / nombre).unlink()


@caso
def enlace_simbolico(e):
    (e.archivos / "NOTICE.txt").rename(e.carpeta / "fuera.txt")
    (e.archivos / "NOTICE.txt").symlink_to(e.carpeta / "fuera.txt")
    e.corre(1, "NOTICE.txt no es un archivo normal")
    e.nada_creado()


@caso
def suma_que_no_cuadra(e):
    for nombre in (APK, FUENTES):
        bien = (e.archivos / (nombre + ".sha256")).read_text()
        for mal in ("0" * 64 + bien[64:], bien.replace(nombre, "otro.apk"), bien + bien, bien.strip()):
            (e.archivos / (nombre + ".sha256")).write_text(mal)
            e.corre(1, nombre + ".sha256 no cuadra")
            e.nada_creado()
        (e.archivos / (nombre + ".sha256")).write_text(bien)


@caso
def bloque_sin_rellenar(e):
    for notas, bloque, texto in (("Notas\n", BLOQUE + "{huella}\n", "{huella}"), ("Notas {fecha}\n", BLOQUE, "{fecha}"),
                                 ("Notas\n", "Sin sumas: {etiqueta} {version}\n", "{sumas}"), (" \n", BLOQUE, "vacías")):
        e.notas.write_text(notas)
        e.bloque.write_text(bloque)
        e.corre(1, texto)
        e.nada_creado()


@caso
def argumentos_malos(e):
    for cambio, texto in (({"etiqueta": "V3.0.0"}, "vX.Y.Z"), ({"etiqueta": "v3.0.0-rc1"}, "vX.Y.Z"), ({"etiqueta": "v3.0.0\n"}, "vX.Y.Z"),
                          ({"commit": "abc"}, "--commit"), ({"commit": None}, "--commit"), ({"repo": "a/b/../c"}, "--repo"),
                          ({"api": "http://api.github.com"}, "--api"), ({"api": "https://api.github.com.ejemplo.invalid"}, "--api"),
                          ({"api": "https://api.github.com@ejemplo.invalid"}, "--api"),
                          ({"api": "http://127.0.0.1:1@ejemplo.invalid"}, "--api")):
        e.corre(1, texto, args=e.argumentos(**cambio))
        exige(not e.s.peticiones, "llegó a pedir algo")


# ---- The token ----
@caso
def testigo_que_falta_o_no_vale(e):
    e.corre(1, "GITHUB_TOKEN", testigo=None)
    e.corre(1, "GITHUB_TOKEN", testigo="")
    e.corre(1, "GITHUB_TOKEN", testigo="testigo-con\nsalto")
    exige(not e.s.peticiones, "llegó a pedir algo")
    e.corre(1, "401", testigo="testigo-caducado")
    e.corre(1, "403", testigo=LECTURA)
    e.sin_publicar()


@caso
def github_repite_el_testigo(e):
    e.falla(CREAR, antes=responde(422, f"mal: {ESCRITURA}\n::set-output name=x::y"))
    e.corre(1, "422")
    exige("\n::set-output" not in e.salida, "GitHub puede escribir una orden en el registro")
    e.se_puede_repetir()


@caso
def upload_url_ajena(e):
    """The token only goes to the API's own server."""
    otro = GitHubDeMentira()
    try:
        e.falla(CREAR, despues=lambda m, c: {**c, "upload_url": c["upload_url"].replace(e.s.raiz, otro.raiz)})
        e.corre(1, "dirección de subida")
        exige(not otro.peticiones, "mandó el testigo a otro servidor")
        e.se_puede_repetir()
    finally:
        otro.cierra()


@caso
def redireccion(e):
    otro = GitHubDeMentira()
    try:
        e.falla(LISTAR, vez=0, antes=responde(301, "Moved", {"Location": otro.raiz + "/repos/otro/otro/releases"}))
        e.corre(1, "301")
        exige(not otro.peticiones, "siguió la redirección con el testigo")
    finally:
        otro.cierra()


# ---- Between creating and publishing ----
@caso
def crear_rechazado(e):
    e.falla(CREAR, antes=responde(404, "Not Found"))
    e.corre(1, "404", "workflows")
    e.se_puede_repetir()


@caso
def crear_falla_sin_crear(e):
    for accion in (responde(500), corta):
        e.falla(CREAR, antes=accion)
        e.corre(1, "No se sabe si se llegó a crear")
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def crear_da_408(e):
    """H-7: a 408 does not say whether it was created."""
    e.falla(CREAR, despues=responde(408, "Request Timeout"))
    e.corre(1, "408", BORRADO)
    e.se_puede_repetir()


@caso
def respuesta_perdida_al_crear(e):
    """The draft exists, but its id never arrived: it is found by its mark and deleted."""
    e.falla(CREAR, despues=corta)
    e.corre(1, "borrador", BORRADO)
    e.se_puede_repetir()


@caso
def respuesta_perdida_al_crear_con_otro_borrador(e):
    """At the same time somebody else makes a draft with the same tag and title: only our own is deleted."""
    def otro(m, _):
        e.ajena(True, titulo="INCOMPLETO, no publicar: Clavero 3.0.0")
        raise Corta()
    e.falla(CREAR, despues=otro)
    e.corre(1, BORRADO)
    e.sin_publicar()


def deja_starter(m):
    s = m.server
    r = s.releases[0]
    r["assets"].append(s.asset(m.consulta["name"], b"", estado="starter"))
    responde(502, "Bad Gateway")()


@caso
def subida_cortada(e):
    for vez in range(1, 7):
        e.falla(SUBIR, vez=vez, antes=deja_starter)
        e.corre(1, "502", BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def subida_sin_respuesta(e):
    for cuando in ({"antes": corta}, {"despues": corta}):
        e.falla(SUBIR, vez=3, **cuando)
        e.corre(1, BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


def altera(e, **cambios):
    def accion(m, _):
        e.propias()[0]["assets"][-1].update(cambios)
    return accion


@caso
def digest_distinto(e):
    for vez in range(1, 7):
        e.falla(SUBIR, vez=vez, despues=altera(e, digest="sha256:" + "0" * 64))
        e.corre(1, "no es el que se subió", BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def digest_ausente(e):
    e.falla(SUBIR, vez=4, despues=altera(e, digest=None))
    e.corre(1, "digest", BORRADO)
    e.se_puede_repetir()


@caso
def digest_que_tarda(e):
    e.falla(SUBIR, vez=4, despues=altera(e, digest=None))
    e.falla(RELEER, vez=2, antes=lambda m: e.propias()[0]["assets"][3].update(
        digest="sha256:" + hashlib.sha256((e.archivos / SEIS[3]).read_bytes()).hexdigest()))
    e.corre(0)
    e.publicada()


@caso
def archivo_a_medias_que_dice_201(e):
    for cambio, texto in (({"state": "starter"}, "starter"), ({"size": 3}, "tamaño"), ({"name": "otro.apk"}, "otro.apk")):
        e.falla(SUBIR, vez=2, despues=altera(e, **cambio))
        e.corre(1, texto, BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def archivo_de_mas_en_el_borrador(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.propias()[0]["assets"].append(e.s.asset("otro.apk", b"x")))
    e.corre(1, "otro.apk", BORRADO)
    e.se_puede_repetir()


@caso
def etiqueta_movida(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.s.etiqueta(ETIQUETA, OTRO))
    e.corre(1, "apunta a " + OTRO, BORRADO)
    e.s.etiqueta(ETIQUETA, COMMIT)
    e.se_puede_repetir()


@caso
def etiqueta_borrada(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.s.refs.clear() or c)
    e.corre(1, "no existe", BORRADO)
    e.s.etiqueta(ETIQUETA, COMMIT)
    e.se_puede_repetir()


@caso
def release_ajena_a_mitad(e):
    for borrador, texto in ((True, "ya hay un borrador"), (False, "ya hay una release publicada")):
        e.falla(SUBIR, vez=2, despues=lambda m, c: e.ajena(borrador) and c)
        e.corre(1, texto, BORRADO)
        e.sin_publicar()
        e.s.releases.clear()
        e.ajenas.clear()
        e.s.fallos.clear()


@caso
def publicada_a_mano_a_mitad(e):
    """What happened with the 2.1.3, on our own draft: nothing can be repaired, and it must not be deleted."""
    def a_mano(m, _):
        e.propias()[0].update(draft=False, immutable=True)
    for vez in (2, 6):  # 6: with everything uploaded, so only reading it back can tell
        e.falla(SUBIR, vez=vez, despues=a_mano)
        e.corre(1, "ya no es un borrador", "no se borra")
        exige("PATCH" not in e.escrituras(), "pidió publicar lo que otro ya había publicado")
        exige("DELETE" not in e.escrituras(), "intentó borrar una release publicada")
        exige(len(e.propias()) == 1, "la borró")
        e.s.fallos.clear()
        e.s.releases.clear()


@caso
def el_listado_no_ensenna_el_borrador(e):
    """If the list does not show our own draft, it cannot tell whether there is another."""
    def sin_borradores(_, cuerpo):
        cuerpo[:] = [x for x in cuerpo if not x["draft"]]
    e.falla(LISTAR, vez=0, despues=sin_borradores)
    e.corre(1, "no enseña el borrador", BORRADO)
    e.se_puede_repetir()


@caso
def lecturas_que_fallan_y_vuelven(e):
    for que in (LISTAR, MIRAR_ETIQUETA, RELEER):
        e.falla(que, vez=1, antes=responde(503))
        e.falla(que, vez=2, antes=corta)
    e.falla(LISTAR, vez=3, antes=responde(429, "rate limit", {"Retry-After": "0"}))
    e.corre(0)
    e.publicada()


@caso
def limite_de_peticiones(e):
    e.falla(LISTAR, vez=0, antes=responde(403, "You have exceeded a secondary rate limit", {"Retry-After": "3600"}))
    inicio = time.monotonic()
    e.corre(1, "403", "límite")
    exige(time.monotonic() - inicio < 20, "esperó una hora")
    e.nada_creado()


@caso
def respuestas_que_no_se_entienden(e):
    for que in (LISTAR, MIRAR_ETIQUETA, CREAR, RELEER):
        for cuerpo in (b"<html>", {"x": 1}, [1], "x"):
            e.falla(que, vez=0, despues=lambda m, c, cuerpo=cuerpo: cuerpo)
            e.corre(1)
            exige(not e.s.publicaciones, "publicó")
            e.s.fallos.clear()
            e.s.releases.clear()


# ---- What somebody else may change meanwhile (H-2 and H-3 of the review) ----
@caso
def cambian_el_borrador_mientras_sube(e):
    for cambio in ({"name": "otro título"}, {"tag_name": "v3.0.9"}, {"prerelease": True}):
        e.falla(SUBIR, vez=6, despues=lambda m, c: e.propias()[0].update(cambio))
        e.corre(1, "alguien ha cambiado el borrador", BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def cambian_las_notas_mientras_sube(e):
    """Without its mark, it is no longer certain that the draft is ours: it is not deleted."""
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.propias()[0].update(body="NOTAS FALSAS"))
    e.corre(1, "alguien ha cambiado el borrador", "no se borra", "a mano")
    exige(not e.s.publicaciones and "DELETE" not in e.escrituras(), "publicó o borró")


@caso
def github_cambia_los_saltos_de_linea(e):
    e.falla(CREAR, despues=lambda m, c: e.propias()[0].update(body=e.propias()[0]["body"].strip().replace("\n", "\r\n")))
    e.corre(0)


@caso
def cambian_el_borrador_justo_antes_de_publicar(e):
    """The request that publishes sets everything again, whatever the draft had."""
    e.falla(PUBLICAR, antes=lambda m: e.propias()[0].update(name="x", tag_name="v3.0.9", target_commitish=OTRO, prerelease=True, body="NOTAS FALSAS"))
    e.corre(0)
    r = e.publicada()
    exige(r["target_commitish"] == COMMIT and r["body"].startswith("Clavero 3.0.0\n"), "publicó lo cambiado")


@caso
def lo_publicado_no_es_lo_pedido(e):
    for cambio in ({"name": "x"}, {"tag_name": "v3.0.9"}, {"prerelease": True}, {"body": "NOTAS FALSAS"}):
        e.falla(PUBLICAR, despues=lambda m, c: e.propias()[0].update(cambio))
        e.corre(1, "publicada, pero")
        exige("DELETE" not in e.escrituras(), "borró algo")
        e.s.fallos.clear()
        e.s.releases.clear()


@caso
def etiqueta_movida_justo_antes_de_publicar(e):
    e.falla(PUBLICAR, antes=lambda m: e.s.etiqueta(ETIQUETA, OTRO))
    e.corre(1, "publicada, pero la etiqueta v3.0.0 apunta a " + OTRO)
    exige("DELETE" not in e.escrituras(), "borró algo")


@caso
def cambian_los_archivos_en_el_disco(e):
    """What is uploaded is what was checked, not what the folder holds afterwards."""
    buenos = {n: (e.archivos / n).read_bytes() for n in SEIS}

    def cambia(*_):
        for n in SEIS:
            (e.archivos / n).write_bytes(b"cambiado")

    def vuelve(*_):
        for n in SEIS:
            (e.archivos / n).write_bytes(buenos[n])
    e.falla(CREAR, despues=cambia)
    e.falla(PUBLICAR, antes=vuelve)
    e.corre(0)
    e.publicada()


# ---- Sizes, the token, and the connection to the real hosts ----
@caso
def archivo_o_respuesta_enormes(e):
    datos = (e.archivos / "NOTICE.txt").read_bytes()
    with open(e.archivos / "NOTICE.txt", "wb") as f:
        f.truncate(200 * 1024 * 1024 + 1)
    e.corre(1, "NOTICE.txt es demasiado grande")
    e.nada_creado()
    (e.archivos / "NOTICE.txt").write_bytes(datos)
    e.falla(LISTAR, vez=0, antes=lambda m: responde_bytes(b" " * (32 * 1024 * 1024) + b"[]"))
    e.corre(1, "respuesta demasiado grande")
    e.nada_creado()


def responde_bytes(datos):
    raise Responde(200, datos)


@contextlib.contextmanager
def dentro(e):
    """publicar.py as a module, in this process, with its output captured and the signals left as they were."""
    spec = importlib.util.spec_from_file_location("publicar_en_ensayo", e.publicador)
    p = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(p)
    antes = [(s, signal.getsignal(s)) for s in (signal.SIGINT, signal.SIGTERM)]
    salida = io.TextIOWrapper(io.BytesIO(), encoding="utf-8")
    try:
        with contextlib.redirect_stdout(salida):
            yield p, lambda: (salida.flush(), salida.buffer.getvalue().decode())[1]
    except (p.Fallo, OSError) as x:
        raise NoCuadra(f"falla: {x}") from None
    finally:
        for s, f in antes:
            signal.signal(s, f)


@caso
def error_inesperado(e):
    def revienta():
        raise RuntimeError("texto que podría llevar el testigo")
    with dentro(e) as (p, salida):
        p.trabaja = revienta
        exige(p.main() == 1, "no sale con 1")
        exige("RuntimeError" in salida() and "texto que" not in salida(), f"dice {salida()}")


@caso
def los_dos_servidores_de_github(e):
    """The https branch: with no network, a double of HTTPSConnection takes each request to the stand-in and keeps its host."""
    vistas = []

    class Doble(http.client.HTTPConnection):
        def __init__(self, host, timeout=None, context=None, **otros):
            exige(not otros, f"argumentos que no se esperaban: {otros}")
            self.real = host, context
            super().__init__("127.0.0.1", e.s.server_address[1], timeout=timeout)

        def request(self, metodo, ruta, *resto):
            vistas.append((metodo, ruta, *self.real))
            super().request(metodo, ruta, *resto)

    def sin_tls(*_, **__):
        raise NoCuadra("se conecta sin TLS")
    e.s.raiz, e.s.subidas = "https://api.github.com", "https://uploads.github.com"
    with dentro(e) as (p, salida):
        p.http = types.SimpleNamespace(client=types.SimpleNamespace(
            HTTPSConnection=Doble, HTTPConnection=sin_tls, HTTPException=http.client.HTTPException))
        p.testigo = ESCRITURA
        gh = p.GitHub("https://api.github.com", REPO, 0.01)
        archivos = p.lee_seis(e.archivos, ETIQUETA)
        pub = p.Publicacion(gh, ETIQUETA, COMMIT, archivos, "Notas\n")
        pub.ejecuta()
        exige("Publicada: Clavero 3.0.0" in salida(), salida())
        bien = f"https://uploads.github.com/repos/{REPO}/releases/{pub.ident}/assets"
        for mal in (bien.replace(".com", ".com.x"), bien.replace("https", "http"), bien.replace("uploads", "api"), bien.replace("//", "//x@"),
                    bien.replace(str(pub.ident), "7"), bien.replace(REPO, "otro/otro"), bien + "/x", "", None):
            try:
                pub.direccion_de_subida(mal)
            except p.Fallo:
                continue
            raise NoCuadra(f"acepta subir a {mal}")
        exige(pub.direccion_de_subida(bien + "{?name,label}") == bien, "rechaza la buena")
    e.publicada()
    for metodo, ruta, host, tls in vistas:
        exige(host == ("uploads.github.com" if "/assets?" in ruta else "api.github.com"), f"{metodo} {ruta} va a {host}")
        exige(tls.verify_mode == ssl.CERT_REQUIRED and tls.check_hostname, "no comprueba el certificado o el nombre")
    exige(len(vistas) > 12, "el doble no ha visto las peticiones")


# ---- The clean-up ----
@caso
def borrar_con_404(e):
    """H-1: a 404 does not prove that the draft is gone; the list does."""
    for que in (RELEER, BORRAR):  # always 404, and the draft is there
        e.falla(SUBIR, vez=2, antes=responde(500))
        e.falla(que, vez=0, antes=responde(404, "Not Found"))
        e.corre(1, "No se ha podido borrar", "sigue en la lista", "a mano")
        exige(BORRADO not in e.salida, "dice que lo ha borrado")
        exige(len(e.propias()) == 1, "sí lo ha borrado")
        e.s.fallos.clear()
        e.s.releases.clear()
    for que in (RELEER, BORRAR):  # only once: in the end it is really deleted
        e.falla(SUBIR, vez=2, antes=responde(500))
        e.falla(que, vez=1, antes=responde(404, "Not Found"))
        e.corre(1, BORRADO)
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def el_testigo_deja_de_poder_escribir(e):
    """Without permission, neither the read nor the list shows drafts: their silence proves nothing."""
    def sin_borradores(_, cuerpo):
        cuerpo[:] = [x for x in cuerpo if not x["draft"]]
    e.falla(SUBIR, vez=2, antes=responde(403, "Resource not accessible by integration"))
    e.falla(RELEER, vez=0, antes=responde(404, "Not Found"))
    e.falla(BORRAR, vez=0, antes=responde(404, "Not Found"))
    e.falla(LISTAR, vez=3, despues=sin_borradores)  # 1 and 2 are step 1; from 3 on, the clean-up
    for vez in range(4, 40):
        e.falla(LISTAR, vez=vez, despues=sin_borradores)
    e.corre(1, "No se ha podido borrar", "a mano")
    exige(BORRADO not in e.salida, "dice que lo ha borrado")


@caso
def el_testigo_deja_de_poder_tras_negarle_borrar(e):
    """N-1: it saw the draft, but GitHub refused to delete it. Not seeing it afterwards does not mean it is gone."""
    for estado in (403, 404):
        negado = []

        def sin_borradores(_, cuerpo):
            if negado:
                cuerpo[:] = [x for x in cuerpo if not x["draft"]]

        def niega(m):
            negado.append(1)
            responde(estado, "Resource not accessible by integration")()
        e.falla(SUBIR, vez=2, antes=responde(500))
        e.falla(BORRAR, vez=0, antes=niega)
        e.falla(RELEER, vez=0, antes=lambda m: negado and responde(404, "Not Found")())
        e.falla(LISTAR, vez=0, despues=sin_borradores)
        e.corre(1, "No se ha podido borrar", "a mano")
        exige(BORRADO not in e.salida and len(e.propias()) == 1, "dice que lo ha borrado")
        e.s.fallos.clear()
        e.s.releases.clear()


@caso
def fallo_inesperado_despues_de_pedir_publicar(e):
    """Whatever fails once it has asked to publish, nothing is deleted: the request may still arrive."""
    e.falla(PUBLICAR, antes=corta)
    with dentro(e) as (p, _):
        p.testigo = ESCRITURA
        pub = p.Publicacion(p.GitHub(e.s.raiz, REPO, 0.01), ETIQUETA, COMMIT, p.lee_seis(e.archivos, ETIQUETA), "Notas\n")
        di = p.di

        def di_que_falla(texto):
            if "PATCH" in e.escrituras():
                raise OSError("no se puede escribir en el registro")
            di(texto)
        p.di = di_que_falla
        try:
            pub.ejecuta()
        except OSError:
            pass
        else:
            raise NoCuadra("el fallo preparado no ha saltado")
    exige("PATCH" in e.escrituras() and "DELETE" not in e.escrituras(), f"las escrituras: {e.escrituras()}")
    exige(len(e.propias()) == 1, "borró el borrador")


@caso
def el_borrado_falla_una_vez(e):
    e.falla(SUBIR, vez=2, antes=responde(500))
    e.falla(BORRAR, vez=1, antes=responde(503))
    e.corre(1, BORRADO)
    e.se_puede_repetir()


@caso
def relee_con_la_conexion_de_borrar_abierta(e):
    """H-5: as little as possible between reading that it is a draft and deleting it."""
    e.falla(SUBIR, vez=2, antes=responde(500))
    e.corre(1, BORRADO)
    i = next(i for i, (m, _) in enumerate(e.s.conexiones) if m == "DELETE")
    exige(e.s.conexiones[i - 1][0] == "GET" and e.s.conexiones[i - 1][1] > e.s.conexiones[i][1], "relee antes de conectar para borrar")


@caso
def crear_devuelve_otra_release(e):
    """H-5: GitHub answers with somebody else's draft, or with its id. That one is never deleted."""
    otra = e.ajena(True, etiqueta="v9.9.9")
    e.falla(CREAR, despues=lambda m, c: e.s.como_json(otra))
    e.corre(1, "no se entiende", BORRADO)
    e.sin_publicar()
    e.s.fallos.clear()
    e.falla(CREAR, despues=lambda m, c: {**c, "id": otra["id"]})
    e.corre(1, "no se borra", "INCOMPLETO", "a mano")
    exige("DELETE" not in e.escrituras(), "intentó borrar")
    e.s.releases.remove(e.propias()[0])
    e.se_puede_repetir()


@caso
def el_borrado_falla(e):
    e.falla(SUBIR, vez=2, antes=responde(500))
    e.falla(BORRAR, vez=0, antes=responde(500))
    e.corre(1, "500", "a mano")
    ident = e.propias()[0]["id"]
    exige(f"id {ident}" in e.salida, "no dice cuál")
    e.s.fallos.clear()
    e.corre(1, "ya hay un borrador", f"id {ident}")
    e.s.releases.clear()
    e.se_puede_repetir()


@caso
def respuesta_perdida_al_borrar(e):
    e.falla(SUBIR, vez=2, antes=responde(500))
    e.falla(BORRAR, despues=corta)
    e.corre(1, BORRADO)
    e.se_puede_repetir()


@caso
def cancelado_a_mitad(e):
    """Actions sends SIGINT and then SIGTERM when a run is cancelled."""
    for sennal in (signal.SIGINT, signal.SIGTERM):
        for que, vez in ((SUBIR, 3), (CREAR, 1)):
            def manda(m, _):
                e.proceso.send_signal(sennal)
                time.sleep(0.1)
            e.falla(que, vez=vez, despues=manda)
            e.corre(1, "cancelado", BORRADO)
            e.sin_publicar()
            e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def otra_sennal_mientras_limpia(e):
    def manda(m, *_):
        e.proceso.send_signal(signal.SIGTERM)
        time.sleep(0.1)
    e.falla(SUBIR, vez=3, despues=lambda m, c: e.proceso.send_signal(signal.SIGINT) or time.sleep(0.1))
    e.falla(BORRAR, antes=manda)
    e.corre(1, "cancelado", BORRADO)
    e.sin_publicar()


@caso
def cancelado_con_un_fallo_pasajero(e):
    """H-6: with the real wait, the clean-up fits in the 10 s that Actions gives, also with a failure or two."""
    for fallos in (((RELEER, 1),), ((BORRAR, 1), (LISTAR, 3))):
        cuando = []

        def manda(m, _):
            cuando.append(time.monotonic())
            e.proceso.send_signal(signal.SIGINT)
            time.sleep(0.1)
        e.falla(SUBIR, vez=1, despues=manda)
        for que, vez in fallos:
            e.falla(que, vez=vez, antes=responde(503))
        e.corre(1, "cancelado", BORRADO, args=e.argumentos(espera="5"))
        exige(time.monotonic() - cuando[0] < 4, f"tardó {time.monotonic() - cuando[0]:.1f} s")
        e.sin_publicar()
        e.s.fallos.clear()


@caso
def cancelado_y_github_no_contesta(e):
    """H-6: what does not fit is said before Actions kills it."""
    cuando = []

    def manda(m, _):
        cuando.append(time.monotonic())
        e.proceso.send_signal(signal.SIGINT)
        time.sleep(0.1)
    e.falla(SUBIR, vez=1, despues=manda)
    e.falla(RELEER, vez=0, antes=lambda m: time.sleep(15))
    e.corre(1, "Cancelado: se intenta borrar", "No se ha podido borrar", "a mano", args=e.argumentos(espera="5"))
    exige(time.monotonic() - cuando[0] < 9.5, f"tardó {time.monotonic() - cuando[0]:.1f} s")


@caso
def cancelado_mientras_ya_limpiaba(e):
    cuando = []

    def manda(m):
        cuando.append(time.monotonic())
        e.proceso.send_signal(signal.SIGINT)
        time.sleep(0.1)
        responde(503)()
    e.falla(SUBIR, vez=1, antes=responde(500))
    e.falla(BORRAR, vez=1, antes=manda)
    e.corre(1, BORRADO, args=e.argumentos(espera="5"))
    exige(time.monotonic() - cuando[0] < 4, f"tardó {time.monotonic() - cuando[0]:.1f} s")


@caso
def muerto_a_mitad(e):
    """The machine dies: nothing can clean up. The next run says which draft it is, and touches nothing."""
    e.falla(SUBIR, vez=3, antes=lambda m: e.proceso.kill())
    e.corre(-signal.SIGKILL)
    exige(not e.s.publicaciones, "publicó")
    ident = e.propias()[0]["id"]
    e.s.fallos.clear()
    e.corre(1, "ya hay un borrador", f"id {ident}", "INCOMPLETO")
    e.nada_creado()
    e.s.releases.clear()
    e.se_puede_repetir()


# ---- Publishing: from here on nothing is ever deleted ----
@caso
def respuesta_perdida_al_publicar(e):
    e.falla(PUBLICAR, despues=corta)
    e.corre(0, "Publicada: Clavero 3.0.0")
    e.publicada()
    exige(e.escrituras().count("PATCH") == 1, "publicó dos veces")


@caso
def error_502_pero_publicada(e):
    e.falla(PUBLICAR, despues=responde(502))
    e.corre(0, "Publicada: Clavero 3.0.0")
    e.publicada()


@caso
def publicada_tarde(e):
    """The answer is lost and GitHub applies the request a moment later."""
    def luego(m):
        r = e.propias()[0]

        def aplica():
            with e.s.cerrojo:
                r.update(name=f"Clavero {VERSION}")
                Manejador.publica(m, r)
        threading.Timer(0.3, aplica).start()
        raise Corta()
    e.falla(PUBLICAR, antes=luego)
    e.corre(0, args=e.argumentos(espera="0.2"))
    e.publicada()


@caso
def peticion_de_publicar_que_no_llega(e):
    e.falla(PUBLICAR, antes=corta)
    e.corre(1, "sigue en borrador", "No se ha borrado")
    exige(not e.s.publicaciones and len(e.propias()) == 1, "tocó el borrador")
    exige("DELETE" not in e.escrituras(), "borró después de pedir publicar")


@caso
def publicar_rechazado(e):
    """The name of the tag is burned by an immutable release that was deleted."""
    e.s.quemadas.add(ETIQUETA)
    e.corre(1, "422", "immutable", "sigue en borrador")
    exige(e.escrituras().count("PATCH") == 1 and "DELETE" not in e.escrituras(), "insistió o borró")


@caso
def publicar_rechazado_por_los_workflows(e):
    e.falla(PUBLICAR, antes=responde(404, "Not Found"))
    e.corre(1, "404", "workflows", "sigue en borrador")


@caso
def cancelado_al_publicar(e):
    """A cancellation that arrives once it has asked to publish does not hide the result."""
    def manda(m, _):
        for s in (signal.SIGINT, signal.SIGTERM):
            e.proceso.send_signal(s)
        time.sleep(0.2)
    e.falla(PUBLICAR, despues=manda)
    e.corre(0, "Publicada: Clavero 3.0.0")
    e.publicada()


@caso
def sin_conexion_al_ir_a_publicar(e):
    """It cannot even connect, so it never asked to publish: the draft is deleted and it can be repeated."""
    e.falla(MIRAR_ETIQUETA, vez=2, despues=lambda m, c: e.s.se_ausenta(0.3))
    e.corre(1, "PATCH", "sin respuesta", BORRADO, args=e.argumentos(espera="0.2"))
    exige("PATCH" not in e.escrituras(), "llegó a pedir publicar")
    e.se_puede_repetir()


@caso
def relectura_que_falla_al_publicar(e):
    e.falla(PUBLICAR, despues=corta)
    e.falla(RELEER, vez=2, antes=corta)
    e.falla(RELEER, vez=3, antes=responde(500))
    e.corre(0)
    e.publicada()


@caso
def no_se_puede_releer_lo_publicado(e):
    publicado = []
    e.falla(PUBLICAR, despues=lambda m, c: publicado.append(1))
    e.falla(RELEER, vez=0, antes=lambda m: publicado and corta())
    e.corre(1, "no se sabe")
    e.publicada()


@caso
def no_inmutable(e):
    e.s.inmutables = False
    e.corre(1, "publicada, pero no inmutable: mirar el ajuste")
    e.publicada()
    exige("DELETE" not in e.escrituras(), "borró algo")


@caso
def inmutable_que_tarda(e):
    e.falla(PUBLICAR, despues=lambda m, c: e.propias()[0].update(immutable=False))
    e.falla(RELEER, vez=3, antes=lambda m: e.propias()[0].update(immutable=True))
    e.corre(0)


@caso
def publicada_con_menos_archivos(e):
    e.falla(PUBLICAR, despues=lambda m, c: e.propias()[0]["assets"].pop() and None)
    e.corre(1, "publicada, pero", "NOTICE.txt")
    exige("DELETE" not in e.escrituras(), "borró algo")


# ---- The stand-in itself ----
@caso
def el_github_de_mentira(e):
    def pide(metodo, ruta, datos=None, testigo=ESCRITURA, tipo="application/json"):
        con = http.client.HTTPConnection("127.0.0.1", e.s.server_address[1], timeout=10)
        cabeceras = {"User-Agent": "x", **({"Authorization": "Bearer " + testigo} if testigo else {})}
        if datos is not None:
            cabeceras["Content-Type"] = tipo
        con.request(metodo, f"/repos/{REPO}/{ruta}", datos if isinstance(datos, (bytes, type(None))) else json.dumps(datos), cabeceras)
        r = con.getresponse()
        cuerpo = r.read()
        con.close()
        return r.status, json.loads(cuerpo) if cuerpo[:1] in (b"{", b"[") else cuerpo

    def da(que, estado, texto=""):
        exige(que[0] == estado and texto in str(que[1]), f"el de mentira responde {que} y no {estado} {texto}")
        return que[1]

    crea = {"tag_name": ETIQUETA, "draft": True, "name": "x"}
    da(pide("POST", "releases", crea, LECTURA), 403)
    da(pide("POST", "releases", crea, None), 401)
    ident = da(pide("POST", "releases", crea), 201)["id"]
    otro = da(pide("POST", "releases", crea), 201)["id"]  # two drafts with the same tag: GitHub allows it
    exige(da(pide("GET", "releases", testigo=LECTURA), 200) == [], "enseña borradores a quien solo lee")
    da(pide("GET", f"releases/{ident}", testigo=LECTURA), 404)
    sube = f"releases/{ident}/assets?name="
    asset = da(pide("POST", sube + "a.txt", b"hola", tipo="text/plain"), 201, "uploaded")
    exige(asset["digest"] == "sha256:" + hashlib.sha256(b"hola").hexdigest() and asset["size"] == 4, "digest o tamaño")
    da(pide("POST", sube + "a.txt", b"hola", tipo="text/plain"), 422, "already_exists")
    exige(da(pide("POST", sube + "a%20b.txt", b"x", tipo="text/plain"), 201)["name"] == "a.b.txt", "no cambia el nombre")
    exige(da(pide("PATCH", f"releases/{ident}", {"draft": False}), 200)["immutable"], "no la vuelve inmutable")
    da(pide("POST", sube + "b.txt", b"x", tipo="text/plain"), 422, "immutable")
    da(pide("DELETE", f"releases/assets/{asset['id']}"), 422, "immutable")
    da(pide("PATCH", f"releases/{ident}", {"draft": True}), 422, "immutable")
    da(pide("PATCH", f"releases/{ident}", {"name": "otro título"}), 200)
    da(pide("PATCH", f"releases/{otro}", {"draft": False}), 422, "already_exists")
    da(pide("DELETE", f"releases/{ident}"), 204)
    da(pide("PATCH", f"releases/{otro}", {"draft": False}), 422, "immutable")
    da(pide("DELETE", f"releases/{otro}"), 204)
    e.s.refs.clear()
    nueva = da(pide("POST", "releases", {"tag_name": "v9.0.0", "target_commitish": OTRO}), 201)
    exige(e.s.refs["v9.0.0"] == ("commit", OTRO) and not nueva["draft"], "publicar no crea la etiqueta que falta")
    exige(len(e.s.publicaciones) == 2, "no apunta lo publicado")


# ---- The controls: altered copies that the rehearsal has to catch ----
PASOS = "\n            ".join(("self.sube()", "self.relee_el_borrador()", "self.repite_1_y_2()", "fallo = self.publica()"))
CONTROLES = [
    # (name, case that has to fail, [(text of publicar.py, its replacement)…])
    ("publica antes de subir", "normal", [(PASOS, "self.publica()\n            self.sube()\n            fallo = None")]),
    ("crea ya publicada", "normal", [('"draft": True, "prerelease"', '"draft": False, "prerelease"')]),
    ("no relee", "digest_distinto", [("            self.relee_el_borrador()\n", ""),
                                     ("if mia is None else self.problema_del_borrador(mia)", "if mia is None else None")]),
    ("no mira el digest", "digest_distinto", [('if a["digest"] != "sha256:" + suma:', "if False:")]),
    ("no repite 1 y 2", "release_ajena_a_mitad", [("            self.repite_1_y_2()\n", "")]),
    ("no repite 2", "etiqueta_movida", [("        self.hasta_que_cuadre(mira)\n        comprueba_etiqueta(self.gh, self.etiqueta, self.commit)\n",
                                          "        self.hasta_que_cuadre(mira)\n")]),
    ("solo la primera página", "release_en_otra_pagina", [("            if not trozo:\n                return todas\n", "            return trozo\n")]),
    ("deja que sobre un archivo", "sobra_uno", [("if sobran := sorted(set(hay) - set(nombres)):", "if sobran := None:")]),
    ("no borra su borrador", "subida_cortada", [("            self.limpia()\n", "")]),
    ("borra sin mirar si sigue en borrador", "publicada_a_mano_a_mitad", [('            raise NoSeBorra(f"La release', '            print(f"La release')]),
    ("busca su borrador por el título", "respuesta_perdida_al_crear_con_otro_borrador",
     [('if self.marca in str(r.get("body"))', 'if r.get("name") == self.provisional')]),
    ("pide publicar dos veces", "peticion_de_publicar_que_no_llega",
     [("            return x\n", '            self.gh.pide("PATCH", f"{self.gh.base}/releases/{self.ident}", datos)\n            return x\n')]),
    ("borra después de pedir publicar", "peticion_de_publicar_que_no_llega",
     [("            return x\n", "            raise\n"), ("if self.publicar_enviado or not (", "if not (")]),
    ("una cancelación tapa el resultado", "cancelado_al_publicar", [("            sin_sennales()  # from here on, a cancellation would only hide the result\n", "")]),
    ("no exige que sea inmutable", "no_inmutable", [('elif r.get("immutable") is not True:', "elif False:")]),
    ("sube a donde le digan", "upload_url_ajena", [('if not isinstance(plantilla, str) or plantilla.split("{")[0] != esperada:', "if False:"),
                                                    ("        return esperada\n", '        return plantilla.split("{")[0]\n')]),
    # The living alterations of the review (H-4), and those of its other findings.
    ("otro servidor de subida", "los_dos_servidores_de_github", [('"https://uploads.github.com/"', '"https://upload.github.com/"')]),
    ("sube al servidor de la API", "los_dos_servidores_de_github", [('.replace("https://api.github.com/", "https://uploads.github.com/", 1)', "")]),
    ("TLS sin verificar", "los_dos_servidores_de_github", [("context=ssl.create_default_context()", "context=ssl._create_unverified_context()")]),
    ("no mira el título del borrador", "cambian_el_borrador_mientras_sube", [(' or r.get("name") != self.provisional', "")]),
    ("no mira la etiqueta del borrador", "cambian_el_borrador_mientras_sube", [('if r.get("tag_name") != self.etiqueta or r.get("name") != self.provisional', 'if r.get("name") != self.provisional')]),
    ("no mira si el borrador es prerelease", "cambian_el_borrador_mientras_sube", [('self.provisional or r.get("prerelease")', "self.provisional")]),
    ("no mira las notas del borrador", "cambian_las_notas_mientras_sube", [('self.provisional or r.get("prerelease") or not mismas_notas(r.get("body"), self.cuerpo)', 'self.provisional or r.get("prerelease")')]),
    ("compara las notas byte a byte", "github_cambia_los_saltos_de_linea", [("str(una).split() == str(otra).split()", "una == otra")]),
    ("no mira la etiqueta de lo publicado", "lo_publicado_no_es_lo_pedido", [('elif (r.get("tag_name") != self.etiqueta or', "elif (")]),
    ("no mira el título de lo publicado", "lo_publicado_no_es_lo_pedido", [('r.get("name") != self.titulo or ', "")]),
    ("no mira si lo publicado es prerelease", "lo_publicado_no_es_lo_pedido", [('self.titulo or r.get("prerelease")\n', "self.titulo\n")]),
    ("no mira las notas de lo publicado", "lo_publicado_no_es_lo_pedido", [("                  or not mismas_notas(r.get(\"body\"), self.cuerpo)):", "                  ):")]),
    ("no mira la etiqueta tras publicar", "etiqueta_movida_justo_antes_de_publicar", [("elif problema := self.problema_de_la_etiqueta():", "elif False:")]),
    ("lee otra vez el archivo al subirlo", "cambian_los_archivos_en_el_disco",
     [("            tipo = TIPOS.get(", "            datos = Path(sys.argv[sys.argv.index('--archivos') + 1], nombre).read_bytes()\n            tipo = TIPOS.get(")]),
    ("no pide que sea la última", "normal", [(', "make_latest": "true"', "")]),
    ("no fija la etiqueta al publicar", "cambian_el_borrador_justo_antes_de_publicar", [('json.dumps({"tag_name": self.etiqueta, ', "json.dumps({")]),
    ("sin tope de archivo", "archivo_o_respuesta_enormes", [("if len(datos) > TOPE_ARCHIVO:", "if False:")]),
    ("sin tope de respuesta", "archivo_o_respuesta_enormes", [("if len(cuerpo) > TOPE_RESPUESTA:", "if False:")]),
    ("escribe el error inesperado", "error_inesperado", [("({type(x).__name__}, línea", "({type(x).__name__} {x}, línea")]),
    ("el APK como texto", "normal", [('".apk": "application/vnd.android.package-archive", ', "")]),
    ("una señal corta la limpieza", "otra_sennal_mientras_limpia", [("signal.signal(s, lambda *_: self.gh.date_prisa())", "pass")]),
    ("la limpieza no reintenta", "el_borrado_falla_una_vez", [("            except Fallo as x:\n                problema = str(x)\n        if self.ident",
                                                                 "            except Fallo as x:\n                problema = str(x)\n                break\n        if self.ident")]),
    ("no trata el 404 al borrar", "respuesta_perdida_al_borrar", [("            if x.estado != 404:\n                raise\n            recibido", "            if True:\n                raise\n            recibido")]),
    ("un 404 es «borrado»", "borrar_con_404", [("            recibido = 404\n", "            return\n")]),
    ("no mira la lista tras borrar", "borrar_con_404", [("if any(r[\"id\"] == self.ident for r in self.gh.releases()):", "if False:")]),
    ("se fía de que no salga en la lista", "el_testigo_deja_de_poder_escribir", [("if not self.borrado and (self.releido or not self.quiza_borrado):", "if False:")]),
    ("cuenta con un borrado que GitHub negó", "el_testigo_deja_de_poder_tras_negarle_borrar", [("if self.releido and not x.rechazada():", "if self.releido:")]),
    ("no mira si sigue en borrador", "publicada_a_mano_a_mitad", [("        if r.get(\"draft\") is not True:\n            return", "        if False:\n            return")]),
    ("limpia después de pedir publicar", "fallo_inesperado_despues_de_pedir_publicar", [("if self.publicar_enviado or not (", "if not (")]),
    ("no mira la marca al borrar", "crear_devuelve_otra_release", [('            raise NoSeBorra(f"El borrador', '            print(f"El borrador')]),
    ("se queda con el id de otra", "crear_devuelve_otra_release", [(' or r.get("draft") is not True\n                or r.get("tag_name") != self.etiqueta or self.marca not in str(r.get("body"))):', "):")]),
    ("relee antes de conectar para borrar", "relee_con_la_conexion_de_borrar_abierta",
     [("            self.gh.pide(\"DELETE\"", "            self.relee_para_borrar()\n            self.gh.pide(\"DELETE\""), (", al_enviar=self.relee_para_borrar)", ")")]),
    ("cancelar no mete prisa", "cancelado_con_un_fallo_pasajero", [("                self.gh.date_prisa()\n", "")]),
    ("cancelar durante la limpieza no mete prisa", "cancelado_mientras_ya_limpiaba", [("lambda *_: self.gh.date_prisa()", "lambda *_: None")]),
    ("un 408 es un rechazo", "crear_da_408", [(" and self.estado != 408", "")]),
    ("sin la pista al publicar", "publicar_rechazado_por_los_workflows", [('                x = FalloHttp(f"{x}. {PISTA}", x.estado)\n', "                pass\n")]),
    ("no exige que lo publicado sea inmutable", "ya_publicada", [('    if r.get("immutable") is not True:', "    if False:")]),
    ("no mira si sobra un archivo publicado", "ya_publicada", [("    if sorted(nombres) != sorted(esperados):", "    if set(esperados) - set(nombres):")]),
    ("no mira la etiqueta de lo ya publicado", "ya_publicada", [("        comprueba_etiqueta(gh, etiqueta, commit)\n    except FalloHttp:", "        pass\n    except FalloHttp:")]),
    ("dice que está publicada sin estarlo", "ya_publicada", [("        raise NoPublicada(", "        raise PublicadaMal(")]),
    ("no mira si hay revisor", "el_entorno_protegido", [("    if not any(listas):", "    if False:")]),
    ("le vale una lista de revisores vacía", "el_entorno_protegido", [("    if not any(listas):", "    if not listas:")]),
    ("no mira cada revisor", "el_entorno_protegido", [("any(not all(es_revisor(x) for x in revisores) for revisores in listas)", "False")]),
    ("no mira qué entorno es", "el_entorno_protegido", [('    if entorno.get("name") != nombre:', "    if False:")]),
    ("lee una clave repetida", "el_entorno_protegido", [(", object_pairs_hook=sin_repetidas", "")]),
    ("no mira las ramas del entorno", "el_entorno_protegido", [('    if not ramas or ramas.get("custom_branch_policies") is not True:', "    if False:")]),
    ("no tapa el testigo", "github_repite_el_testigo", [('texto = texto.replace(testigo, "***")', "pass")]),
]


def ejecuta(publicador, nombre):
    """None if the case passes, or why not."""
    with tempfile.TemporaryDirectory(prefix="ensayo-publicar-") as carpeta:
        e = Ensayo(publicador, carpeta)
        try:
            CASOS[nombre](e)
        except NoCuadra as x:
            return str(x)
        finally:
            e.s.cierra()
    return None


def orden(que, entorno, *argumentos):
    """Its exit code and all it says."""
    r = subprocess.run(argumentos, env={**os.environ, **entorno}, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300)
    print(f"{que}: salida {r.returncode}", flush=True)
    return r.returncode, r.stdout.decode("utf-8", "replace")


def firma_desechable(sin_firmar, firmado, carpeta):
    """Signs with a key made here, as the job firma does, and returns the SHA-256 of its certificate."""
    almacen, contrasena = carpeta / "ensayo.p12", secrets.token_hex(24)
    clave = {"ENSAYO": contrasena}
    codigo, dicho = orden("clave de usar y tirar", clave, "keytool", "-genkeypair", "-keystore", str(almacen), "-storetype", "PKCS12", "-alias", "ensayo",
                          "-keyalg", "RSA", "-keysize", "4096", "-validity", "2", "-dname", "CN=Ensayo\\, no publicar", "-storepass:env", "ENSAYO")
    exige(codigo == 0, "keytool no ha podido crear la clave")
    cert = subprocess.run(["keytool", "-exportcert", "-keystore", str(almacen), "-alias", "ensayo", "-storepass:env", "ENSAYO"],
                          env={**os.environ, **clave}, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, check=True).stdout
    codigo, dicho = orden("firmar.sh", {"CLAVE_BASE64": base64.b64encode(almacen.read_bytes()).decode(), "CLAVE_ALIAS": "ensayo", "CLAVE_ALMACEN": contrasena,
                                        "CLAVE_ENTRADA": contrasena, "RUNNER_TEMP": str(carpeta)}, "bash", str(AQUI / "firmar.sh"), str(sin_firmar), str(firmado))
    exige(codigo == 0, f"no se ha podido firmar: {dicho}")
    return hashlib.sha256(cert).hexdigest()


def huella_de_subida():
    texto = (RAIZ / ".github/workflows/build-apk.yml").read_text(encoding="utf-8")
    return re.search(r"^  UPLOAD_CERT_SHA256: ([0-9A-F]{64})$", texto, re.M)[1].lower()


def cadena(publicador, sin_firmar, fuentes, carpeta):
    """The real files, from the unsigned APK to what anyone downloads."""
    version = re.fullmatch(r"Clavero-([0-9]+\.[0-9]+\.[0-9]+)-source\.tar\.gz", fuentes.name)
    exige(version, f"{fuentes.name} no es el archivo de fuentes")
    exige(sin_firmar.is_file() and fuentes.is_file(), "faltan los archivos reales")
    nombra(version[1])
    e = Ensayo(publicador, carpeta)
    try:
        huella = firma_desechable(sin_firmar, e.archivos / APK, carpeta)
        (e.archivos / FUENTES).write_bytes(fuentes.read_bytes())
        with tarfile.open(fuentes) as t:
            for nombre in ("LICENSE", "NOTICE"):
                (e.archivos / f"{nombre}.txt").write_bytes(t.extractfile(f"Clavero-{VERSION}/{nombre}").read())
        for nombre in (APK, FUENTES):
            e.suma(nombre)
        e.bloque = AQUI / "bloque-notas.md"
        e.corre(0, f"Publicada: Clavero {VERSION}")
        e.publicada()
        print(f"publicar.py: publicada {ETIQUETA} en el servidor de mentira, con {(e.archivos / APK).stat().st_size} bytes de APK")

        programas = carpeta / "bin"
        programas.mkdir()
        (programas / "gh").write_text("#!/bin/sh\nexit 0\n")
        (programas / "gh").chmod(0o755)
        sumas = {k: hashlib.sha256((e.archivos / n).read_bytes()).hexdigest() for k, n in (("FIRMADO", APK), ("FUENTES", FUENTES))}

        def comprueba(que, certificado):
            return orden(f"comprobar-publicada.sh, {que}", {
                **sumas, "GITHUB_SERVER_URL": e.s.raiz, "GITHUB_API_URL": e.s.raiz, "GITHUB_REPOSITORY": REPO, "GITHUB_REF_NAME": ETIQUETA, "GITHUB_SHA": COMMIT,
                "GH_TOKEN": LECTURA, "ESPERA": "0", "PATH": f"{programas}:{os.environ['PATH']}", "no_proxy": "127.0.0.1", "NO_PROXY": "127.0.0.1",
            }, "bash", str(AQUI / "comprobar-publicada.sh"), str(sin_firmar.resolve()), certificado, str(carpeta / que))
        codigo, dicho = comprueba("con-la-clave-desechable", huella)
        exige(codigo == 0 and "::error::" not in dicho, f"no da por bueno lo descargado: {dicho}")
        codigo, dicho = comprueba("con-la-de-subida", huella_de_subida())
        errores = [x for x in dicho.splitlines() if "::error::" in x]
        exige(codigo == 1 and "no es la clave de subida" in dicho, f"la clave desechable pasa por la de subida: {dicho}")
        # Nothing else is wrong: the signature and the summary.
        exige(len(errores) == 2 and f"la firma de {APK} no es la que tiene que ser" in errores[0] and "1 comprobaciones, mal" in errores[1], f"la rechaza por otra cosa: {dicho}")
    finally:
        e.s.cierra()


def controles(publicador):
    fallos = 0
    if not publicador.is_file():
        print("MAL  controles: no hay publicar.py")
        return 1
    texto = publicador.read_text(encoding="utf-8")
    for nombre, objetivo, cambios in CONTROLES:
        alterado = texto
        for viejo, nuevo in cambios:
            if alterado.count(viejo) != 1:
                print(f"MAL  control {nombre}: «{viejo.strip()}» no está una sola vez en publicar.py")
                fallos += 1
                break
            alterado = alterado.replace(viejo, nuevo)
        else:
            with tempfile.TemporaryDirectory(prefix="ensayo-publicar-") as carpeta:
                copia = Path(carpeta) / "publicar.py"
                copia.write_text(alterado, encoding="utf-8")
                motivo = ejecuta(copia, objetivo)
            # An alteration that only breaks the program proves nothing.
            roto = motivo is None or "sin tratar" in motivo or "error inesperado (" in motivo and objetivo != "error_inesperado"
            if roto:
                print(f"MAL  control {nombre}: {objetivo} no lo caza ({motivo})")
                fallos += 1
            else:
                print(f"bien control {nombre}: {objetivo} lo caza")
    return fallos


def main():
    p = argparse.ArgumentParser(allow_abbrev=False)
    p.add_argument("--publicador", type=Path, default=AQUI / "publicar.py")
    p.add_argument("--sin-firmar", type=Path)
    p.add_argument("--fuentes", type=Path)
    p.add_argument("casos", nargs="*")
    a = p.parse_args()
    if a.sin_firmar or a.fuentes:
        if not (a.sin_firmar and a.fuentes) or a.casos:
            p.error("--sin-firmar y --fuentes van juntos y sin casos")
        with tempfile.TemporaryDirectory(prefix="ensayo-publicar-") as carpeta:
            try:
                cadena(a.publicador, a.sin_firmar, a.fuentes, Path(carpeta))
            except NoCuadra as x:
                print(f"::error::Ensayo de la cadena: {x}")
                return 1
        print("Ensayo de la cadena, con los archivos reales: lo descargado pasa con la clave desechable y no con la de subida.")
        return 0
    if desconocidos := [c for c in a.casos if c not in CASOS]:
        p.error("no hay ningún caso " + ", ".join(desconocidos))
    fallos = 0
    for nombre in a.casos or CASOS:
        motivo = ejecuta(a.publicador, nombre)
        print(f"bien {nombre}" if motivo is None else f"MAL  {nombre}: {motivo}", flush=True)
        fallos += motivo is not None
    if not a.casos:
        fallos += controles(a.publicador)
    if fallos:
        print(f"::error::Ensayo de la publicación: {fallos} mal.")
        return 1
    if not a.casos:
        print(f"{len(CASOS)} casos y {len(CONTROLES)} controles.")
        print("Ensayo de la publicación: todos los casos, bien.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
