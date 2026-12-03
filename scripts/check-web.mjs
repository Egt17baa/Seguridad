// Comprobaciones de docs/index.html en el navegador: node scripts/check-web.mjs <carpeta-de-capturas>
// Sirve docs/ en 127.0.0.1 con un servidor propio y usa el Playwright y el Chromium ya instalados (no se suben).
// axe-core (MPL-2.0) tampoco se sube: si AXE_DIR apunta a una instalación (npm i --prefix "$AXE_DIR" axe-core), se usa.
// Sale con 1 si algo falla.
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { readFile, mkdir, stat } from "node:fs/promises";
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { resolve, dirname, extname, join, sep } from "node:path";

const raiz = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const docs = join(raiz, "docs");
const salida = process.argv[2];
if (!salida) {
  console.error("Uso: node scripts/check-web.mjs <carpeta-de-capturas>");
  process.exit(2);
}
await mkdir(salida, { recursive: true });

const tipos = {
  ".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8", ".png": "image/png",
  ".svg": "image/svg+xml", ".pdf": "application/pdf", ".txt": "text/plain; charset=utf-8",
  ".mp4": "video/mp4", ".vtt": "text/vtt; charset=utf-8",
};

// Servidor mínimo: solo GET de archivos bajo docs/, sin listar carpetas.
const servidor = createServer(async (req, res) => {
  try {
    const ruta = decodeURIComponent(new URL(req.url, "http://127.0.0.1").pathname);
    let archivo = resolve(docs, `.${ruta}`);
    if (archivo !== docs && !archivo.startsWith(docs + sep)) throw new Error("fuera");
    if ((await stat(archivo)).isDirectory()) archivo = join(archivo, "index.html");
    const cuerpo = await readFile(archivo);
    res.writeHead(200, { "Content-Type": tipos[extname(archivo)] ?? "application/octet-stream" });
    res.end(cuerpo);
  } catch {
    res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("no existe");
  }
});
await new Promise((r) => servidor.listen(0, "127.0.0.1", r));
const base = `http://127.0.0.1:${servidor.address().port}/`;

const { chromium } = createRequire(import.meta.url)("playwright");
const navegador = await chromium.launch();
const fallos = [];
const falla = (m) => fallos.push(m);
const ANCHOS = [320, 375, 768, 1280, 1920];

// Abre la página en un contexto nuevo y vigila peticiones, respuestas y consola.
async function abrir({ ancho = 1280, alto = 900, esquema = "light", movimiento = "no-preference", escala = 1 } = {}) {
  const contexto = await navegador.newContext({
    viewport: { width: ancho, height: alto }, deviceScaleFactor: escala, colorScheme: esquema, reducedMotion: movimiento,
  });
  const pagina = await contexto.newPage();
  const donde = `${ancho}px ${esquema} ${movimiento}`;
  pagina.on("request", (r) => {
    const u = new URL(r.url());
    if (u.protocol !== "data:" && u.hostname !== "127.0.0.1") falla(`[${donde}] petición fuera de 127.0.0.1: ${r.url()}`);
  });
  pagina.on("response", (r) => {
    if (r.status() >= 400) falla(`[${donde}] ${r.status()} en ${r.url()}`);
  });
  pagina.on("console", (m) => {
    if (m.type() === "error" || m.type() === "warning") falla(`[${donde}] consola (${m.type()}): ${m.text()}`);
  });
  pagina.on("pageerror", (e) => falla(`[${donde}] error en la página: ${e.message}`));
  await contexto.route((url) => url.hostname !== "127.0.0.1", (ruta) => ruta.abort());
  await pagina.goto(base, { waitUntil: "load" });
  return { contexto, pagina, donde };
}

const desborda = (p) => p.evaluate(() => {
  const d = document.documentElement;
  return d.scrollWidth > window.innerWidth ? `${d.scrollWidth} > ${window.innerWidth}` : null;
});

