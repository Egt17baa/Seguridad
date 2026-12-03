// Ayudas para las comprobaciones de docs/index.html (sin dependencias).
import { textoDeHtml } from "./palabras.mjs";

// Texto visible en una línea: espacios seguidos como uno y sin el espacio que deja una etiqueta antes de un signo.
export function textoPlano(html) {
  return textoDeHtml(html)
    .replace(/\s+/g, " ")
    .replace(/ ([.,:;)»?!])/g, "$1")
    .replace(/([(«¿¡]) /g, "$1")
    .trim();
}

// Lo que también se lee o se comparte fuera del texto: title, meta (content), alt, aria-label y title=.
export function atributosLegibles(html) {
  const fuera = [];
  for (const m of html.matchAll(/\s(?:content|alt|aria-label|title|label)="([^"]*)"/g)) fuera.push(m[1]);
  return fuera.join(" \n ");
}

// El HTML de <section id="id">…</section> (las secciones no se anidan en esta web), o null.
export function seccion(html, id) {
  const ini = html.search(new RegExp(`<section\\b[^>]*\\bid="${id}"`));
  if (ini < 0) return null;
  const fin = html.indexOf("</section>", ini);
  return fin < 0 ? null : html.slice(ini, fin + "</section>".length);
}

// El HTML sin esas secciones.
export function sinSecciones(html, ids) {
  let h = html;
  for (const id of ids) {
    const s = seccion(h, id);
    if (s !== null) h = h.replace(s, " ");
  }
  return h;
}

// Cada «x.y.z» del texto (sin contar las que forman parte de un número más largo como 1.2.3.4).
export function versionesEn(texto) {
  return [...texto.matchAll(/(?<![\d.])\d+\.\d+\.\d+(?![.]?\d)/g)].map((m) => m[0]);
}

// Cada URL absoluta (http, https o //) que sale en el texto.
export function urlsAbsolutas(texto) {
  return [...texto.matchAll(/(?:https?:)?\/\/[^\s"'<>)]+/g)]
    .map((m) => m[0])
    .filter((u) => /^(?:https?:)?\/\/[a-z0-9]/i.test(u));
}

// Valores de href="…" y src="…".
export function enlaces(html) {
  return [...html.matchAll(/\s(?:href|src)="([^"]*)"/g)].map((m) => m[1]);
}

// Cada «Manual, capítulo N» de la web, con el título (h3) de la tarjeta donde sale: [{ n, titulo }].
export function capitulosCitados(html) {
  const fuera = [];
  for (const m of html.matchAll(/Manual, capítulo (\d+)/g)) {
    const antes = html.slice(0, m.index);
    const ini = antes.lastIndexOf("<article");
    const h3 = ini < 0 ? null : antes.slice(ini).match(/<h3[^>]*>([\s\S]*?)<\/h3>/);
    fuera.push({ n: Number(m[1]), titulo: h3 ? textoPlano(h3[1]) : "" });
  }
  return fuera;
}
