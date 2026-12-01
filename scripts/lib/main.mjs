// Hechos de la app leídos de origin/main con git show (sin copiarlos aquí).
import { execFileSync } from "node:child_process";

export function deMain(ruta) {
  try {
    return execFileSync("git", ["show", `origin/main:${ruta}`], {
      encoding: "utf8", maxBuffer: 64 * 1024 * 1024, stdio: ["ignore", "pipe", "pipe"],
    });
  } catch {
    throw new Error(`No se puede leer origin/main:${ruta}; haz git fetch origin main`);
  }
}

// Literales de cadena de un bloque `listOf(...)` de Kotlin que sigue a `marca`.
function literalesDeLista(texto, marca) {
  const i = texto.indexOf(marca);
  if (i < 0) throw new Error(`No se encuentra «${marca}» en main`);
  const ini = texto.indexOf("listOf(", i);
  const fin = texto.indexOf("\n    )", ini);
  const bloque = texto.slice(ini + 7, fin < 0 ? undefined : fin);
  const lista = [...bloque.matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((m) => m[1]);
  if (lista.length === 0) throw new Error(`Lista vacía tras «${marca}»`);
  return lista;
}

export function versionDeLaApp() {
  const m = deMain("app/build.gradle.kts").match(/versionName\s*=\s*"([^"]+)"/);
  if (!m) throw new Error("No se encuentra versionName en main");
  return m[1];
}

export function nombresDeOtrasApps() {
  return literalesDeLista(
    deMain("app/src/test/java/app/seguridad/imports/ImportTextsTest.kt"), "private val names = listOf(");
}

export function afirmacionesAbsolutas() {
  return literalesDeLista(
    deMain("app/src/test/java/app/seguridad/tools/PublishedTextsTest.kt"), "private val absoluteClaims = listOf(");
}
