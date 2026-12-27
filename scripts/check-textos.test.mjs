// Pruebas de las comprobaciones de textos: node scripts/check-textos.test.mjs
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";
import { problemas, textoDeHtml } from "./lib/palabras.mjs";
import { literalesDeLista, versionDescargable, versionDeLaApp, nombresDeOtrasApps, afirmacionesAbsolutas } from "./lib/main.mjs";

assert.equal(problemas("es 100% seguro").length, 2);
assert.equal(problemas("no garantiza que el enlace sea seguro").length, 0);
assert.equal(problemas("Clavero no ha pasado una auditoría de seguridad independiente.").length, 0);
assert.equal(problemas("una revisión independiente").length, 1);
assert.equal(problemas("auditada").length, 1);
assert.equal(problemas("Cloudflare").length, 1);
assert.equal(problemas("limpia").length, 1);
assert.equal(problemas("Limpiar foto").length, 0);
assert.equal(problemas("una revisión externa").length, 1);
assert.equal(problemas("revisiones externas").length, 1);
assert.equal(problemas("un auditor externo").length, 1);
assert.equal(problemas("informes externos").length, 1);
assert.equal(problemas("se conecta externamente").length, 0);
assert.equal(problemas("auditado").length, 1);
assert.equal(problemas("auditados").length, 1);
assert.equal(problemas("Auditadas").length, 1);
assert.equal(problemas("garantiza todo").length, 1);
assert.equal(problemas("no se garantiza").length, 0);
assert.equal(problemas("lim­pia").length, 1);
assert.equal(textoDeHtml("<p>a <b>b</b> &laquo;c&raquo;</p>").trim().replace(/\s+/g, " "), "a b «c»");
assert.match(versionDeLaApp(), /^\d+\.\d+\.\d+$/);
// Solo la 2.1.3 salió sin APK: cualquier otra versión de main es la que la web tiene que enlazar.
assert.equal(versionDescargable("2.1.3"), "2.1.2");
for (const v of ["2.1.2", "2.1.4", "3.0.0"]) assert.equal(versionDescargable(v), v);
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

{
  const { problemasDeSumas } = await import("./lib/manual.mjs");
  const a = "a".repeat(64), b = "b".repeat(64);
  const f = { "x.html": a, "x.css": b };
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n`, f), []);
  assert.deepEqual(problemasDeSumas(`${b}  x.html\n${b}  x.css\n`, f),
    ["x.html cambió desde que se hizo el PDF: vuelve a ejecutar node scripts/manual-pdf.mjs"]);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n`, f), ["falta x.css"]);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n${a}  otra\n`, f), ["otra no es una fuente del manual ni su PDF"]);
  const c = "c".repeat(64);
  const conPdf = { ...f, "m.pdf": c };
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n${c}  m.pdf\n`, conPdf), []);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n`, conPdf), ["falta m.pdf"]);
  assert.deepEqual(problemasDeSumas(`${a}  x.html\n${b}  x.css\n${a}  m.pdf\n`, conPdf),
    ["m.pdf no es el que escribió node scripts/manual-pdf.mjs: vuelve a ejecutarlo"]);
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

{
  // El orden de publicación (D1): un solo fallo, con su mensaje, si a la política de main le falta algo de «Esta web».
  const { problemasDelOrden, POLITICA_DE_LA_WEB, ORDEN, COMPROBACIONES, LICENCIA, CSP } = await import("./check-textos.mjs");
  const completa = `<h2>Esta web</h2><p>La publica GitHub   Pages. Ve tu dirección IP.
