# R77. La fila de HIBP en la medida de la pila

**Resumen:**
- **Vale, con un cambio:** se deja de exigir **solo en x86_64**. En arm64 y armv7 se sigue exigiendo, porque ahí queda la contraseña entera.
- **La causa está vista: es la versión de glibc,** no el procesador.
- **`borrar_pila` no necesita otra prueba** en esa operación, pero la copia puesta adrede va en dos sitios.
- **Sí hay regla general,** en el punto 3.

## 1. La causa

He ejecutado los binarios de prueba ya compilados con las dos glibc: la 2.39 del contenedor y la 2.43 de Ubuntu 26.04, que es el sistema de la CI. No he lanzado cargo ni la CI.

| Contraseña de HIBP, a trozos | glibc 2.39 | glibc 2.43 | Resultado del test con la 2.43 |
|---|---|---|---|
| x86_64 | 2 de 5 | **0 de 5** | Falla, solo por esta fila |
| x86_64, por software | 2 de 5 | **0 de 5** | Falla, solo por esta fila |
| arm64 (qemu) | 5 de 5 | 5 de 5 | Pasa |
| armv7 (qemu) | 5 de 5 | 5 de 5 | Pasa |

- **Es lo mismo que en la CI:** la tabla de x86_64 con la 2.43 coincide con la de la #216 en las 197 filas menos una, el azar `m` al encapsular con ML-KEM, que no se exige.
- **Las otras filas justas aguantan.** Ninguna otra exigida cae en las cuatro formas. El autor no tiene que repasarlas a mano: le basta repetir esta comparación con los binarios de la cabeza. Los míos de arm64 y por software son del 24-12.
- **Lo más hondo no cambia en ninguna,** así que `ZONA` tampoco.
- **No consta** qué función pisa o deja esos 16 bytes. Al quitar la caché de `malloc` en la 2.43 reaparece un trozo, y eso apunta a `malloc` o `free`. No hace falta buscar más.

## 2. Qué se hace

**Ahora, en `se_exige`:** `HIBP => !cfg!(target_arch = "x86_64")`, igual que ya se hace con H0 al revés. La fila se sigue midiendo y escribiendo. `SENAL` se queda en 2.

**El control de la 3.12 no pierde nada,** porque en esa operación quedan cuatro pruebas:
1. la zona entera a cero después de ella (R69-5, punto 1), que no depende de ninguna copia;
2. los dos brazos con la copia puesta adrede;
3. la contraseña de verdad, entera, en arm64 y armv7;
4. al borrar, 0 de la contraseña en las cuatro formas, se haya visto antes o no.

**Lo que sí corrijo es dónde va la copia adrede.** R69 decía «a su profundidad». En HIBP lo real estaba a 367 bytes de quien llama, casi arriba, y una copia solo en el fondo no prueba esa parte.

**Texto para el plan, 3.12** (en el paso 2, punto 2, sustituye a «la que no deje ninguna señal suya…»):

> La que no deje ninguna señal suya usa copias puestas adrede en **dos** sitios: en el fondo de la operación y arriba, justo por debajo de los marcos del borrado y de la espera. Donde se haya visto alguna vez una copia real (en HIBP, a 367 bytes en x86_64), otra a esa distancia. Con el borrado, todos los secretos dan 0 en todas las configuraciones, se exija o no su señal. `sha1HexContrasena` está en la lista de las que borran, por su nombre.

## 3. La regla general

> **Una señal natural se exige solo donde sale con las dos glibc,** la del contenedor y la de la CI, con el mismo binario (R77).
> - Si una exigida cae al cambiar de máquina o de imagen, se ejecuta el mismo binario con las dos. Si la causa es esa, el autor deja de exigirla **solo en esa arquitectura**, escribe la causa y le pone sus copias adrede. No vuelve al director.
> - Vuelve al director si cae en arm64, si se queda sin exigir en las cuatro formas o si la causa no es la máquina.
> - `SENAL` no baja, nada se reintenta y ningún test se salta.
> - La CI escribe la versión de glibc junto a la tabla.

## Para repetirlo

En `/tmp/claude-0/s/660241588741/scratchpad/director-r77/` están los binarios, las dos glibc (paquetes de Ubuntu, con su SHA-256 comprobado) y las ocho salidas. En x86_64:

```text
<glibc 2.43>/ld-linux-x86-64.so.2 --library-path <glibc 2.43>:/lib/x86_64-linux-gnu ./pila-<…>
```

En arm64 y armv7, `qemu-… -cpu max -L <raíz con la 2.43>`.

## Coste si me equivoco

En x86_64, el control de HIBP pasa a depender de copias adrede. Lo cubren la zona a cero y las dos ARM, que son las de los móviles.

## Quién

- **Autor de la 3.5:** la línea de `se_exige`, la comparación con los binarios de la cabeza, la versión de glibc en la CI y la nota en `medidas-parte-3-pila.md` (en x86_64 pasan a ser 19 las operaciones sin señal). Después, la CI otra vez.
- **3.12:** las copias en dos sitios.
- **Coordinadora:** los dos textos del plan.

**Revisión experto-seguridad-cripto:** lo que se exige tras borrar no cambia. Solo deja de exigirse que Linux con x86_64 deje un rastro.

**Revisión Ingeniero Móvil Senior:** Android no usa glibc. Lo que vale para el móvil lo miden `pila.sh` y el canario, en ART.

**Revisión Doctor Rust PhD:** mismo binario y distinto resultado, luego el código compilado del núcleo no es la causa.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R77 (27-12-2026):** la fila «SHA-1 de HIBP» de `pila.rs`, que cayó en la CI #216. **Causa vista:** la versión de glibc. El mismo binario da 2 de 5 trozos con la 2.39 y 0 de 5 con la 2.43 (Ubuntu 26.04, la de la CI), en x86_64 y por software. En arm64 y armv7, con las dos, la contraseña queda entera (5 de 5). Ninguna otra fila exigida cae y lo más hondo no cambia (binarios de arm64 y por software, del 24-12; se repite con los de la cabeza). HIBP deja de exigirse **solo en x86_64**; `SENAL`, `ZONA` y el borrado no cambian. En la 3.12, las copias puestas adrede van en dos sitios, en el fondo y justo bajo los marcos del borrado, más donde se haya visto una real (367 bytes en HIBP); tras borrar, todos los secretos dan 0 en las cuatro formas, y `sha1HexContrasena` está en la lista de las que borran. **Regla general:** una señal natural se exige solo donde sale con la glibc del contenedor y la de la CI, con el mismo binario; si cae por la máquina, el autor deja de exigirla en esa arquitectura, con la causa escrita y sus copias adrede. Vuelve al director si cae en arm64, si se queda sin exigir en las cuatro formas o si la causa es otra.
