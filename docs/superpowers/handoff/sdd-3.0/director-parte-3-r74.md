# R74. El JDK de la CI y la `ZONA`

**Resumen:**
- **JDK: la opción (a), ya, y solo para probar.** Las dos sumas SHA-256 están abajo, sacadas de registros de terceros de noviembre. Para una versión sigue haciendo falta todo lo de R72.
- **`ZONA`: se queda en 104 KiB hasta la 3.12.** La autoprueba queda fuera de la regla. Si al medir hace falta más, el autor la sube él mismo hasta 128 KiB.

## 1. El JDK

**La API no hace falta, y el SHA-256 que dé GitHub hoy, tampoco.** Vale más una suma que otro proyecto apuntó antes del 24-12. He mirado páginas públicas:

| Archivo | SHA-256 | Quién lo apuntó, y cuándo |
|---|---|---|
| `OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz` | `bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e` | nixpkgs, `pkgs/development/compilers/temurin-bin/sources.json`, *commit* `4b44042`, 19-11-2026. Coincide con la de Docker |
| `OpenJDK21U-jdk_aarch64_linux_hotspot_21.0.13.1_2.tar.gz` | `8c72816a6b308842d5ed1f13e5826b69c567da4784f7238d7e800efa71fe54b1` | El Dockerfile de `adoptium/containers` en `096c19a3…`, el *commit* que fija la lista de imágenes oficiales de Docker. Esa lista no cambia desde el 30-11-2026 |

- **La de arm64 tiene un solo registro.** En nixpkgs sigue la versión anterior.
- **La fecha del 27-11 no me cuadra.** La página de la *release* dice «18 Nov», y nixpkgs ya tenía la suma de x64 el 19-11. La de arm64 llegó después: la petición de Docker del 30-11 dice que antes no estaba.
- **De dónde no vale sacar la suma:** la API de Adoptium, su web, ni el `.sha256.txt` que está junto al archivo. Los sube la misma mano. La de GitHub se puede ver en el navegador, en la página de la *release*, pero es opcional.
- **Lo que esto no cubre:** que alguien hubiera entrado en su compilación antes del 18-11. Nadie lo ha dicho, y eso lo tiene que aclarar el informe final.

**Por qué basta para probar:**
- En la rama no corren `firma` ni `publicar`, el permiso del flujo es `contents: read` y no se guarda ninguna caché entre ejecuciones (mirado en `build-apk.yml`).
- Un JDK malo podría falsear un resultado o el APK de prueba, pero no llegar a la clave.

**Por qué no (b) ni (c):** (a) hay que hacerla igual para la versión, y deja probado el mismo JDK que la compilará. Esperar ya no aporta nada para probar.

**Condiciones, en un solo *commit* antes de lanzar la CI:**
1. `scripts/jdk.sh`, como `android-sdk.sh`: dirección y suma en `sdk-versions.properties`, para x64 y arm64. Comprueba antes de desempaquetar y, si falla, no hay otra descarga de reserva.
2. Lo usan todos los trabajos que ejecutan Java, como dice R72. También los seis con `setup-java`, los de emulador si su SDK usa Java, y `firma`, `ensayo-firma` y `comprobar-firma`. Desaparece `java-version: 21` a secas, que cogía el 21.0.13+2 de la máquina.
3. Deja puestos `JAVA_HOME`, el `PATH` y `JAVA_HOME_21_X64`, que `jvm-check` pide por su nombre.
4. `WorkflowHardeningTest` falla si vuelve `setup-java` o si un trabajo usa el Java de la máquina.
5. Quien lo escriba comprueba las dos sumas por su cuenta en esas páginas antes de fijarlas.
6. Ningún APK de estas ejecuciones se instala en un móvil con datos reales.

**Si una suma no coincide al descargar,** el archivo ha cambiado desde noviembre. Se para la CI y vuelve a mí. No se pasa al JDK de Ubuntu para seguir.

**Para la etiqueta `v3.0.0` no cambia nada de R72:**
- el informe final de Adoptium, y qué dice de la clave GPG;
- la firma GPG comprobada una vez;
- el mismo APK sin firmar, byte a byte, con el OpenJDK 21 de Ubuntu.

Lo que se pruebe ahora vale para cerrar puertas. Si el informe final dice que se tocó la compilación del 21.0.13.1, vuelve a mí y se repiten.

## 2. La `ZONA`

**Se queda en 104 KiB, provisional.** Hoy solo es una constante del test: `borrar_pila` llega en la 3.12, así que no se gana nada subiéndola ahora.

