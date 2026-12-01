// Comprobaciones de textos de la web: node scripts/check-textos.mjs (sale con 1 si algo falla).
import { readFileSync, realpathSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { deMain, versionDeLaApp, nombresDeOtrasApps, afirmacionesAbsolutas } from "./lib/main.mjs";
import { normalizar, problemas } from "./lib/palabras.mjs";
import { textoPlano, atributosLegibles, seccion, sinSecciones, versionesEn, urlsAbsolutas, enlaces, capitulosCitados } from "./lib/web.mjs";

// La política de la web es la de main, byte a byte.
function comprobarPolitica() {
  const ruta = "docs/privacidad.html";
  let mia;
  try {
    mia = readFileSync(ruta);
  } catch (e) {
    if (e.code === "ENOENT") return [`${ruta} falta (la copia de la política tiene que estar en esta rama)`];
    return [`${ruta} no se puede leer (${e.code ?? e.message})`];
  }
  const suya = Buffer.from(deMain(ruta), "utf8");
  return mia.equals(suya) ? [] : [`${ruta} no es idéntico al de origin/main`];
}

// ---- La web (tarea 3) ----
const WEB = "docs/index.html";
const CSS = "docs/assets/web.css";
export const CSP =
  "default-src 'none'; img-src 'self' data:; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'";
export const FRASE_O3 =
  "Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.";
export const LINEA_R1 =
  "Hecha por Egt17baa (seudónimo), particular residente en España, sin ánimo de lucro. Contacto y privacidad: política de privacidad.";
export const LINEA_R3 =
  "Android es una marca de Google LLC. GitHub es una marca de GitHub, Inc. Clavero no tiene relación con ellas.";
export const LINEA_R4 = "Textos, ilustraciones y código de esta web y del manual: Apache-2.0, como la app.";
const REPO = "https://github.com/Egt17baa/Seguridad";
const SITIO = "https://egt17baa.github.io/Seguridad";
export const INFORMES = [
  `${REPO}/blob/main/docs/auditorias/2026-11-21-auditoria-2.0.md`,
  `${REPO}/blob/main/docs/auditorias/2026-11-17-ataque-2.0.md`,
  `${REPO}/blob/main/docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md`,
];

function leer(ruta) {
  try {
    return readFileSync(ruta, "utf8");
  } catch (e) {
    return null;
  }
}

// Texto que lee o comparte quien visita: el visible más title, description, Open Graph, alt y aria-label.
function textoDeLaWeb(h) {
  return `${textoPlano(h)} \n ${atributosLegibles(h)}`;
}

function comprobarPalabrasWeb() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const texto = textoDeLaWeb(h);
  const fuera = problemas(texto).map((p) => `palabra prohibida ${p}`);
  const t = normalizar(texto);
  for (const a of afirmacionesAbsolutas()) if (t.includes(normalizar(a))) fuera.push(`afirmación absoluta «${a}»`);
  const n = t.split("independiente").length - 1;
  if (n !== 1) fuera.push(`«independiente» sale ${n} veces (solo una, en la frase de O-3)`);
  return fuera;
}

function comprobarNombresWeb() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const t = normalizar(textoDeLaWeb(h)).replace(normalizar(LINEA_R3), " ");
  return nombresDeOtrasApps().filter((n) => t.includes(n)).map((n) => `nombre de otra app «${n}» fuera de la línea de marcas`);
}

