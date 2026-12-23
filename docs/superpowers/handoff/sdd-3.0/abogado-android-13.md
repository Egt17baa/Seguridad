# El Abogado Digital: Android 13 como mínimo en la 3.0

**Veredicto: se puede hacer, con cambios en los textos.** Ninguna norma obliga a mantener la 2.x ni a avisar formalmente. La política no cambia por esto. Nada frena R34-1.

Leído en la línea principal (`1bc736b3`) y en `origin/gh-pages`. No he ejecutado nada.

## 1. Deberes con quien usa la 2.x en Android 8 a 12

**Ninguno, más allá de decirlo claro.** Vale mientras la app siga siendo gratuita y sin actividad económica:

| Norma | Por qué no obliga | Comprobado |
|---|---|---|
| Reglamento (UE) 2024/2847 (CRA): arreglos durante el soporte | El software libre que quien lo hace no monetiza no es actividad comercial (considerando 18) | En una búsqueda de hoy, que cita el texto y la página de la Comisión; no en EUR-Lex |
| Ley de consumidores (RDLeg. 1/2007), art. 115 ter: actualizaciones | Rige entre empresario y consumidor; aquí no hay empresario | De memoria |
| Directiva (UE) 2024/2853, art. 2.2: productos defectuosos | Excluye el software libre fuera de una actividad comercial | De memoria; EUR-Lex no respondió |
| RGPD | Clavero no trata datos de nadie | Dictámenes anteriores |

Queda el criterio general del art. 1902 CC (de memoria): no callar un daño previsible. De ahí salen O-1 y O-2.

## 2. Cómo se ofrece la 2.1.2

**Enlazada con aviso, y siempre a la página de su *release*, nunca al APK.** Esa página puede llevar el aviso arriba; el enlace directo se lo salta.

- En la web, el botón es solo para la 3.0. La 2.1.2 va en una línea de texto debajo.
- Es para quien ya la usa. A quien empieza no se le recomienda.
- **No se borra** la *release* ni su APK: hay quien los necesita para actualizar y exportar.

## 3. Cuándo cambia cada texto

| Texto | Cuándo |
|---|---|
| **README** | En el commit de `minSdk = 33`. Lo de «desde Android 9, 10 o 12» y «Android 8 a 11», con la limpieza (R34-2) |
| **`SECURITY.md`** | En el mismo commit de `minSdk = 33` |
| **Notas de `v3.0.0`** | Antes de la etiqueta, y las reviso |
| **Notas de `v2.1.2`** | El mismo día, con **comprobar-publicada** en verde. No es inmutable (leído en la API) |
| **Web y manual** | El mismo día, con la *release* ya publicada, no antes |
| **Ficha de Play** | Lo que se pega no cambia. La versión larga, con la limpieza |
| **Política** | No cambia |

**La política no nombra el aviso del portapapeles.** Solo dice, en general, «los avisos que ya aceptaste» (`docs/privacidad.html:36`). **Se deja como está**, también «desde Android 9» y «desde Android 12» (`:37` y `:57`): la misma página sirve a quien siga en la 2.1.2, y esas frases son ciertas para las dos versiones. El cambio del identificador va aparte, como ya estaba decidido.

## 4. Los textos

### Obligatorio (regla de veracidad)

**O-1. El requisito y lo que pasa con la 2.1.2.**

**README, aviso de arriba**, entero:

