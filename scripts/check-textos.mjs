// Comprobaciones de textos de la web: node scripts/check-textos.mjs (sale con 1 si algo falla).
import { existsSync, readFileSync, realpathSync } from "node:fs";
import { createHash } from "node:crypto";
import { fileURLToPath } from "node:url";
import { bytesDeMain, deMain, versionDeLaApp, nombresDeOtrasApps, afirmacionesAbsolutas } from "./lib/main.mjs";
import { normalizar, problemas, textoDeHtml } from "./lib/palabras.mjs";
import { textoPlano, atributosLegibles, seccion, sinSecciones, versionesEn, urlsAbsolutas, enlaces, capitulosCitados } from "./lib/web.mjs";
import { problemasDeMetadatos, textoDeVtt } from "./lib/medios.mjs";
import { nombresEn, formasQueNoEstanEn, enlaceDelManualPermitido, ids, palabrasNoPermitidas, problemasDeCapitulos, problemasDeSumas, tamañoEscrito } from "./lib/manual.mjs";

// La política de la web es la de main, byte a byte: los bytes de git show, sin decodificar (D8).
function comprobarPolitica() {
  const ruta = "docs/privacidad.html";
  let mia;
  try {
    mia = readFileSync(ruta);
  } catch (e) {
    if (e.code === "ENOENT") return [`${ruta} falta (la copia de la política tiene que estar en esta rama)`];
    return [`${ruta} no se puede leer (${e.code ?? e.message})`];
  }
  return mia.equals(bytesDeMain(ruta)) ? [] : [`${ruta} no es idéntico al de origin/main`];
}

// Lo que la política de main tiene que decir de esta web (las cadenas de thePolicySaysWhatTheWebDoes de main, CR-1 y D1).
export const POLITICA_DE_LA_WEB = ["Esta web", "GitHub Pages", "dirección IP", "No usa cookies", "no tenemos acceso a esos registros"];

// Un solo fallo si al texto de la política le falta alguna de POLITICA_DE_LA_WEB (comparado como en el test de main: el
// texto visible con los espacios seguidos como uno).
export function problemasDelOrden(html) {
  const t = textoDeHtml(html).replace(/\s+/g, " ");
  const faltan = POLITICA_DE_LA_WEB.filter((c) => !t.includes(c));
  if (faltan.length === 0) return [];
  return [`main aún no tiene «Esta web»: primero el PR de main, paso (a). A origin/main:docs/privacidad.html le falta ${faltan.map((c) => `«${c}»`).join(", ")}`];
}

// El orden de publicación: la web no entra en gh-pages antes de que main tenga el apartado «Esta web» de la política.
// Falla hasta el paso (a), y la copia (comprobarPolitica) hasta el (b). En la CI va en su propio paso, el último.
function comprobarOrden() {
  return problemasDelOrden(deMain("docs/privacidad.html"));
}

// ---- La web (tarea 3) ----
const WEB = "docs/index.html";
const CSS = "docs/assets/web.css";
// media-src 'self': el vídeo de «Cómo instalarla» y sus subtítulos, servidos desde la propia web (S-8).
export const CSP =
  "default-src 'none'; img-src 'self'; media-src 'self'; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'";
export const FRASE_O3 =
  "Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.";
export const LINEA_R1 =
  "Hecha por Egt17baa (seudónimo), particular residente en España, sin ánimo de lucro. Contacto y privacidad: política de privacidad.";
export const LINEA_R3 =
  "Android es una marca de Google LLC. GitHub es una marca de GitHub, Inc. Clavero no tiene relación con ellas.";
// Sin el punto final: en la web y en el colofón sigue el enlace a la licencia (T-7), comprobado aparte.
export const LINEA_R4 = "Textos, ilustraciones y código de esta web y del manual: Apache-2.0, como la app";
const REPO = "https://github.com/Egt17baa/Seguridad";
export const LICENCIA = `${REPO}/blob/main/LICENSE`;
const SITIO = "https://egt17baa.github.io/Seguridad";
export const INFORMES = [
  `${REPO}/blob/main/docs/auditorias/2026-11-21-auditoria-2.0.md`,
  `${REPO}/blob/main/docs/auditorias/2026-11-17-ataque-2.0.md`,
  `${REPO}/blob/main/docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md`,
];

