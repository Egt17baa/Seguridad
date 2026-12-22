# Repaso de la ronda, parte 1, zona A

Revisado: `645068e0`, `ddde1193` y, por RA-2, los comentarios que cambia `5475049d`. Solo lectura. `.github` y `app/src/test` no cambian desde `645068e0` hasta `1ab0722a`.

**Veredicto: ronda aprobada en la zona A.** RA-1 a RA-6 están cerrados. No hay Críticos ni Importantes, así que no vuelve al director. Hay tres hallazgos nuevos, dos Menores y un Info, todos de pocas líneas. Ninguno impide que arranquen `code-review` y `security-review`.

## 1. RA-1 a RA-6

| Id | Estado | Evidencia |
|---|---|---|
| RA-1 | Cerrado; sin ejecutar en GitHub | `.github/workflows/avisos.yml`. La primera ejecución a mano es puerta del PR final (`docs/PUBLICAR.md:136`). Quedan dos flecos: RA-7 y RA-8 |
| RA-2 | Cerrado | `NucleoNativo.kt:124` dice «0 to 20»; `crypto/Crypto.kt:128` dice `Uso::Reemplazando`, como el enum |
| RA-3 | Cerrado | Miri con `--lib borra`: 6 de 6 |
| RA-4 | Cerrado | Ejecuté el paso extraído del YAML con `bash -e`: 6, 5, 8 y 6 tests, código 0. Con un filtro vacío: «Miri ran no test with…», código 1 |
| RA-5 | Cerrado | `build-apk.yml:233`, `needs: [nucleo, jvm-check]`. El test lo exige exacto y prueba las dos mutaciones. Ver RA-9 |
| RA-6 | Cerrado | Diseño, línea 362, dentro de R-15. Lo que dice es exacto y la decisión queda «antes de la parte 5» |

## 2. `avisos.yml`

- **Sintaxis y disparadores:** el YAML se lee bien. Solo tiene `schedule` (miércoles, 04:43 UTC) y `workflow_dispatch`.
- **Permisos:** `contents: read`. Sin secretos, entorno, caché ni artefactos; `persist-credentials: false`.
- **Versiones:** la acción, fijada por commit. `cargo-deny` 0.22.3 y `cargo-audit` 0.23.0 con `--locked`, iguales que en `nucleo`.
- **Fallos:** cada paso corre con `bash -e` y no hay tuberías que escondan un error. Si `deny.toml` cambia de forma, el `grep` lo para.
- **Ejecutado aquí:** los dos pasos de `cargo deny`, código 0. `cargo audit` no, porque no está instalado.

**El test que lo compara con `nucleo`:** porté sus reglas a Python y probé 17 copias alteradas de `avisos.yml`.
- **Las rechaza:** orden comentada, `echo` de la orden, `exit 0` antes, *heredoc* en la instalación, `shell:` en un paso, `if: false`, `continue-on-error`, sin `checkout` y un segundo trabajo.
- **Las acepta:** las ocho de RA-7. Todas están fuera de los pasos comparados.

## 3. Reglas generales de `WorkflowHardeningTest`

Valen para todos los flujos. El test lee todos los archivos de `.github/workflows/`, también `.yaml`, y falla si aparece uno distinto de los dos conocidos. A los que no son `build-apk.yml` les aplica acciones fijadas, solo lectura, `checkout` sin credenciales y la lista de lo prohibido. `build-apk.yml` tiene las tres primeras en sus propios tests. Los huecos están en RA-7 y RA-9.

## 4. La CI #170 en `fa0-10-abort.md` §5 y en R-16

**Coincide con los registros**, y por la API la ejecución `51005566769` es la #170, sobre `20735d54`, en verde.
- **Control:** 3 de 3, 21 veces (pila 5, montón 15, registro 1), igual en la app y en el tombstone.
- **Con la guarda:** 9 de 9 sin informe, `reason=1` y estados 134, 139 y 132.
- **Lo demás:** ART con `x86_64: [status=speed]`; FA0-08, bien; `debug.ignoreappsignalhandler` da `reason=5`.
- **`emulador-16k`:** páginas de 16384 bytes y el mismo resultado de FA0-08, también en el registro de la #169.
- **R-16** no afirma de más: conserva «sin medir» arm64, armv7 y Android 8 a 15.
- `nucleo/` y `scripts/emulador` no cambian desde `20735d54`, así que la medida sigue valiendo.

## 5. Hallazgos nuevos

### RA-7 (Menor). El test de `avisos.yml` no mira lo que rodea a los pasos
`WorkflowHardeningTest.kt:488-519`.

