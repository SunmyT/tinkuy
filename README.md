# Tinkuy

Aplicación Android para comprar y vender productos artesanales, cotizar y seguir pedidos. La rama de integración usa Room v15. Firebase real y Cloudinary quedan fuera de las pruebas del demo.

## Estado de la etapa

| Módulo | Implementado | Verificado |
| --- | --- | --- |
| Identidad y perfil | Registro, verificación, inicio de sesión, edición de perfil, saludo por UID y modo comprador/productor persistido por cuenta. | Flujo en Moto G23, aislamiento de cuentas y coincidencia del perfil local y remoto tras una edición. |
| Catálogo e inventario | Catálogo, favoritos, gestión de productos, imágenes neutras de respaldo, reposición y reserva de stock. | Creación, edición de disponibilidad, reposición y recuperación de stock tras cancelación. Se corrigió el cierre de Mis productos al renderizar las acciones de la tarjeta. |
| Carrito y cotizaciones | Compra con clave de operación, recuperación del carrito ante rechazo, solicitudes y propuestas con precio editable, total, vigencia por calendario y detalles opcionales. Una transacción vincula una sola propuesta vigente por solicitud y controla qué propuesta puede generar el pedido. | Envío y recepción, aceptación y rechazo, sustitución tras vencimiento o rechazo, concurrencia con clientes aislados y reintento del mismo UUID mediante WorkManager en el Moto. |
| Pedidos, seguimiento y avisos | Pedidos por rol, historial de eventos, actualizaciones de estado y bandeja interna con acceso al registro y retorno a la bandeja. | Un pedido de propuesta siguió el ciclo hasta Entregado en el Moto. Firestore y Room coincidieron en los cinco eventos, el importe, los participantes y el estado. Se verificó una clave de operación y la liberación de la reserva. |

Compose y ViewModel leen Room a través de repositorios. Hilt provee dependencias y WorkManager sincroniza por UID con Firebase Auth y Firestore. La navegación, los filtros y los avisos respetan la sesión y el rol. Las reglas comprueban identidad, propiedad y participación. El demo usa una aplicación y una base Room independientes de la instalación normal.

Room registra todas las migraciones de 1 a 15 y la ruta histórica alternativa 4 → 12. La 13 → 14 conserva diagnósticos de rechazos del carrito y la 14 → 15 añade una columna nullable de detalles en propuestas, preservando las filas. Se comprobó la migración en una base de prueba y en el Moto. No se usa migración destructiva de respaldo.

Firestore separa usuarios, categorías, productos, solicitudes, propuestas y pedidos con eventos. Las solicitudes nuevas llevan activeProposalId, inicialmente nulo. Las propuestas admiten details opcional de hasta 1000 caracteres. La aceptación vincula solicitud, propuesta y pedido en un commit con reserva, evento inicial y clave de idempotencia. Las propuestas reemplazadas se conservan con su estado histórico.

La UI incorpora el logo de inicio, control de visibilidad de contraseña, saludo personalizado, tarjetas de inventario y propuestas, y una confirmación de cotización que sale del historial al completar el flujo. La lista de pedidos vuelve a Todos al reabrirse y ofrece limpiar un filtro vacío.

## Ejecutar el demo desde otro equipo

Necesitas Android Studio con su JDK integrado, SDK de compilación 37, Android SDK Platform-Tools, Node.js y npm. El wrapper usa Gradle 9.3.1. El teléfono requiere Android 8.0 (API 26) o posterior. Configura local.properties desde Android Studio o mediante tu SDK local. Para la variante demo no hace falta google-services.json.

1. En una terminal PowerShell, desde la raíz, inicia Authentication en 9099 y Firestore en 8080. Este comando prepara un entorno nuevo que el equipo puede poblar con datos ficticios.

~~~powershell
npx.cmd --yes firebase-tools@15.38.1 emulators:start --project demo-tinkuy-integration --config firebase.emulator.json --only auth,firestore
~~~

2. En una segunda terminal, carga las categorías de prueba. El script conserva los documentos existentes y solo admite los emuladores locales.

~~~powershell
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080'
$env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099'
node .\firebase-tests\seed-demo.cjs
~~~

3. Activa Depuración USB, conecta el teléfono con cable de datos y acepta la huella. Con adb en PATH, compila e instala el demo y comprueba los dos túneles.

~~~powershell
.\gradlew.bat :app:assembleDebug '-PtinkuyFirebaseEmulators=true' '-PtinkuyEmulatorHost=127.0.0.1' '-PtinkuyCommercialSync=true'
adb devices -l
$serial = Read-Host 'Número de serie del Android autorizado'
adb -s $serial reverse tcp:9099 tcp:9099
adb -s $serial reverse tcp:8080 tcp:8080
adb -s $serial reverse --list
adb -s $serial install -r .\app\build\outputs\apk\debug\app-debug.apk
adb -s $serial shell am start -n com.proyecto.myapplicationtinkuy.demo/com.proyecto.myapplicationtinkuy.MainActivity
~~~

Si adb no está en PATH, usa el ejecutable dentro de platform-tools de tu Android SDK. Si aparece unauthorized, desbloquea el teléfono y acepta la autorización. La variante debe aparecer como **Tinkuy Demo USB**, con el paquete com.proyecto.myapplicationtinkuy.demo. Si la firma de una instalación previa es distinta, coordina con su responsable antes de sustituirla para conservar los datos.

