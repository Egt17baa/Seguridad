# Ruling R71: el marco que `borrar_pila` no alcanza y el búfer de 16 KiB del puente

**Decisión.**
- **1:** sí, se exige, y se comprueba en el binario, no en el atributo.
- **2:** si H-1 se confirma, la `ZONA` no sube. El búfer sigue en la pila, pero fuera del marco del trabajo.

He leído el código; no he ejecutado nada. Las dos cosas son de la 3.12 y no frenan nada.

## 1. El trabajo, en su propia función

**Forma,** en `nucleo/src/pila.rs`, para que el puente y el test usen el mismo código:

```rust
pub(crate) fn con_borrado<R: SinSecreto>(f: impl FnOnce() -> R) -> R {
    let r = trabajo(f); // #[inline(never)]: aquí van `with_env`, el *panic*, `lanzar` y todo lo demás
    borrar_pila();
    r
}
```

- **`SinSecreto`** es un *trait* propio y cerrado, solo para `()`, `jlong`, `jint`, `jboolean`, `JByteArray` y `JString`. Así el compilador rechaza que una clave salga por valor. Son los tipos que devuelven hoy las 54 entradas.
- **`NucleoFuenteTest`** exige que el cuerpo de cada entrada sea solo la llamada a `entrada(…)`. Hoy ya lo es en las 54; la única otra función `extern` es `JNI_OnLoad`.

**Cómo se comprueba.** `#[inline(never)]` es una petición al compilador, así que no cuenta como prueba. Hacen falta las dos:

1. **En `pila.rs`, con las agujas.** Tras `con_borrado`, la búsqueda **no excluye ningún marco**, tampoco el de la prueba.
   - Los marcos del borrado y de la espera se libran de estar a cero (R69-5), pero no de la búsqueda.
   - Los datos de entrada van en el montón, para que la prueba no ponga copias suyas.
   - Tiene que haber un caso que abra una privada y la reciba por valor. Sin borrar se encuentra; con borrado, 0.
2. **En la `.so`, en las tres arquitecturas.** El test de arriba es otro binario, y el compilador decide entrada por entrada.
   - Se compila otra vez igual, pero con los símbolos, y se exige que su `.text` sea byte a byte el de la `.so` que va en el APK.
   - Con `llvm-objdump`, que `comprobar-so.sh` ya usa, se miran las llamadas de cada entrada. Solo puede haber dos destinos: `trabajo` y `borrar_pila`. Si el trabajo se hubiera puesto en línea, saldrían otros.
   - Falla cerrado: sin `objdump`, con una entrada sin encontrar o con un número de entradas distinto del registrado.
   - Control: la entrada del canario que no borra tiene que dar rojo en ese examen.

**Si alguna arquitectura no lo cumple,** se llama a `trabajo` por un puntero a función leído con `read_volatile`: el compilador no puede saber a quién llama, así que no puede ponerlo en línea. No se usa de entrada, porque añade un `unsafe` y una llamada indirecta sin necesidad demostrada.

**Límite con nombre (R-13):** los registros. `borrar_pila` no los borra.

## 2. El búfer de 16 KiB

**No se sube la `ZONA`.** Se pagaría en cada llamada de cada entrada, con el límite de 20 µs, por un búfer que ya se pone a cero solo.

**Tampoco se pasa al montón.** Sería otra reserva que puede fallar, y en `escribir_tramo` fallaría con el trabajo ya hecho.

**Regla, en este orden:**

1. `#[inline(never)]` en `anadir_tramo` y `escribir_tramo`, **se confirme o no** H-1, porque el compilador puede cambiar de idea en otra compilación. Al copiar antes o después de cifrar, el búfer ya no se suma a lo más hondo.
2. Si por el puente la profundidad por 1,5 sigue sin caber en 104 KiB, `TROZO` baja de 16 a 2 KiB. Son más llamadas a JNI; se mide el tiempo de un lote y de un adjunto de 5 MB.
3. Solo si tampoco basta vuelve a mí, con las cifras. Ahí se habla de subir la `ZONA`.

**Qué se mide en el paso 2:**
- Lo de hoy, sin tocar nada, para saber si H-1 es cierto.
- Las entradas más hondas (`mensaje_abrir` y `contacto_nuevo_abrir`) y **los lotes de archivo**. En estos, `anadir_tramo` y `escribir_tramo` corren dentro de `f.lote` (`formatos.rs:234-241`), así que ahí el búfer se suma siempre, con atributo o sin él.
- En ART, contando también lo que baja Android dentro de `GetByteArrayRegion`.

La `ZONA` se fija con la cifra mayor de `pila.rs` y del puente. Los 47 bytes de margen no permiten bajar a 100 KiB: sigue en 104.

## Coste si me equivoco

- **1:** el examen de la `.so` puede dar un rojo falso con otra versión del compilador. Cuesta rato, no seguridad.
- **2:** más llamadas a JNI por archivo. Es reversible, con una constante.

## Quién

- **Paso 2 de la 3.5:** solo mide, sin cambiar el puente.
- **3.12:** `con_borrado`, `SinSecreto`, el examen de la `.so` y los dos atributos.
- **Coordinadora:** lo pasa al apartado de la 3.12 del plan.

## Revisiones

- **experto-seguridad-cripto:** cierra el único sitio de la entrada que el borrado no alcanzaba; las dos comprobaciones miran el resultado.
- **Ingeniero Móvil Senior:** sin reservas nuevas que puedan fallar a mitad de una entrada; la medida es en ART.
- **Doctor Rust PhD:** sin `unsafe` nuevo, salvo el recurso del puntero si hace falta. La conversión de `i8` a `u8` sigue siendo segura.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

**Ruling R71 (24-12-2026):** en la 3.12, el trabajo de cada entrada va en `trabajo`, `#[inline(never)]`, y la que lo llama solo borra: `con_borrado`, en `pila.rs`, común al puente y al test. El *trait* cerrado `SinSecreto` impide que salga una clave por valor. Se comprueba en el resultado: en `pila.rs`, la búsqueda tras borrar no excluye ningún marco; en las tres `.so`, con símbolos y el mismo `.text` que la del APK, cada entrada solo puede llamar a `trabajo` y a `borrar_pila`. Si falla, puntero a función con `read_volatile`. H-1: la `ZONA` no sube y el búfer no pasa al montón; `#[inline(never)]` en `anadir_tramo` y `escribir_tramo`, se confirme o no; después, `TROZO` a 2 KiB; si no basta, al director. El paso 2 mide también los lotes de archivo, donde el búfer se suma siempre. La `ZONA` sigue en 104 KiB.