// El aviso de las copias con adjuntos de Android 13 (27-12-2026): su enlace lleva la versión en cuyas notas está.
// Se quita, con el aviso, al poner la 3.0 en la web.
export const AVISO = `${REPO}/releases/tag/v2.1.2`;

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
  const t = quitarLineasDeMarcas(normalizar(textoDeLaWeb(h)));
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
  const pie = h.match(/<footer\b[\s\S]*?<\/footer>/);
  if (!pie || !enlaces(pie[0]).includes(LICENCIA)) fuera.push(`el pie no enlaza la licencia (${LICENCIA})`);
  const bajo = h.toLowerCase();
  for (const no of ["auditoria-externa", "google play", "accesible", "wcag"]) if (bajo.includes(no)) fuera.push(`sobra «${no}»`);
  return fuera;
}

// Cada href y src relativo de la web lleva a un archivo que existe en docs/, y cada ancla (#id, también tras el
// archivo) a un id que existe en esa página (CR-3).
function comprobarEnlacesPropiosWeb() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const fuera = [];
  for (const e of new Set(enlaces(h))) {
    if (/^(?:[a-z][a-z0-9+.-]*:|\/\/)/i.test(e)) continue;
    const [archivo, ancla] = e.split("#");
    let destino = h;
    if (archivo !== "") {
      if (archivo.startsWith("/") || archivo.split("/").includes("..")) { fuera.push(`enlace propio fuera de docs/: ${e}`); continue; }
      const ruta = `docs/${archivo}`;
      if (!existsSync(ruta)) { fuera.push(`el enlace ${e} apunta a ${ruta}, que no existe`); continue; }
      destino = /\.html$/.test(archivo) ? leer(ruta) : null;
    }
    if (ancla !== undefined) {
      if (ancla === "" || destino === null || !ids(destino).has(ancla)) fuera.push(`el ancla de ${e} no tiene destino`);
    }
  }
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
  // Los enlaces a los informes llevan en su nombre la versión que revisaron, y el del aviso, la suya: no cuentan.
  const propios = (x) => enlaces(x).filter((e) => !INFORMES.includes(e) && e !== AVISO).join(" ");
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


// ---- El manual (tarea 4) ----
const MANUAL = "fuentes/manual/manual.html";
const MANUAL_CSS = "fuentes/manual/manual.css";
const IMPORT_TEXTS = "app/src/main/java/app/seguridad/imports/ImportTexts.kt";
// La línea de marcas de la pantalla de importar (IMPORT_TRADEMARKS), al principio del capítulo 7 y en el colofón.
export const LINEA_MARCAS_APPS = "Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.";
export const MES_DEL_MANUAL = "diciembre de 2026";
export const fraseR6 = (v) => `Describe la versión ${v}. Si tu app es otra versión, algún texto o botón puede ser distinto.`;
export const CAPITULOS = 16;
export const ROTULO = "Ilustración: la app real puede verse distinta.";

// Los únicos nombres de otras apps del capítulo 7, escritos como en ImportTexts.kt (pregunta 1 del Abogado, condición 2:
// «ni uno más»).
export const NOMBRES_CAP7 = [
  "Chrome", "Edge", "Brave", "Gestor de contraseñas de Google", "Firefox", "Apple", "Bitwarden", "Aegis", "2FAS",
  "Google Authenticator",
];
// Las demás palabras con mayúscula inicial que puede usar el capítulo 7: palabras del español al principio de una frase,
// términos de Clavero y de formatos, y los nombres de opciones de exportar que cita ImportTexts.kt («.json (Encrypted)»).
// Una palabra nueva con mayúscula en el capítulo 7 obliga a añadirla aquí a mano, después de mirar que no es una marca.
export const PALABRAS_CAP7 = new Set([
  "Abre", "Abrir", "Ajustes", "Al", "Android", "Antes", "Añadir", "Clavero", "Con", "Conservar", "Contraseña", "Correo",
  "Cuenta", "Código", "Ejemplo", "El", "Elegir", "En", "Entonces", "Entran", "Es", "Escanear", "Escríbela", "Esta",
  "Este", "Etiquetas", "Exporta", "Guarda", "Ilustración", "Importación", "Importar", "La", "Las", "Lee", "Leyendo", "Lo",
  "Los", "Más", "No", "Para", "Protegida", "Quita", "Quitar", "Qué", "Reemplazar", "Revisa", "Saltar", "Se", "Si", "Sin",
  "Toca", "Un", "Verás", "Vista", "Vuelve",
  "2FA", "CSV", "HTML", "JSON", "MB", "Passkey", "QR", "SSH", "TOTP", "TXT", "Encrypted",
]);

function textoDelManual(h) {
  return `${textoPlano(h)} \n ${atributosLegibles(h)}`;
}

