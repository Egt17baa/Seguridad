# Tarea 3.11: revisión

## Veredicto

**Se une con arreglos.** No hay nada Crítico ni Alto.

- No he encontrado interbloqueos, resultados tardíos ni pérdida de datos en el uso que describe el plan.
- La fidelidad con la 2.1.2 al abrir, importar, crear y cambiar la maestra es correcta en todo lo que he contrastado.
- Antes de unir: M1 y M2. Los bajos van en la misma ronda, por la regla de los detalles menores. B1, B2 y B4 tienen que estar antes de que la 3.12 ponga el puente.

**Método.** Solo lectura: no he ejecutado nada ni cambiado ningún archivo. Las cifras del informe del autor (cargo, Miri, *fuzz*, `SesionDiferencialTest`) son suyas y no las he reproducido. Lo «comprobado» es lo que se sigue del código leído. Cada punto lleva la prueba que lo demostraría.

**Rutas.** Salvo que se diga otra, `sesion.rs`, `cambios.rs`, `limites.rs` y `json_leer.rs` están en `/home/user/clavero-parte-3r/nucleo/src/boveda/`, y el oráculo en `/home/user/clavero-parte-3r/app/src/test/java/app/seguridad/oraculo/`.

## Defectos comprobados

### Media

**M1. Un sitio `Bloqueada` cuya sesión ya se destruyó no se recupera nunca al reservar** (`sesion.rs:863-865`)
- **Causa.** `reservar_numero` solo suelta las `Bloqueada` con `!s.sesion.is_empty()`. Si la sesión la borró quien tenía el turno, el sitio queda ocupado hasta que llegue `soltar(id)`. Eso pasa con un bloqueo a mitad (`:1063-1065`), un *panic* (`:797-806`) o una sesión `acabada` (`:1069-1073`, `:1132-1136`, `:1162-1166`).
- **Precondición.** Que `soltarLuego()` no se pueda lanzar, cuatro veces en el mismo proceso y con el turno ocupado.
- **Efecto.** `ARGUMENTO_INVALIDO` en toda apertura hasta reiniciar la app.
- **Contradice el plan** (línea 1242): «Si no se puede lanzar, la clave ya cayó en `bloquear`, y la siguiente apertura suelta el sitio». Hoy solo es cierto con el turno libre.
- **Segundo camino.** `soltar(id)` desde el propio turno (`:1213-1215`) vuelve sin apuntar nada, y `Libera` (`:811-816`) solo quita `en_uso`. El test `un_turno_por_hilo` (`:2326-2332`) necesita un segundo `soltar`.
- **Mitigación mínima.** Apuntar en `Sitio` que ya tuvo sesión y que se pidió soltarlo. Que `reservar_numero` recupere toda `Bloqueada` que ya la tuvo, sin turno ni pendiente. Los números solo reservados siguen como hoy, porque su apertura puede estar en curso (`:2501`).
- **Prueba.** Cuatro veces: `abrir`, y `con(id, |_| { t.bloquear(id, false); Ok(()) })`. La quinta reserva debe ir bien; hoy espero `Err(ArgumentoInvalido)`.

**M2. `bloquear_durante_soltar_24_mib` no detecta el fallo que da sentido al test** (`sesion.rs:2463-2487`)
- **Causa.** Si `soltar` tuviera el cerrojo durante el `Drop` de 24 MiB, el bucle de `:2472` se pararía en `marca()`, que toma ese mismo cerrojo. Saldría con `None`, y `bloquear` se mediría cuando ya no queda nada.
- Con el código bueno también puede medir después de acabar, y además se queda con la mejor de tres vueltas (`:2485`).
- **Lo que queda sin prueba.** «Con el cerrojo tomado nunca se suelta una sesión». Es lo que protege al hilo principal.
- **Mitigación mínima.** Aceptar una vuelta solo si se vio `Some(Marca::Bloqueada)` antes y después de medir, y exigir al menos una vuelta válida. Añadir el mismo caso con `reservar_numero`, que también suelta sesiones (`:866-868`).
- **Prueba.** Mutante: en `soltar`, mover `drop(t)` detrás de soltar `turno.sesion`. Hoy espero que el test siga en verde.

### Baja

