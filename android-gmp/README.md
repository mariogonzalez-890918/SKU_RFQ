# GMP ERP para Android

Aplicación Android 10 o superior para celulares y tablets. En tablets se muestra en **horizontal** hacia cualquiera de los dos lados; los celulares conservan la rotación normal. Se reconoce como tablet una pantalla de al menos 600 dp en su lado menor. Usa el ERP del servidor con sus usuarios y permisos, sin la barra de Chrome. No guarda contraseñas del servidor en el código.

## Acceso

1. Instala la [APK firmada más reciente](https://github.com/mariogonzalez-890918/SKU_RFQ/releases/download/android-latest/GMP_ERP_Android.apk).
2. Pulsa **Conectar con GMP** y elige Automático, Solo red local o Solo ZeroTier.
3. Inicia sesión con tu usuario habitual.

Direcciones confirmadas por el administrador:

| Conexión | Dirección |
| --- | --- |
| Local | `http://192.178.0.220:8080/` |
| ZeroTier | `http://10.82.173.226:8080/` |

Las direcciones se pueden cambiar desde **Menú → Conexión local / ZeroTier**. El modo automático comprueba `/api/version` sin enviar credenciales y busca primero local. Fuera de la empresa se requiere ZeroTier activo y autorizado; la APK no sustituye esa conexión. Ambos accesos deben corresponder al mismo ERP.

Los Excel/PDF/XML se guardan en **Descargas/GMP**. Los previos se imprimen con el servicio de impresión de Android, incluida la opción Guardar como PDF. La aplicación permite seleccionar archivos desde Android para las funciones del ERP. Los datos de pruebas y producción siguen separados por el propio servidor.

## Actualizaciones

Las pantallas y reportes se cargan desde el servidor y reciben sus cambios al volver a abrir o recargar la página. La APK revisa en GitHub al abrir y regresar a la aplicación, con un intervalo mínimo de 15 minutos. También existe **Menú → Buscar actualización**.

Una APK nueva se descarga y verifica contra el hash del canal, el nombre del paquete y la firma instalada. Android exige confirmar la instalación y puede pedir autorizar instalaciones desde GMP. La app no intenta eludir esa confirmación. No se cambia de conexión ni se recarga una captura para comprobar actualizaciones.

El flujo `GMP Android APK` compila, prueba y publica automáticamente al cambiar `android-gmp/**` en `main`. Usa JDK17, Gradle8.11.1, Android SDK35 y AGP8.9.2. Los cuatro secretos `GMP_ANDROID_KEYSTORE`, `GMP_ANDROID_STORE_PASSWORD`, `GMP_ANDROID_KEY_PASSWORD` y `GMP_ANDROID_KEY_ALIAS` conservan la firma entre versiones; no deben eliminarse ni cambiarse para actualizar instalaciones existentes. La clave privada no se incluye en archivos ni artefactos del repositorio.

Las versiones tienen etiquetas `android-v3.4.0-b<versionCode>`. El canal `android-latest/update.json` se actualiza después de publicar la APK completa. La APK se distribuye directamente, no mediante Google Play.

## Límites

La APK es para Android, no para iOS. El servidor y su red deben estar disponibles. Las dos direcciones iniciales usan HTTP según la instalación existente. La app solo carga recursos del servidor seleccionado, no ignora errores de certificados y nunca envía cookies de ERP a GitHub. Para pruebas de origen, nombres de descarga y actualizaciones ejecuta `gradle -p android-gmp testDebugUnitTest`.