function comprobarPalabrasManual() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const texto = textoDelManual(h);
  const fuera = problemas(texto).map((p) => `palabra prohibida ${p}`);
  const t = normalizar(texto);
  for (const a of afirmacionesAbsolutas()) if (t.includes(normalizar(a))) fuera.push(`afirmación absoluta «${a}»`);
  const bajo = h.toLowerCase();
  for (const no of ["google play", "accesible", "wcag", "auditoria-externa"]) if (bajo.includes(no)) fuera.push(`sobra «${no}»`);
  return fuera;
}

// Nombres de otras apps: solo en el capítulo 7 y en las líneas de marcas del colofón; en el capítulo 7, escritos igual
// que en ImportTexts.kt, con la línea de marcas y sin comparaciones ni imágenes (pregunta 1 del Abogado).
function comprobarNombresManual() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const fuera = [];
  const nombres = nombresDeOtrasApps();
  const cap7 = seccion(h, "cap-7");
  const colofon = seccion(h, "colofon");
  if (cap7 === null) fuera.push("falta <section id=\"cap-7\">");
  if (colofon === null) fuera.push("falta <section id=\"colofon\">");
  let colofonSinMarcas = colofon === null ? "" : textoDelManual(colofon);
  for (const l of [LINEA_R3, LINEA_MARCAS_APPS]) colofonSinMarcas = colofonSinMarcas.split(l).join(" ");
  const resto = `${textoDelManual(sinSecciones(h, ["cap-7", "colofon"]))} \n ${colofonSinMarcas}`;
  for (const n of nombresEn(resto, nombres)) fuera.push(`nombre de otra app «${n}» fuera del capítulo 7`);
  if (cap7 !== null) {
    const t7 = textoDelManual(cap7);
    if (!textoPlano(cap7).includes(LINEA_MARCAS_APPS)) fuera.push("el capítulo 7 no tiene la línea de marcas");
    const n7 = normalizar(t7);
    for (const no of ["mejor que", "alternativa a", "peor que"]) if (n7.includes(no)) fuera.push(`el capítulo 7 compara («${no}»)`);
    if (/<(?:img|picture|object|embed|iframe)\b/i.test(cap7)) fuera.push("el capítulo 7 tiene una imagen");
    const fuente = deMain(IMPORT_TEXTS);
    for (const f of formasQueNoEstanEn(t7, nombres, fuente)) fuera.push(`«${f}» no está escrito así en ImportTexts.kt`);
    for (const n of NOMBRES_CAP7) if (!fuente.includes(n)) fuera.push(`«${n}» de NOMBRES_CAP7 no está escrito así en ImportTexts.kt`);
    for (const w of palabrasNoPermitidas(t7, NOMBRES_CAP7, PALABRAS_CAP7)) {
      fuera.push(`«${w}» en el capítulo 7: no es uno de sus nombres permitidos ni una palabra de PALABRAS_CAP7`);
    }
  }
  return fuera;
}

function comprobarPortadaManual() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const v = versionDeLaApp();
  const fuera = [];
  const portada = seccion(h, "portada");
  if (portada === null) return ["falta <section id=\"portada\">"];
  const t = textoPlano(portada);
  for (const d of [`Manual de Clavero ${v}`, MES_DEL_MANUAL, fraseR6(v)]) if (!t.includes(d)) fuera.push(`la portada no dice «${d}»`);
  for (const x of versionesEn(`${textoDelManual(h)} ${enlaces(h).join(" ")}`)) if (x !== v) fuera.push(`versión ${x} distinta de la de la app (${v})`);
  return fuera;
}

// Estructura: índice, los 16 capítulos (cada uno enlazado desde el índice), el colofón con la licencia y las marcas, y
// el rótulo en cada ilustración.
function comprobarEstructuraManual() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const fuera = [];
  const indice = h.match(/<nav\b[^>]*\bid="indice"[\s\S]*?<\/nav>/);
  if (!indice) fuera.push("falta <nav id=\"indice\">");
  for (let n = 1; n <= CAPITULOS; n++) {
    if (seccion(h, `cap-${n}`) === null) fuera.push(`falta <section id="cap-${n}">`);
    if (indice && !indice[0].includes(`href="#cap-${n}"`)) fuera.push(`el índice no enlaza #cap-${n}`);
  }
  const colofon = seccion(h, "colofon");
  if (colofon !== null) {
    const t = textoPlano(colofon);
    for (const l of [LINEA_R3, LINEA_R4, LINEA_MARCAS_APPS]) if (!t.includes(l)) fuera.push(`el colofón no dice «${l}»`);
    if (!enlaces(colofon).includes(LICENCIA) || !t.includes(LICENCIA.replace("https://", ""))) {
      fuera.push(`el colofón no enlaza la licencia ni escribe su dirección (${LICENCIA})`);
    }
  }
  for (const m of h.matchAll(/<figure\b[\s\S]*?<\/figure>/g)) {
    if (!textoPlano(m[0]).includes(ROTULO)) fuera.push("una ilustración (<figure>) no lleva su rótulo");
  }
  return fuera;
}