try {
  // 1. Lo que la web promete: nada guardado, ningún script, enlaces internos con destino, foco al saltar.
  {
    const { contexto, pagina, donde } = await abrir();
    const cookies = await contexto.cookies();
    if (cookies.length > 0) falla(`[${donde}] hay cookies: ${cookies.map((c) => c.name).join(", ")}`);
    const estado = await pagina.evaluate(async () => ({
      local: localStorage.length,
      sesion: sessionStorage.length,
      idb: indexedDB.databases ? (await indexedDB.databases()).length : 0,
      scripts: document.querySelectorAll("script").length,
      sinDestino: [...document.querySelectorAll('a[href^="#"]')]
        .map((a) => a.getAttribute("href"))
        .filter((h) => h.length < 2 || !document.getElementById(decodeURIComponent(h.slice(1)))),
      h1: document.querySelectorAll("h1").length,
    }));
    if (estado.local > 0) falla(`[${donde}] localStorage no está vacío`);
    if (estado.sesion > 0) falla(`[${donde}] sessionStorage no está vacío`);
    if (estado.idb > 0) falla(`[${donde}] hay bases de IndexedDB`);
    if (estado.scripts > 0) falla(`[${donde}] hay ${estado.scripts} <script>`);
    for (const h of estado.sinDestino) falla(`[${donde}] el enlace ${h} no tiene destino`);
    if (estado.h1 !== 1) falla(`[${donde}] hay ${estado.h1} h1 (uno solo)`);
    await pagina.keyboard.press("Tab");
    const foco = await pagina.evaluate(() => document.activeElement?.getAttribute("href"));
    if (foco !== "#contenido") falla(`[${donde}] el primer Tab no va a «Saltar al contenido» (${foco})`);
    // Un enlace a un archivo propio que no está en docs/ es un fallo (CR-3).
    const propios = await pagina.evaluate(() =>
      [...document.querySelectorAll("a[href]")].map((a) => a.getAttribute("href")).filter((h) => !/^(#|https?:|mailto:)/.test(h)));
    for (const h of new Set(propios)) {
      const archivo = resolve(docs, h.split("#")[0]);
      if (!archivo.startsWith(docs + sep) || !existsSync(archivo)) falla(`[${donde}] el enlace ${h} apunta a un archivo que no está en docs/`);
    }
    await contexto.close();
  }

  // 1 bis. El vídeo de «Cómo instalarla» no se baja hasta que alguien lo reproduce (preload="none", sin autoplay):
  // ni al cargar la página ni al bajar hasta el final.
  {
    const { contexto, pagina, donde } = await abrir({ ancho: 375, alto: 800 });
    const pedidas = [];
    pagina.on("request", (r) => { if (/\/assets\/instalar\.mp4(?:$|\?)/.test(r.url())) pedidas.push(r.url()); });
    // abrir() ya cargó la página: se recarga con el oído puesto desde el principio.
    await pagina.reload({ waitUntil: "load" });
    await pagina.waitForTimeout(500);
    await pagina.evaluate(() => document.getElementById("instalar")?.scrollIntoView());
    await pagina.waitForTimeout(500);
    await pagina.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    await pagina.waitForTimeout(500);
    if (pedidas.length > 0) falla(`[${donde}] el vídeo se pide sin reproducirlo (${pedidas.length} peticiones)`);
    if (!(await pagina.$("#instalar video"))) falla(`[${donde}] no hay <video> en #instalar`);
    await contexto.close();
  }

  // 2. Nada se sale a lo ancho, también a 320 px con la letra al 150 %. Capturas en claro y oscuro.
  for (const esquema of ["light", "dark"]) {
    for (const ancho of ANCHOS) {
      const { contexto, pagina, donde } = await abrir({ ancho, esquema });
      const d = await desborda(pagina);
      if (d) falla(`[${donde}] scroll horizontal: ${d}`);
      // La captura de página entera no hace scroll: las secciones que aparecen al bajar se ven sin su animación.
      await pagina.evaluate(() => document.getAnimations().forEach((a) => a.cancel()));
      await pagina.screenshot({ path: join(salida, `web-${ancho}-${esquema === "light" ? "claro" : "oscuro"}.png`), fullPage: true });
      if (ancho === 320 && esquema === "light") {
        await pagina.evaluate(() => { document.documentElement.style.fontSize = "150%"; });
        const d150 = await desborda(pagina);
        if (d150) falla(`[${donde}, letra al 150 %] scroll horizontal: ${d150}`);
        await pagina.screenshot({ path: join(salida, "web-320-claro-150.png"), fullPage: true });
      }
      await contexto.close();
    }
  }

  // 3. Con «menos movimiento», nada se mueve.
  {
    const { contexto, pagina, donde } = await abrir({ movimiento: "reduce" });
    for (const y of [0, 1500, 3000, 99999]) {
      await pagina.evaluate((v) => window.scrollTo(0, v), y);
      const n = await pagina.evaluate(() => document.getAnimations().length);
      if (n > 0) falla(`[${donde}] hay ${n} animaciones con «menos movimiento» (scroll ${y})`);
    }
    await contexto.close();
  }

  // 4. Sin las animaciones (un navegador sin animation-timeline o anuladas), cada sección se ve.
  {
    const { contexto, pagina, donde } = await abrir();
    const ocultas = await pagina.evaluate(() => {
      for (const a of document.getAnimations()) a.cancel();
      return [...document.querySelectorAll("section")]
        .filter((s) => getComputedStyle(s).opacity !== "1")
        .map((s) => `${s.id}: ${getComputedStyle(s).opacity}`);
    });
    for (const s of ocultas) falla(`[${donde}] con las animaciones anuladas, la sección ${s} no tiene opacidad 1`);
    await contexto.close();
  }

  // 4 bis. Con las animaciones: al ir a cada sección por su enlace, o al final de la página, se ve entera.
  for (const [ancho, alto] of [[375, 700], [1280, 900], [1920, 1080]]) {
    const { contexto, pagina, donde } = await abrir({ ancho, alto });
    const ids = await pagina.evaluate(() => [...document.querySelectorAll("section.reveal")].map((s) => s.id));
    for (const id of ids) {
      await pagina.evaluate((i) => { document.documentElement.style.scrollBehavior = "auto"; location.hash = `#${i}`; }, id);
      // La línea de tiempo del desplazamiento se pone al día en los fotogramas siguientes: se espera hasta 1 s a que
      // la sección llegue a opacidad 1 (con 100 ms fijos fallaba a veces, 1 de cada 10 ejecuciones).
      await pagina.waitForFunction((i) => getComputedStyle(document.getElementById(i)).opacity === "1", id, { timeout: 1000 })
        .catch(() => {});
      const o = await pagina.evaluate((i) => getComputedStyle(document.getElementById(i)).opacity, id);
      if (o !== "1") falla(`[${donde}] al ir a #${id}, la sección tiene opacidad ${o}`);
    }
    await pagina.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    await pagina.waitForFunction(() => getComputedStyle([...document.querySelectorAll("section")].pop()).opacity === "1",
      null, { timeout: 1000 }).catch(() => {});
    const ultima = await pagina.evaluate(() => {
      const s = [...document.querySelectorAll("section")].pop();
      return `${s.id}: ${getComputedStyle(s).opacity}`;
    });
    if (!ultima.endsWith(": 1")) falla(`[${donde}] al final de la página, la última sección (${ultima}) no se ve entera`);
    await contexto.close();
  }

  // 5. Captura para el dueño: 1280 px, claro, escala 2.
  {
    const { contexto, pagina } = await abrir({ escala: 2 });
    await pagina.evaluate(() => document.getAnimations().forEach((a) => a.cancel()));
    await pagina.screenshot({ path: join(salida, "dueño-1280-claro.png"), fullPage: true });
    await contexto.close();
  }

  // 6. axe-core, si está instalado aparte.
  const axe = process.env.AXE_DIR ? join(process.env.AXE_DIR, "node_modules/axe-core/axe.min.js") : null;
  if (axe && existsSync(axe)) {
    const fuente = readFileSync(axe, "utf8");
    for (const [ancho, esquema] of [[1280, "light"], [1280, "dark"], [375, "light"], [375, "dark"]]) {
      const { contexto, pagina, donde } = await abrir({ ancho, esquema, movimiento: "reduce" });
      // Para que axe vea el texto de los desplegables, se abren todos.
      await pagina.evaluate(() => document.querySelectorAll("details").forEach((d) => { d.open = true; }));
      await pagina.evaluate(fuente);
      const r = await pagina.evaluate(() =>
        window.axe.run(document, { runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"] } }));
      for (const v of r.violations) {
        falla(`[${donde}] axe ${v.id} (${v.impact}): ${v.nodes.slice(0, 3).map((n) => n.target.join(" ")).join(" | ")}`);
      }
      if (r.incomplete.length > 0) {
        console.log(`[${donde}] axe, a revisar a mano: ${r.incomplete.map((i) => `${i.id} (${i.nodes.length})`).join(", ")}`);
      }
      await contexto.close();
    }
  } else {
    console.log("axe-core no está instalado (AXE_DIR): no se comprueba; no falla por eso.");
  }
} finally {
  await navegador.close();
  servidor.close();
}

if (fallos.length > 0) {
  for (const f of fallos) console.error(f);
  console.error(`${fallos.length} fallo(s)`);
  process.exit(1);
}
console.log(`check-web: todo bien (capturas en ${salida})`);
