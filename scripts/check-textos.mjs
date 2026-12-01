// Comprobaciones de textos de la web: node scripts/check-textos.mjs (sale con 1 si algo falla).
import { existsSync, readFileSync } from "node:fs";
import { deMain } from "./lib/main.mjs";

// La política de la web es la de main, byte a byte.
function comprobarPolitica() {
  const ruta = "docs/privacidad.html";
  if (!existsSync(ruta)) return [];
  const mia = readFileSync(ruta);
  const suya = Buffer.from(deMain(ruta), "utf8");
  return mia.equals(suya) ? [] : [`${ruta} no es idéntico al de origin/main`];
}

// Las tareas siguientes añaden aquí sus funciones; cada una devuelve la lista de fallos.
export const COMPROBACIONES = [comprobarPolitica];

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