// Enlaces: anclas internas que existen o direcciones absolutas del sitio o del repositorio (O-5.1); nada que cargue de
// fuera ni que se ejecute (O-5.3).
function comprobarEnlacesManual() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const css = leer(MANUAL_CSS);
  const fuera = [];
  if (css === null) fuera.push(`${MANUAL_CSS} falta`);
  const hoja = '<link rel="stylesheet" href="manual.css">';
  const links = [...h.matchAll(/<link\b[^>]*>/gi)].map((m) => m[0]);
  for (const l of links) if (l !== hoja) fuera.push(`<link> no permitido: ${l}`);
  const conId = ids(h);
  for (const e of enlaces(h.split(hoja).join(" "))) {
    if (!enlaceDelManualPermitido(e, SITIO, REPO)) fuera.push(`enlace no permitido: ${e}`);
    else if (e.startsWith("#") && !conId.has(e.slice(1))) fuera.push(`ancla sin destino: ${e}`);
  }
  if (/<script|<form|<input|<iframe|<object|<embed|\son[a-z]+=/i.test(h)) fuera.push("hay script, formulario, objeto o manejador de eventos");
  if (css !== null && /@import|url\(/i.test(css)) fuera.push(`${MANUAL_CSS} carga algo (@import o url())`);
  return fuera;
}

// ---- El manual, capítulos 9 a 16 (tarea 5) ----
// Los límites de O-4 que repite el capítulo 15 (R-6 del Abogado), con las palabras de «Lo que no puede hacer» de la web:
// sin recuperación de la maestra; malware, root o desbloqueado en manos de otro; una foto con otra cámara; el portapapeles
// mientras dura y los otros dispositivos que lo comparten; las copias y archivos que sacas; un dispositivo hardware
// dedicado para fondos importantes.
export const LIMITES_O4 = {
  capitulo: 15,
  frases: [
    "nadie puede recuperar tus datos",
    "malware", "root", "desbloqueado en manos de otra persona",
    "fotografíe la pantalla con otra cámara",
    "portapapeles", "mientras está ahí", "otros dispositivos con los que compartas el portapapeles",
    "las copias y los archivos que sacas del móvil",
    "dispositivo hardware dedicado",
  ],
};

// Los 16 capítulos, una vez cada uno y en orden, ninguno «Pendiente», el 15 con los límites de O-4, y esos límites
// con las mismas palabras que la web.
function comprobarCapitulos() {
  const h = leer(MANUAL);
  if (h === null) return [`${MANUAL} falta`];
  const fuera = problemasDeCapitulos(h, CAPITULOS, LIMITES_O4, { seccion, textoPlano });
  // Las frases salen de «Lo que no puede hacer» de la web: si la web cambia, esta lista se revisa.
  const web = leer(WEB);
  if (web === null) return [...fuera, `${WEB} falta`];
  for (const f of limitesQueNoEstanEn(textoPlano(web))) fuera.push(`«${f}» de LIMITES_O4 no está en ${WEB}`);
  return fuera;
}

// Las frases de LIMITES_O4 que no salen en `texto` (comparadas con normalizar).
export function limitesQueNoEstanEn(texto) {
  const t = normalizar(texto);
  return LIMITES_O4.frases.filter((f) => !t.includes(normalizar(f)));
}

// ---- El PDF (tarea 6) ----
const PDF = "docs/manual/clavero-manual.pdf";
const SUMAS = "docs/manual/fuente.sha256";

