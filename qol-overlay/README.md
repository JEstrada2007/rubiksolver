# RubikSolver 1.1.0 — D6B-32

Aplicación Android 8+ sin permiso INTERNET ni actualizador. El motor, las tablas y los casos de regresión de 1.0.0 se conservan byte por byte.

## Compilación
Java 17, Gradle 8.9, SDK 35. `gradle :engine:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`.

## QoL
Navegación inferior, editor desplegado con centros fijos, validación parcial de piezas/colores y final de paridad/orientación, persistencia de borrador y sesión (incluye origen, solución, paso y pilas de 100 estados), gesto de giro tangencial en modo explícito, restablecimiento de cámara, reproductor guiado, portapapeles, hápticos, pantalla encendida, historial lazy con favoritos/búsqueda y confirmaciones, exportación CSV/JSON, tema y paleta configurable. No hay reconocimiento por cámara ni actualización automática.

Marco del motor: blanco arriba, rojo al frente y azul a la derecha. Respecto al marco del documento, rotación de 180° alrededor del eje frontal-posterior. Las filas U y D se presentan invertidas respecto al índice interno para que la red 2D sea físicamente coherente.

## GitHub Actions
Sustituir `rubik-android-source.zip` en la raíz y `.github/workflows/compilar-rubik.yml` por el workflow nuevo (usar el nombre original). La compilación se dispara por cambios. Descargar el artefacto desde Actions. No se ha verificado la UI en un dispositivo.

## Firma persistente (opcional, necesaria para actualizaciones futuras sin desinstalar)
Generar y custodiar localmente una clave propia, no incluirla en el repositorio ni en el ZIP. Por ejemplo, con JDK:
```
keytool -genkeypair -v -keystore rubik-release.jks -storetype JKS -alias rubik -keyalg RSA -keysize 3072 -validity 10000
```
Crear secrets de Actions: `RUBIK_SIGNING_KEY_B64` (contenido de la clave codificado en base64, no subir la clave), `RUBIK_SIGNING_STORE_PASSWORD`, `RUBIK_SIGNING_KEY_PASSWORD`, `RUBIK_SIGNING_ALIAS` (`rubik`). Mantener una copia de seguridad privada de la clave. Sin secrets se compila debug; con secrets se genera además una APK firmada. Para publicarla manualmente, ejecutar el workflow con `publish_release=true` en main. La clave debug de 1.0.0 fue efímera; una firma nueva puede exigir desinstalar 1.0.0. Exportar estado/historial antes. No hay importación de historial en esta versión; JSON conserva datos como archivo externo. A partir de la primera APK con clave persistente, usar la misma clave para conservar datos en futuras actualizaciones.

## Verificación pendiente
Las funciones puras QoL se probaron localmente en JVM; CI ejecutará los tests JUnit y lint. Pruebas de pantalla y gestos sobre un Android real siguen pendientes. Comprobar editor completo, restauración tras cierre, reproductor, favoritos/exportación, gestos y paleta en dispositivo antes de distribuir.
