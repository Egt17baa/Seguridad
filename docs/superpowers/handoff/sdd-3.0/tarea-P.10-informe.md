# 3.0, tarea P.10: los documentos (informe)

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.10».

## Qué cambia

| Archivo | Qué |
|---|---|
| `docs/PUBLICAR.md` | Escrito de nuevo con los diez apartados del plan |
| `docs/PUBLICAR-PLAY.md` | Nuevo: los apartados 3.1 a 3.6 y 4 de antes, línea a línea como estaban, y los territorios de Francia en Play Console. Encima, qué ya no es verdad |
| `SECURITY.md` | «Claves de firma», literal (O-3) |
| `README.md` | Los enlaces, el límite I-2 («Lo que ninguna comprobación ve») y los pasos de la clave |
| `ficha-google-play.md`, `CLAUDE.md`, plan general, comentarios de los dos flujos | Las citas a los apartados que han cambiado de número y la firma de la CI |
| `PublicarTest` | Nuevo |
| `.gitignore` | `*.p12` y `*.pfx`: el almacén nuevo es un `.p12`, y solo se ignoraban `*.jks` y `*.keystore` |

**La clave nueva (R27, `director-clave-nueva.md`), llegada a mitad de la tarea:** los dos caminos de C-3, la regla de R20-2 y la puerta RP5-1 bis no están en los documentos. En su lugar, `PUBLICAR.md` §1 y el README dicen que los secretos del repositorio se borran ya, que los nuevos van solo al entorno `firma` justo antes de la primera firma y cómo se guarda la contraseña. El apartado 5 gana «tu copia de la clave se abre» antes de cada versión.

**Lo que queda para la tarea de la huella (R27-3):** aquí todo sigue con `746398ea…`, también `SECURITY.md`, porque la nueva no existe todavía. Tampoco están el porqué del cambio (O-3 de `abogado-clave-nueva.md`), que no se publica hasta que se borren los secretos y se revisen las ejecuciones, ni «Claves de firma» con dos huellas (O-4). `PublicarTest.securityMdGivesTheFingerprintTheCiAsksFor` pide una sola huella en `PUBLICAR.md` y `SECURITY.md`: cuando haya dos, hay que cambiarlo.

**La 3.0 al lado de la 2.x (R28, `director-al-lado.md`):** el README lleva la variante A del Abogado, con el aviso arriba del todo, la lista de lo que hay que volver a poner (sacada de `settings/Settings.kt`) y las dos líneas de R28-2; `PUBLICAR.md` §2 enlaza ahí. El identificador no se toca, así que `README.md` («Clavero, antes «Seguridad»» e «Identificador») y la política siguen hablando del antiguo hasta el commit de R28-4. Los pasos no se han probado: los prueba el caso D.

**De la lista R-3 no se pierde nada:** los pasos desde la 1.1.0 y el aviso de la 1.2.0 (apartado 2); la marca, el logo y las verificaciones legales (apartado 9).

## Cambios sobre el plan

- **`PublicarTest`, un test aparte,** en vez de repartirlo por los que ya había. Comprueba además que cada enlace y cada guion que nombran seis documentos existen.
- **La sección 4 («Si se pierde la clave de subida») va también al documento de Play,** porque habla de Play Console. Lo que vale para GitHub se ha escrito en el apartado 7.
- **Dependabot** (parte de AU3-6) no está en la lista de ajustes: el plan solo pide *secret scanning* y *push protection*.
- **Francia** dice «aceptado por el dueño»: su respuesta está en `progress.md` (22-12-2026).

## Pruebas

- **Rojo antes:** con los tests nuevos y los documentos de antes, 12 fallos de 41 (`PublicarTest`, 10; `FinalLegalReviewTest` y `PublishedTextsTest`, uno cada uno). `movingToThe30KeepsTheOldAppUntilTheEnd` se añadió después y no se vio en rojo.
- **Verde:** `PublicarTest`, 13 de 13, dentro de la suite.
- **`firmar.sh` con un almacén PKCS12 RSA de 4096 bits** (como el que pide R27-1, con otro alias) de usar y tirar: firma, se comprueba con su huella (salida 0) y con la de hoy se rechaza (salida 1).
- **La suite entera, con la ronda de P.8 y P.10 (23-12-2026):** jvm-check, 3 083 tests y 0 fallos; `:app`, 3 220 tests y **1 fallo**, `RedTeam20Recheck2Test.resistsALongTagOrTitleCostsTheListLinearly`. Mide que un trabajo el doble de largo tarde como mucho 4 veces más, y salió 4,24 con otra compilación a la vez en la máquina. Ese test y lo que prueba no los toca la parte P. Repetida la clase sola: 14 de 14. En jvm-check pasó a la primera.
- **`assembleDebug`, lint, licencias, assets, crates y el manifiesto del APK de depuración:** bien.

## Sin comprobar

- Los ajustes de GitHub del apartado 5: solo los ve el dueño.
- `gh release verify` y `gh release verify-asset` existen en `gh` 2.89.0 y admiten esos argumentos. Contra una *release* de verdad se prueba en P.11.
- Que dos firmas del mismo APK salen idénticas (paso 7 del apartado 3) está comprobado con una clave RSA de 4096 bits de usar y tirar, no con la de Clavero.

## Revisión experto-seguridad-cripto

- Ningún documento da una orden con una contraseña dentro, y ningún almacén puede entrar en Git por descuido (`PublicarTest.theNewKeyIsOnlyInItsEnvironment`).
- Lo reproducible y la atestación se dicen con sus límites (apartado 6); `PublicarTest.nothingSaysMoreThanWhatIsChecked` rechaza las frases que prohíbe O-2.
- La huella de `SECURITY.md` y la de `PUBLICAR.md` son la que exige la CI (`PublicarTest.securityMdGivesTheFingerprintTheCiAsksFor`).

## Revisión Ingeniero Móvil Senior

- El riesgo de instalar una compilación más vieja con el mismo `versionCode` está en el apartado 2.
- Ningún código de la app cambia.

## Revisión Doctor Rust PhD

Nada de Rust.

## Textos para el Abogado Digital (revisión final)

- `docs/PUBLICAR.md` entero. Los textos de O-2, O-4, O-5 y R-2 son literales; el resto está escrito ahora, sobre todo «Lo que esto dice y lo que no» (apartado 6) y «Si se pierde la clave o alguien la tiene» (apartado 7).
- `docs/PUBLICAR-PLAY.md`: solo las líneas de arriba son nuevas.
- `SECURITY.md`, «Claves de firma», y el párrafo «Lo que ninguna comprobación ve» del README.
- README, «Si ya usas Clavero: cómo pasar a la 3.0»: es la variante A, con tres añadidos sin revisar: la lista de ajustes y la cámara, cómo distinguir las dos apps y la carpeta de la copia automática. Falta en la web, en el manual y en las notas de `v2.1.2` (O-1).