// El PDF existe, es un PDF, y se hizo con el manual y la hoja de estilos de ahora (fuente.sha256); la portada del manual,
// que comprobarPortadaManual compara con la versión de la app, es entonces la del PDF. fuente.sha256 lleva también la
// suma del propio PDF (CR-10): un PDF cambiado o sustituido a mano, sin regenerarlo, falla.
function comprobarPdfAlDia() {
  let cabecera;
  try {
    cabecera = readFileSync(PDF).subarray(0, 5).toString("latin1");
  } catch (e) {
    return [`${PDF} falta (node scripts/manual-pdf.mjs)`];
  }
  const fuera = [];
  if (cabecera !== "%PDF-") fuera.push(`${PDF} no empieza por %PDF-`);
  const sumas = leer(SUMAS);
  if (sumas === null) return [...fuera, `${SUMAS} falta (node scripts/manual-pdf.mjs)`];
  const suma = (r) => createHash("sha256").update(readFileSync(r)).digest("hex");
  fuera.push(...problemasDeSumas(sumas, { [MANUAL]: suma(MANUAL), [MANUAL_CSS]: suma(MANUAL_CSS), [PDF]: suma(PDF) }));
  const h = leer(MANUAL);
  const portada = h === null ? null : seccion(h, "portada");
  const v = versionDeLaApp();
  if (portada === null || !textoPlano(portada).includes(`Manual de Clavero ${v}`)) fuera.push(`la portada del manual no es la de la versión ${v}`);
  return fuera;
}

// La sección «Manual» de la web dice el tamaño del PDF («PDF, 1,4 MB») y es el real.
function comprobarTamañoDelPdf() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  let bytes;
  try {
    bytes = readFileSync(PDF).length;
  } catch {
    return [`${PDF} falta`];
  }
  const manual = seccion(h, "manual");
  if (manual === null) return ["falta <section id=\"manual\"> en la web"];
  const dichos = [...textoPlano(manual).matchAll(/PDF, (\d+,\d) MB/g)].map((m) => `${m[1]} MB`);
  const real = tamañoEscrito(bytes);
  if (dichos.length === 0) return [`la sección «Manual» no dice el tamaño del PDF («PDF, ${real}»)`];
  return dichos.filter((d) => d !== real).map((d) => `la web dice «PDF, ${d}» y el PDF pesa ${real}`);
}

// ---- Descarga directa (proceso/instalar/, §5.1) ----
// Los enlaces que bajan el APK y su suma sin pasar por la página de la release (GitHub los sirve como descarga).
export function enlacesDeDescarga(v) {
  const base = `${REPO}/releases/download/v${v}/Clavero-v${v}.apk`;
  return { apk: base, suma: `${base}.sha256`, todas: `${REPO}/releases` };
}
export const FRASE_SUMA_FIRMA =
  "La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.";

function comprobarDescargaDirecta() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  return problemasDeDescargaDirecta(h, versionDeLaApp());
}