function comprobarNadaDeFuera() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const css = leer(CSS) ?? "";
  const fuera = [];
  if (/<script/i.test(h)) fuera.push("hay un <script>");
  for (const m of h.matchAll(/<(?:img|link|source|iframe|object|embed|video|audio)\b[^>]*>/gi)) {
    const etiqueta = m[0];
    if (/^<link\b/i.test(etiqueta) && !/\brel="(?:stylesheet|icon|apple-touch-icon|preload|manifest)"/i.test(etiqueta)) continue;
    for (const e of enlaces(etiqueta)) if (/^(?:https?:)?\/\//i.test(e)) fuera.push(`recurso de fuera: ${e}`);
  }
  if (/@import|url\(\s*["']?(?:https?:)?\/\//i.test(css)) fuera.push(`${CSS} carga algo de fuera`);
  for (const u of [...urlsAbsolutas(h), ...urlsAbsolutas(css)]) {
    if (!(u.startsWith(REPO) || u.startsWith(SITIO))) fuera.push(`URL absoluta no permitida: ${u}`);
  }
  const csp = [...h.matchAll(/<meta http-equiv="Content-Security-Policy" content="([^"]*)">/g)].map((m) => m[1]);
  if (csp.length !== 1 || csp[0] !== CSP) fuera.push("la CSP no es exactamente la del diseño (un solo <meta>)");
  if (!h.includes('<meta name="referrer" content="no-referrer">')) fuera.push("falta <meta name=\"referrer\" content=\"no-referrer\">");
  return fuera;
}

function comprobarLoQuePideElAbogado() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const t = textoPlano(h);
  const fuera = [];
  const debe = [
    "sin nube propia", FRASE_O3, "salvo mientras eliges un archivo o escaneas un QR para ella",
    "Android no deja hacer capturas ni grabaciones de la pantalla de la app",
    "Ilustración: la app real puede verse distinta.", LINEA_R1, LINEA_R3, LINEA_R4,
  ];
  for (const d of debe) if (!t.includes(d)) fuera.push(`falta «${d}»`);
  const bajo = h.toLowerCase();
  for (const no of ["auditoria-externa", "google play", "accesible", "wcag"]) if (bajo.includes(no)) fuera.push(`sobra «${no}»`);
  return fuera;
}

function comprobarInformesEnlazados() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const informes = enlaces(h).filter((e) => /auditoria|ataque|informe/i.test(e));
  const fuera = informes.filter((e) => !INFORMES.includes(e)).map((e) => `enlace a un informe no permitido: ${e}`);
  for (const i of INFORMES) if (!informes.includes(i)) fuera.push(`falta el enlace a ${i}`);
  return fuera;
}

function comprobarVersionWeb() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const v = versionDeLaApp();
  const fuera = [];
  const descarga = seccion(h, "descargar");
  if (descarga === null || !textoPlano(descarga).includes(`Clavero ${v}`)) fuera.push(`«Clavero ${v}» no sale en la sección de descarga`);
  // Los enlaces a los informes llevan en su nombre la versión que revisaron: no cuentan.
  const propios = (x) => enlaces(x).filter((e) => !INFORMES.includes(e)).join(" ");
  const todo = `${textoDeLaWeb(h)} ${propios(h)}`;
  for (const x of versionesEn(todo)) if (x !== v) fuera.push(`versión ${x} distinta de la de la app (${v})`);
  const resto = sinSecciones(h, ["descargar", "manual"]);
  for (const x of versionesEn(`${textoDeLaWeb(resto)} ${propios(resto)}`)) {
    fuera.push(`la versión ${x} sale fuera de «Descargar» y «Manual»`);
  }
  return fuera;
}

// Cada «Manual, capítulo N» de la web tiene su <section id="cap-N"> en el manual (cuando el manual ya existe).
function comprobarCapitulosCitados() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const manual = leer("fuentes/manual/manual.html");
  if (manual === null) return [];
  return capitulosCitados(h)
    .filter(({ n }) => !new RegExp(`<section\\b[^>]*\\bid="cap-${n}"`).test(manual))
    .map(({ n, titulo }) => `«${titulo}» cita «Manual, capítulo ${n}», pero el manual no tiene <section id="cap-${n}">`);
}

// Las tareas siguientes añaden aquí sus funciones; cada una devuelve la lista de fallos.
export const COMPROBACIONES = [
  comprobarPolitica, comprobarPalabrasWeb, comprobarNombresWeb, comprobarNadaDeFuera,
  comprobarLoQuePideElAbogado, comprobarInformesEnlazados, comprobarVersionWeb, comprobarCapitulosCitados,
];

// Solo al ejecutarlo directamente: importarlo no corre nada ni sale.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  let fallos = 0;
  for (const c of COMPROBACIONES) {
    for (const f of c()) {
      console.error(`${c.name}: ${f}`);
      fallos++;
    }
  }
  if (fallos > 0) {
    console.error(`${fallos} fallo(s)`);
    process.exit(1);
  }
  console.log("check-textos: todo bien");
}