> **¿Ya usas Clavero 2.1.2 o anterior?** La 3.0 necesita Android 13 o posterior y no se instala encima. No desinstales nada todavía: lee antes [cómo pasar a la 3.0](#si-ya-usas-clavero-cómo-pasar-a-la-30). Si desinstalas sin una copia, pierdes lo guardado.

**README y notas de `v3.0.0`**, antes de los pasos de la variante A:

> **Clavero 3.0 necesita Android 13 o posterior.** En un Android anterior no se puede instalar. Tienes tres opciones:
>
> - actualizar Android, si tu móvil lo permite;
> - pasar tus bóvedas a otro móvil con Android 13 o posterior, con una copia de cada una y los pasos de abajo;
> - seguir con la 2.1.2. Funciona como hasta ahora, pero no tendrá más versiones ni arreglos, tampoco de seguridad, ni recibe los de la 3.0.

**El paso 3 de la variante A**, en los dos sitios:

> 3. Instala la 3.0, en este móvil o en el nuevo, y pulsa «Importar una copia exportada». Si cambias de móvil, pasa antes las copias a él. Te pedirá la contraseña maestra de esa bóveda.

**Notas de `v2.1.2`**, arriba; sustituye a la línea que ya estaba en `docs/PUBLICAR.md` §9, que se cambia igual:

> **Esta versión ya no recibe arreglos, tampoco de seguridad.** La sustituye la 3.0, que necesita Android 13 o posterior. Para pasar a ella hace falta una copia de cada bóveda: no desinstales esta versión sin leer antes los pasos en las notas de la 3.0.

**Web:**

- `index.html:46`: «Gratis · Código abierto · Android 13 o posterior»
- `:150`: «Clavero 3.0 para Android 13 o posterior, desde GitHub.»
- `:192`, la última frase: «Clavero 3.0 necesita Android 13 o posterior.»
- Encima del botón:
  > **¿Ya usas Clavero 2.1.2 o anterior?** La 3.0 necesita Android 13 o posterior y no se instala encima. No desinstales nada todavía: lee antes [cómo pasar a la 3.0](…). Si desinstalas sin una copia, pierdes lo guardado.
- Debajo del botón:
  > ¿Tienes un Android anterior al 13? La 3.0 no se puede instalar. Si ya usas la [2.1.2](https://github.com/Egt17baa/Seguridad/releases/tag/v2.1.2), puedes seguir con ella, pero ya no recibe arreglos, tampoco de seguridad. Si empiezas ahora, no te la recomendamos.

**Manual.** Son siete sitios, no solo las tres frases de la web:

- `manual.html:48`: «Funciona en móviles con Android 13 o posterior.»
- `:1075`: quitar «(las HEIC, desde Android 9)».
- `:1133`: quitar la frase de Android 8.
- `:1197`: quitar «desde Android 12,» y «; en Android 8 a 11 son más opacos».
- `:1214`: quitar «desde Android 12.»
- `:1228`: «**No sale «Transparente»:** tu Android es anterior al 14. La app lo dice: «Transparente», desde Android 14.»
- `:1254`, la última frase:
  > El teclado puede guardar lo copiado en su historial: la app lo marca como dato sensible, pero no puede impedirlo ni lo borra de ahí.

**O-2. `SECURITY.md`,** apartado nuevo antes de «Alcance»:

> ## Versiones con arreglos
>
> Los arreglos, también los de seguridad, salen solo en la última versión publicada. Desde que se publique la 3.0, la 2.x no recibe ninguno.
>
> Si se conociera un fallo grave de la 2.1.2, se avisaría en el README y en los avisos de seguridad de este repositorio en GitHub. No se promete un plazo.

Es un compromiso pequeño del dueño: avisar, no arreglar. Conviene que lo sepa.

### Recomendado

**R-1. Que no se pierda el límite al quitar el aviso A14.** Era el único texto de la app que decía que el teclado puede guardar lo copiado. Desde Android 13 la app marca la copia como sensible, pero respetarlo depende del teclado. Al final de `CLIPBOARD_CLEAR_HINT` (`ToolTexts.kt`), en el commit B:

> El teclado puede guardar lo copiado en su historial: Clavero lo marca como dato sensible, pero no puede impedirlo.

En ese mismo texto sobra «desde Android 10».

**R-2. Ficha, versión larga** (no se pega en Play). Quitar «(desde Android 9)» y «(desde Android 12)» de `:101`, y «desde Android 12,» de `:110` y de `:111`. «Desde Android 14» se queda.

**R-3. Si armv7 sale del APK,** junto al requisito, en el README, las notas y la web:

> Tampoco se instala en móviles con un sistema de 32 bits.

## 5. La frase de R31-1

**Vale, con un ajuste.** «El cifrado», a secas, abarca toda la app, y lo que se diseñó así es el cifrado para un contacto. Además conviene decir la consecuencia. Al final de «Lo que no protege» (`README.md:81`), antes de «No hay auditoría independiente.»:

> La firma usa Ed25519, que no es poscuántica: lo diseñado para resistir también a ordenadores cuánticos futuros es el cifrado para un contacto, no la firma. Quien pudiera romperla podría firmar como tú.

No se añade «pero no podría leer nada»: suena a promesa.

## Sin comprobar

- Los artículos marcados «de memoria».
- El paso de un móvil con Android 8 a 12 a otro con la 3.0. Conviene probarlo una vez antes de publicar.

## Para `progress.md`

> **El Abogado, Android 13 como mínimo (23-12-2026, sobre `1bc736b3`): se puede hacer, con cambios en los textos.** Ningún deber legal con quien se queda en Android 8 a 12, salvo decirlo claro (software libre, gratuito y sin actividad económica). La 2.1.2 se enlaza con aviso, siempre a la página de su *release* y nunca al APK; no se borra ni se recomienda a quien empieza. O-1: el requisito y las tres opciones, en el README, las notas de `v3.0.0` y de `v2.1.2`, la web y siete sitios del manual. O-2: «Versiones con arreglos» en `SECURITY.md`. El README y `SECURITY.md`, con el commit de `minSdk = 33`; la web, el manual y las notas de `v2.1.2`, el día de la publicación, con **comprobar-publicada** en verde. **La política no cambia:** no nombra el aviso A14 y sirve también a quien siga en la 2.1.2. La parte de la ficha que se pega en Play tampoco cambia. R-1: al quitar A14, el límite del teclado pasa a `CLIPBOARD_CLEAR_HINT`. R-2: la versión larga de la ficha. R-3: la frase de los 32 bits, solo si armv7 sale. R31-1: vale con el texto ajustado del dictamen. Vuelven al Abogado las notas de `v3.0.0`, y la web y el manual.