// En la sección «Descargar» de la página h, los tres enlaces de la versión v (el del APK, el botón principal), la
// frase de la firma y nada de «de la misma página»; en toda la página, ningún otro enlace de descarga de una release
// (otra versión, una V mayúscula) ni releases/latest, y ningún download en un enlace de otro sitio.
export function problemasDeDescargaDirecta(h, v) {
  const descarga = seccion(h, "descargar");
  if (descarga === null) return ['falta <section id="descargar">'];
  const e = enlacesDeDescarga(v);
  const fuera = [];
  const lista = enlaces(descarga);
  for (const [que, url] of Object.entries(e)) if (!lista.includes(url)) fuera.push(`«Descargar» no enlaza ${que}: ${url}`);
  const boton = [...descarga.matchAll(/<a\b[^>]*>/g)].map((m) => m[0]).find((a) => a.includes(`href="${e.apk}"`));
  if (!boton || !/class="btn primary"/.test(boton)) fuera.push("el enlace del APK no es el botón principal (class=\"btn primary\")");
  for (const u of new Set(enlaces(h))) {
    if (/\/releases\/latest\b/i.test(u)) fuera.push(`la web aún enlaza releases/latest: ${u}`);
    else if (/\/releases\/download\//i.test(u) && u !== e.apk && u !== e.suma) fuera.push(`enlace de descarga que no es el de la versión ${v}: ${u}`);
  }
  for (const m of h.matchAll(/<a\b[^>]*>/g)) {
    if (/\sdownload[\s=>]/.test(m[0].replace(/href="[^"]*"/, "")) && /href="(?:https?:)?\/\//.test(m[0])) {
      fuera.push(`un enlace de otro sitio lleva download (el navegador lo ignora): ${m[0]}`);
    }
  }
  const t = textoPlano(descarga);
  if (!t.includes(FRASE_SUMA_FIRMA)) fuera.push(`falta «${FRASE_SUMA_FIRMA}»`);
  if (t.includes("de la misma página")) fuera.push("sobra «de la misma página»");
  return fuera;
}

// ---- «Cómo instalarla» (proceso/instalar/, §5.2 y §5.3) ----
export const TITULO_VIDEO = "Vídeo: cómo instalar Clavero (1 minuto). Voz sintética hecha con elevenlabs.io.";
export const ROTULO_VIDEO =
  "Ilustración: tu móvil puede verse distinto. El nombre del archivo que sale en el vídeo es de ejemplo: descarga siempre el de esta página.";
export const ANDROID_VIDEO =
  "Los pasos son los de Android 13 o posterior; los nombres y el sitio de cada opción cambian según la marca. Clavero funciona desde Android 8.0.";
export const PASOS_INSTALAR = [
  "Desde el móvil, toca «Descargar el APK» y, debajo, el enlace de su suma. Si puedes, comprueba la suma antes de seguir, por ejemplo desde un ordenador (lo explica «Cómo comprobar la descarga»).",
  "Abre el APK desde «Descargas». La primera vez, Android te pide permiso: toca «Ajustes» y activa «Permitir de esta fuente» para la app con la que lo abriste.",
  "Si aun así la instalación se bloquea, puede ser una protección propia de la marca de tu móvil. En un Honor, por ejemplo, está en Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, y te pedirá la huella. Si decides apagarla, que sea solo para instalar este APK: mientras está apagada, el móvil te protege menos, así que no abras ni instales nada más.",
  "Toca «Instalar». Si sale Play Protect, toca «Analizar app»: el móvil envía el APK para que Play Protect lo analice. Si no encuentra nada, toca «Instalar». Si dice que la app es dañina, no la instales: borra el archivo y vuelve a descargarlo desde esta web.",
  "Muy importante: en cuanto acabes, vuelve a encender esa protección y quita «Permitir de esta fuente» (en Ajustes, búscalo como «Instalar apps desconocidas»). Con cada actualización tendrás que darlo otra vez.",
];
// Revisión final, I-1: el vídeo no se rehace (dueño, 3-12-2026) y su voz no dice todo lo que dicen los pasos.
// Abogado final, O-7: dice en qué se queda corto el vídeo.
export const LINEA_VIDEO_PASOS =
  "El vídeo es un resumen. Los pasos escritos dicen además cuándo apagar la protección de la marca, qué hacer si Play Protect avisa de que la app es dañina y que quites «Permitir de esta fuente» al acabar: si no coinciden, sigue los pasos escritos.";
export const LINEA_S5 = "Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero.";
export const LINEA_SUMA_INSTALAR =
  "La suma solo prueba que el archivo llegó entero. Lo que prueba que es de Clavero es la firma: lo explica «Cómo comprobar la descarga».";
export const ENLACE_MANUAL_INSTALAR = "Manual en PDF (la instalación está en el capítulo 1)";
export const LINEA_MARCAS_INSTALAR =
  "Play Protect es una marca de Google LLC. Honor es una marca de su titular. Se nombran solo para explicar cómo instalar Clavero, y Clavero no tiene relación con ellas.";
export const LINEA_LICENCIA_VIDEO =
  "El vídeo «Cómo instalarla» no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.";

// El texto sin las dos líneas de marcas, las únicas donde puede salir «Google» (O-1).
export function quitarLineasDeMarcas(texto) {
  let t = normalizar(texto);
  for (const l of [LINEA_R3, LINEA_MARCAS_INSTALAR]) t = t.split(normalizar(l)).join(" ");
  return t;
}

function comprobarInstalar() {
  const h = leer(WEB);
  if (h === null) return [`${WEB} falta`];
  const sec = seccion(h, "instalar");
  if (sec === null) return ['falta <section id="instalar">'];
  const fuera = [];
  const ordenIds = [...h.matchAll(/<section\b[^>]*\bid="([^"]+)"/g)].map((m) => m[1]);
  if (ordenIds[ordenIds.indexOf("descargar") + 1] !== "instalar") fuera.push("«instalar» no va justo después de «descargar»");
  const video = sec.match(/<video\b[^>]*>[\s\S]*?<\/video>/);
  if (!video) return [...fuera, "la sección «instalar» no tiene <video>"];
  const abre = video[0].match(/<video\b[^>]*>/)[0];
  for (const a of ["controls", 'preload="none"', "playsinline", 'poster="assets/instalar-poster.png"']) {
    if (!abre.includes(a)) fuera.push(`el <video> no lleva ${a}`);
  }
  if (/\sautoplay[\s=>]/.test(abre)) fuera.push("el <video> lleva autoplay");
  if (!/<source src="assets\/instalar\.mp4" type="video\/mp4">/.test(video[0])) fuera.push("falta <source> del MP4");
  if (!/<track kind="captions" srclang="es" src="assets\/instalar\.vtt"[^>]*>/.test(video[0])) fuera.push("faltan los subtítulos (<track>)");
  const etiqueta = abre.match(/aria-labelledby="([^"]+)"/);
  const titulo = etiqueta && h.match(new RegExp(`id="${etiqueta[1]}"[^>]*>([\\s\\S]*?)</`));
  if (!titulo || textoPlano(titulo[1]) !== TITULO_VIDEO) fuera.push(`el título del vídeo (aria-labelledby) no es «${TITULO_VIDEO}»`);
  const t = textoPlano(sec);
  for (const d of [ROTULO_VIDEO, ANDROID_VIDEO, LINEA_VIDEO_PASOS, LINEA_S5, LINEA_SUMA_INSTALAR, ENLACE_MANUAL_INSTALAR]) {
    if (!t.includes(d)) fuera.push(`falta «${d}»`);
  }
  const lista = sec.match(/<ol\b[^>]*>([\s\S]*?)<\/ol>/);
  const pasos = lista ? [...lista[1].matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/g)].map((m) => textoPlano(m[1])) : [];
  if (JSON.stringify(pasos) !== JSON.stringify(PASOS_INSTALAR)) fuera.push("los pasos escritos no son los cinco del diseño, en orden");
  const manual = [...sec.matchAll(/<a\b[^>]*>[\s\S]*?<\/a>/g)].map((m) => m[0]).find((a) => textoPlano(a) === ENLACE_MANUAL_INSTALAR);
  if (!manual || !/href="manual\/clavero-manual\.pdf"/.test(manual) || !/\sdownload[\s>=]/.test(manual)) {
    fuera.push("el enlace del manual no baja manual/clavero-manual.pdf con download");
  }
  const pie = h.match(/<footer\b[\s\S]*?<\/footer>/);
  const tp = pie ? textoPlano(pie[0]) : "";
  const despues = (a, b) => tp.includes(a) && tp.includes(b) && tp.indexOf(b) > tp.indexOf(a);
  if (!despues(LINEA_R3, LINEA_MARCAS_INSTALAR)) fuera.push("el pie no tiene la línea de marcas de «instalar» después de la de Android y GitHub");
  if (!despues(LINEA_R4, LINEA_LICENCIA_VIDEO)) fuera.push("el pie no tiene la línea de la licencia del vídeo después de la de Apache-2.0");
  // Revisión final, M-6: «Cómo comprobar la descarga» lleva a su propio título, no al principio de «Descargar».
  if (!/<h3 id="comprobar">Cómo comprobar la descarga<\/h3>/.test(h)) fuera.push('falta <h3 id="comprobar">Cómo comprobar la descarga</h3>');
  const aComprobar = [...sec.matchAll(/<a\b[^>]*>([\s\S]*?)<\/a>/g)].filter((m) => textoPlano(m[1]).includes("Cómo comprobar la descarga"));
  if (aComprobar.length === 0 || aComprobar.some((m) => !m[0].includes('href="#comprobar"'))) fuera.push("los enlaces a «Cómo comprobar la descarga» no van a #comprobar");
  const nav = h.match(/<nav\b[\s\S]*?<\/nav>/);
  if (!nav || !enlaces(nav[0]).includes("#instalar")) fuera.push("el menú no enlaza #instalar");
  return fuera;
}

