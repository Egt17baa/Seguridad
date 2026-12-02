// Ayudas de check-pdf.mjs para leer trozos de un PDF (sin dependencias).
import { inflateSync } from "node:zlib";

// Los nombres de PDF con sus escapes #xx deshechos (D9 de la revisión final): «/J#61vaScript» es «/JavaScript».
export function sinEscapesDeNombres(t) {
  return t.replace(/\/[^\s/<>[\]()%{}]+/g, (n) => n.replace(/#([0-9A-Fa-f]{2})/g, (_, h) => String.fromCharCode(parseInt(h, 16))));
}

// Una cadena literal de PDF que empieza en t[i] === "(": con paréntesis anidados y los escapes \n \r \t \b \f \( \) \\,
// \ddd en octal y \ + fin de línea. Devuelve { valor, fin } (fin: el índice tras el «)» de cierre) o null si no se cierra.
export function cadenaLiteral(t, i) {
  let nivel = 0;
  let valor = "";
  const simples = { n: "\n", r: "\r", t: "\t", b: "\b", f: "\f", "(": "(", ")": ")", "\\": "\\" };
  for (let k = i; k < t.length; k++) {
    const c = t[k];
    if (c === "\\") {
      const d = t[++k];
      if (d === undefined) return null;
      if (d in simples) valor += simples[d];
      else if (/[0-7]/.test(d)) {
        let oct = d;
        while (oct.length < 3 && /[0-7]/.test(t[k + 1] ?? "")) oct += t[++k];
        valor += String.fromCharCode(parseInt(oct, 8) & 0xff);
      } else if (d === "\r") { if (t[k + 1] === "\n") k++; } else if (d !== "\n") valor += d;
    } else if (c === "(") {
      if (nivel++ > 0) valor += c;
    } else if (c === ")") {
      if (--nivel === 0) return { valor, fin: k + 1 };
      valor += c;
    } else if (nivel > 0) valor += c;
  }
  return null;
}

// Los destinos de cada /URI de un trozo de PDF, como cadena literal «(…)» o hexadecimal «<…>». Cuando /URI es el valor
// de otra clave («/S /URI», seguido de «/» o «>») no cuenta. Si no va seguido de ninguna de las dos (por ejemplo, una
// referencia indirecta «12 0 R»), sale null: quien llama falla, porque no puede ver el destino.
export function urisDe(t) {
  const fuera = [];
  // La clave, también escrita con escapes #xx («/U#52I»); el valor se lee tal cual, sin deshacer nada en él.
  for (const m of t.matchAll(/\/(?:U|#55)(?:R|#52)(?:I|#49)(?![A-Za-z0-9#])\s*/g)) {
    const i = m.index + m[0].length;
    if (t[i] === "(") {
      const c = cadenaLiteral(t, i);
      fuera.push(c === null ? null : c.valor);
    } else if (t[i] === "<" && t[i + 1] !== "<") {
      const fin = t.indexOf(">", i);
      if (fin < 0) { fuera.push(null); continue; }
      let hex = t.slice(i + 1, fin).replace(/\s+/g, "");
      if (!/^[0-9A-Fa-f]*$/.test(hex)) { fuera.push(null); continue; }
      if (hex.length % 2 === 1) hex += "0";
      fuera.push(Buffer.from(hex, "hex").toString("latin1"));
    } else if (t[i] === "/" || t[i] === ">" || i >= t.length) {
      // «/S /URI»: aquí /URI es el valor (el tipo de acción), no la clave del destino.
    } else fuera.push(null);
  }
  return fuera;
}

// Parte un PDF en los bytes fuera de los flujos Flate y cada flujo Flate descomprimido (un flujo con Flate puede esconder
// lo que el texto crudo no enseña). Los bytes comprimidos de un flujo que sí se descomprime no se miran tal cual: son
// datos binarios donde «C:\» o «/JS» pueden salir por azar. Un flujo que no se descomprime (otro filtro, como una imagen
// JPEG) se queda en los bytes crudos, por el lado seguro. Lo que va después del final del flujo zlib y antes de
// «endstream» (inflateSync lo descarta sin avisar) también se queda en los bytes crudos: el corte va donde acaba zlib
// (engine.bytesWritten), no en «endstream» (regresión que vio el director en la ronda 2).
export function partirFlujos(bytes) {
  const crudo = bytes.toString("latin1");
  const inflados = [];
  let sinFlate = "";
  let desde = 0;
  for (const m of crudo.matchAll(/stream\r?\n/g)) {
    const ini = m.index + m[0].length;
    if (ini < desde) continue;
    const fin = bytes.indexOf("endstream", ini);
    if (fin < 0) continue;
    try {
      const r = inflateSync(bytes.subarray(ini, fin), { info: true });
      inflados.push(r.buffer.toString("latin1"));
      sinFlate += `${crudo.slice(desde, ini)} `;
      desde = ini + r.engine.bytesWritten;
    } catch { /* no es un flujo Flate: se queda en los bytes crudos */ }
  }
  sinFlate += crudo.slice(desde);
  return { sinFlate, inflados };
}

// Los filtros de flujo que admite el manual: Flate (lo que escribe Chromium) y DCT (JPEG). Cualquier otro (/LZWDecode,
// /ASCIIHexDecode, /JBIG2Decode, /Crypt…) puede esconder bytes que esta comprobación no descomprime. Se mira con los
// escapes #xx deshechos, como valor suelto o dentro de una lista; un valor que no es un nombre ni una lista de nombres
// (por ejemplo, una referencia indirecta «7 0 R») tampoco se puede comprobar.
export const FILTROS_PERMITIDOS = ["FlateDecode", "DCTDecode"];
export function filtrosNoPermitidos(t) {
  const fuera = [];
  const s = sinEscapesDeNombres(t);
  for (const m of s.matchAll(/\/Filter(?![A-Za-z0-9#])\s*/g)) {
    const i = m.index + m[0].length;
    let valores;
    if (s[i] === "/") valores = [s.slice(i).match(/^\/([^\s/<>[\]()%{}]*)/)[1]];
    else if (s[i] === "[") {
      const fin = s.indexOf("]", i);
      const dentro = fin < 0 ? null : s.slice(i + 1, fin).trim();
      if (dentro === null || !/^(?:\/[^\s/<>[\]()%{}]+\s*)*$/.test(dentro)) { fuera.push("un /Filter del PDF no es un nombre ni una lista de nombres"); continue; }
      valores = [...dentro.matchAll(/\/([^\s/<>[\]()%{}]+)/g)].map((x) => x[1]);
    } else { fuera.push("un /Filter del PDF no es un nombre ni una lista de nombres"); continue; }
    for (const v of valores) if (!FILTROS_PERMITIDOS.includes(v)) fuera.push(`filtro de flujo no permitido: /${v}`);
  }
  return fuera;
}

// Cadenas que no pueden salir tal cual, y nombres de PDF que no pueden salir como nombre entero (así «/JSON» no es «/JS»).
export const CADENAS = ["file://", "/home/", "/Users/", "C:\\", "127.0.0.1", "localhost"];
export const NOMBRES = [
  "JavaScript", "JS", "AcroForm", "EmbeddedFile", "Launch", "OpenAction", "AA", "GoToR", "GoToE", "RichMedia",
  "SubmitForm", "ImportData", "XFA", "Encrypt",
];
const URI_PERMITIDA = /^https:\/\/(?:egt17baa\.github\.io\/Seguridad|github\.com\/Egt17baa\/Seguridad)(?:[/#?]|$)/;
export function uriPermitida(u) {
  return URI_PERMITIDA.test(u);
}

// Lo que check-pdf mira en los bytes del PDF (fuera de los flujos Flate y dentro de cada uno, descomprimido): las cadenas,
// los nombres (con sus escapes #xx deshechos, D9: «/J#61vaScript» es «/JavaScript»), los flujos de objetos, los filtros y
// cada /URI. Devuelve la lista de fallos.
export function problemasDeBytes(bytes) {
  const fallos = [];
  const { sinFlate, inflados } = partirFlujos(bytes);
  const trozos = [sinFlate, ...inflados];
  for (const c of CADENAS) if (trozos.some((t) => t.includes(c))) fallos.push(`los bytes contienen «${c}»`);
  const conNombres = trozos.map(sinEscapesDeNombres);
  for (const n of NOMBRES) {
    if (conNombres.some((t) => new RegExp(`/${n}(?![A-Za-z0-9])`).test(t))) fallos.push(`los bytes contienen el nombre /${n}`);
  }
  if (conNombres.some((t) => /\/ObjStm(?![A-Za-z0-9])/.test(t))) {
    fallos.push("hay flujos de objetos (/ObjStm): mira el PDF a mano, esta comprobación no ve dentro de ellos");
  }
  for (const t of trozos) fallos.push(...filtrosNoPermitidos(t));
  // Todo enlace del PDF va al sitio o al repositorio: cadenas literales (con \) y demás escapes) y hexadecimales (CR-9).
  for (const t of trozos) {
    for (const u of urisDe(t)) {
      if (u === null) fallos.push("un /URI del PDF no lleva su destino como cadena: no se puede comprobar");
      else if (!uriPermitida(u)) fallos.push(`enlace del PDF no permitido: ${u}`);
    }
  }
  return fallos;
}
