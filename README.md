# Tinkuy

Tinkuy es una aplicación Android para comprar y vender productos artesanales. Un comprador puede explorar el catálogo, guardar favoritos, comprar y pedir cotizaciones. Un productor puede publicar productos, gestionar su stock y responder solicitudes. Cada cuenta puede cambiar de modo desde su perfil.

## Cómo funciona

- **Catálogo y perfiles.** Los productos se vinculan al productor por su UID. El nombre, la foto y la ubicación pública se leen del perfil del productor. Los datos privados de la cuenta se mantienen en un documento separado.
- **Compras.** Una confirmación del carrito crea un pedido por productor. Cada pedido admite hasta tres productos distintos y varias unidades por producto, según el stock. Los grupos que el servidor no confirma permanecen en el carrito.
- **Inventario y seguimiento.** Firestore reserva todas las líneas de un pedido en la misma operación. Al cancelar, las unidades vuelven al stock. Al iniciar producción, se consume la reserva. El pedido conserva los precios y descuentos que se acordaron en la compra.
- **Cotizaciones y propuestas.** El comprador solicita una cotización para un producto. El productor responde con un precio, un plazo y una vigencia. Una propuesta aceptada puede generar un pedido sin duplicarlo al reintentar.
- **Opiniones.** Después de la entrega confirmada, el comprador puede valorar cada producto y, opcionalmente, al productor una vez por pedido. Se muestran resultados calculados a partir de opiniones reales. Las opiniones nuevas muestran únicamente el nombre abreviado del perfil del comprador.
- **Inicio.** Los destacados muestran hasta cuatro productos activos con stock, ordenados por unidades vendidas. Las confirmaciones suman unidades y las cancelaciones de pedidos confirmados las restan. Si faltan productos con ventas, se completa la selección en orden estable. La categoría elegida se aplica en ambos casos.

## Dónde está el código

| Ruta | Contenido |
| --- | --- |
| `app/src/main/java/com/proyecto/myapplicationtinkuy/ui` | Pantallas y componentes de Jetpack Compose, además de los ViewModels. |
| `app/src/main/java/com/proyecto/myapplicationtinkuy/model` | Modelos y validaciones de catálogo, perfiles, pedidos y propuestas. |
| `app/src/main/java/com/proyecto/myapplicationtinkuy/data` | Repositorios, tablas y consultas de Room, autenticación y acceso a Firestore y Cloudinary. |
| `app/src/main/java/com/proyecto/myapplicationtinkuy/sync` | Sincronización entre Room y Firebase y reintentos con WorkManager. |
| `app/src/test` y `app/src/androidTest` | Pruebas unitarias y pruebas Android. |
| `firebase-tests` | Pruebas de reglas y utilidades de inventario y datos de prueba. |
| `firestore.proposals.rules` | Reglas vigentes del proyecto y del emulador. Los demás archivos `.rules` conservan versiones de trabajo anteriores. |

La aplicación usa Kotlin, Jetpack Compose y MVVM. Hilt proporciona las dependencias. Room 16 guarda los datos locales y conserva las bases antiguas mediante migraciones. Firebase Authentication identifica las cuentas y Firestore aplica los permisos comerciales en el plan Spark. Cloudinary almacena las fotos.

## Preparar el proyecto

1. Abre el proyecto en Android Studio. Usa un JDK 17 o posterior y el SDK de Android con Platform 37. La aplicación requiere Android 8 o posterior.
2. Para compilar contra Firebase real, coloca en `app/` el archivo `google-services.json` del proyecto autorizado. No lo agregues al repositorio.
3. Si necesitas habilitar la carga de fotos, configura en el `gradle.properties` de tu usuario, fuera del repositorio, el nombre público de Cloudinary y los ajustes de carga autorizados.

   ```properties
   tinkuyCloudinaryCloudName=<nombre-publico>
   tinkuyCloudinaryProductsPreset=<ajuste-para-productos>
   tinkuyCloudinaryProfilesPreset=<ajuste-para-perfiles>
   ```

   Los ajustes de carga deben limitar el tamaño y el tipo de archivo. Mantén las claves privadas fuera de la aplicación y del repositorio.

## Compilar e instalar

Para compilar el APK con sincronización comercial y conexión a Firebase real, ejecuta en PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug '-PtinkuyCommercialSync=true' '-PtinkuyFirebaseEmulators=false'
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. Para actualizar una instalación con la misma firma y conservar sus datos, usa:

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Ejecutar las pruebas

Las pruebas que crean cuentas, productos o pedidos usan el proyecto aislado `demo-tinkuy-integration`. Las reglas se cargan desde `firebase.emulator.json`. Se necesita Node.js y Firebase CLI para ejecutar la suite comercial.

**Pruebas unitarias:**

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

**Pruebas comerciales y de reglas:**

```powershell
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080'
npx firebase-tools emulators:exec --project demo-tinkuy-integration --config firebase.emulator.json --only firestore "node firebase-tests/spark-commercial.emulator.cjs"
```

**Pruebas Android con Authentication y Firestore aislados:** inicia ambos emuladores en una terminal.

```powershell
npx firebase-tools emulators:start --project demo-tinkuy-integration --config firebase.emulator.json --only auth,firestore
```

En otra terminal, con un teléfono conectado por USB y depuración habilitada, prepara las categorías de prueba y ejecuta la variante aislada.

```powershell
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080'
$env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099'
node firebase-tests/seed-demo.cjs
adb reverse tcp:8080 tcp:8080
adb reverse tcp:9099 tcp:9099
.\gradlew.bat :app:connectedDebugAndroidTest '-PtinkuyCommercialSync=true' '-PtinkuyFirebaseEmulators=true' '-PtinkuyEmulatorHost=127.0.0.1'
```

La variante de emulador tiene un identificador de aplicación separado y desactiva la carga real a Cloudinary. Usa las comprobaciones de producción solo para lecturas autorizadas.

## Revisar el ambiente de producción

`firebase.production.json` selecciona `firestore.proposals.rules` para producción. Antes de cualquier publicación, respalda las reglas vigentes, prueba los cambios en el emulador y confirma el proyecto de destino. Para consultar candidatos de demostración y sus referencias sin escribir datos, usa Google Cloud CLI con una cuenta autorizada.

```powershell
gcloud auth login
node firebase-tests/inventory-demo.cjs
```
