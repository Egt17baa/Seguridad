// Pruebas de las comprobaciones de textos: node scripts/check-textos.test.mjs
import assert from "node:assert/strict";
import { problemas, textoDeHtml } from "./lib/palabras.mjs";
import { literalesDeLista, versionDeLaApp, nombresDeOtrasApps, afirmacionesAbsolutas } from "./lib/main.mjs";

assert.equal(problemas("es 100% seguro").length, 2);
assert.equal(problemas("no garantiza que el enlace sea seguro").length, 0);
assert.equal(problemas("Clavero no ha pasado una auditoría de seguridad independiente.").length, 0);
assert.equal(problemas("una revisión independiente").length, 1);
assert.equal(problemas("auditada").length, 1);
assert.equal(problemas("Cloudflare").length, 1);
assert.equal(problemas("limpia").length, 1);
assert.equal(problemas("Limpiar foto").length, 0);
assert.equal(problemas("una revisión externa").length, 1);
assert.equal(problemas("garantiza todo").length, 1);
assert.equal(problemas("no se garantiza").length, 0);
assert.equal(problemas("lim­pia").length, 1);
assert.equal(textoDeHtml("<p>a <b>b</b> &laquo;c&raquo;</p>").trim().replace(/\s+/g, " "), "a b «c»");
assert.match(versionDeLaApp(), /^\d+\.\d+\.\d+$/);
assert.ok(nombresDeOtrasApps().includes("bitwarden"));
assert.ok(nombresDeOtrasApps().includes("google"));
assert.ok(afirmacionesAbsolutas().includes("solo en tu móvil"));
const a = literalesDeLista('x = listOf(\n    "a", "b (c)",\n    "d",\n)\nfoo(1)', "x = listOf(");
const b = literalesDeLista('x = listOf("a", "b (c)", "d")', "x = listOf(");
assert.deepEqual(a, ["a", "b (c)", "d"]);
assert.deepEqual(b, a);
assert.throws(() => literalesDeLista('x = listOf("a"', "x = listOf("), /No se cierra/);
const modulo = await import("./check-textos.mjs"); // importar no corre ni sale
assert.ok(Array.isArray(modulo.COMPROBACIONES) && modulo.COMPROBACIONES.length >= 1);
console.log("check-textos.test: todo bien");