**B1. Se puede confirmar un borrador cuyos bytes no salieron** (`sesion.rs:181-187`, `:194`, `:1060`)
- Si `f` llama a `entregar` y después falla (por ejemplo, `SinMemoria` al crear el `byte[]`), `ejecutar` no lo apunta como entregado. Pero el borrador ya tiene `sellado: None`, y con `Libre` `Sesion::confirmar` lo acepta.
- **Precondición.** Que Kotlin confirme sin haber escrito. El plan (línea 206) pide que la envoltura descarte.
- **Efecto.** La memoria queda por delante del disco. Con otra maestra, se daría por cambiada y el disco tendría la vieja. Si nadie descarta, toda edición posterior da `CAMBIO_MIENTRAS`.
- **Mitigación.** En `ejecutar`, si `r` es error y `s.entregado` es `Some(n)`, llamar ahí a `s.descartar(n)` y leer `acabada` después.
- **Prueba.** Continuar `lo_que_no_sale_no_se_ha_entregado` (`:2606`) con `confirmar(id, 2)` antes de bloquear. Hoy espero `Ok(())`.

**B2. `meter` admite otra sesión en un número que ya la tuvo** (`sesion.rs:902-908`)
- Con `Cerrando` y los bytes entregados, la sesión ya se borró y el sitio está vacío, así que `meter` entra y el número revive para el guardado en curso.
- **Precondición.** Usar dos veces el mismo id en una `sesionNueva*`.
- **Mitigación.** Rechazar si el sitio ya tuvo sesión (la señal de M1).
- **Prueba.** `abrir`, `bloquear(id, true)`, `cambiar`, `meter(id, otra)`. Hoy espero `Ok(())`.

**B3. Con un borrador puede haber huecos llenos que no son de ningún estado** (`sesion.rs:142-171`; `limites.rs:448-505`)
- Cuando `ajustar` recorta una entrada recién cambiada, `sustituir` pone la recortada en otro hueco y deja la anterior.
- I-2 se cumple tal como está escrita: tras confirmar, descartar o fallar, se vacían.
- Son falsos, en cambio, los comentarios de `:48-49` y `:230`. Mientras dura el borrador hay una copia de más de los secretos.
- `adjuntos()` puede dar repetidos, pero nunca de menos: no se pierde ningún archivo.
- **Mitigación.** Tras apuntar el borrador, `vaciar(almacen, &de_quien, DEL_DISCO | DEL_BORRADOR)`. No reserva.
- **Prueba.** Editar una entrada con 20 versiones y contar los huecos llenos antes de confirmar.

**B4. Hay dos `DENTRO` distintos** (`sesion.rs:759-762`, `nucleo/src/manejador.rs:29-32`)
- Deja de ser cierto lo de `manejador.rs:15`: «Un hilo tiene como mucho un turno, de cualquier tabla». Un hilo puede anidar `Sesiones::con` y `Tabla::con` sin recibir `Interno`.
- **Mitigación.** Una sola marca por hilo para los dos módulos, con un test que anide en los dos órdenes.

**B5. `con` y `con_adjuntos` dan `&mut Sesion`, y son de lectura** (`sesion.rs:1084-1090`, `:1103-1109`)
- Si una entrada de la 3.12 preparara o entregara por `con` y llegara `Cerrando`, los bytes se perderían, la sesión se borraría, y quedaría apuntado como entregado (`:1066-1068`) con salida `Bloqueada`.
- **Mitigación.** `&Sesion` en las dos, para que lo impida el compilador.

**B6. Al abrir, la marca no se mira desde que empieza a descifrar** (`sesion.rs:529-545`, `:153`)
- Con la bóveda `Bloqueada` se sigue descifrando, leyendo, escribiendo y sellando hasta 24 MiB, con la clave viva. `con_borrador` sella con `|| Ok(())`.
- Cumple la §3.2 y no sale nada tardío, porque `meter` lo rechaza.
- **Mitigación barata.** Mirarla después de `datos_de` y pasar `sigue` a `con_borrador`.

**B7. `confirmar` con un número descartado, y la documentación** (`sesion.rs:1111-1121`, `:1147-1152`)
- `descartar` no borra `sitio.entregado`. Tras descartar `n` y bloquear, `confirmar(id, n)` da `Ok(())` sin haber confirmado nada, si el sitio sigue ahí. **Mitigación.** Poner `entregado = 0`.
- «Nunca da `Bloqueada` con lo entregado» no vale después de `soltar(id)`, porque `busca` ya da `Bloqueada`. Conviene decirlo: la 3.13 tiene que confirmar antes de soltar.

