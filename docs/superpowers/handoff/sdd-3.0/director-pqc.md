# El director: lo poscuántico en la 3.0

**Resumen para el dueño:** el secreto de los mensajes ya es híbrido desde la 1.2.0 y no depende solo de la curva. Lo que depende solo de Ed25519 es saber quién firma. No hay nada urgente que cambiar en la 3.0; entra una frase de honestidad en el README.

**Qué he comprobado yo y qué no**
- Leída hoy la declaración conjunta del 5-12-2026 que cita el encargo: dice lo que resume el encargo y no dice qué algoritmo.
- Leída hoy la página del esquema v3.2 de source.android.com (detalle en R31-4).
- No comprobados: el aviso del 2-12-2026 (solo prensa), las RFC 10073 y 10082, y las *features* activas de `x-wing`.
- `x-wing` 0.1.1 no es dependencia directa: entra por `hpke` 0.15.3 (`nucleo/Cargo.lock:1000`; `nucleo/Cargo.toml:54-56` del árbol de la parte 2). Sus *features* se ven con `cargo tree -e features`; conviene apuntarlo junto al dato.

## R31-1. Si Ed25519 cayera: se pierde la autoría, no el secreto

Leído en el código:
- **Sí consigue firmar como un contacto.** El remitente se reconoce solo por su Ed25519 (`vault/Contacts.kt:156-166`), así que un texto, mensaje o archivo falsificado saldría como «Verificado · De «Ana»». Es la pérdida real, y ningún cambio barato la tapa.
- **No consigue cambiar la X-Wing de un contacto sin aviso.** Una tarjeta con la misma Ed25519 y otra X-Wing da `KeysChanged` (`Contacts.kt:239`): aviso, nunca sustituye al contacto y solo se guarda como contacto nuevo, con las dos huellas a la vista (`vault/ContactsView.kt:199-207`).
- **La huella cubre las dos claves y la suite** (`crypto/pk/Identity.kt:139-147`), así que comparar huellas descubre el cambio.
- **La firma de la tarjeta nunca fue lo que autentica a un contacto.** Es la de su propia clave (`crypto/pk/Card.kt`, `cardBytes`). Hoy cualquiera puede hacer una tarjeta con el mismo nombre y sus claves, y recibe ese mismo aviso (paso 5, `Contacts.kt:244-247`). Romper Ed25519 no añade nada a ese ataque.
- **No consigue leer nada.** El cifrado es HPKE en modo base sobre X-Wing; Ed25519 no entra en la clave. Tampoco afecta a la bóveda. Una firma falsa exige un atacante activo y no es retroactiva.
- La firma de un mensaje cubre las dos claves del destinatario (`crypto/pk/Message.kt:140`).

**Decisión:** ningún cambio de código en la 3.0 por este motivo; lo que el encargo propone ya existe. Sí entra una frase en «Lo que no protege» del README (abajo, para el Abogado).

**Candidato para después de la 3.0, con decisión del dueño:** que una tarjeta con claves cambiadas no nazca «verificada» ni por QR (hoy sí, `ContactsView.kt:215-219`). Cambia comportamiento y textos, y no depende de Ed25519.

**Coste si me equivoco:** si saliera un ataque práctico a Ed25519 antes de las firmas híbridas, la marca «Verificado» de lo firmado dejaría de valer hasta la versión siguiente. El secreto de los mensajes seguiría en pie.

## R31-2. Las firmas híbridas no entran en la 3.0; pasan a ser lo primero de después

- **Por qué no en la 3.0:**
  - no hay ataque público ni se sabe a qué afecta;
  - la 3.0 no cambia formatos (el oráculo es la 2.1.2);
  - con ML-DSA-65 (clave de 1.952 bytes y firma de 3.309) la tarjeta no cabe en un QR de 2.953, y hay que rediseñar el intercambio en persona;
  - `ml-dsa` no está en `Cargo.lock` ni en la lista aprobada: pide decisión del dueño y dictamen del Abogado, y no he mirado su estado.
- **Lo que sube:** su diseño es el primero de la lista de después de la 3.0, con el Abogado al principio.
- **Vuelve a mí el mismo día** si aparece un ataque público, o una guía oficial que nombre Ed25519 o Curve25519 con un coste practicable.

**Coste si me equivoco:** el de R31-1, durante el tiempo que tarde esa versión.

## R31-3. No hay que reservar nada en el formato

- Todo dato de clave pública empieza por `SG | versión 2 | tipo | suite` (`crypto/pk/PkFormat.kt:46`); solo existe la suite 1.
- Otra suite se rechaza con «No es un dato compatible» (`PkFormat.kt:54-57`; en el núcleo, `nucleo/src/pk/mod.rs:43-48`).
- La huella ya incluye la suite. Una suite 2 es un byte nuevo.
- Las claves de una firma compuesta tienen que ser nuevas, según resume el encargo de las RFC. Eso significa identidad nueva y contactos verificados otra vez, hagamos lo que hagamos hoy.
- Si el borrador de X-Wing cambiara algún byte, también sería otra suite.

