# Repaso de la unión `d4591231` (R29-2)

**Veredicto: aprobada.** No hay Críticos, Altos ni Medios. Quedan dos Bajos, los dos heredados: uno sigue abierto y el otro ya está arreglado en la rama. **Unir no aflojó ninguna regla**, así que por R29-2 no hace falta volver al director.

La segunda unión, `324bcb96`, también está bien. `git diff cd91c898 324bcb96` toca 9 archivos, todos en `docs/superpowers/handoff`, y la fusión no tuvo conflictos.

## Los cuatro puntos del encargo

**1. Los conflictos, bien resueltos.**
- **`README.md`:** se queda la lista de trabajos de P con el texto nuevo de `emulador-campo` del 0 bis. Se van `release-apk` y `play-bundle`, que ya no existen, y el enlace va al apartado 9, no al 3.7.
- **`WorkflowHardeningTest.kt`:** `emulador-campo` tiene los siete guiones del 0 bis y descarga `Clavero-apk-prueba`, el nombre de P. `emulador-subida` sigue. La lista de guiones del emulador es la suma exacta de las dos (16 archivos).

**2. No se pierde nada de ningún lado.**
- Solo cuatro archivos cambiaron en los dos lados: `build-apk.yml`, `README.md`, `WorkflowHardeningTest.kt` y el plan general. Todos los demás archivos cambiados son idénticos al del padre que los cambió.
- En `build-apk.yml`, `README.md` y el plan, el cambio de P a la unión es, línea a línea, el del 0 bis. En el test solo difiere la línea de la lista de guiones.
- `scripts/publicar/` y los demás tests de P no cambian ni un byte respecto a `b6b6e57c`.
- En `scripts/emulador/`, frente a `2a989538`, solo entra lo de P: `apk-2.1.2.sh`, `subida.sh`, `subida.py` y el bloque del tema claro y oscuro de `fa0-08.sh`.

**3. Las cuentas, repetidas por mi cuenta.** «Reglas» son las apariciones de `problems +=`.

| | base | P | línea | unión |
|---|---|---|---|---|
| `@Test` | 15 | 27 | 15 | **27** |
| Reglas | 75 | 103 | 77 | **105** (75+28+2) |
| Comprobaciones `.isNotEmpty())` | 74 | 105 | 76 | **107** (74+31+2) |
| Trabajos del YAML | 13 | 19 | 13 | **19** |

- **Una cuenta menor que la de un padre:** el test `workflowChecksTheBundleManifestAndTagOrder` está en la línea y no en la unión. Lo quitó P al quitar `play-bundle`, no la unión.
- **Un literal de P que falta en la unión:** el `sed` que filtraba las respuestas de la app de prueba. Lo sustituyó el 0 bis por la regla de `autoprueba_de_dato` (`WorkflowHardeningTest.kt:1142`, con su control en la 1462). El filtro nuevo solo deja pasar una lista cerrada de respuestas (`campo.sh:44-56`), así que es más estricto.

**Las reglas siguen mordiendo.** Sin tocar nada, 27 de 27. Alteré 43 puntos, uno cada vez:
- **Lado de P: 21 de 21 en rojo.** Entornos, `if`, `needs`, permisos, huella, `puerta.sh`, `continue-on-error`, secretos en `build`, `comprobar-dex.sh`, la vuelta de `release-apk` y de `play-bundle`, `emulador-subida` y el control de firma de `subida.sh`.
- **Lado del 0 bis: 19 de 22 en rojo.** Permisos, `if`, `needs`, entorno, pasos quitados, repetidos o cambiados de orden, condiciones, `|| true`, caché, el nombre viejo `Clavero-apk` y cuatro alteraciones de los guiones.
- **Las tres que siguen en verde no son de la unión.** En la línea principal también quedan en verde las tres; en P comprobé además la de `id: listo`. Son U-1 y U-2.

**4. Fusiones automáticas, sin problemas.**
- No hay pasos con nombre repetido. Cada `needs`, `needs.X.outputs` y guion nombrado existe, y cada artefacto descargado lo sube un trabajo del que depende.
- Los pasos de `emulador-campo` suman 210 minutos y el trabajo tiene 230.
- `subida.sh` no choca con las funciones nuevas de `comun.sh`.

## Hallazgos

### U-1 [Bajo] Quitar `id: listo` deja `emulador-campo` en verde sin probar casi nada (heredado)
- **Dónde:** `.github/workflows/build-apk.yml:1328`; la regla que falta, en `WorkflowHardeningTest.kt:790` (`stepsThatGoOn`). En `324bcb96`, líneas 1333 y 794.
- **Escenario:** si alguien quita o renombra ese `id`, `steps.listo.outcome` queda vacío. Los cuatro pasos (pantalla, Gboard, memoria y sonda) se saltan, el trabajo sale en verde y `WorkflowHardeningTest` pasa. Lo del test lo he visto; que GitHub salte los pasos es su regla conocida, no lo he ejecutado.
- **Por qué es Bajo:** hoy el `id` está bien puesto y el trabajo no toca la clave ni el APK publicado. Pero es la prueba del veredicto del 0 bis.
- **Arreglo:** que `stepsThatGoOn` exija `id: listo` en el paso de `esperar.sh`, con su control en la lista de alteraciones. Conviene en la 0b.10. El trabajo `emulador` usa el mismo patrón (`steps.arranque` y `steps.sonda`): mirarlo a la vez.

