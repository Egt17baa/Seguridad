// Genera docs/assets/og.png (1200×630) desde fuentes/og/og.html: node scripts/og.mjs
// Usa el Playwright y el Chromium ya instalados en el equipo; no se suben.
import { createRequire } from "node:module";
import { fileURLToPath, pathToFileURL } from "node:url";
import { resolve, dirname } from "node:path";

const raiz = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const { chromium } = createRequire(import.meta.url)("playwright");
const navegador = await chromium.launch();
try {
  const pagina = await navegador.newPage({ viewport: { width: 1200, height: 630 }, deviceScaleFactor: 1 });
  await pagina.goto(pathToFileURL(resolve(raiz, "fuentes/og/og.html")).href);
  await pagina.screenshot({ path: resolve(raiz, "docs/assets/og.png") });
} finally {
  await navegador.close();
}
console.log("og.png generada");
