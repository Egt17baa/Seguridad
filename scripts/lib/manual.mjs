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
