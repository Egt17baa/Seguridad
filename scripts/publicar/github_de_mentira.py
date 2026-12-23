#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P (task P.7, AD-13): a stand-in for the releases of GitHub's REST API, on 127.0.0.1 only. Only Python's
# standard library. ensayo-publicar.py uses it; nothing here ever talks to GitHub.
#
# What it imitates, from GitHub's documentation and its public OpenAPI description (22-12-2026):
#   - list (pages, Link), read, create, change and delete a release; read, upload, download and delete an asset;
#   - a draft is only seen with a token that can write; without it, 404 or absent from the list;
#   - several drafts may share a tag; only one published release may have it;
#   - publishing makes the release immutable: its assets, tag and state no longer change; title and notes do;
#   - deleting an immutable release burns the name of its tag; publishing without the tag creates it on target_commitish;
#   - an upload that fails upstream answers 502 and may leave an asset in state «starter».
# What the documentation does not say, and is an assumption here: the exact text of the 422 of an immutable release,
# and that the refusal of a burned tag comes when publishing and not when creating the draft.
#
# Prepared failures: `fallos` holds Fallo(method, path pattern, which time it matches, action).
import hashlib
import json
import re
import socket
import threading
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ESCRITURA = "testigo-de-mentira-que-escribe"
LECTURA = "testigo-de-mentira-que-solo-lee"
REPO = "duenno/repositorio"


class Corta(Exception):
    """The connection closes with no answer."""


class Responde(Exception):
    """This answer, instead of the real one."""

    def __init__(self, estado, cuerpo=None, cabeceras=None):
        super().__init__(estado)
        self.estado, self.cuerpo, self.cabeceras = estado, cuerpo, cabeceras or {}


class Fallo:
    """What happens the `vez`-th time (from 1; 0, every time) that a request matches. `antes` runs instead of or before
    the real work and `despues` after it, before the answer; either may raise Corta or Responde, or change the server."""

    def __init__(self, metodo, patron, vez=1, antes=None, despues=None):
        self.metodo, self.patron, self.vez = metodo, re.compile(patron), vez
        self.antes, self.despues, self.vistas = antes, despues, 0

    def toca(self, metodo, ruta):
        if metodo != self.metodo or not self.patron.search(ruta):
            return False
        self.vistas += 1
        return self.vez in (0, self.vistas)


def error(estado, mensaje, errores=None):
    cuerpo = {"message": mensaje, "documentation_url": "https://docs.github.com/rest", "status": str(estado)}
    if errores:
        cuerpo["errors"] = errores
    return Responde(estado, cuerpo)