No usa cookies. Pero no tenemos acceso a esos registros.</p>`;
  assert.deepEqual(problemasDelOrden(completa), []);
  const sin = problemasDelOrden("<p>Política de la app.</p>");
  assert.equal(sin.length, 1);
  assert.ok(sin[0].startsWith("main aún no tiene «Esta web»: primero el PR de main, paso (a)."));
  for (const c of POLITICA_DE_LA_WEB) assert.ok(sin[0].includes(`«${c}»`));
  assert.equal(problemasDelOrden(completa.replace("No usa cookies", "Usa cookies")).length, 1);
  assert.equal(COMPROBACIONES[COMPROBACIONES.length - 1], ORDEN);
  assert.equal(LICENCIA, "https://github.com/Egt17baa/Seguridad/blob/main/LICENSE");
  assert.ok(!CSP.includes("data:"));
}

{
  // check-pdf: nombres con escapes #xx (D9) y /URI literales con \) o en hexadecimal (CR-9).
  const { sinEscapesDeNombres, cadenaLiteral, urisDe } = await import("./lib/pdf.mjs");
  assert.equal(sinEscapesDeNombres("<< /S /J#61vaScript /JS#20x >>"), "<< /S /JavaScript /JS x >>");
  assert.equal(sinEscapesDeNombres("(texto #61 suelto)"), "(texto #61 suelto)");
  assert.deepEqual(cadenaLiteral("(a\\)b(c)d\\\\e\\101)", 0), { valor: "a)b(c)d\\eA", fin: 17 });
  assert.equal(cadenaLiteral("(sin cerrar", 0), null);
  assert.deepEqual(urisDe("<< /S /URI /URI (https://github.com/Egt17baa/Seguridad) >>"), ["https://github.com/Egt17baa/Seguridad"]);
  assert.deepEqual(urisDe("/URI (https://github.com/Egt17baa/Seguridad\\) evil)"), ["https://github.com/Egt17baa/Seguridad) evil"]);
  assert.deepEqual(urisDe("/URI <68747470733a2f2f6576696c2e6578616d706c65>"), ["https://evil.example"]);
  assert.deepEqual(urisDe("/U#52I (https://evil.example)"), ["https://evil.example"]);
  assert.deepEqual(urisDe("/URI 12 0 R"), [null]);
  assert.deepEqual(urisDe("/URIs (x) /S /URI>>"), []);
}

{
  // check-pdf, ronda 2 del director: lo que sigue al final de zlib dentro de un flujo, los filtros, /Encrypt y /ObjStm.
  const { deflateSync } = await import("node:zlib");
  const { partirFlujos, filtrosNoPermitidos, problemasDeBytes } = await import("./lib/pdf.mjs");
  const pdf = (...partes) => Buffer.concat(partes.map((p) => (typeof p === "string" ? Buffer.from(p, "latin1") : p)));
  const flujo = (resto) => pdf("%PDF-1.7\n1 0 obj << /Length 99 /Filter /FlateDecode >>\nstream\n", deflateSync(Buffer.from("BT (hola) Tj ET")),
    resto, "\nendstream\nendobj\n%%EOF\n");
  // Sin nada detrás del flujo zlib: el flujo se descomprime y no hay fallos.
  assert.deepEqual(partirFlujos(flujo("")).inflados, ["BT (hola) Tj ET"]);
  assert.deepEqual(problemasDeBytes(flujo("")), []);
  // Con bytes entre el final de zlib y «endstream»: inflateSync los tira, pero se quedan en los bytes crudos.
  const malo = flujo("<< /S /JavaScript /URI (https://evil.example) >> C:\\x");
  assert.ok(partirFlujos(malo).sinFlate.includes("/JavaScript /URI (https://evil.example)"));
  const p = problemasDeBytes(malo);
  assert.ok(p.includes("los bytes contienen el nombre /JavaScript"), p.join(" | "));
  assert.ok(p.includes("enlace del PDF no permitido: https://evil.example"), p.join(" | "));
  assert.ok(p.includes("los bytes contienen «C:\\»"), p.join(" | "));
  // Filtros: solo Flate y DCT, como nombre o en lista, con los escapes #xx deshechos.
  assert.deepEqual(filtrosNoPermitidos("<< /Filter /FlateDecode >> << /Filter/DCTDecode >> << /Filter [ /FlateDecode /DCTDecode ] >>"), []);
  assert.deepEqual(filtrosNoPermitidos("<< /Filter /LZWDecode >>"), ["filtro de flujo no permitido: /LZWDecode"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filter [/FlateDecode /ASCIIHexDecode] >>"), ["filtro de flujo no permitido: /ASCIIHexDecode"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filter /ASCII#48exDecode >>"), ["filtro de flujo no permitido: /ASCIIHexDecode"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filt#65r [/Fl#61teDecode /JBIG2Decode] >>"), ["filtro de flujo no permitido: /JBIG2Decode"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filter 7 0 R >>"), ["un /Filter del PDF no es un nombre ni una lista de nombres"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filter [/FlateDecode 7 0 R] >>"), ["un /Filter del PDF no es un nombre ni una lista de nombres"]);
  assert.deepEqual(filtrosNoPermitidos("<< /Filters /X >>"), []);
  assert.ok(problemasDeBytes(pdf("%PDF-1.7\n<< /Filter /LZWDecode /Length 3 >>\nstream\nabc\nendstream\n")).includes("filtro de flujo no permitido: /LZWDecode"));
  // /Encrypt y /ObjStm, también con escapes.
  assert.ok(problemasDeBytes(pdf("%PDF-1.7\ntrailer << /Encrypt 5 0 R >>\n")).includes("los bytes contienen el nombre /Encrypt"));
  assert.ok(problemasDeBytes(pdf("%PDF-1.7\ntrailer << /Encr#79pt 5 0 R >>\n")).includes("los bytes contienen el nombre /Encrypt"));
  const objstm = "hay flujos de objetos (/ObjStm): mira el PDF a mano, esta comprobación no ve dentro de ellos";
  assert.ok(problemasDeBytes(pdf("%PDF-1.7\n<< /Type /ObjStm >>\n")).includes(objstm));
  assert.ok(problemasDeBytes(pdf("%PDF-1.7\n<< /Type /Obj#53tm >>\n")).includes(objstm));
  assert.ok(!problemasDeBytes(pdf("%PDF-1.7\n<< /Type /ObjStmX >>\n")).includes(objstm));
}

import { problemasDeMetadatos, textoDeVtt } from "./lib/medios.mjs";
{
  const png = (extra) => Buffer.concat([Buffer.from("89504e470d0a1a0a", "hex"), extra]);
  const trozo = (tipo, datos) => {
    const d = Buffer.from(datos);
    const l = Buffer.alloc(4);
    l.writeUInt32BE(d.length);
    return Buffer.concat([l, Buffer.from(tipo), d, Buffer.alloc(4)]);
  };
  assert.deepEqual(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("IEND", "")])), "png"), []);
  assert.equal(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("tEXt", "Author\0x"), trozo("IEND", "")])), "png").length, 1);
  assert.equal(problemasDeMetadatos(png(trozo("eXIf", "x")), "png").length, 1);
  // MP4: cajas de primer nivel; lo que lleva mdat (el vídeo comprimido) no cuenta, porque sus bytes dan rutas y
  // correos por azar.
  const caja = (tipo, datos) => {
    const d = Buffer.from(datos, "latin1");
    const l = Buffer.alloc(4);
    l.writeUInt32BE(d.length + 8);
    return Buffer.concat([l, Buffer.from(tipo), d]);
  };
  const ftyp = caja("ftyp", "isom\0\0\0\0isom");
  assert.deepEqual(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "udta Lavf61"), caja("mdat", "C:\\x a@b.com /home/x")]), "mp4"), []);
  assert.equal(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "/home/alguien/x.mp4")]), "mp4").length, 1);
  assert.equal(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "C:\\Users\\x")]), "mp4").length, 1);
  assert.equal(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "x a@b.com x")]), "mp4").length, 1);
  assert.equal(problemasDeMetadatos(Buffer.from("no es un mp4"), "mp4").length, 1);
  assert.equal(textoDeVtt("WEBVTT\n\n00:00.800 --> 00:04.000\nUno.\n\n00:04.000 --> 00:06.000\nDos <b>x</b>.\n").trim(), "Uno. Dos x.");
}
import { enlacesDeDescarga } from "./check-textos.mjs";
assert.deepEqual(enlacesDeDescarga("2.1.2"), {
  apk: "https://github.com/Egt17baa/Seguridad/releases/download/v2.1.2/Clavero-v2.1.2.apk",
  suma: "https://github.com/Egt17baa/Seguridad/releases/download/v2.1.2/Clavero-v2.1.2.apk.sha256",
  todas: "https://github.com/Egt17baa/Seguridad/releases",
});
import { CSP, quitarLineasDeMarcas, LINEA_MARCAS_INSTALAR, LINEA_R3, PASOS_INSTALAR } from "./check-textos.mjs";
assert.ok(CSP.includes("media-src 'self'") && !/media-src[^;]*(?:blob:|data:|https?:)/.test(CSP));
assert.ok(!quitarLineasDeMarcas(`a ${LINEA_R3} b ${LINEA_MARCAS_INSTALAR} c`).toLowerCase().includes("google"));
assert.ok(quitarLineasDeMarcas("toca Google Play Protect").toLowerCase().includes("google"));
assert.equal(PASOS_INSTALAR.length, 5);
assert.ok(PASOS_INSTALAR[4].includes("quita «Permitir de esta fuente»") && !PASOS_INSTALAR.join(" ").includes("Google"));

// Revisión final (proceso/instalar/): I-2, M-1, M-3, M-4, M-8 y M-9.
import { problemasDelVtt, problemasDeDescargaDirecta, problemaDelTamañoDelVideo, FRASE_SUMA_FIRMA as FSF } from "./check-textos.mjs";
{
  // I-2: en un PNG, lo comprimido (IDAT) no cuenta; en un MP4, solo tramos legibles de 6 o más caracteres.
  const png = (extra) => Buffer.concat([Buffer.from("89504e470d0a1a0a", "hex"), extra]);
  const trozo = (tipo, datos) => {
    const d = Buffer.from(datos, "latin1");
    const l = Buffer.alloc(4);
    l.writeUInt32BE(d.length);
    return Buffer.concat([l, Buffer.from(tipo), d, Buffer.alloc(4)]);
  };
  assert.deepEqual(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("IDAT", "\x01C:\\x a@b.com /home/x"), trozo("IEND", "")])), "png"), []);
  assert.equal(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("prVt", "/home/alguien"), trozo("IEND", "")])), "png").length, 1);
  const caja = (tipo, datos) => {
    const d = Buffer.from(datos, "latin1");
    const l = Buffer.alloc(4);
    l.writeUInt32BE(d.length + 8);
    return Buffer.concat([l, Buffer.from(tipo), d]);
  };
  const ftyp = caja("ftyp", "isom\0\0\0\0isom");
  assert.deepEqual(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "\x01\x02C:\\\x03\x04q@r.s\x05")]), "mp4"), []);
  assert.equal(problemasDeMetadatos(Buffer.concat([ftyp, caja("moov", "\x01C:\\Users\\x\x02")]), "mp4").length, 1);
  // M-9: bloques NOTE de varias líneas, STYLE y entidades.
  assert.equal(textoDeVtt("WEBVTT\n\nNOTE una\nnota larga\n\nSTYLE\n::cue { color: red }\n\n00:01.000 --> 00:02.000\nA &amp; B\n").trim(), "A & B");
  // M-3: los subtítulos pasan las mismas reglas que el texto de la web.
  const vtt = (t) => `WEBVTT\n\n00:01.000 --> 00:02.000\n${t}\n`;
  assert.deepEqual(problemasDelVtt(vtt("Si sale Play Protect, toca Analizar app. En un Honor, por ejemplo.")), []);
  assert.equal(problemasDelVtt(vtt("Toca Google Play Protect.")).length, 1);
  assert.equal(problemasDelVtt(vtt("Es independiente.")).length, 1);
  assert.ok(problemasDelVtt(vtt("Tus datos, solo en tu móvil.")).length >= 1);
  assert.equal(problemasDelVtt("sin cabecera").length, 1);
}
// M-4: el label de un <track> también se lee.
assert.ok(atributosLegibles('<track label="Google">').includes("Google"));
{
  // M-8: ningún otro enlace de descarga ni releases/latest en toda la página.
  const R = "https://github.com/Egt17baa/Seguridad";
  const dl = (extra) => `<main><section id="descargar"><a class="btn primary" href="${R}/releases/download/v2.1.2/Clavero-v2.1.2.apk">A</a>` +
    `<a href="${R}/releases/download/v2.1.2/Clavero-v2.1.2.apk.sha256">S</a><a href="${R}/releases">T</a><p>${FSF}</p>${extra}</section>` +
    `<section id="otra"></section></main>`;
  assert.deepEqual(problemasDeDescargaDirecta(dl(""), "2.1.2"), []);
  assert.equal(problemasDeDescargaDirecta(dl(`<a href="${R}/releases/download/v2.1.1/Clavero-v2.1.1.apk">x</a>`), "2.1.2").length, 1);
  assert.equal(problemasDeDescargaDirecta(dl(`<a href="${R}/releases/download/V2.1.2/Clavero-V2.1.2.apk">x</a>`), "2.1.2").length, 1);
  assert.equal(problemasDeDescargaDirecta(dl("").replace('<section id="otra"></section>', `<section id="otra"><a href="${R}/releases/latest">x</a></section>`), "2.1.2").length, 1);
}
// M-1: el tamaño del vídeo que dice la web, con el redondeo de «PDF, 1,4 MB».
assert.equal(problemaDelTamañoDelVideo('<a href="assets/instalar.mp4">Ver el vídeo (MP4, 2,5 MB)</a>', 2474421), null);
assert.match(problemaDelTamañoDelVideo('<a href="assets/instalar.mp4">Ver el vídeo (MP4, 2,4 MB)</a>', 2474421), /2,5 MB/);
assert.match(problemaDelTamañoDelVideo('<p>nada</p>', 2474421), /no dice/);

console.log("check-textos.test: todo bien");
