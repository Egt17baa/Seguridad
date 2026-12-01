// Pruebas de las comprobaciones de textos: node scripts/check-textos.test.mjs
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";
import { problemas, textoDeHtml } from "./lib/palabras.mjs";
import { literalesDeLista, versionDeLaApp, nombresDeOtrasApps, afirmacionesAbsolutas } from "./lib/main.mjs";

assert.equal(problemas("es 100% seguro").length, 2);
assert.equal(problemas("no garantiza que el enlace sea seguro").length, 0);
assert.equal(problemas("Clavero no ha pasado una auditoría de seguridad independiente.").length, 0);
assert.equal(problemas("una revisión independiente").length, 1);
assert.equal(problemas("auditada").length, 1);
assert.equal(problemas("Cloudflare").length, 1);
assert.equal(problemas("limpia").length, 1);
assert.equal(problemas("Limpiar foto").length, 0);
assert.equal(problemas("una revisión externa").length, 1);
assert.equal(problemas("garantiza todo").length, 1);
assert.equal(problemas("no se garantiza").length, 0);
assert.equal(problemas("lim­pia").length, 1);
assert.equal(textoDeHtml("<p>a <b>b</b> &laquo;c&raquo;</p>").trim().replace(/\s+/g, " "), "a b «c»");
assert.match(versionDeLaApp(), /^\d+\.\d+\.\d+$/);
assert.ok(nombresDeOtrasApps().includes("bitwarden"));
assert.ok(nombresDeOtrasApps().includes("google"));
assert.ok(afirmacionesAbsolutas().includes("solo en tu móvil"));
const a = literalesDeLista('x = listOf(\n    "a", "b (c)",\n    "d",\n)\nfoo(1)', "x = listOf(");
const b = literalesDeLista('x = listOf("a", "b (c)", "d")', "x = listOf(");
assert.deepEqual(a, ["a", "b (c)", "d"]);
assert.deepEqual(b, a);
assert.throws(() => literalesDeLista('x = listOf("a"', "x = listOf("), /No se cierra/);
import { textoPlano, atributosLegibles, seccion, sinSecciones, versionesEn, urlsAbsolutas, enlaces, capitulosCitados } from "./lib/web.mjs";
assert.equal(textoPlano("<p>Hola <a href=\"#\">política</a>.</p>\n<p>(<b>a</b>) «<i>b</i>»</p>"), "Hola política. (a) «b»");
assert.equal(atributosLegibles('<img alt="Logo"><meta name="x" content="Hola"><a href="h" aria-label="Ir">'), "Logo \n Hola \n Ir");
const doc = '<main><section id="a"><p>uno 1.2.3</p></section><section id="b"><p>dos</p></section></main>';
assert.equal(seccion(doc, "b"), '<section id="b"><p>dos</p></section>');
assert.equal(seccion(doc, "c"), null);
assert.ok(!sinSecciones(doc, ["a"]).includes("uno") && sinSecciones(doc, ["a"]).includes("dos"));
assert.deepEqual(versionesEn("Clavero 2.1.2, Clavero-v2.1.2.apk, Android 8.0, Apache-2.0, 1.2.3.4, 10.0.1"), ["2.1.2", "2.1.2", "10.0.1"]);
assert.deepEqual(urlsAbsolutas('a href="https://example.com/x" y //cdn.example.org/a.css y http://b.example'),
  ["https://example.com/x", "//cdn.example.org/a.css", "http://b.example"]);
assert.deepEqual(enlaces('<a href="#x"><img src="a.png">'), ["#x", "a.png"]);
assert.deepEqual(
  capitulosCitados('<article><h3>Códigos <b>2FA</b></h3><p class="cap">Manual, capítulo 9.</p></article><article><h3>Fotos</h3><p>Manual, capítulo 13.</p></article>'),
  [{ n: 9, titulo: "Códigos 2FA" }, { n: 13, titulo: "Fotos" }]);