// ---- El vídeo de «Cómo instalarla» (proceso/instalar/) ----
const VIDEO = "docs/assets/instalar.mp4";
const POSTER = "docs/assets/instalar-poster.png";
const SUBTITULOS = "docs/assets/instalar.vtt";
export const MAX_MP4 = 5 * 1024 * 1024;
// El póster se baja siempre al cargar la página (revisión final, M-2).
export const MAX_POSTER = 80 * 1024;

// Existen, el vídeo no pesa demasiado, ni él ni el póster llevan rastros del equipo (O-6, S-7) y los subtítulos
// pasan las mismas reglas que el texto de la web; de otras marcas, solo «Play Protect» y «Honor» (O-1).
function comprobarMedios() {
  const fuera = [];
  const bytes = (ruta) => {
    try {
      return readFileSync(ruta);
    } catch {
      fuera.push(`${ruta} falta`);
      return null;
    }
  };
  const mp4 = bytes(VIDEO);
  const png = bytes(POSTER);
  const vtt = leer(SUBTITULOS);
  if (vtt === null) fuera.push(`${SUBTITULOS} falta`);
  if (mp4 !== null) {
    if (mp4.length > MAX_MP4) fuera.push(`${VIDEO} pesa ${mp4.length} bytes (como mucho ${MAX_MP4})`);
    for (const p of problemasDeMetadatos(mp4, "mp4")) fuera.push(`${VIDEO}: ${p}`);
  }
  if (png !== null) for (const p of problemasDeMetadatos(png, "png")) fuera.push(`${POSTER}: ${p}`);
  if (png !== null && png.length > MAX_POSTER) fuera.push(`${POSTER} pesa ${png.length} bytes (como mucho ${MAX_POSTER}: se baja siempre)`);
  if (vtt !== null) for (const p of problemasDelVtt(vtt)) fuera.push(`${SUBTITULOS}: ${p}`);
  if (mp4 !== null) {
    const h = leer(WEB);
    const p = h === null ? null : problemaDelTamañoDelVideo(h, mp4.length);
    if (p !== null) fuera.push(p);
  }
  return fuera;
}