### U-2 [Info] Los topes de tiempo de los emuladores no están fijados (heredado)
- **Dónde:** `WorkflowHardeningTest.kt:811` solo pide que el trabajo tenga alguno.
- **Escenario:** bajar 230 a 120, o quitar el tope de un paso, no pone nada en rojo. Bajarlo de más cortaría el trabajo, que se vería sin terminar bien.
- **Arreglo:** ninguno obligatorio.

### U-3 [Bajo, ya arreglado] `emulador-subida` no salía en el README
- Faltaba en P, en la línea y en `d4591231`. En `324bcb96` ya está (`README.md:212`).

## Qué he ejecutado
- `WorkflowHardeningTest` compilado en una copia propia y lanzado con JUnit directo: entero sobre los dos padres y la unión, y las alteraciones de arriba.
- Sobre la unión, 12 clases más, todas en verde: `EarlyExitPipeTest`, `ComplementosTest`, `SdkFijadoTest`, `PublicarTest`, `PuertaTest`, `RegenerarMetadatosTest`, `LicenciaGplTest`, `ClaudeMdTest`, `FirmarTest`, `ComprobarFirmaTest`, `PublishedFilesNameNoModelTest` y `NucleoAbiSourceTest`.
- `check-cabeceras.sh`, las autopruebas de `emulador.py` y `subida.py`, y `bash -n` de todos los guiones: bien.
- No he usado Gradle ni he tocado ramas, ajustes ni secretos. La copia está borrada.

**CI #194 (`51306481363`, sobre `d4591231`), en mi última consulta:** en verde `build`, `jvm-check`, `nucleo`, `reproducible`, `ensayo-firma`, `ensayo-publicar`, `dependency-metadata`, `medidas-arm64`, `prueba-abort`, `prueba-campo`, `emulador`, `emulador-16k` y `emulador-subida`. Los cinco de publicar, saltados. **`emulador-campo` seguía en marcha:** B1 a B3, B8 a B10 y Gboard, bien; faltaban B6 y la sonda. Los seis trabajos que pide R29-1 están en verde.

## Qué no he comprobado
- Las suites enteras. `NotasDeVersionTest` no la lancé: no compilaba suelta.
- `check-etiqueta-licencia.sh`, que necesita el remoto y mi copia no lo tenía.
- El código de la ronda de la auditoría (`4f10b54a`, `6e26028a`, `cd91c898`). De ella solo he mirado si U-1, U-2 y U-3 seguían.
- Los guiones del campo en un emulador propio: lo que digo de ellos es lo que da la CI.

## Revisión experto-seguridad-cripto
- La clave sigue solo en `firma`, que no compila; solo `publicar` escribe. Lo prueban las alteraciones de permisos, entorno, `if` y secretos, todas en rojo (`signingJobProblems`, `secrets` y `readOnly` en `WorkflowHardeningTest.kt`).
- Los pasos nuevos de `emulador-campo` no reciben secretos, entorno ni escritura (`build-apk.yml:1304` y siguientes).
- El volcado de memoria se borra: quitar el `rm` de `campo-memoria.sh` pone el test en rojo.

## Revisión Ingeniero Móvil Senior
- Del lado del 0 bis solo entra código de la variante `pruebacampo`. `build` sigue comprobando que el APK publicado no lo lleva; anular `comprobar-dex.sh` da rojo.
- Los emuladores usan `Clavero-apk-prueba`, firmado con la clave de prueba pública, y nunca el artefacto de `firma`. Volver a `Clavero-apk` da rojo.

## Revisión Doctor Rust PhD
- No aplica: el 0 bis no trae cambios en `nucleo/`, y lo de P pasa a la unión sin tocar. Los trabajos `nucleo` y `medidas-arm64` de la #194, en verde.

## Textos para el Abogado Digital (revisión final)
- Ninguno nuevo de la unión. La frase de `emulador-campo` en el README ya estaba en la línea principal.

## Para `progress.md`
- **Repaso de la unión `d4591231` (R29-2): aprobada**, por un revisor nuevo. Sin Críticos, Altos ni Medios; unir no aflojó ninguna regla, así que no vuelve al director.
- Cuentas repetidas: 27 tests, 105 reglas (75 de la base, 28 de P y 2 del 0 bis) y 19 trabajos. El diff contra cada padre solo trae lo del otro lado.
- `WorkflowHardeningTest`: 43 alteraciones. P, 21 de 21 en rojo; 0 bis, 19 de 22. Las tres verdes son heredadas.
- **U-1 (Bajo, heredado, abierto):** quitar `id: listo` de `emulador-campo` saltaría sus cuatro pasos con el trabajo en verde, y ningún test lo ve. Fijarlo en `stepsThatGoOn`, con su control, en la 0b.10; mirar también `steps.arranque` y `steps.sonda` de `emulador`.
- **U-2 (Info, heredado):** los topes de tiempo de los emuladores no están fijados. Sin arreglo obligatorio.
- **U-3 (Bajo):** `emulador-subida` faltaba en el README; ya está en `324bcb96`.
- `324bcb96`: solo documentos de `docs/superpowers/handoff` (9 archivos), sin conflictos.
- CI #194: en verde los seis trabajos de R29-1 y todos los demás que corren, salvo `emulador-campo`, que seguía en marcha (faltaban B6 y la sonda).
