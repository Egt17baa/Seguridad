// Comprobaciones de los archivos de vídeo, imagen y subtítulos de la web (O-6 y S-7 de proceso/instalar/).

const FIRMA_PNG = Buffer.from("89504e470d0a1a0a", "hex");
const TROZOS_DE_TEXTO = new Set(["tEXt", "iTXt", "zTXt", "eXIf"]);
const RASTROS = [
  [/\/home\//, "una ruta /home/"],
  [/\/Users\//, "una ruta /Users/"],
  [/[A-Za-z]:\\/, "una ruta de Windows"],
  [/file:\/\//, "un file://"],
  [/[\w.+-]+@[\w-]+\.[A-Za-z][\w.]*/, "un correo"],
];

// Lo que delata al equipo o a la persona en los bytes de un MP4 o un PNG: rutas, correos y, en un PNG, los bloques de
// texto o EXIF. Devuelve un fallo por cada cosa encontrada.
export function problemasDeMetadatos(bytes, tipo) {
  const fuera = [];
  const texto = legible(tipo === "mp4" ? cajasSinDatos(bytes, fuera) : trozosSinDatos(bytes, fuera));
  for (const [patron, que] of RASTROS) if (patron.test(texto)) fuera.push(`lleva ${que}`);
  return fuera;
}

// Solo los tramos de 6 o más caracteres ASCII legibles, como hace `strings`: en las tablas binarias, una ruta o un
// correo «por azar» casi nunca llega a esa longitud seguida (revisión final, I-2).
function legible(latin1) {
  return (latin1.match(/[\x20-\x7e]{6,}/g) ?? []).join("\n");
}

// Los trozos de un PNG salvo IDAT (la imagen comprimida, cuyos bytes dan rutas y correos por azar), como latin1; y un
// fallo por cada bloque de texto o EXIF.
function trozosSinDatos(bytes, fuera) {
  if (!bytes.subarray(0, 8).equals(FIRMA_PNG)) {
    fuera.push("no es un PNG");
    return "";
  }
  const partes = [];
  for (let i = 8; i + 8 <= bytes.length; ) {
    const largo = bytes.readUInt32BE(i);
    const nombre = bytes.toString("latin1", i + 4, i + 8);
    if (TROZOS_DE_TEXTO.has(nombre)) fuera.push(`el PNG lleva un bloque ${nombre}`);
    if (nombre !== "IDAT") partes.push(bytes.toString("latin1", i + 8, Math.min(i + 8 + largo, bytes.length)));
    i += 12 + largo;
  }
  return partes.join("\n");
}

// Los bytes de las cajas de primer nivel de un MP4 salvo mdat (el vídeo y el audio comprimidos, cuyos bytes dan
// rutas y correos por azar), como latin1. Los metadatos (moov/udta, meta…) quedan dentro.
function cajasSinDatos(bytes, fuera) {
  if (bytes.length < 8 || bytes.toString("latin1", 4, 8) !== "ftyp") {
    fuera.push("no es un MP4");
    return "";
  }
  const partes = [];
  for (let i = 0; i + 8 <= bytes.length; ) {
    let largo = bytes.readUInt32BE(i);
    const tipo = bytes.toString("latin1", i + 4, i + 8);
    if (largo === 1 && i + 16 <= bytes.length) largo = Number(bytes.readBigUInt64BE(i + 8));
    else if (largo === 0) largo = bytes.length - i;
    if (largo < 8) {
      fuera.push("MP4 con una caja dañada");
      break;
    }
    if (tipo !== "mdat") partes.push(bytes.toString("latin1", i, Math.min(i + largo, bytes.length)));
    i += largo;
  }
  return partes.join("\n");
}

// El texto que se lee en unos subtítulos WebVTT: solo el de cada cue (lo que va tras su línea de tiempos), sin los
// bloques NOTE, STYLE y REGION, sin etiquetas y con las entidades más comunes ya leídas.
const ENTIDADES = { "&amp;": "&", "&lt;": "<", "&gt;": ">", "&nbsp;": " ", "&lrm;": "", "&rlm;": "" };
export function textoDeVtt(vtt) {
  const bloques = vtt.replace(/\r\n?/g, "\n").split(/\n{2,}/).slice(1);
  const textos = [];
  for (const b of bloques) {
    const lineas = b.split("\n");
    const t = lineas.findIndex((l) => l.includes("-->"));
    if (t < 0) continue;
    for (const l of lineas.slice(t + 1)) {
      textos.push(l.replace(/<[^>]*>/g, "").replace(/&(?:amp|lt|gt|nbsp|lrm|rlm);/g, (e) => ENTIDADES[e]));
    }
  }
  return textos.join(" ");
}
