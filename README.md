# Tinkuy

Aplicación Android para consultar productos artesanales, solicitar cotizaciones y gestionar pedidos entre compradores y productores.

## Modos de uso

- **Comprador**. Es el modo inicial. Incluye catálogo, favoritos locales, carrito, solicitudes de cotización, propuestas recibidas y pedidos realizados.
- **Productor**. En **Perfil → Activar modo productor**, confirma el cambio para publicar, editar y desactivar productos propios, responder solicitudes y consultar pedidos recibidos. Puedes volver al modo comprador desde el mismo perfil. La selección se guarda en este dispositivo por UID y conserva una sola cuenta.

La selección organiza pantallas e historial. Firestore sigue autorizando operaciones por UID, propiedad y participación. Los ejemplos sin propietario identificado sirven para explorar el catálogo y quedan fuera de las compras y cotizaciones.

## Arquitectura

Jetpack Compose → ViewModel → repositorios → Room v13 y Firebase. Room es la fuente de datos de la interfaz. Hilt provee las dependencias y WorkManager sincroniza por cuenta. Firebase Auth administra la identidad, Firestore almacena datos compartidos y Cloudinary almacena las fotografías. Los estados comerciales y de sincronización son independientes.

## Preparar otro equipo

1. Abre el repositorio en Android Studio con el JDK integrado y el SDK de compilación 37. Para instalar, usa Android 8.0 (API 26) o posterior. Gradle Wrapper usa Gradle 9.3.1.
2. Coloca el `google-services.json` autorizado en `app/google-services.json`. Debe corresponder al proyecto y registrar el paquete `com.proyecto.myapplicationtinkuy`. Android Studio configura el SDK local mediante `local.properties`. Ambos archivos quedan fuera de Git.
3. En el `gradle.properties` **del usuario** (en Windows, `%USERPROFILE%\.gradle\gradle.properties` por defecto), configura:

   ```properties
   tinkuyCloudinaryCloudName=<cloud-name-del-equipo>
   tinkuyCloudinaryProductsPreset=tinkuy_products
   tinkuyCloudinaryProfilesPreset=tinkuy_profiles
   tinkuyFirebaseEmulators=false
   tinkuyCommercialSync=false
   ```

   Android selecciona el preset correspondiente y valida un máximo de 5 000 000 bytes. Las cargas reales de fotos quedan por comprobar manualmente. Los presets unsigned no verifican el UID de Firebase. El API Secret no se usa en Android.
4. Ejecuta desde la raíz:

   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```

   El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. Transfiérelo al teléfono y ábrelo con el instalador de Android, o activa Depuración USB, acepta la huella del equipo y ejecuta `adb install -r .\app\build\outputs\apk\debug\app-debug.apk`. Si Android detecta una firma distinta, conserva la instalación y sus datos hasta decidir cómo migrarlos.

## Firebase y alcance comercial

- Para categorías carga `textiles`, `ceramics` y `food` según [la referencia JSON](docs/CATEGORIAS_FIRESTORE.json). Desde Android son de solo lectura. Las consultas de la entrega usan índices simples automáticos.
- Las reglas para revisión y publicación manual en Firebase Console están en [firestore.integration-draft.rules](firestore.integration-draft.rules). `firebase.json` mantiene la configuración anterior. No uses ese archivo para publicar las reglas nuevas.
- Mantén `tinkuyCommercialSync=false` en el entorno real hasta completar una prueba Android aislada y autorizar la publicación de las reglas. La [guía de seguridad](docs/REGLAS_NEGOCIO_SEGURIDAD.md) detalla cómo probar con Firebase Emulator Suite, cómo activar la sincronización y cómo regularizar propuestas antiguas usando fechas verificadas.
- El prototipo Firestore reserva stock y confirma una línea por pedido. Los grupos de varias líneas por productor permanecen en el carrito. Un pedido pendiente en Room todavía requiere confirmación remota. Firebase permanece en Spark.

## Documentación

- [Modelo de datos Room](docs/MODELO_DATOS_ROOM.md)
- [Modelo de datos Firestore](docs/MODELO_DATOS_FIRESTORE.md)
- [Reglas de negocio y seguridad](docs/REGLAS_NEGOCIO_SEGURIDAD.md)

Mantén fuera de Git el manual técnico, la configuración de usuario, credenciales de servicios, APK, cachés, logs y exportaciones de emuladores.