assert.deepEqual(capitulosCitados("<p>sin citas</p>"), []);
import { nombresEn, formasQueNoEstanEn, enlaceDelManualPermitido, ids, palabrasNoPermitidas, problemasDeCapitulos } from "./lib/manual.mjs";
{
  const ayudas = { seccion, textoPlano };
  const lim = { capitulo: 3, frases: ["otra cámara", "dispositivo hardware dedicado"] };
  const cap = (i, t) => `<section id="cap-${i}" class="cap"><h2>${i}</h2><p>${t}</p></section>`;
  const bien = cap(1, "Una auditoría independiente") + cap(2, "dos") + cap(3, "Una foto con otra  cámara. Un dispositivo hardware dedicado.");
  assert.deepEqual(problemasDeCapitulos(bien, 3, lim, ayudas), []);
  assert.deepEqual(problemasDeCapitulos(cap(1, "uno") + cap(3, "otra cámara, dispositivo hardware dedicado"), 3, lim, ayudas),
    ['falta el capítulo 2 (<section id="cap-2">)']);
  assert.deepEqual(problemasDeCapitulos(cap(2, "dos") + cap(1, "uno") + cap(3, "otra cámara, dispositivo hardware dedicado"), 3, lim, ayudas),
    ["el capítulo 2 está antes que el anterior"]);
  assert.deepEqual(problemasDeCapitulos(cap(1, "uno") + cap(2, "Pendiente.") + cap(3, "otra cámara"), 3, lim, ayudas),
    ["el capítulo 2 dice «Pendiente»", "el capítulo 3 no dice «dispositivo hardware dedicado»"]);
  assert.deepEqual(problemasDeCapitulos(bien + cap(2, "otra vez"), 3, lim, ayudas),
    ['el capítulo 2 está repetido (2 <section id="cap-2">)']);
}
{
  const nombres = ["Gestor de contraseñas de Google", "Google Authenticator", "Bitwarden", "2FAS"];
  const ok = new Set(["El", "Lee", "Clavero"]);
  assert.deepEqual(palabrasNoPermitidas("El CSV de Bitwarden y el Gestor de contraseñas de Google. Lee 2FAS.", nombres, new Set([...ok, "CSV"])), []);
  assert.deepEqual(palabrasNoPermitidas("Lee LastPass y 1Password, no Google ni Gestor.", nombres, ok), ["LastPass", "1Password", "Google", "Gestor"]);
  assert.deepEqual(palabrasNoPermitidas("2FA y 12 entradas", nombres, ok), ["2FA"]);
}
assert.deepEqual(nombresEn("Exporta desde Bitwarden o desde el Gestor de contraseñas de Google", ["bitwarden", "google", "aegis"]), ["bitwarden", "google"]);
assert.deepEqual(nombresEn("nada", ["bitwarden"]), []);
assert.deepEqual(formasQueNoEstanEn("Bitwarden y bitwarden y 2FAS y 2fas", ["bitwarden", "2fas"], 'x = "Bitwarden, 2FAS"'), ["bitwarden", "2fas"]);
assert.deepEqual(formasQueNoEstanEn("Google Authenticator", ["google"], '"Google Authenticator"'), []);
assert.deepEqual(formasQueNoEstanEn("aegis y Aegis", ["aegis"], '"importado-aegis" "de Aegis" AEGIS_X'), ["aegis"]);
const S = "https://egt17baa.github.io/Seguridad", R = "https://github.com/Egt17baa/Seguridad";
assert.ok(enlaceDelManualPermitido("#cap-1", S, R));
assert.ok(enlaceDelManualPermitido(`${S}/privacidad.html`, S, R));
assert.ok(enlaceDelManualPermitido(R, S, R) && enlaceDelManualPermitido(`${R}/releases/latest`, S, R));
assert.ok(!enlaceDelManualPermitido(`${R}X`, S, R));
assert.ok(!enlaceDelManualPermitido("manual.css", S, R) && !enlaceDelManualPermitido("file:///home/x", S, R));
assert.ok(!enlaceDelManualPermitido("https://example.com", S, R));
assert.deepEqual([...ids('<a id="a"><p id="b-1">')], ["a", "b-1"]);
const modulo = await import("./check-textos.mjs"); // importar no corre ni sale
assert.ok(Array.isArray(modulo.COMPROBACIONES) && modulo.COMPROBACIONES.length >= 8);
assert.equal(problemas(modulo.FRASE_O3).length, 0);
for (const l of [modulo.LINEA_R1, modulo.LINEA_R3, modulo.LINEA_R4, modulo.LINEA_MARCAS_APPS, modulo.fraseR6("2.1.2"), modulo.ROTULO]) assert.equal(problemas(l).length, 0);
assert.ok(modulo.COMPROBACIONES.length >= 14);
assert.ok(modulo.COMPROBACIONES.some((c) => c.name === "comprobarCapitulos"));
assert.equal(modulo.LIMITES_O4.capitulo, 15);
for (const f of modulo.LIMITES_O4.frases) assert.equal(problemas(f).length, 0);
assert.deepEqual(modulo.limitesQueNoEstanEn(modulo.LIMITES_O4.frases.join(" ").toUpperCase()), []);
assert.deepEqual(modulo.limitesQueNoEstanEn("Nada de esto."), modulo.LIMITES_O4.frases);
assert.deepEqual(modulo.limitesQueNoEstanEn(textoPlano(readFileSync("docs/index.html", "utf8"))), []);
console.log("check-textos.test: todo bien");

{
  const { problemasDeSumas } = await import("./lib/manual.mjs");
  const a = "a".repeat(64), b = "b".repeat(64);
  const f = { "x.html": a, "x.css": b };
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n`, f), []);
  assert.deepEqual(problemasDeSumas(`${b}  x.html\n${b}  x.css\n`, f),
    ["x.html cambió desde que se hizo el PDF: vuelve a ejecutar node scripts/manual-pdf.mjs"]);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n`, f), ["falta x.css"]);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n${a}  otra\n`, f), ["otra no es una fuente del manual"]);
  assert.equal(problemasDeSumas("basura\n", f)[0], "línea que no es de sha256sum: «basura»");
}

{
  const { tamañoEscrito } = await import("./lib/manual.mjs");
  assert.equal(tamañoEscrito(1389599), "1,4 MB");
  assert.equal(tamañoEscrito(1349999), "1,3 MB");
  assert.equal(tamañoEscrito(1350000), "1,4 MB");
  assert.equal(tamañoEscrito(1450000), "1,5 MB");
  assert.equal(tamañoEscrito(12000000), "12,0 MB");
}
