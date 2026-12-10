# Tinkuy

Tinkuy es una aplicación Android para descubrir, vender y comprar productos artesanales. Ofrece flujos diferenciados para compradores y productores, con catálogo, inventario, carrito, cotizaciones, propuestas, pedidos y notificaciones.

## Funcionalidades

- **Comprador:** explora el catálogo, guarda favoritos, gestiona el carrito, solicita cotizaciones y sigue sus pedidos.
- **Productor:** administra productos y stock, responde solicitudes con propuestas y actualiza el estado de los pedidos.
- **Ambos roles:** perfil, autenticación, notificaciones y precios presentados en soles. Las propuestas y pedidos conservan los precios históricos verificables.

## Arquitectura

Kotlin y Jetpack Compose organizan la interfaz. ViewModels y repositorios separan la presentación de los datos; Hilt gestiona dependencias. Room v16 conserva datos locales mediante migraciones no destructivas. Firebase Authentication y Firestore proporcionan identidad y sincronización; WorkManager reintenta trabajo pendiente por cuenta. Cloudinary aloja las imágenes de productos y perfiles.

Las reglas se mantienen en `firestore.proposals.rules`. `firebase.production.json` y `firebase.emulator.json` apuntan a ese archivo; la configuración de emuladores es independiente de la publicación.

## Requisitos

- Android Studio con JDK 17 o posterior y Android SDK Platform 37.
- Android 8 (API 26) o posterior para instalar la aplicación.
- Node.js y Firebase CLI para ejecutar la suite de reglas en emulador.

## Configuración local

1. Obtén acceso al proyecto Firebase correspondiente y coloca su `google-services.json` en `app/`. Este archivo está excluido de Git.
2. Define en el `gradle.properties` del usuario, fuera del repositorio, los valores públicos de Cloudinary:

   ```properties
   tinkuyCloudinaryCloudName=<nombre-del-cloud>
   tinkuyCloudinaryProductsPreset=<preset-de-productos>
   tinkuyCloudinaryProfilesPreset=<preset-de-perfiles>
   ```

   No incluyas secretos de Firebase ni el API Secret de Cloudinary en la aplicación o el repositorio. Los presets de carga deben estar restringidos por formato y tamaño.

## Compilación

Compilación debug conectada a Firebase real, con sincronización comercial activa y emuladores desactivados:

```powershell
.\gradlew.bat :app:assembleDebug '-PtinkuyCommercialSync=true' '-PtinkuyFirebaseEmulators=false'
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. La sincronización comercial está desactivada si no se pasa explícitamente la propiedad correspondiente.

## Pruebas de reglas en emulador

La suite comercial usa exclusivamente Firestore Emulator y exige un host local:

```powershell
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080'
npx firebase-tools emulators:exec --project demo-tinkuy-integration --config firebase.emulator.json --only firestore "node firebase-tests/spark-commercial.emulator.cjs"
```

No apuntes pruebas automatizadas ni datos de ejemplo a un proyecto Firebase real. Los scripts de demo se deben ejecutar solo con los emuladores locales.

## Limitaciones conocidas

- La sincronización comercial de pedidos admite una línea por pedido; el carrito con varias líneas se conserva para completar compras por separado.
- Propuestas y pedidos históricos sin precio original verificable se muestran sin descuento reconstruido.
- La carga de imágenes requiere los presets de Cloudinary configurados por el equipo.