**B8. `AdjuntoNuevo` no exige los topes de adjuntos** (`cambios.rs:40-41`, `:402-420`)
- La 2.1.2 los mira con el `mutex` tomado (`vault/VaultStore.kt:1428-1429`). Aquí queda en un comentario para la 3.19.
- **Criterio para la 3.19.** Mirar el número y la suma, papelera incluida, en el mismo turno que `preparar`. Si no, una bóveda podría pasar de 50 MB y sus copias se rechazarían.

## Vectores teóricos

- **Interbloqueo entre tablas.** Con B4 sin arreglar, dos hilos que aniden sesión y manejador en órdenes contrarios se esperarían para siempre. Hoy nadie anida. Vigilar `identidadNuevaDeSesion` y `contactoComprobar`.
- **`descartar` contra `bloquear(true)`.** `descartar` baja `pendiente` antes de tener el turno (`:1147-1150`). Un bloqueo en ese hueco deja `Cerrando` en vez de `Bloqueada`, con la clave viva hasta `acabar`. Depende de que Kotlin tenga su `finally`.
- **Una llamada en `Cerrando` que no entrega** (`None` o error) deja la clave viva hasta `acabar`. Es lo que dice la §3.2.
- **`sucesos` se dice antes de escribir.** `vaciadas` y `subida` solo son verdad si el borrador se confirma.

## 1. Concurrencia: lo que se sostiene

- **Un solo cerrojo y ningún atómico en producción.** No hay orden de cerrojos dentro del módulo ni `Ordering` que revisar.
- **El cerrojo no se tiene** al derivar, cifrar, entregar ni soltar una sesión (`:774-794`, `:868`, `:884-890`, `:1175-1198`).
- **Marca.** Solo avanza (`:1186`). La marca final se lee bajo el mismo cerrojo que acaba el turno (`:1061-1074`), así que no se pierde ni sale un resultado tardío. Los bytes que no salen no cuentan como entregados.
- **Veneno.** `tomar` y `esperar` lo toleran. Un *panic* pasa por `Drop for Turno`, que destruye la sesión.
- **Espera sin fin.** Todo fin de turno avisa a todos, y la espera vuelve a mirar el número y la marca. La única vía que queda es la teórica de B4.
- **Números.** No se repiten. El único que puede revivir es el de B2.
- **Dos bóvedas.** Los turnos son independientes. `confirmar` contra `bloquear` va bien en los dos órdenes, y dos `soltar` a la vez también.

## 2. La clave

| Copia | Dónde | Cuándo se pone a cero |
|---|---|---|
| Sesión | `Secreto` en el montón (`Vec<Sesion>`) | En su sitio al bloquear (`:252-254`), o al soltar la sesión |
| Al abrir, importar, crear y sellar | `Zeroizing` | Al salir, también con error o *panic* |
| Otra maestra | `Maestra`, `Cambio`, `Nuevo.clave` | Al acabar el cierre de `con_borrador`, antes de volver |
| KEK | `Zeroizing` en `formato/sobre.rs` | Al salir de `abrir_clave` y `envolver_clave` |
| JSON en claro | `Zeroizing`, cifrado y descifrado en su sitio | Queda sobrescrito al sellar; al leer, al soltarlo |

- **Restos en la pila para la 3.12.** `Secreto::new(**dek)` (`:104`) y cada movimiento por valor de `Sesion`, `Maestra`, `Cambio` y `Nuevo`, que no ejecutan `Drop` en el sitio viejo. Las entradas mueven punteros; sus textos están en el montón.
- **¿Los cubre `borrar_pila`?** Solo si toda la entrada corre dentro de `trabajo` y su profundidad por 1,5 cabe en `ZONA`. No se puede afirmar leyendo. Hay que medir en `pila.rs` y `pila-puente.sh` las cuatro `sesionNueva*`, `sesionCambiar`, `sesionCambiarMaestra` y `reemplazarDatosTemporal`. Espero que no pasen de `ZONA`/1,5; si pasan, se sube según R74.
- **Hilo principal.** `bloquear` no copia la clave a la pila, así que no necesita `borrar_pila`.
- **Lo que no ven los tests.** `sin_borrar` y `borrados` solo miran el montón.

## 3. Datos

