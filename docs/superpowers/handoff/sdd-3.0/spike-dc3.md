# El *spike* de DC-3: la clave pública en Rust contra Bouncy Castle (tarea 2.0)

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.0», con R16-1, R16-2, R16-3, R16-10 y R16-11 del director (`director-parte-2-plan.md`) y R-3 del Abogado (`abogado-parte-2-inicio.md`).

## 1. Criterios, fijados antes de medir

Este apartado entra en su propio commit, antes de escribir el código del *spike*, y no se cambia después. Bouncy Castle es siempre `bcprov-jdk18on` 1.87, el de la 2.1.2.

| # | Pasa si | Si no pasa |
|---|---|---|
| **S0** versiones | Con `ml-kem` `=0.3.7`, `hpke` 0.15.3, `x-wing` 0.1.1, `ed25519-dalek` 3.0.0, `x25519-dalek` 3.0.0, `curve25519-dalek` 5.1.0 y `unicode-normalization` 0.1.26 `cargo` resuelve, y ninguna de las versiones de la `.so` tiene hoy un aviso en OSV ni en RUSTSEC | Para y vuelve al director |
| **S1** X-Wing | El vector A.5 y 1 000 semillas al azar: misma clave pública (1 216 bytes), mismo `enc` (1 120) con el mismo `ikmE` y mismo secreto compartido, encapsulando uno y abriendo el otro, en las dos direcciones | Vuelve al director (el plan prevé componer X-Wing por DC-3; no lo hace el *spike*) |
| **S2** HPKE | Con esas 1 000: mismo cifrado con AAD de 0, 5 y 1 125 bytes, misma exportación de 32 bytes, y cada uno abre lo del otro | Igual |
| **S3** entradas malas | El mismo sí o no que Bouncy Castle **en la operación entera** (cifrar para esa clave; abrir ese `enc`): los 7 puntos de orden pequeño de X25519, en `enc` y en la clave pública, con el bit alto a 0 y a 1; coordenadas X25519 no canónicas que no son de orden pequeño; `enc` y clave de un byte menos y uno más; 100 claves ML-KEM con un coeficiente fuera de rango, y los límites 3 328, 3 329 y 4 095; `enc`, cifrado y AAD con un bit cambiado. Donde los dos aceptan, el mismo resultado byte a byte | Se dice qué comprobación falta; decide el director |
| **S4a** firmas del oráculo | 10 000 firmas puras y 10 000 *ph* de Bouncy Castle, de semillas y mensajes al azar: Rust firma lo mismo byte a byte y `verify_strict` (y su equivalente de *ph*) las acepta **todas** | **Una sola rechazada: para** |
| **S4b** frontera | En los casos frontera, puros y *ph*, `verify_strict` más clave canónica **nunca** acepta algo que Bouncy Castle rechace. Toda línea que Bouncy Castle acepta y Rust rechaza tiene A o R de orden pequeño o mixto, calculado sobre los puntos y no sacado del nombre del caso | Un caso de más, u otra categoría: para |
| **S4c** API de *ph* | `ed25519-dalek` 3.0.0 trae la verificación estricta de Ed25519ph con contexto | Para |
| **S5** compila | Las tres ABI de Android con el NDK fijado, sobre una copia de `nucleo/` que usa de verdad los crates; `cargo deny --locked check` en verde; la `.so` crece como mucho 600 KB (614 400 bytes) por ABI | Con más de 600 KB decide el director; si una ABI no compila, para |

**Se apunta, sin sí o no** (R16-11, R-3): qué versión de `draft-ietf-hpke-pq` da los bytes de la 2.1.2 y si la 05 los cambia.

**Fuera:** S6, la velocidad (R16-1).
