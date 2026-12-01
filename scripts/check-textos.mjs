// Comprobaciones de textos de la web: node scripts/check-textos.mjs (sale con 1 si algo falla).
import { readFileSync, realpathSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { deMain } from "./lib/main.mjs";

// La política de la web es la de main, byte a byte.
function comprobarPolitica() {
  const ruta = "docs/privacidad.html";
  let mia;
  try {
    mia = readFileSync(ruta);
  } catch (e) {
    if (e.code === "ENOENT") return [`${ruta} falta (la copia de la política tiene que estar en esta rama)`];
    return [`${ruta} no se puede leer (${e.code ?? e.message})`];
  }
  const suya = Buffer.from(deMain(ruta), "utf8");
  return mia.equals(suya) ? [] : [`${ruta} no es idéntico al de origin/main`];
}

// Las tareas siguientes añaden aquí sus funciones; cada una devuelve la lista de fallos.
export const COMPROBACIONES = [comprobarPolitica];

// Solo al ejecutarlo directamente: importarlo no corre nada ni sale.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  let fallos = 0;
  for (const c of COMPROBACIONES) {
    for (const f of c()) {
      console.error(`${c.name}: ${f}`);
      fallos++;
    }
  }
  if (fallos > 0) {
    console.error(`${fallos} fallo(s)`);
    process.exit(1);
  }
  console.log("check-textos: todo bien");
}
