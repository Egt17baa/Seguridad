// Hace el PDF del manual: node scripts/manual-pdf.mjs
// Escribe docs/manual/clavero-manual.pdf y docs/manual/fuente.sha256 (formato de sha256sum: las fuentes y el PDF).
// Necesita Playwright y Chromium instalados en tu ordenador (no se suben; ver README.md). No hay dependencias en el repositorio.
// El HTML se sirve desde un servidor local (nunca file://) y no se deja pasar ninguna petición que no sea de él.
import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { createRequire } from "node:module";
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { versionDeLaApp } from "./lib/main.mjs";

const DIR = "fuentes/manual";
const SALIDA = "docs/manual";
const FUENTES = [`${DIR}/manual.html`, `${DIR}/manual.css`];

async function cargarPlaywright() {
  try {
    return await import("playwright");
  } catch {
    return createRequire(import.meta.url)("playwright");
  }
}

// La versión del manual (portada y <title>) es la de la app: si no, no se hace el PDF.
const html = readFileSync(`${DIR}/manual.html`, "utf8");
const v = versionDeLaApp();
if (!html.includes(`<title>Clavero: manual de la ${v}</title>`) || !html.includes(`Manual de Clavero ${v}`)) {
  console.error(`manual-pdf: el manual no es el de la versión ${v} de la app`);
  process.exit(1);
}

const tipos = { "/manual.html": ["text/html; charset=utf-8", `${DIR}/manual.html`], "/manual.css": ["text/css; charset=utf-8", `${DIR}/manual.css`] };
const servidor = createServer((req, res) => {
  const t = tipos[req.url.split("?")[0]];
  if (!t) { res.writeHead(404).end(); return; }
  res.writeHead(200, { "content-type": t[0] }).end(readFileSync(t[1]));
});
await new Promise((ok) => servidor.listen(0, "127.0.0.1", ok));
const origen = `http://127.0.0.1:${servidor.address().port}`;

let pdf;
let navegador;
try {
  const { chromium } = await cargarPlaywright();
  navegador = await chromium.launch();
  const pagina = await navegador.newPage();
  const fuera = [];
  await pagina.route("**/*", (r) => {
    if (r.request().url().startsWith(`${origen}/`)) return r.continue();
    fuera.push(r.request().url());
    return r.abort();
  });
  await pagina.goto(`${origen}/manual.html`, { waitUntil: "load" });
  await pagina.evaluate(() => document.fonts.ready);
  await pagina.emulateMedia({ media: "print" });
  pdf = await pagina.pdf({ format: "A4", printBackground: true, tagged: true, outline: true, displayHeaderFooter: false, preferCSSPageSize: true });
  if (fuera.length > 0) throw new Error(`peticiones fuera del servidor local: ${fuera.join(" ")}`);
} finally {
  if (navegador) await navegador.close();
  servidor.close();
}

mkdirSync(SALIDA, { recursive: true });
writeFileSync(`${SALIDA}/clavero-manual.pdf`, pdf);
const suma = (r) => createHash("sha256").update(readFileSync(r)).digest("hex");
// Las fuentes y, en la última línea, el propio PDF (CR-10): check-textos comprueba las tres.
writeFileSync(`${SALIDA}/fuente.sha256`, [...FUENTES, `${SALIDA}/clavero-manual.pdf`].map((r) => `${suma(r)}  ${r}\n`).join(""));
console.log(`manual-pdf: ${SALIDA}/clavero-manual.pdf (${pdf.length} bytes) y fuente.sha256`);
