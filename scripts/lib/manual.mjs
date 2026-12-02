// Ayudas para las comprobaciones del manual (fuentes/manual/manual.html), sin dependencias.
import { normalizar } from "./palabras.mjs";

// Los nombres de la lista que salen en el texto (comparación en minúsculas y como subcadena, como en la web).
export function nombresEn(texto, nombres) {
  const t = normalizar(texto);
  return nombres.filter((n) => t.includes(n));
}

const escapar = (x) => x.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

// Cada aparición de un nombre en el texto tal como está escrita («Google», «2FAS»…) que no sale escrita igual, como
// palabra suelta, en `fuente` (imports/ImportTexts.kt). «importado-aegis» o «BITWARDEN_…» no cuentan como forma escrita.
// Devuelve las formas distintas, sin repetir.
export function formasQueNoEstanEn(texto, nombres, fuente) {
  const fuera = new Set();
  for (const n of nombres) {
    for (const m of texto.matchAll(new RegExp(escapar(n), "giu"))) {
      const suelta = new RegExp(`(?<![\\p{L}\\p{N}_-])${escapar(m[0])}(?![\\p{L}\\p{N}_])`, "u");
      if (!suelta.test(fuente)) fuera.add(m[0]);
    }
  }
  return [...fuera];
}

// ¿Es un destino permitido para un enlace del manual? Un ancla interna o una dirección absoluta del sitio o del repositorio.
export function enlaceDelManualPermitido(e, sitio, repo) {
  return e.startsWith("#") || e.startsWith(`${sitio}/`) || e === repo || e.startsWith(`${repo}/`);
}

// Los id="…" del HTML.
export function ids(html) {
  return new Set([...html.matchAll(/\sid="([^"]+)"/g)].map((m) => m[1]));
}

// Las palabras con mayúscula inicial (o que empiezan por cifra y llevan letras, como «2FAS») de `texto` que no están en
// `permitidas`, después de quitar los `nombres` permitidos (los de varias palabras, enteros; primero los más largos).
// Así, una marca nueva escrita en el capítulo 7 («LastPass», «1Password») falla aunque no esté en ninguna lista.
export function palabrasNoPermitidas(texto, nombres, permitidas) {
  let t = texto;
  for (const n of [...nombres].sort((a, b) => b.length - a.length)) {
    t = t.replace(new RegExp(`(?<![\\p{L}\\p{N}])${escapar(n)}(?![\\p{L}\\p{N}])`, "gu"), " ");
  }
  const fuera = new Set();
  for (const m of t.matchAll(/(?<![\p{L}\p{N}])(?:\p{Lu}[\p{L}\p{N}]*|\p{N}+\p{L}[\p{L}\p{N}]*)/gu)) {
    if (!permitidas.has(m[0])) fuera.add(m[0]);
  }
  return [...fuera];
}

// Los problemas de los capítulos del manual (tarea 5): que estén `cap-1` … `cap-<n>`, una sola vez cada uno y en ese orden, que ninguno diga
// «Pendiente» (como palabra: «independiente» no cuenta) y que el capítulo de los límites (`cap-<limites.capitulo>`) contenga cada una de `limites.frases`
// (comparadas en minúsculas y con los espacios seguidos como uno, sobre el texto visible). `seccion` y `textoPlano` son
// los de web.mjs; se pasan para no importar aquí la web entera.
export function problemasDeCapitulos(html, n, limites, { seccion, textoPlano }) {
  const fuera = [];
  let antes = -1;
  for (let i = 1; i <= n; i++) {
    const veces = [...html.matchAll(new RegExp(`<section\\b[^>]*\\bid="cap-${i}"`, "g"))].length;
    if (veces > 1) fuera.push(`el capítulo ${i} está repetido (${veces} <section id="cap-${i}">)`);
    const pos = html.search(new RegExp(`<section\\b[^>]*\\bid="cap-${i}"`));
    if (pos < 0) {
      fuera.push(`falta el capítulo ${i} (<section id="cap-${i}">)`);
      continue;
    }
    if (pos < antes) fuera.push(`el capítulo ${i} está antes que el anterior`);
    antes = pos;
    const s = seccion(html, `cap-${i}`);
    if (s !== null && /(?<!\p{L})pendiente(?!\p{L})/iu.test(textoPlano(s))) fuera.push(`el capítulo ${i} dice «Pendiente»`);
  }
  const lim = seccion(html, `cap-${limites.capitulo}`);
  if (lim !== null) {
    const t = normalizar(textoPlano(lim));
    for (const f of limites.frases) if (!t.includes(normalizar(f))) fuera.push(`el capítulo ${limites.capitulo} no dice «${f}»`);
  }
  return fuera;
}

// Problemas de `fuente.sha256` (formato de sha256sum: «<hex>  <ruta>») frente a las sumas reales de `fuentes`
// ({ ruta: sumaHex }; las fuentes del manual y el PDF): las mismas rutas, cada una una vez, y cada suma igual.
export function problemasDeSumas(contenido, fuentes) {
  const fuera = [];
  const vistas = new Map();
  for (const linea of contenido.split("\n")) {
    if (linea === "") continue;
    const m = linea.match(/^([0-9a-f]{64})  (\S+)$/);
    if (!m) { fuera.push(`línea que no es de sha256sum: «${linea}»`); continue; }
    if (vistas.has(m[2])) fuera.push(`${m[2]} sale dos veces`);
    vistas.set(m[2], m[1]);
  }
  for (const [ruta, suma] of Object.entries(fuentes)) {
    if (!vistas.has(ruta)) fuera.push(`falta ${ruta}`);
    else if (vistas.get(ruta) !== suma) {
      fuera.push(ruta.endsWith(".pdf")
        ? `${ruta} no es el que escribió node scripts/manual-pdf.mjs: vuelve a ejecutarlo`
        : `${ruta} cambió desde que se hizo el PDF: vuelve a ejecutar node scripts/manual-pdf.mjs`);
    }
  }
  for (const ruta of vistas.keys()) if (!(ruta in fuentes)) fuera.push(`${ruta} no es una fuente del manual ni su PDF`);
  return fuera;
}

// El tamaño de un archivo escrito a la española, en megabytes de 1 000 000 de bytes y con un decimal, redondeando la mitad hacia arriba: 1389599 -> «1,4 MB».
export function tamañoEscrito(bytes) {
  return `${(Math.round(bytes / 1e5) / 10).toFixed(1).replace(".", ",")} MB`;
}
