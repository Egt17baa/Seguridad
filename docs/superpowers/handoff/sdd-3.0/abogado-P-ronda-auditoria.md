# El Abogado Digital: los textos de la ronda de la auditoría de P

**Veredicto: visto bueno, con un cambio obligatorio (O-1).** Lo demás son dos recomendaciones. Aplicado O-1 tal cual, no hace falta que vuelva a mí. Leído en `4f10b54a`, sin tocar nada.

## Obligatorio

**O-1. `SECURITY.md:29`: «El artefacto `Clavero-apk` lleva la firma real» no siempre es cierto.** El flujo anterior a la 3.0 daba ese mismo nombre al APK de **build**, que en los *push* y los PR va con la clave de prueba pública. `main` conserva ese flujo, y en GitHub siguen sin caducar artefactos `Clavero-apk` de la rama de trabajo, el último de hoy. Quien lea la frase puede dar por bueno un APK de prueba. En lugar de esa frase:

> El artefacto `Clavero-apk` tampoco es para usar: es para probar una versión antes de publicarla, y hasta la 2.1.3 podía llevar la clave de prueba. Descarga Clavero solo desde *Releases*.

## Bien, sin cambios

- **La suma antes de instalar** (`PUBLICAR.md`, paso 3, y README, paso 4). **comprobar-firma** escribe esa suma en su resumen, y el «Laboratorio de hashes» de la 2.x calcula la de un archivo.
- **La etiqueta, no desde la web,** y su porqué.
- **`ubuntu-26.04`, prueba-abort y prueba-campo fuera de `main`, y la plantilla de PR:** coinciden con el flujo. Solo un paso lee los secretos, y ejecuta `firmar.sh`.
- **«La etiqueta, desde el móvil»:**
  - No promete de más: un solo repositorio, un permiso y un día, y dice qué hacer si GitHub pide *Workflows*.
  - No expone datos del dueño. Solo sale el seudónimo, y el testigo no se escribe en ninguna orden. `git tag vX.Y.Z <commit>` crea una etiqueta ligera, sin nombre ni correo.
  - Nombrar Termux vale: es una instrucción general y no dice que el dueño la use.

## Recomendado

**R-1. El límite de `publicacion`** (README, paso 3 bis) se queda corto: esa *release* también podría llevar archivos. En lugar de «con su propio flujo podría crear una *release* sobre una etiqueta que ya exista y gastar ese nombre»:

> con su propio flujo podría crear una *release* sobre una etiqueta que ya exista, con los archivos que quisiera, y gastar ese nombre.

La frase siguiente, «Sin la clave, no puede firmar un APK como los de Clavero», se queda. Es la razón para comprobar la huella.

**R-2. Dos avisos en «La etiqueta, desde el móvil».**

- Al final del paso 4, para que nadie publique su correo sin querer:
  > No añadas `-a`, `-s` ni `-m`: la etiqueta llevaría el nombre y el correo que tenga puestos Git, y serían públicos.
- Al final del paso 7:
  > El testigo puede seguir en el portapapeles: copia otra cosa encima. No lo enseñes en una captura.

## Sin comprobar

- Las órdenes en un Termux de verdad y contra GitHub, y que el *ruleset* deje pasar el testigo. El informe del autor lo dice igual.

## Para `progress.md`

> **El Abogado, textos de la ronda de la auditoría de P (23-12-2026, sobre `4f10b54a`): visto bueno, con O-1.** O-1: en `SECURITY.md:29`, `Clavero-apk` no siempre lleva la firma real, porque el flujo anterior a la 3.0 usaba ese nombre también para APK con la clave de prueba, y siguen descargables; texto nuevo en el dictamen. R-1: la *release* que podría crear quien ya escribe en el repositorio también podría llevar archivos. R-2: la etiqueta, sin `-a`, `-s` ni `-m`, y vaciar el portapapeles tras usar el testigo. Lo demás, bien; las instrucciones del testigo no exponen datos del dueño. Con O-1 aplicado tal cual, no vuelve al Abogado.