class GitHubDeMentira(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self):
        super().__init__(("127.0.0.1", 0), Manejador)
        self.cerrojo = threading.RLock()
        self.raiz = f"http://127.0.0.1:{self.server_address[1]}"
        self.subidas = self.raiz  # GitHub uploads to another host
        self.releases, self.refs, self.objetos_tag, self.quemadas = [], {}, {}, set()
        self.inmutables = True  # the repository's setting
        # The environments, as anyone who can read the repository sees them.
        self.entornos = {n: {"id": 7, "name": n, "protection_rules": [
            {"id": 1, "type": "branch_policy"},
            {"id": 2, "type": "required_reviewers", "prevent_self_review": False, "reviewers": [{"type": "User", "reviewer": {"login": "quien-aprueba"}}]},
        ], "deployment_branch_policy": {"protected_branches": False, "custom_branch_policies": True}} for n in ("firma", "publicacion")}
        self.fallos, self.peticiones, self.publicaciones = [], [], []
        self.cambios, self.conexiones, self.numeros = [], [], {}  # bodies of PATCH; (method, order in which it connected)
        self._id = 1000
        threading.Thread(target=self.serve_forever, kwargs={"poll_interval": 0.01}, daemon=True).start()

    def get_request(self):
        conexion, cliente = super().get_request()
        self.numeros[cliente] = len(self.numeros)
        return conexion, cliente

    def handle_error(self, request, client_address):
        pass  # a client that hangs up is part of the rehearsal

    def cierra(self):
        self.shutdown()
        self.server_close()

    def se_ausenta(self, segundos):
        """Stops accepting connections for a while, on the same port."""
        self.shutdown()
        self.socket.close()

        def vuelve():
            self.socket = socket.socket(self.address_family, self.socket_type)
            self.server_bind()
            self.server_activate()
            self.serve_forever(0.01)
        t = threading.Timer(segundos, vuelve)
        t.daemon = True
        t.start()

    def nuevo_id(self):
        self._id += 1
        return self._id

    # What a person or another run does, without the API.
    def pon_release(self, etiqueta, borrador, archivos=(), titulo="de otro", inmutable=None):
        with self.cerrojo:
            r = {"id": self.nuevo_id(), "tag_name": etiqueta, "name": titulo, "body": "ajena", "draft": borrador,
                 "prerelease": False, "target_commitish": "main", "assets": [],
                 "immutable": (self.inmutables and not borrador) if inmutable is None else inmutable}
            for nombre, datos in archivos:
                r["assets"].append(self.asset(nombre, datos))
            self.releases.insert(0, r)
            return r

    def asset(self, nombre, datos, tipo="application/octet-stream", estado="uploaded"):
        return {"id": self.nuevo_id(), "name": nombre, "state": estado, "size": len(datos), "content_type": tipo,
                "digest": "sha256:" + hashlib.sha256(datos).hexdigest() if estado == "uploaded" else None,
                "datos": datos}

    def etiqueta(self, nombre, commit, anotada=False):
        with self.cerrojo:
            if anotada:
                sha = hashlib.sha1(f"tag {nombre} {commit}".encode()).hexdigest()
                self.objetos_tag[sha] = {"sha": sha, "tag": nombre, "object": {"type": "commit", "sha": commit}}
                self.refs[nombre] = ("tag", sha)
            else:
                self.refs[nombre] = ("commit", commit)

    def de(self, etiqueta):
        return [r for r in self.releases if r["tag_name"] == etiqueta]

    def como_json(self, r):
        base = f"{self.raiz}/repos/{REPO}/releases"
        etiqueta = urllib.parse.quote(r["tag_name"])
        salida = {k: v for k, v in r.items() if k != "assets"}
        salida.update(url=f"{base}/{r['id']}", assets_url=f"{base}/{r['id']}/assets",
                      upload_url=f"{self.subidas}/repos/{REPO}/releases/{r['id']}/assets{{?name,label}}",
                      html_url=f"{self.raiz}/{REPO}/releases/tag/{etiqueta}")
        salida["assets"] = [
            {**{k: v for k, v in a.items() if k != "datos"}, "url": f"{base}/assets/{a['id']}",
             "browser_download_url": f"{self.raiz}/{REPO}/releases/download/{etiqueta}/{a['name']}"}
            for a in r["assets"]]
        return salida


