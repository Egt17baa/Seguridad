// Comprueba el PDF del manual: node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf (sale con 1 si algo falla).
// Necesita pdftotext, pdffonts y pdfinfo (poppler-utils). No hace falta Chromium: mira los bytes ya hechos.
import { readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
import { versionDeLaApp } from "./lib/main.mjs";
import { CADENAS, problemasDeBytes, uriPermitida } from "./lib/pdf.mjs";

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
// Los bytes: fuera de los flujos Flate y cada flujo descomprimido, con lo que sigue al final de zlib (lib/pdf.mjs).
fallos.push(...problemasDeBytes(bytes));
// Las cadenas, también en el texto extraído (un texto puede salir de glifos que no están tal cual en los bytes).
for (const c of CADENAS) if (texto.includes(c)) fallos.push(`el texto contiene «${c}»`);
// Los enlaces, también como los ve poppler (pdfinfo -url): cada URL que lista pasa la misma lista.
let urls = [];
try {
  // La URL empieza en la columna de «URL» de la cabecera (el tipo puede llevar espacios).
  const [cabecera = "", ...filas] = poppler("pdfinfo", ["-url"]).split("\n");
  const col = cabecera.indexOf("URL");
  if (col < 0) fallos.push("pdfinfo -url no da la cabecera esperada");
  else urls = filas.filter((l) => l.trim() !== "").map((l) => l.slice(col).trim());
} catch {
  fallos.push("pdfinfo -url no puede leer el PDF (¿está dañado o falta poppler-utils?)");
}
for (const u of urls) if (!uriPermitida(u)) fallos.push(`pdfinfo -url lista un enlace no permitido: ${u}`);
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