- Confirmar otro borrador da `CambioMientras` (`:192-193`), y sin entregar, `ArgumentoInvalido`, salvo B1.
- Un fallo tras `ajustar` vacía lo que no es del disco (`:158-161`).
- Tras confirmar otra maestra, `self.dek` es la vieja y `disco` el nuevo. Solo es seguro porque la tabla destruye la sesión `acabada`; conviene un comentario en `Sesion::confirmar`.
- `reemplazar` exige la revisión, y ningún hueco sale dos veces (`cambios.rs:459-482`).

## 4. Fidelidad con el oráculo

**Abrir**
- El orden es el de `unlock` (`vault/Vault.kt:432-446`): versión, coste, sal, derivar, clave.
- Una sal que no mide 16 da `ArgumentoInvalido`, como el `require` de la 2.1.2 (`crypto/Crypto.kt:247`).
- Si falta memoria al subir el coste, sale `KdfNoCabe` y se conserva el del archivo, como en `Vault.kt:612-624`.

**Importar** equivale a `readAsImported` más `checkCopyData`:

| Paso | Oráculo | Rust |
|---|---|---|
| Etiqueta si falta, y pasar a la 4 solo si no lo es | `Vault.kt:635-640` | `sesion.rs:582-588` |
| Estructura, nombres de 60, etiqueta de la bóveda | `BackupCheck.kt:297-308` | `limites.rs:588-599` |
| 24 MiB más 4 KiB | `:315-318` | `:600` |
| Etiquetas sobrantes, identidades vivas, ids, tipo personal, campos | `:271-283` | `:606-623`, `:645-689` |
| Tamaño de cada adjunto y suma | `:284-288` | `:624-636` |
| Adjuntos sin sus archivos; después, etiqueta nueva y fecha a 0 | `VaultStore.kt:1661-1663` | `:637`; `sesion.rs:593-596` |

- El detalle que gana cuando hay varios motivos es el mismo.
- La diferencia que queda es la que ya acepta R80: `comprobar_forma` mide la memoria con los tipos de Rust.

**Cambios.** `guardar`, `mover`, `papelera` y `usada` siguen a `upsert`, `withEntriesMoved`, `trash` y `withUsed`, también con ids repetidos.

**Detalle.** En `adjuntar`, con dos entradas vivas del mismo id y la primera personal, Rust da `YaNoEsta`, y la 2.1.2 usaría la siguiente no personal (`VaultStore.kt:1426`). Solo pasa con un archivo hecho a mano, e importarlo ya se rechaza.

## 5. Entradas hostiles

- Las reservas pasan por `reservar`. La profundidad y la forma se miran antes de construir nada.
- La suma de adjuntos satura. La revisión y las horas dan la vuelta, como en Kotlin.
- Las carpetas se recorren con tope, sin recursión.
- Una maestra mala, una clave envuelta mala y un archivo tocado dan el mismo `Autenticacion`.
- El tope de tamaño de `archivo` es del puente (3.12). Aquí no existe, y no debe darse por hecho.

## 6. Pruebas

**Invariantes que se pueden quitar sin que falle ningún test leído**
- Los tres `sigue()?` de `sellar` (`:295`, `:300`, `:305`): siempre se le llama con `|| Ok(())` o sin bloquear.
- Soltar la sesión fuera del cerrojo (M2).
- M1, B1, B2, B3 y B4 no tienen test.
- Un hilo que espera el turno cuando llega `bloquear` o `soltar`.
- `descartar` a la vez que `bloquear`.

**Tests que no prueban lo que dicen**
- `el_detalle_de_una_copia_mala` (`:1954-1993`) dice «no toca nada de la sesión que esté abierta», y no abre ninguna. El plan (paso 1, R80) pide «la sesión abierta intacta» en `importar_una_v3_suma_las_etiquetas…`, que tampoco la abre (`SesionDiferencialTest.kt:275-280`).
- `editar` y `aLaPapelera` (`SesionDiferencialTest.kt:308-321`) no llaman a `VaultStore`: copian su lógica en el test, y un error de lectura pasaría por los dos lados. He comparado `editar` con `VaultStore.kt:966-1000` y coincide para una entrada que ya está y no es personal.
- Entrada nueva, personal, segunda identidad y `AdjuntoNuevo` solo tienen tests en Rust con lo esperado escrito a mano.

**Plazo.** Los tests con hilos no lo tienen. Un interbloqueo colgaría la suite en vez de dar rojo. `manejador.rs` ya tiene `sin_bloqueo`: usar lo mismo.

## Las cinco preguntas abiertas

