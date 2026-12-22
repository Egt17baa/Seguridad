#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P (task P.7, AD-13): the rehearsal of publicar.py against github_de_mentira.py. Only Python's standard
# library, no network beyond 127.0.0.1, no secret and no real release.
#
#   python3 -I scripts/publicar/ensayo-publicar.py [--publicador <file>] [case …]
#
# Every case runs publicar.py as the workflow does, in its own process, and after each run `revisa` checks what must hold
# always: only the six files, whole, were ever published; nothing was written after publishing; no release of others
# changed; the token is in no output. Without arguments it also runs the controls: altered copies of publicar.py (one
# that publishes before uploading, one that does not read back…), and each has to make its case fail.
# Exit 0 only if every case passes and every control is caught.
import argparse
import hashlib
import signal
import subprocess
import sys
import tempfile
import threading
import time
import urllib.request
from pathlib import Path

AQUI = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(AQUI))  # -I leaves it out
from github_de_mentira import ESCRITURA, LECTURA, REPO, Corta, Fallo, GitHubDeMentira, Manejador, corta, responde  # noqa: E402

VERSION, ETIQUETA = "3.0.0", "v3.0.0"
COMMIT, OTRO = "a" * 40, "b" * 40
APK, FUENTES = f"Clavero-{ETIQUETA}.apk", f"Clavero-{VERSION}-source.tar.gz"
SEIS = [APK, APK + ".sha256", FUENTES, FUENTES + ".sha256", "LICENSE.txt", "NOTICE.txt"]
BLOQUE = "**Código:** la etiqueta {etiqueta} y `Clavero-{version}-source.tar.gz`.\n\n```\n{sumas}\n```\n"

CREAR = ("POST", r"/releases$")
SUBIR = ("POST", r"/assets\?")
RELEER = ("GET", r"/releases/\d+$")
LISTAR = ("GET", r"/releases\?")
MIRAR_ETIQUETA = ("GET", r"/git/ref/")
PUBLICAR = ("PATCH", r"/releases/\d+$")
BORRAR = ("DELETE", r"/releases/\d+$")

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
def respuesta_perdida_al_crear(e):
    """The draft exists, but its id never arrived: it is found by its mark and deleted."""
    e.falla(CREAR, despues=corta)
    e.corre(1, "borrador", "borrado")
    e.se_puede_repetir()


@caso
def respuesta_perdida_al_crear_con_otro_borrador(e):
    """At the same time somebody else makes a draft with the same tag and title: only our own is deleted."""
    def otro(m, _):
        e.ajena(True, titulo="INCOMPLETO, no publicar: Clavero 3.0.0")
        raise Corta()
    e.falla(CREAR, despues=otro)
    e.corre(1, "borrado")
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
        e.corre(1, "502", "borrado")
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def subida_sin_respuesta(e):
    for cuando in ({"antes": corta}, {"despues": corta}):
        e.falla(SUBIR, vez=3, **cuando)
        e.corre(1, "borrado")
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
        e.corre(1, "no es el que se subió", "borrado")
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def digest_ausente(e):
    e.falla(SUBIR, vez=4, despues=altera(e, digest=None))
    e.corre(1, "digest", "borrado")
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
        e.corre(1, texto, "borrado")
        e.sin_publicar()
        e.s.fallos.clear()
    e.se_puede_repetir()


@caso
def archivo_de_mas_en_el_borrador(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.propias()[0]["assets"].append(e.s.asset("otro.apk", b"x")))
    e.corre(1, "otro.apk", "borrado")
    e.se_puede_repetir()


@caso
def etiqueta_movida(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.s.etiqueta(ETIQUETA, OTRO))
    e.corre(1, "apunta a " + OTRO, "borrado")
    e.s.etiqueta(ETIQUETA, COMMIT)
    e.se_puede_repetir()


@caso
def etiqueta_borrada(e):
    e.falla(SUBIR, vez=6, despues=lambda m, c: e.s.refs.clear() or c)
    e.corre(1, "no existe", "borrado")
    e.s.etiqueta(ETIQUETA, COMMIT)
    e.se_puede_repetir()


@caso
def release_ajena_a_mitad(e):
    for borrador, texto in ((True, "ya hay un borrador"), (False, "ya hay una release publicada")):
        e.falla(SUBIR, vez=2, despues=lambda m, c: e.ajena(borrador) and c)
        e.corre(1, texto, "borrado")
        e.sin_publicar()
        e.s.releases.clear()
        e.ajenas.clear()
        e.s.fallos.clear()


@caso
def publicada_a_mano_a_mitad(e):
    """What happened with the 2.1.3, on our own draft: nothing can be repaired, and it must not be deleted."""
    def a_mano(m, _):
        e.propias()[0].update(draft=False, immutable=True)
    e.falla(SUBIR, vez=2, despues=a_mano)
    e.corre(1, "ya no es un borrador", "no se borra")
    exige("DELETE" not in e.escrituras(), "intentó borrar una release publicada")
    exige(len(e.propias()) == 1, "la borró")


@caso
def el_listado_no_ensenna_el_borrador(e):
    """If the list does not show our own draft, it cannot tell whether there is another."""
    def sin_borradores(_, cuerpo):
        cuerpo[:] = [x for x in cuerpo if not x["draft"]]
    e.falla(LISTAR, vez=0, despues=sin_borradores)
    e.corre(1, "no enseña el borrador", "borrado")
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


# ---- The clean-up ----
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
    e.corre(1, "borrado")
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
            e.corre(1, "cancelado", "borrado")
            e.sin_publicar()
            e.s.fallos.clear()
    e.se_puede_repetir()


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
    e.corre(1, "PATCH", "sin respuesta", "borrado", args=e.argumentos(espera="0.2"))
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
    import http.client
    import json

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
    ("borra sin mirar si sigue en borrador", "publicada_a_mano_a_mitad", [('if not self.gh.release(self.ident)["draft"]:', "if False:")]),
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
            if motivo is None or "Error" in motivo and "sin tratar" in motivo:
                print(f"MAL  control {nombre}: {objetivo} no lo caza ({motivo})")
                fallos += 1
            else:
                print(f"bien control {nombre}: {objetivo} lo caza")
    return fallos


def main():
    p = argparse.ArgumentParser(allow_abbrev=False)
    p.add_argument("--publicador", type=Path, default=AQUI / "publicar.py")
    p.add_argument("casos", nargs="*")
    a = p.parse_args()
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
