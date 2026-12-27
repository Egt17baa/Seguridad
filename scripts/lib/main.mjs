// Hechos de la app leídos de origin/main con git show (sin copiarlos aquí).
import { execFileSync } from "node:child_process";

// Los bytes de origin/main:<ruta>, tal cual (sin decodificar ni volver a codificar: D8 de la revisión final).
export function bytesDeMain(ruta) {
  try {
    return execFileSync("git", ["show", `origin/main:${ruta}`], {
      maxBuffer: 64 * 1024 * 1024, stdio: ["ignore", "pipe", "pipe"],
    });
  } catch {
    throw new Error(`No se puede leer origin/main:${ruta}; haz git fetch origin main`);
  }
}

export function deMain(ruta) {
  return bytesDeMain(ruta).toString("utf8");
}

// Literales de cadena de un `listOf(...)` de Kotlin que sigue a `marca`: de `listOf(` a su `)` de cierre,
// saltando las cadenas entre comillas; sin depender de la sangría.
// Solo admite listas de literales de cadena simples (sin comentarios, literales de carácter ni plantillas dentro).
export function literalesDeLista(texto, marca) {
  const i = texto.indexOf(marca);
  if (i < 0) throw new Error(`No se encuentra «${marca}» en main`);
  const ini = texto.indexOf("listOf(", i);
  if (ini < 0) throw new Error(`No se encuentra listOf( tras «${marca}»`);
  const lista = [];
  let nivel = 0;
  for (let k = ini + 6; k < texto.length; k++) {
    const c = texto[k];
    if (c === '"') {
      let v = "";
      k++;
      while (k < texto.length && texto[k] !== '"') {
        if (texto[k] === "\\") v += texto[k++];
        v += texto[k++];
      }
      lista.push(v);
    } else if (c === "(") nivel++;
    else if (c === ")" && --nivel === 0) {
      if (lista.length === 0) throw new Error(`Lista vacía tras «${marca}»`);
      return lista;
    }
  }
  throw new Error(`No se cierra el listOf( tras «${marca}»`);
}

export function versionDeLaApp() {
  const m = deMain("app/build.gradle.kts").match(/versionName\s*=\s*"([^"]+)"/);
  if (!m) throw new Error("No se encuentra versionName en main");
  return versionDescargable(m[1]);
}

// La versión que se puede descargar: la de main, salvo una cuya release se publicó sin APK. Solo la 2.1.3
// (8-12-2026, docs/PUBLICAR.md de main): hasta la 3.0, la web y el manual siguen siendo los de la 2.1.2.
export function versionDescargable(deMain) {
  return deMain === "2.1.3" ? "2.1.2" : deMain;
}

export function nombresDeOtrasApps() {
  return literalesDeLista(
    deMain("app/src/test/java/app/seguridad/imports/ImportTextsTest.kt"), "private val names = listOf(");
}

export function afirmacionesAbsolutas() {
  return literalesDeLista(
    deMain("app/src/test/java/app/seguridad/tools/PublishedTextsTest.kt"), "private val absoluteClaims = listOf(");
}