**a) La clave tarda 1,33 y 1,23 veces al importar 24 MiB.** Se puede acelerar sin riesgo; mirar la marca en medio, no.
- Con un guardado en curso el bloqueo es `Cerrando`, y la importación tiene que acabar (§3.2). La clave hace falta hasta sellar, así que no hay nada que borrar antes.
- **Dónde.** `de_utf8` y `base64` (`json_leer.rs:157-179`) pasan cada byte a `u16`, lo traducen a Base64url y lo leen de uno en uno en `leer` (`nucleo/src/formato/base64.rs:105-149`).
- **Cómo.** Para una cadena llana, grupos de 4 bytes con `as_chunks::<4>` y una tabla de 256. El último grupo y cualquier carácter raro vuelven al lector de hoy, que sigue decidiendo qué es válido. El texto es cifrado y público: no pide tiempo constante. Después, si falta, el barrido de `cadena()`.
- **Pruebas.** Diferencial y *fuzz* contra `leer_como_el_jdk`: mismos bytes, mismos errores y una sola reserva. Medir con `cargo bench --locked --bench medidas -- bloqueo`, y en arm64 con ART. Espero bajar de 1,25, pero no lo he medido.
- No impide unir, porque el tope rige «desde la puerta 1». Sí tiene que estar antes de esa puerta.

**b) `sucesos[3]`.** Aceptarlo como está: 1 si la clave se envolvió con más memoria o más pasadas. No cuenta el paso de la 2 o la 3 a la 4 sin subir el coste. Escribirlo en el plan (línea 380) y en el KDoc, y no usarlo antes de confirmar.

**c) Sin sitio en la tabla.** No hace falta otro código. Arreglado M1, solo se llega por un error de quien llama, y la fachada debe tratarlo como error interno. `SIN_MEMORIA` engañaría.

**d) `Sesiones` con métodos.** Mejor que las funciones libres, porque cada test tiene su tabla. En la 3.12, un único `static` con un guardián de fuente, y actualizar la firma de la §3.2.

**e) Segunda identidad y lo que no está.** Los dos códigos valen.
- `ARGUMENTO_INVALIDO` equivale al `check` de `VaultStore.kt:1138`, que es un `IllegalStateException`. Antes de la 3.17 o la 3.20, la fachada tiene que seguir dando el texto `ONLY_ONE_IDENTITY`. Si no puede distinguirlo de otro argumento malo, entonces sí hará falta un detalle.
- `YA_NO_ESTA` cuadra con su definición (plan, línea 118). En `addAttachment`, la 2.1.2 devuelve `false` sin lanzar: la fachada debe traducirlo.

## Resumen para el cierre

- **Resultado:** se une con arreglos (M1, M2, B1 a B7; B8 es un criterio para la 3.19).
- **Archivos y cambios:** ninguno.
- **Pruebas:** ninguna ejecutada por mí.
- **Riesgos:** la pila sin medir (3.12) y el tiempo de importar (antes de la puerta 1).
- **Decisiones pendientes:** ninguna para el dueño. Para el director, actualizar en el plan (b) y (d).

### Revisión experto-seguridad-cripto
- *Nonces* y sales nuevos del sistema en cada sellado (`sesion.rs:297-298`, `:355-368`). Si el azar falla es un error, nunca ceros.
- Cambiar la maestra cambia la clave de los datos. El coste nunca baja por ningún eje al abrir ni al importar (`:410-419`).
- Una copia rechazada no gasta la segunda derivación (`:589-592`).
- El azar inyectado solo se compila con `test` o `test-rng` (`nucleo/src/azar.rs:19`, `:35`), y `probar_sesion` está en el módulo `prueba`, tras `test-rng` (`nucleo/src/jni/mod.rs:534-535`).

### Revisión Doctor Rust PhD
- No hay `unsafe` nuevo en `sesion.rs` ni en `cambios.rs`.
- El *panic* y el veneno están bien tratados. `Libera` cubre también un *panic* en el `Drop` de la sesión.
- Pendiente: el tipo de `con` (B5), un solo `DENTRO` (B4) y distinguir en `Sitio` «reservado» de «ya la tuvo» (M1, B2).

### Revisión Ingeniero Móvil Senior
- `bloquear` sirve para el hilo principal: ni espera turnos ni reserva. Su prueba con 24 MiB tiene que arreglarse (M2).
- Para la 3.13: `confirmar` o `descartar` antes de `soltar`, siempre en `finally`, y no anunciar `sucesos` hasta confirmar.
