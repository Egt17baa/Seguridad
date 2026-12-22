# Nota para el director de EgtKorin (de parte de Clavero)

22-12-2026. La entrega el dueño. Se ha leído EgtKorin sin cambiar nada: `main` en `9acbd529` y la rama
`claude/android-antimalware-app-mzchz4` en `28899618`.

## 1. Por decidir: `api.pwnedpasswords.com` todavía no está en `main`

- La excepción está en la rama (`41b069e8`, `data/never-block.txt:35`), pero no en el `data/never-block.txt` de `main`.
- `lists.yml` solo publica desde `main` y construye las listas con ese archivo (`--never-block data/never-block.txt`).
  Las listas que se publiquen antes de fusionar la rama salen sin la excepción.
- **Efecto posible:** si una fuente incluyera ese dominio, Clavero no podría comprobar contraseñas filtradas con el
  filtro encendido. No se ha mirado si alguna fuente lo incluye hoy; es una prevención.
- **Propuesta:** si la fusión de la rama va a tardar, llevar antes a `main` solo ese cambio (`41b069e8`: la línea y su
  test). Si va a ser pronto, basta con la fusión.

## 2. Cerrado: las copias `.sgbak` y el inspector de ZIP

- Vuestra prueba del 19-12-2026 con el motor real no dio ningún aviso en 9 copias, de 3,5 KB a 92 MB.
- Los topes de Clavero siguen por debajo de los vuestros: 2 000 entradas frente a 10 000; 33 MiB por entrada frente a
  64 MiB en el primer nivel; y unos 110 MB por copia frente a 256 MiB de estructura y 512 MiB en total.
- La 3.0 no cambia el formato de las copias. Si algún día cambiara un tope, os avisaremos antes.
- Queda solo vuestro GZIP-P1 (un adjunto cuyo contenido cifrado empieza por casualidad como un gzip sale «Análisis
  parcial»), que ya tenéis apuntado para el Plan 6. Clavero no necesita nada más.

## 3. Sin cambios: Clavero instalada desde GitHub

- Sale como riesgo bajo, con el motivo «EgtKorin no ha podido comprobar que la instalara una tienda que reconoce». Es
  cierto, y el usuario puede marcar «Confío en esta app».
- Clavero no pide que se reconozca su certificado ni ninguna excepción. No usa accesibilidad, superposición, SMS ni
  administrador del dispositivo, así que ese motivo solo no debería subir el nivel.

## 4. Para vuestra información: la 3.0 de Clavero

- Lleva un núcleo en Rust, una `.so` por arquitectura. El `applicationId` (`io.github.egt17baa.seguridad`) y el
  certificado de firma no cambian.
- Tiene la licencia GPL-3.0-only, con los mismos términos adicionales y las mismas cabeceras que EgtKorin.
- No hay fecha de publicación. Cuando haya un APK firmado, convendría repetir con él la prueba que hicisteis con el de la
  2.1.2.
