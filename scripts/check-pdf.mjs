// Comprueba el PDF del manual: node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf (sale con 1 si algo falla).
// Necesita pdftotext, pdffonts y pdfinfo (poppler-utils). No hace falta Chromium: mira los bytes ya hechos.
import { readFileSync } from "node:fs";
import { inflateSync } from "node:zlib";
import { execFileSync } from "node:child_process";
import { versionDeLaApp } from "./lib/main.mjs";
import { sinEscapesDeNombres, urisDe } from "./lib/pdf.mjs";

const ruta = process.argv[2];
if (!ruta) {
  console.error("uso: node scripts/check-pdf.mjs <pdf>");
  process.exit(2);
}

const poppler = (orden, args) => execFileSync(orden, [...args, ruta, ...(orden === "pdftotext" ? ["-"] : [])], { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
const norm = (s) => s.replace(/\s+/g, " ").trim();
const fallos = [];

const bytes = readFileSync(ruta);
if (bytes.subarray(0, 5).toString("latin1") !== "%PDF-") fallos.push("no empieza por %PDF-");

// Nada del ordenador de quien lo hizo ni nada que se ejecute (O-5, O-5.3). Se mira en los bytes y en el texto extraído.
let texto, info, fuentes;
try {
  texto = poppler("pdftotext", ["-layout"]);
  info = poppler("pdfinfo", []);
  fuentes = poppler("pdffonts", []).split("\n").slice(2).filter((l) => l.trim() !== "");
} catch {
  texto = info = "";
  fuentes = [];
  fallos.push("poppler no puede leer el PDF (¿está dañado o falta poppler-utils?)");
}
// Cadenas que no pueden salir tal cual, y nombres de PDF que no pueden salir como nombre entero (así «/JSON» no es «/JS»).
const cadenas = ["file://", "/home/", "/Users/", "C:\\", "127.0.0.1", "localhost"];
const nombres = [
  "JavaScript", "JS", "AcroForm", "EmbeddedFile", "Launch", "OpenAction", "AA", "GoToR", "GoToE", "RichMedia",
  "SubmitForm", "ImportData", "XFA",
];
// Los bytes fuera de los flujos Flate y, además, cada flujo Flate descomprimido (un flujo con Flate puede esconder lo que
// el texto crudo no enseña). Los bytes comprimidos de un flujo que sí se descomprime no se miran tal cual: son datos
// binarios donde «C:\» o «/JS» pueden salir por azar (pasó al regenerar el PDF en la revisión final). Un flujo que no se
// descomprime (otro filtro, como una imagen JPEG) se queda en los bytes crudos, por el lado seguro.
const crudo = bytes.toString("latin1");
const inflados = [];
let sinFlate = "";
let desde0 = 0;
for (const m of crudo.matchAll(/stream\r?\n/g)) {
  const ini = m.index + m[0].length;
  if (ini < desde0) continue;
  const fin = bytes.indexOf("endstream", ini);
  if (fin < 0) continue;
  try {
    inflados.push(inflateSync(bytes.subarray(ini, fin)).toString("latin1"));
    sinFlate += `${crudo.slice(desde0, ini)} `;
    desde0 = fin;
  } catch { /* no es un flujo Flate: se queda en los bytes crudos */ }
}
sinFlate += crudo.slice(desde0);
const trozos = [sinFlate, ...inflados];
for (const c of cadenas) {
  if (trozos.some((t) => t.includes(c))) fallos.push(`los bytes contienen «${c}»`);
  else if (texto.includes(c)) fallos.push(`el texto contiene «${c}»`);
}
// Los nombres, también con sus escapes #xx deshechos («/J#61vaScript» es «/JavaScript», D9).
const conNombres = trozos.map(sinEscapesDeNombres);
for (const n of nombres) {
  if (conNombres.some((t) => new RegExp(`/${n}(?![A-Za-z0-9])`).test(t))) fallos.push(`los bytes contienen el nombre /${n}`);
}
if (crudo.includes("/ObjStm")) fallos.push("hay flujos de objetos (/ObjStm): mira el PDF a mano, esta comprobación no ve dentro de ellos");
// Todo enlace del PDF va al sitio o al repositorio: cadenas literales (con \) y demás escapes) y hexadecimales (CR-9).
for (const t of trozos) {
  for (const u of urisDe(t)) {
    if (u === null) fallos.push("un /URI del PDF no lleva su destino como cadena: no se puede comprobar");
    else if (!/^https:\/\/(?:egt17baa\.github\.io\/Seguridad|github\.com\/Egt17baa\/Seguridad)(?:[/#?]|$)/.test(u)) fallos.push(`enlace del PDF no permitido: ${u}`);
  }
}
// El título y los demás datos del documento tampoco llevan rutas ni hosts locales.
if (/\bfile:|\/home\/|\/Users\/|127\.0\.0\.1|localhost/.test(info)) fallos.push("pdfinfo muestra una ruta o un host local");
if (!/^Form:\s+none$/m.test(info)) fallos.push("el PDF tiene formularios");
if (!/^JavaScript:\s+no$/m.test(info)) fallos.push("el PDF tiene JavaScript");

// Solo DejaVu incrustada (el manual no sube ninguna otra fuente).
if (fuentes.length === 0) fallos.push("pdffonts no lista ninguna fuente");
for (const l of fuentes) {
  const nombre = l.trim().split(/\s+/)[0].replace(/^[A-Z]{6}\+/, "");
  if (!nombre.startsWith("DejaVu")) fallos.push(`fuente que no es DejaVu: ${l.trim()}`);
  if (l.trim().split(/\s+/).slice(-5)[0] !== "yes") fallos.push(`fuente sin incrustar: ${l.trim()}`);
}

// Portada y capítulos.
const v = versionDeLaApp();
const paginas = texto.split("\f");
if (!norm(paginas[0] ?? "").includes(`Manual de Clavero ${v}`)) fallos.push(`la primera página no dice «Manual de Clavero ${v}»`);
if (!norm(paginas[0] ?? "").includes("Egt17baa")) fallos.push("la portada no dice quién lo hizo (Egt17baa)");
if (!new RegExp(`^Title:\\s+Clavero: manual de la ${v.replace(/\./g, "\\.")}$`, "m").test(info)) fallos.push(`el título del PDF no es «Clavero: manual de la ${v}»`);

// Los títulos salen del manual: «<span class="num">N</span> Título».
const html = readFileSync("fuentes/manual/manual.html", "utf8");
const titulos = [...html.matchAll(/<h2 id="t-cap-(\d+)"><span class="num">\d+<\/span>\s*([^<]+)<\/h2>/g)].map((m) => [Number(m[1]), norm(m[2])]);
if (titulos.length !== 16) fallos.push(`el manual tiene ${titulos.length} títulos de capítulo, no 16`);
let desde = 2; // las páginas 1 (portada) y 2 (índice) no cuentan
for (const [n, t] of titulos) {
  const i = paginas.findIndex((p, k) => k >= desde && norm(p).startsWith(`${n} ${t} `));
  if (i < 0) fallos.push(`el capítulo ${n} «${t}» no abre una página (o está antes que el anterior)`);
  else desde = i + 1;
}
if (!norm(paginas[paginas.length - 2] ?? "").includes("Manual de Clavero")) fallos.push("la última página no es el colofón");

const m = info.match(/^Pages:\s+(\d+)/m);
if (fallos.length > 0) {
  for (const f of fallos) console.error(`check-pdf: ${f}`);
  console.error(`${fallos.length} fallo(s)`);
  process.exit(1);
}
console.log(`check-pdf: todo bien (${m ? m[1] : "?"} páginas, ${bytes.length} bytes)`);
