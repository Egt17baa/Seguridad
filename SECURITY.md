# Política de seguridad

## Reportar una vulnerabilidad

No publiques contraseñas, frases semilla, tokens, claves privadas ni detalles de un exploit sin corregir en una incidencia pública.

Para un informe sensible, utiliza la función **Private vulnerability reporting** de GitHub si está habilitada en este repositorio. Si no aparece, escribe a seguridad.egt17baa@gmail.com antes de publicar los detalles. Incluye la versión o commit afectado, el impacto, los pasos mínimos para reproducirlo y una propuesta de mitigación si la conoces.

## Alcance

Se agradecen informes sobre la aplicación Android, el cifrado y la bóveda, las importaciones/exportaciones, el manejo de datos sensibles, dependencias y flujos de GitHub Actions.

## Expectativas y limitaciones

- No envíes datos reales de la bóveda ni frases semilla para demostrar un fallo.
- No se promete un plazo de respuesta ni una recompensa.
- La ausencia de vulnerabilidades conocidas no significa que la aplicación haya pasado una auditoría independiente.

## Claves de firma

Los APK de Clavero que se publican en *Releases* están firmados con un certificado cuya huella SHA-256 es:

`74:63:98:EA:37:06:5C:F0:F3:B2:AC:A2:23:FB:8C:DB:79:16:7C:B4:C5:3B:8D:21:EF:E3:C0:71:17:93:DF:9E`

Para comprobarla: `apksigner verify --print-certs Clavero-vX.Y.Z.apk`. Si sale otra, no lo instales. Los APK de prueba de *Actions* llevan una clave de prueba pública: no son versiones de Clavero para usar.

Si se supiera que la clave está comprometida, se avisaría en el README y en los avisos de seguridad de este repositorio en GitHub, con lo que hay que hacer. No se promete un plazo.
