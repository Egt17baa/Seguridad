// Ayudas de check-pdf.mjs para leer trozos de un PDF (sin dependencias).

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
