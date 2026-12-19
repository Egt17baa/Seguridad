## Qué cambia

<!-- Qué hace este cambio y por qué. -->

## Comprobaciones

- [ ] `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:checkLicense :app:checkFragmentVersion :app:checkAssets` y `./gradlew -p jvm-check test` pasan.
- [ ] `bash scripts/check-manifest.sh app/build/outputs/apk/debug/app-debug.apk` da OK: ningún componente exportado ni permiso nuevo.
- [ ] Los formatos guardados de Clavero (`SG1:`, `.sgenc`, `seguridad-vault`, `seguridad-backup`, `SGK1:`, `SGM1:`, `SGS1:`…) se siguen leyendo, con tests sobre datos reales anteriores si cambia alguno. Los de CriptoPanel (`CP1:`, `.cpenc`, `criptopanel-vault`) se rechazan con el error genérico desde la 1.3.1.
- [ ] Las dependencias nuevas son gratuitas, compatibles con la GPL-3.0-only y permisivas (Apache-2.0, MIT, BSD, ISC; CC BY o Unicode-3.0 para datos), o tienen el dictamen del Abogado Digital (O-8 de la GPLv3). Los archivos nuevos llevan la cabecera SPDX.

## Cambios de seguridad

- [ ] **`gradle/verification-metadata.xml` o `jvm-check/gradle/verification-metadata.xml`:** si este PR los cambia, el cambio se revisa como un cambio de seguridad. Cada entrada añadida o cambiada (un `<component` nuevo o una suma `<sha256` nueva o distinta en un componente que ya estaba) corresponde a una dependencia o un plugin que este PR añade o actualiza a propósito, y su versión y su origen están comprobados. El trabajo **dependency-metadata** de la CI dice en el resumen cuántas entradas `<component` y cuántas sumas se añaden, cambian o quitan.
- [ ] Si toca `.github/workflows/`, los secretos de firma solo se leen en los trabajos del entorno `firma` (y, mientras sigan en el repositorio, solo con una etiqueta `v*` empujada o una ejecución a mano desde `main`: un push a `main` no firma), solo en el paso que empaqueta y nunca en el de tests y lint; las acciones nuevas están fijadas por SHA, y `build-apk.yml` no cambia de nombre ni de sitio (su número de ejecución es el `versionCode`).
