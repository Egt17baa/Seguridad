# 3.0, parte 2, tarea 2.11: los mensajes para un contacto en el núcleo

23-12-2026. Rama local `local/parte-2-pk`. Código: `734c32bf`. No cambia el formato ni ningún texto. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado. Ningún choque con un Ruling.

## Qué hay

- **`pk/hpke.rs`:** `enviar` y `recibir`, con `XWingRejectNonContrib`. Todo lo que se cifra pasa por `ClaveDestinatario` (R17-1). El azar viene de Kotlin (R17-2).
- **`pk/mensaje.rs`:** cifra y abre el mensaje, con los errores en el orden de la 2.1.2.
- **`Message.kt`:** llama al núcleo, con la firma de hoy. Se quedan los textos de los errores y el `SGM1:`.
- **El vector A.5 de la 05** (`hpke-pq-05-A5.txt`), sacado del texto del IETF. El mismo extractor da byte a byte el de la 04 que ya había. Los dos pasan con Rust y con Bouncy Castle.

## Pruebas

| Criterio | Resultado |
|---|---|
| Los dos mensajes guardados, byte a byte | pasa |
| 200 mensajes con el mismo azar: salen iguales, y cada lado abre lo del otro | pasa |
| El tope de 64 KiB, justo y uno más, con caracteres de uno a cuatro bytes | pasa |
| Los 636 casos de `xwing-entradas-malas.txt` (277 de clave, 253 de encapsulación y 106 de abrir): la columna `rust` recalculada en Rust y la `bc` en Kotlin | pasa |
| Por el puente, las 277 claves: el mismo mensaje o el mismo error que la 2.1.2 | pasa |
| Las 250 encapsulaciones de su tamaño: 14 rechazadas y 236 abiertas con el secreto de la 2.1.2 | pasa |
| La identidad cerrada y los argumentos que Kotlin no llega a pasar | pasa |

- **El control de R17-1:** sin el sondeo de `ClaveDestinatario::leer`, el núcleo cifra para las 14 claves de orden pequeño y `entradasMalas` falla.
- **Mutaciones:** 18, sobre `hpke.rs`, `mensaje.rs` y `jni/pk.rs`, con los tests de Rust y los de la JVM.
  - 16 caen. En dos de ellas solo cae el test de Rust: otro código de error para una encapsulación mala, y aceptar la cabecera de una tarjeta.
  - Una sobrevive: quitar la comprobación de que la semilla efímera se ha gastado entera. Con el crate de hoy no puede fallar; está por si una versión nueva pide menos azar. La función que lo mira tiene su test.
  - Una no compiló y no dice nada.

- **Los borrados** (B-1 de la revisión de la 2.9, aplicada aquí): `loQueSeBorra` y `NucleoFuenteTest.loDeLosContactosSeBorra`, que han entrado con el commit de la 2.12. Quitar cada `fill` de `Message.kt`, o no soltar lo que se firma en `mensaje.rs`, hace fallar uno de los dos.

La suite entera es la de la 2.12, en su informe.

## Desvíos y límites con nombre

- Una `Card` hecha a mano con una clave Ed25519 que no mide 32 bytes se rechaza al cifrar; la 2.1.2 cifraba. `parseCard` nunca da una así.
- X-Wing sigue siendo un borrador (`draft-ietf-hpke-pq-05`). Si cambia, el vector lo dice.

## Revisión experto-seguridad-cripto

Un mensaje firmado con la identidad cerrada es un error y nunca sale «sin firmar» (`NucleoPk.mensajeCifrar` lleva aparte si va firmado). Quien firma solo se entrega cuando el mensaje entero es bueno (`jni/pk.rs`, `mensaje_abrir`). Una encapsulación mala, un cifrado tocado y el mensaje de otra persona dan el mismo texto, como antes. El rechazo implícito de ML-KEM se conserva: el núcleo saca el mismo secreto falso que la 2.1.2. Sin primitivas ni crates nuevos.

## Revisión Ingeniero Móvil Senior

MASVS-CODE: el tope del mensaje se mira en Rust antes de copiarlo. Kotlin borra el texto en claro que recibe como bytes; el `String` que se enseña no se puede borrar, como antes. Cifrar y abrir siguen fuera del hilo principal.

## Revisión Doctor Rust PhD

El texto en claro y los secretos van en `Zeroizing`, reservados antes con `reservar`. Dos entradas nuevas en `jni/pk.rs`, con su `SAFETY`. Ningún otro `unsafe`. Solo `pk/hpke.rs` nombra el crate `hpke` (`soloUnArchivoNombraHpke`).

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo en esta tarea. Los de X-Wing están en la 2.12.