**Reproducido con las reglas portadas.** Estas copias pasan en verde:
- `defaults: run: shell: "true {0}"`, en el flujo o en el trabajo. Es la grave: ninguna orden corre y el flujo sale verde cada semana;
- `env: PATH`, `container:`, `strategy:` y `runs-on: self-hosted` en el trabajo;
- `ref: v2.1.2` en el `checkout`, que revisaría un `Cargo.lock` viejo;
- `permissions: contents: "write"` entre comillas, porque la expresión de `:61` solo ve `write` sin ellas. `build-apk.yml` usa la misma expresión.

**Alcance:** hoy no pasa nada de esto; haría falta un cambio que entrara por un PR. Para `nucleo`, el test ya prohíbe `defaults` (`:244-245`).

**Arreglo:**
- exigir exactas las claves de primer nivel (`name`, `on`, `permissions`, `jobs`), las líneas del trabajo antes de `steps:` y las del `checkout`;
- aceptar comillas en la expresión de `write`;
- añadir las mutaciones de `defaults` y de `"write"`.

### RA-8 (Menor). Si el flujo semanal falla, puede que el dueño no reciba el aviso
`avisos.yml:11-12` y `docs/PUBLICAR.md:136`.

- **Documentación de GitHub** («Notifications for workflow runs», leída hoy): los avisos de un flujo programado van a quien lo creó o cambió su `cron`. Si se desactiva y se vuelve a activar, van a quien lo reactivó.
- **Escenario:** el commit que crea `avisos.yml` tiene como autor una dirección `noreply` que no es la del dueño. Un aviso de seguridad pondría el flujo en rojo un miércoles sin que nadie reciba un correo.
- **Sin comprobar:** a quién atribuye GitHub la creación en este caso. No se puede probar antes de fusionar.
- **Arreglo:** una frase en `docs/PUBLICAR.md` §3.7. El día de la fusión, el dueño desactiva y reactiva el flujo desde su cuenta (*Actions → Security advisories*) y comprueba que tiene activadas las notificaciones de Actions.

### RA-9 (Info). Dos barreras de la firma se podrían anular sin que el test lo vea
`WorkflowHardeningTest.kt:84-86`; `build-apk.yml:504-506` y el trabajo `jvm-check`.

- El test exige `needs: [nucleo, jvm-check]`, pero nada en él impide `continue-on-error` en `jvm-check` ni en sus pasos. Con eso, `build-firma` seguiría aunque `jvm-check` fallara.
- Lo mismo con `cargo deny --locked check || true` en `nucleo`: las licencias y las fuentes no tienen otra comprobación fijada. Los avisos sí, en los dos pasos que se comparan con `avisos.yml`.
- **Por lectura del test, sin ejecutarlo.** Hoy no ocurre, y exige un cambio revisado en un PR.
- **Arreglo:** prohibir `continue-on-error` y `defaults` en `nucleo` y en `jvm-check` enteros, y fijar las líneas del paso de `cargo deny`.

## 6. Sin ejecutar

- `WorkflowHardeningTest` en Kotlin, por la restricción de no usar Gradle: leído y portado a Python.
- `cargo audit`.
- `avisos.yml` y el `needs` nuevo, en GitHub.
- La CI #171, sobre `1ab0722a`, seguía en curso al consultarla. El cierre de la parte necesita una CI en verde sobre su último commit.

## Revisión experto-seguridad-cripto

- No cambian primitivas, formatos ni secretos. El flujo nuevo no puede alcanzar la clave de firma (`avisos.yml:17-18`, sin `environment`).
- La firma espera ya a las comprobaciones de licencia y de la JVM (`build-apk.yml:233`).
- FA0-10 está bien cerrada: el control y la guarda se midieron en la misma ejecución, y lo no medido está escrito (R-16).

## Revisión Ingeniero Móvil Senior

- El APK de *release* se probó con páginas de 4 KB y de 16 KB (#170).
- Falta un arm64 real, que `progress.md:252` deja como puerta de la etiqueta.

## Revisión Doctor Rust PhD

- El paso de Miri (`build-apk.yml:525-537`) falla con un filtro vacío, y `pipefail` conserva los fallos de Miri a través del `tee`.
- `--lib borra` cubre los `unsafe` de los tests de `aead.rs` que leen memoria ya soltada.
- `nucleo/` no cambia en la ronda.

## Textos para el Abogado Digital (revisión final)

- Nada nuevo en la interfaz. `docs/PUBLICAR.md:136` no dice que los avisos se revisen cada semana hasta que el flujo corra en `main`, y no he encontrado esa afirmación en el README, la política ni la ficha.
- Si se aplica RA-8, su frase va en `docs/PUBLICAR.md`, que es para el dueño.
