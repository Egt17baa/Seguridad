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
  if (tipo === "png") {
    if (bytes.subarray(0, 8).equals(FIRMA_PNG)) {
      for (let i = 8; i + 8 <= bytes.length; ) {
        const largo = bytes.readUInt32BE(i);
        const nombre = bytes.toString("latin1", i + 4, i + 8);
        if (TROZOS_DE_TEXTO.has(nombre)) fuera.push(`el PNG lleva un bloque ${nombre}`);
        i += 12 + largo;
      }
    } else {
      fuera.push("no es un PNG");
    }
  }
  const texto = tipo === "mp4" ? cajasSinDatos(bytes, fuera) : bytes.toString("latin1");
  for (const [patron, que] of RASTROS) if (patron.test(texto)) fuera.push(`lleva ${que}`);
  return fuera;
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

// El texto que se lee en unos subtítulos WebVTT: sin la cabecera, los números de pista, los tiempos ni las etiquetas.
export function textoDeVtt(vtt) {
  const lineas = vtt.replace(/\r/g, "").split("\n").slice(1);
  return lineas
    .filter((l) => l.trim() !== "" && !l.includes("-->") && !/^\d+$/.test(l.trim()) && !/^NOTE\b/.test(l))
    .map((l) => l.replace(/<[^>]*>/g, ""))
    .join(" ");
}