**Coste si me equivoco:** una 3.0 que reciba una tarjeta de suite 2 dirá «No es un dato compatible» en vez de «actualiza Clavero». Cambiarlo ahora separaría el núcleo del oráculo; se decide en el diseño de la suite 2.

## R31-4. El APK sigue con DP-3 (solo v2) en la 3.0; la v3.2, con la subida a `targetSdk` 37

Leído en la página de la v3.2:
- es de Android 17; las versiones anteriores saltan ese bloque;
- pide ML-DSA-65 u 87 más una clásica, con **claves nuevas** para el bloque híbrido;
- la clave actual (K0) sigue firmando un bloque v3.0 o v3.1 y es el origen del linaje, que se duplica para las dos claves nuevas;
- el paso se trata como una rotación implícita, y recomienda empezar con la capacidad de volver atrás.

Consecuencias:
- **Firmar ya con v2+v3 no facilita nada.** El linaje se crea el día del paso, desde K0, y el bloque v3 se añade ese mismo día. Añadirlo ahora cambiaría una cadena recién cerrada (`scripts/publicar/firmar.sh:37` y su comprobación de «solo v2»).
- **Lo que sí importa ya está decidido:** K0 es la clave nueva de R27 y sus dos copias. Sin ella no hay linaje.
- **Cuándo:** en la versión que suba a `targetSdk` 37 y a las *build-tools* 37, con su propio diseño corto ante el director, claves generadas por el dueño y un ensayo con claves de prueba que incluya la vuelta atrás. No lo descarto.
- No he comprobado cómo lo hace `apksigner` 37.

**Coste si me equivoco:** bajo. Solo protege en Android 17 o posterior, y el `.sha256` de la *release* no depende de la firma del APK.

## Revisión experto-seguridad-cripto
- Sin primitivas ni formatos nuevos. La confidencialidad no depende solo de la curva (X-Wing). La autenticidad sí depende solo de Ed25519, y se dice.
- Evidencia: `Contacts.kt:156-166`, `:228-250`; `Identity.kt:139-147`; `Card.kt` (`cardBytes`, `parseCard`); `Message.kt:140`, `:232`.

## Revisión Ingeniero Móvil Senior
- Firma: `firmar.sh:37` (v1, v3 y v4 desactivados) y DP-3 (plan de la parte P, línea 540). `targetSdk` 36, dato del encargo.
- La v3.2 queda ligada a la subida de `targetSdk`, con las pruebas de siempre.

## Revisión Doctor Rust PhD
- `nucleo/src/pk/mod.rs:43-48` rechaza toda suite distinta de 1 con `FormatoNoCompatible`.
- `ml-kem = "=0.3.7"` con `zeroize` (`Cargo.toml:55`); `ed25519-dalek` 3.0.0 con `zeroize` (`:56`).
- `x-wing` es transitiva; sus *features*, sin comprobar por mí.

## Textos para el Abogado Digital (revisión final)
- README, «Lo que no protege» (`README.md:81`), frase nueva: «La firma usa Ed25519, que no es poscuántica: lo diseñado para resistir a ordenadores cuánticos futuros es el cifrado, no la firma.»
- Si se repite en la app, va con la regla de `ContactsViewTest` (nunca «a prueba de cuánticos»).

## Para `progress.md` (parte pública)
- **R31-1 (director):** si Ed25519 cayera se podría firmar como un contacto (`Contacts.kt:156-166`), pero no leer nada ni cambiar la X-Wing de un contacto sin el aviso de claves cambiadas (`Contacts.kt:239`; la huella cubre las dos claves, `Identity.kt:139-147`). Sin cambios de código en la 3.0; una frase en «Lo que no protege» del README, al Abogado. Candidato posterior, con decisión del dueño: una tarjeta con claves cambiadas no nace verificada ni por QR.
- **R31-2:** las firmas híbridas no entran en la 3.0; su diseño es el primero de después, con el Abogado al principio. Vuelve al director el mismo día si hay un ataque público o una guía oficial que nombre Ed25519 o Curve25519.
- **R31-3:** no se reserva nada en el formato: la cabecera ya lleva versión y suite (`PkFormat.kt:46`), la huella incluye la suite y una firma compuesta pide claves nuevas de todos modos.
- **R31-4:** DP-3 sigue (solo v2). La v3.2 se trae al director con la subida a `targetSdk` 37 y *build-tools* 37, con claves nuevas del dueño, linaje desde la clave de R27 y ensayo con vuelta atrás.
- **Sin comprobar por el director:** el aviso del 2-12-2026, las RFC 10073 y 10082, las *features* de `x-wing` (transitiva de `hpke`) y `apksigner` 37.

**Añadido del controlador:** `cargo tree` da `x-wing` 0.1.1 con `hazmat` y `zeroize` (las activa `hpke`), y `zeroize` también en `ml-kem`, `x25519-dalek`, `sha3` y `shake`. Que borre de verdad la memoria no está medido.