class Manejador(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_):
        pass

    def atiende(self):
        s = self.server
        largo = self.headers.get("Content-Length")
        self.cuerpo = self.rfile.read(int(largo)) if largo else b""
        partes = urllib.parse.urlsplit(self.path)
        self.ruta, self.consulta = partes.path, dict(urllib.parse.parse_qsl(partes.query))
        testigo = (self.headers.get("Authorization") or "").removeprefix("Bearer ")
        with s.cerrojo:
            s.peticiones.append((self.command, self.path, testigo))
            s.conexiones.append((self.command, s.numeros[self.client_address]))
            fallos = [f for f in s.fallos if f.toca(self.command, self.path)]
        try:
            for f in fallos:
                if f.antes:
                    f.antes(self)
            with s.cerrojo:
                estado, cuerpo, cabeceras = self.trabaja(testigo)
            for f in fallos:
                if f.despues:
                    cuerpo = f.despues(self, cuerpo) or cuerpo
        except Corta:
            self.close_connection = True
            return
        except Responde as r:
            estado, cuerpo, cabeceras = r.estado, r.cuerpo, r.cabeceras
        datos = cuerpo if isinstance(cuerpo, bytes) else b"" if cuerpo is None else json.dumps(cuerpo).encode()
        self.send_response(estado)
        self.send_header("Content-Type", "application/octet-stream" if isinstance(cuerpo, bytes) else "application/json; charset=utf-8")
        if estado != 204:
            self.send_header("Content-Length", str(len(datos)))
        for k, v in cabeceras.items():
            self.send_header(k, v)
        self.end_headers()
        if estado != 204:
            self.wfile.write(datos)

    do_GET = do_POST = do_PATCH = do_DELETE = do_PUT = atiende

    def trabaja(self, testigo):
        s, metodo = self.server, self.command
        if not self.headers.get("User-Agent"):
            raise error(403, "Request forbidden by administrative rules. Please make sure your request has a User-Agent header.")
        if testigo and testigo not in (ESCRITURA, LECTURA):
            raise error(401, "Bad credentials")
        escribe = testigo == ESCRITURA
        if m := re.fullmatch(rf"/{REPO}/releases/download/([^/]+)/([^/]+)", self.ruta):
            for r in s.de(urllib.parse.unquote(m[1])):
                for a in r["assets"]:
                    if not r["draft"] and a["name"] == m[2]:
                        return 200, a["datos"], {}
            raise error(404, "Not Found")
        if not self.ruta.startswith(f"/repos/{REPO}/"):
            raise error(404, "Not Found")
        ruta = self.ruta.removeprefix(f"/repos/{REPO}/")
        if metodo != "GET" and not escribe:
            raise error(403 if testigo else 401, "Resource not accessible by integration" if testigo else "Requires authentication")

        if metodo == "GET" and (m := re.fullmatch(r"environments/([^/]+)", ruta)):
            if m[1] not in s.entornos:
                raise error(404, "Not Found")
            return 200, s.entornos[m[1]], {}
        if metodo == "GET" and (m := re.fullmatch(r"git/ref/tags/(.+)", ruta)):
            nombre = urllib.parse.unquote(m[1])
            if nombre not in s.refs:
                raise error(404, "Not Found")
            tipo, sha = s.refs[nombre]
            return 200, {"ref": f"refs/tags/{nombre}", "object": {"type": tipo, "sha": sha}}, {}
        if metodo == "GET" and (m := re.fullmatch(r"git/tags/([0-9a-f]{40})", ruta)):
            if m[1] not in s.objetos_tag:
                raise error(404, "Not Found")
            return 200, s.objetos_tag[m[1]], {}

        if ruta == "releases" and metodo == "GET":
            por = min(100, max(1, int(self.consulta.get("per_page", 30))))
            pagina = max(1, int(self.consulta.get("page", 1)))
            todas = [r for r in s.releases if escribe or not r["draft"]]
            cabeceras = {}
            if pagina * por < len(todas):
                cabeceras["Link"] = f'<{s.raiz}/repos/{REPO}/releases?per_page={por}&page={pagina + 1}>; rel="next"'
            return 200, [s.como_json(r) for r in todas[(pagina - 1) * por:pagina * por]], cabeceras
        if ruta == "releases" and metodo == "POST":
            return self.crea(self.json())
        if m := re.fullmatch(r"releases/(\d+)", ruta):
            r = self.busca(int(m[1]), escribe)
            if metodo == "GET":
                return 200, s.como_json(r), {}
            if metodo == "PATCH":
                return self.cambia(r, self.json())
            if metodo == "DELETE":
                s.releases.remove(r)
                if r["immutable"]:
                    s.quemadas.add(r["tag_name"])
                return 204, None, {}
        if (m := re.fullmatch(r"releases/(\d+)/assets", ruta)) and metodo == "POST":
            return self.sube(self.busca(int(m[1]), escribe))
        if m := re.fullmatch(r"releases/assets/(\d+)", ruta):
            for r in s.releases:
                for a in r["assets"]:
                    if a["id"] == int(m[1]) and (escribe or not r["draft"]):
                        if metodo == "GET":
                            return 200, a["datos"], {}
                        if metodo == "DELETE":
                            if r["immutable"]:
                                raise error(422, "Cannot delete asset from an immutable release.")
                            r["assets"].remove(a)
                            return 204, None, {}
        raise error(404, "Not Found")

    def json(self):
        try:
            datos = json.loads(self.cuerpo)
        except ValueError:
            datos = None
        if not isinstance(datos, dict):
            raise error(400, "Problems parsing JSON")
        return datos

    def busca(self, ident, escribe):
        for r in self.server.releases:
            if r["id"] == ident and (escribe or not r["draft"]):
                return r
        raise error(404, "Not Found")

    def crea(self, datos):
        s, etiqueta = self.server, datos.get("tag_name")
        if not etiqueta:
            raise error(422, "Validation Failed", [{"resource": "Release", "field": "tag_name", "code": "missing_field"}])
        r = {"id": s.nuevo_id(), "tag_name": etiqueta, "name": datos.get("name"), "body": datos.get("body"),
             "draft": True, "prerelease": datos.get("prerelease", False), "immutable": False,
             "target_commitish": datos.get("target_commitish", "main"), "assets": []}
        if not datos.get("draft", False):
            self.publica(r)
        s.releases.insert(0, r)
        return 201, s.como_json(r), {}

    def publica(self, r):
        s, etiqueta = self.server, r["tag_name"]
        if any(o is not r and not o["draft"] for o in s.de(etiqueta)):
            raise error(422, "Validation Failed", [{"resource": "Release", "code": "already_exists", "field": "tag_name"}])
        if etiqueta in s.quemadas:
            raise error(422, "Validation Failed", [{"resource": "Release", "code": "custom", "field": "tag_name", "message": "tag_name was used by an immutable release"}])
        if etiqueta not in s.refs:
            s.etiqueta(etiqueta, r["target_commitish"])
        r["draft"], r["immutable"] = False, s.inmutables
        s.publicaciones.append((r["id"], sorted((a["name"], a["state"], a["datos"]) for a in r["assets"])))

    def cambia(self, r, datos):
        self.server.cambios.append(datos)
        if r["immutable"] and any(k in datos and datos[k] != r[k] for k in ("tag_name", "draft", "target_commitish")):
            raise error(422, "Cannot modify an immutable release.")
        antes = dict(r)
        r.update({k: datos[k] for k in ("tag_name", "target_commitish", "name", "body", "prerelease") if k in datos})
        if r["draft"] and datos.get("draft") is False:
            try:
                self.publica(r)
            except Responde:
                r.update(antes)
                raise
        return 200, self.server.como_json(r), {}

    def sube(self, r):
        if r["immutable"]:
            raise error(422, "Cannot upload assets to an immutable release.")
        if not self.headers.get("Content-Length") or not self.headers.get("Content-Type"):
            raise error(400, "Bad Request")
        nombre = re.sub(r"[^A-Za-z0-9._-]", ".", self.consulta.get("name", "")).strip(".")
        if not nombre:
            raise error(422, "Validation Failed", [{"resource": "ReleaseAsset", "code": "missing_field", "field": "name"}])
        if any(a["name"] == nombre for a in r["assets"]):
            raise error(422, "Validation Failed", [{"resource": "ReleaseAsset", "code": "already_exists", "field": "name"}])
        a = self.server.asset(nombre, self.cuerpo, self.headers["Content-Type"])
        r["assets"].append(a)
        return 201, next(x for x in self.server.como_json(r)["assets"] if x["id"] == a["id"]), {}


# Actions for Fallo.
def responde(estado, mensaje="Server Error", cabeceras=None):
    def accion(*_):
        raise Responde(estado, {"message": mensaje}, cabeceras)
    return accion


def corta(*_):
    raise Corta()