- **«Sin holgura» es sin holgura sobre el margen.** 70 624 × 1,5 son 105 936, y 104 KiB son 106 496. Sobre lo medido sobran 35 872 bytes.
- La copia de un secreto más honda que se ha visto está a 46 556 bytes (`medidas-parte-3-pila.md`), menos de la mitad de la zona.
- **Aun así, el umbral está cerca:** con 70 998 bytes la regla ya falla. ART o la bóveda (3.11) pueden pasarlo por unos cientos, y eso no debe parar el trabajo.

**La autoprueba, fuera de la regla.** La regla es para las entradas que borran. La autoprueba solo usa vectores públicos, tiene su propia entrada y se llama una vez, al cargar (`Nucleo.kt:60`). Queda excluida por su nombre y con el motivo, y `NucleoFuenteTest` exige que ninguna otra entrada de *release* la llame.

**El búfer de 16 KiB:** H-1 no se confirma. `TROZO` sigue en 16 KiB. `#[inline(never)]` en `anadir_tramo` y `escribir_tramo` se mantiene, para que siga siendo así. **[Corrección, R75: no estaba puesto en el código; se pone en la 3.12.]**

**La pila disponible:**
- ART suma 1 MiB al tamaño que pide cada hilo, sin distinguir 32 y 64 bits (`FixStackSize`, `thread.cc`, leído en Android 13 y 16).
- Los hilos de la sesión, con 1 MiB pedido, tienen algo más de 2 MiB. Los de `Dispatchers.Default` y `Dispatchers.IO`, que no piden tamaño, algo más de 1 MiB.
- 104 o 128 KiB caben en los dos. Android 14 y 15, y una pila de 32 bits en ART, no están medidos.

**Texto para el plan, 3.12** (sustituye a la nota de `const ZONA` y a «Ni sube la `ZONA`…»):

> - `ZONA` = la mayor profundidad de las entradas **que borran**, por 1,5, redondeada a 4 KiB hacia arriba. Cuentan `pila.rs`, el puente en las tres ABI y ART en Android 13 y 16, con la bóveda (3.11) ya medida. Hasta entonces, 104 KiB.
> - Hasta 128 KiB la sube el autor, con la cifra en el *commit*. Por encima, o si `borrar_pila` pasa de 20 µs en arm64, vuelve al director.
> - La autoprueba no borra ni cuenta: solo usa vectores públicos.
> - En el canario, «no cabe en lo que queda de pila» sale **0 veces** en todos los hilos de la lista. Una sola es un fallo, no una nota.

## Coste si me equivoco

- **JDK:** repetir unas ejecuciones de la CI. La clave no corre riesgo, porque nada se firma.
- **`ZONA`:** cambiar una constante. Si se queda corta, el test falla antes de llegar a la `.so`.

## Quién

- **Coordinadora:** quién escribe `jdk.sh` y su *commit*, corregir la fecha del 27-11 en `progress.md` y seguir pendiente del informe final.
- **Autor de la 3.5:** la autoprueba, marcada como «no borra» en la medida del puente y en el informe.
- **3.12:** la regla nueva, `NucleoFuenteTest` y las «0 veces».

**Revisión experto-seguridad-cripto:** la suma fijada solo acepta el archivo que otros ya tenían en noviembre. Una firma válida no bastaría si la clave estuviera comprometida.

**Revisión Ingeniero Móvil Senior:** la zona se mide contra los hilos reales de la app, no contra la pila de la JVM.

**Revisión Doctor Rust PhD:** la regla depende de profundidades que el compilador puede mover. Por eso se cierra con todo medido y con permiso para subir.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R74 (27-12-2026):** el JDK de la CI y la `ZONA`. **JDK:** se vuelve a probar en la CI, nunca para una versión, con `scripts/jdk.sh` y el SHA-256 fijado en todos los trabajos con Java: x64 `bb8a93f9…cf6222e` (nixpkgs, 19-11-2026, y Docker) y arm64 `8c72816a…1fe54b1` (Docker, 30-11-2026), apuntados por terceros antes del incidente. La *release* es del 18-11, según su página, no del 27-11; la de arm64 llegó después. Si una suma no coincide, la CI se para y vuelve al director. Ningún APK de esas ejecuciones, en un móvil con datos reales. Las puertas de la etiqueta de R72 no cambian: informe final, firma GPG y el mismo APK con el OpenJDK de Ubuntu. **`ZONA`:** 104 KiB, provisional; se fija en la 3.12 con la bóveda y ART medidos. La autoprueba queda fuera, porque solo usa vectores públicos y no borra. Hasta 128 KiB la sube el autor con la cifra; por encima, el director. H-1 no se confirma: `TROZO` sigue en 16 KiB. ART da a cada hilo 1 MiB más de lo que pide, también en 32 bits (Android 13 y 16, leído en su código); en el canario, «no cabe» tiene que salir 0 veces.