4. Crea dos cuentas ficticias locales, por ejemplo comprador@example.test y productor@example.test, con contraseñas de prueba elegidas por ti. Abre en el navegador del equipo el enlace que imprime Authentication Emulator y confirma en la app. Activa el modo productor en una cuenta. Publica una unidad con categoría válida, precio y stock, solicita una cotización desde la otra cuenta y prueba propuesta, aceptación, seguimiento y avisos. Para añadir casos históricos opcionales sin sobrescribir los existentes, usa la segunda terminal:

~~~powershell
node .\firebase-tests\seed-demo.cjs --buyer comprador@example.test --producer productor@example.test
~~~

Si reconectas el cable, vuelve a comprobar adb reverse --list. Para conservar un entorno de trabajo entre sesiones, exporta Auth y Firestore a una carpeta privada fuera del repositorio con emulators:export e importa esa ruta local con --import al arrancar. Comparte únicamente un procedimiento de creación de datos ficticios.

## Pruebas y configuraciones

En la última regresión funcional pasaron **31 pruebas unitarias**, **14 instrumentadas en el Moto G23** y la suite comercial en Firestore Emulator aislado. La cobertura incluyó migración a v15 en el dispositivo, navegación de avisos, aislamiento por cuenta, propuesta guardada sin conexión y recuperación por WorkManager sin duplicados. El ciclo completo de un pedido, la edición remota de perfil y los saldos finales se comprobaron también con datos locales del demo. La concurrencia automatizada usó clientes independientes contra el emulador aislado.

~~~powershell
.\gradlew.bat :app:testDebugUnitTest '-PtinkuyFirebaseEmulators=true' '-PtinkuyEmulatorHost=127.0.0.1' '-PtinkuyCommercialSync=true'
npx.cmd --yes firebase-tools@15.38.1 emulators:exec --project demo-tinkuy-integration --config firebase.emulator.json --only firestore 'node firebase-tests/spark-commercial.emulator.cjs'
npx.cmd --yes firebase-tools@15.38.1 emulators:exec --project demo-tinkuy-integration --config firebase.emulator.json --only auth,firestore 'node firebase-tests/regularize.emulator.cjs'
~~~

Ejecuta esas dos suites de Firestore en una instancia desechable. Si ya hay un demo activo, usa una copia local de la configuración con puertos libres para Firestore, Auth, Hub y logging. Si la copia de la configuración está en otra carpeta, coloca allí también firestore.proposals.rules o ajusta la ruta a las reglas. Las pruebas auxiliares firebase-tests/*.rules.test.cjs requieren los paquetes npm firebase y @firebase/rules-unit-testing. La suite comercial y la de regularización funcionan con Node.js y Firebase CLI sin esos paquetes adicionales. Para las pruebas instrumentadas de UI, compila :app:assembleDebugAndroidTest con los mismos parámetros del APK demo e instala su APK de pruebas con adb install -r. UsbProposalRecoveryTest requiere una solicitud demo controlada identificada con PRUEBA-AUTOMATIZADA-USB y la sesión productora correspondiente.

Sin parámetros de Gradle, tanto el modo emulador como la sincronización comercial están desactivados. La variante normal usa app/google-services.json del proyecto autorizado, fuera de Git. firebase.json no selecciona una configuración Firestore. Para Cloudinary, coloca los valores del equipo en el gradle.properties de usuario:

~~~properties
tinkuyCloudinaryCloudName=<nombre-del-cloud>
tinkuyCloudinaryProductsPreset=<preset-unsigned-de-productos>
tinkuyCloudinaryProfilesPreset=<preset-unsigned-de-perfiles>
~~~

Los presets unsigned deben tener restricciones acordadas para formato y tamaño. La app limita la carga a 5 MB y Cloudinary se desactiva en el demo. El API Secret y las credenciales de servicio deben permanecer fuera de Android y de Git.

## Pendientes antes de publicar

- **Reglas.** firebase.emulator.json y firebase.production.json seleccionan firestore.proposals.rules como candidata. La referencia previa se conserva en firestore.production.rules para revisión; el archivo local no demuestra qué versión está desplegada. Antes de publicar, validar la candidata en un entorno previo, revisar datos históricos y preparar un respaldo verificado y reversión. Coordinar clientes compatibles con activeProposalId y obtener autorización explícita para el cambio. Una vez aprobado, publicar únicamente las reglas con la configuración explícita y el proyecto confirmado, verificar el flujo mínimo en ese entorno y aplicar el plan de reversión si falla. El merge de código y la publicación de reglas son operaciones separadas.
- **Historial e inventario.** Revisar solicitudes antiguas sin vínculo activo antes de permitir envíos o aceptación. Resolver duplicados históricos conservando documentos y decisiones. Conciliar existencias y reservas históricas con sus pedidos y eventos, y revisar el resultado del plan antes de aplicar cambios.
- **Pedidos multilínea.** El flujo comercial sincronizado admite una línea por pedido. Un carrito con varias líneas de un productor se conserva hasta que el caso tenga soporte.
- **Pruebas pendientes.** Validar sincronización y concurrencia entre dos Android físicos, verificar el flujo con Firebase real en un entorno autorizado y comprobar las cargas de productos y perfiles en Cloudinary. Los presets unsigned no validan el UID de Firebase.
- **Higiene de entrega.** Mantener fuera de Git credenciales, configuración local, copias de Room, exportaciones, logs, APK y documentos personales. Esta entrega excluye también las modificaciones y archivos nuevos bajo docs/.
