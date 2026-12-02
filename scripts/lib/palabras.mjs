// Palabras prohibidas: traducción de ForbiddenWords.kt de main, más las del proyecto web.
const prohibidas = ["anónim", "imposible", "100 %", "100%", "de verdad", "validez legal", "sospechos"];
const limpio = /(?<!\p{L})limpi[oa]s?(?!\p{L})/u;
const seguro = /(?<!\p{L})segur[oa]s?(?!\p{L})/u;
// «no garantiza que [hasta 3 palabras] sea seguro»: solo el «sea seguro» final queda exento.
const negadoSeguro = /(?<!\p{L})no garantiza que(?: [\p{L}\p{N}-]+){0,3} (sea segur[oa]s?)(?!\p{L})/gu;
const negacion = /(?<!\p{L})no (?:se |lo )?$/u;
const invisibles = /[­​‌‍⁠﻿]/g;
const espacios = /[\s\p{Zs}]+/gu;

// Palabras del proyecto (sobre el texto normalizado). Se buscan como subcadena a propósito: más estricto,
// falla por el lado seguro, como «garantiza».
const FRASE_PERMITIDA = "clavero no ha pasado una auditoría de seguridad independiente.";
const delProyecto = [
  "auditoría de cloudflare", "independiente", "auditad", "sin vulnerabilidades", "más segura",
  "todos los fallos", "de grado militar", "irrompible", "cloudflare",
];
// «externo», «externa», «externos» y «externas» como palabra («auditad» ya cubre «auditado», «auditada»… como subcadena).
const externa = /(?<!\p{L})extern[oa]s?(?!\p{L})/u;

export function normalizar(texto) {
  return texto.toLowerCase().replace(invisibles, "").replace(espacios, " ");
}

function sinNegadoSeguro(t) {
  let s = t;
  for (const m of t.matchAll(negadoSeguro)) {
    const grupo = m[1];
    const ini = m.index + m[0].length - grupo.length;
    s = s.slice(0, ini) + " ".repeat(grupo.length) + s.slice(ini + grupo.length);
  }
  return s;
}

export function problemas(texto) {
  const t = normalizar(texto);
  const fuera = [];
  for (const b of prohibidas) if (t.includes(b)) fuera.push(`«${b}»`);
  if (limpio.test(t)) fuera.push("«limpio/a»");
  if (seguro.test(sinNegadoSeguro(t))) fuera.push("«seguro/a»");
  for (const m of t.matchAll(/garantiza/g)) {
    if (!negacion.test(t.slice(0, m.index))) fuera.push("«garantiza» sin «no»");
  }
  const p = t.split(FRASE_PERMITIDA).join(" ");
  for (const w of delProyecto) if (p.includes(w)) fuera.push(`«${w}»`);
  if (externa.test(p)) fuera.push("«externo/a»");
  return fuera;
}

// Texto visible de un HTML: sin <style>, sin etiquetas y con las pocas entidades que usa.
export function textoDeHtml(html) {
  return html
    .replace(/<style[\s\S]*?<\/style>/g, " ")
    .replace(/<[^>]+>/g, " ")
    .replaceAll("&laquo;", "«").replaceAll("&raquo;", "»").replaceAll("&nbsp;", " ").replaceAll("&amp;", "&");
}