// Los subtítulos son texto publicado: las mismas reglas que el texto de la web (palabras, también «independiente»,
// afirmaciones absolutas y nombres de otras apps); de otras marcas, solo «Play Protect» y «Honor», que nombra la línea de
// marcas del pie (O-1; revisión final, M-3).
export function problemasDelVtt(vtt) {
  if (!vtt.startsWith("WEBVTT")) return ["no empieza por WEBVTT"];
  const texto = textoDeVtt(vtt);
  const fuera = problemas(texto).map((p) => `palabra prohibida ${p}`);
  const t = normalizar(texto);
  for (const a of afirmacionesAbsolutas()) if (t.includes(normalizar(a))) fuera.push(`afirmación absoluta «${a}»`);
  const sinMarcas = t.replace(/play protect|honor/g, " ");
  for (const n of nombresDeOtrasApps()) if (sinMarcas.includes(n)) fuera.push(`nombre de otra app «${n}»`);
  return fuera;
}

// El enlace de respaldo del vídeo dice su tamaño con el mismo redondeo que «PDF, 1,4 MB» (revisión final, M-1). null
// si está bien.
export function problemaDelTamañoDelVideo(h, bytes) {
  const real = `MP4, ${tamañoEscrito(bytes)}`;
  const dicho = textoPlano(h).match(/MP4, \d+,\d MB/);
  if (!dicho) return `la web no dice el tamaño del vídeo («${real}»)`;
  return dicho[0] === real ? null : `la web dice «${dicho[0]}» y el vídeo pesa «${real}»`;
}

// Las tareas siguientes añaden aquí sus funciones; cada una devuelve la lista de fallos.
// comprobarOrden va la última y aparte (ORDEN): `--sin-orden` la salta y `--solo-orden` corre solo ella (la CI, D2).
export const ORDEN = comprobarOrden;
export const COMPROBACIONES = [
  comprobarPolitica, comprobarPalabrasWeb, comprobarNombresWeb, comprobarNadaDeFuera,
  comprobarLoQuePideElAbogado, comprobarEnlacesPropiosWeb, comprobarInformesEnlazados, comprobarVersionWeb,
  comprobarCapitulosCitados, comprobarPalabrasManual, comprobarNombresManual, comprobarPortadaManual,
  comprobarEstructuraManual, comprobarEnlacesManual, comprobarCapitulos, comprobarPdfAlDia, comprobarTamañoDelPdf,
  comprobarMedios, comprobarDescargaDirecta, comprobarInstalar, comprobarOrden,
];

// Solo al ejecutarlo directamente: importarlo no corre nada ni sale.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  const args = process.argv.slice(2);
  const desconocidos = args.filter((a) => a !== "--sin-orden" && a !== "--solo-orden");
  if (desconocidos.length > 0 || args.length > 1) {
    console.error("uso: node scripts/check-textos.mjs [--sin-orden | --solo-orden]");
    process.exit(2);
  }
  const lista = args[0] === "--solo-orden" ? [ORDEN] : args[0] === "--sin-orden" ? COMPROBACIONES.filter((c) => c !== ORDEN) : COMPROBACIONES;
  let fallos = 0;
  for (const c of lista) {
    for (const f of c()) {
      console.error(`${c.name}: ${f}`);
      fallos++;
    }
  }
  if (fallos > 0) {
    console.error(`${fallos} fallo(s)`);
    process.exit(1);
  }
  console.log(`check-textos: todo bien (${lista.length} comprobaciones)`);
}
