# Reglas de negocio y seguridad

## Estado actual y alcance

Room observa y guarda operaciones locales. Firebase Auth aporta UID. La sincronización actual cubre perfil, carrito, solicitudes y propuestas. La aceptación y el pedido local quedan pendientes de confirmación remota. El archivo de reglas local solo habilita perfiles; la propuesta histórica de equipo no valida de forma completa pedidos y stock. Este documento no describe reglas publicadas.

El borrador `firestore.integration-draft.rules` queda fuera de `firebase.json`. El protocolo de una línea valida la escritura cruzada de pedido, reserva, evento y registro de idempotencia mediante getAfter. Una aceptación incluye propuesta y solicitud. Las escrituras directas que carezcan de esas contrapartes se rechazan. La aplicación conserva la confirmación remota desactivada por defecto.

## Permisos objetivo

| Recurso | Usuario autenticado | Comprador | Productor / propietario | Autoridad comercial |
|---|---|---|---|---|
| Perfil | Lee y modifica solo su perfil, con identidad de Auth inmutable | Igual | Igual | Sin acceso adicional por rol comercial |
| Carrito | Solo su subcolección, userId y productId ligados a la línea | Gestiona su carrito | Sin acceso al carrito ajeno | Usa datos autorizados al confirmar |
| Catálogo | Lee productos y categorías | Consulta | Crea, edita o desactiva los suyos; propietario inmutable | Valida reservas y ajustes de inventario |
| Solicitud | Sin acceso si no participa | Crea con UID propio y el propietario real del producto | Consulta solicitudes dirigidas a su UID | Comprueba coherencia antes de decidir |
| Propuesta | Sin acceso si no participa | Acepta o rechaza si está vigente | Crea respecto de solicitud dirigida a su UID | Aceptación y pedido en una sola transacción |
| Pedido y eventos | Sin acceso si no participa | Consulta sus pedidos | Consulta los pedidos de su producción | Verifica transiciones y crea eventos inmutables |

Los roles se determinan por UID y por los datos autorizados del registro. Las reglas deben exigir ID de ruta, campos, tipos, límites y transiciones; denegar accesos no cubiertos. Los importes y el saldo posterior se verifican con datos de Firestore. El cliente no puede editar arbitrariamente snapshots, participantes ni inventario reservado.

La interfaz inicia en modo comprador. El cambio voluntario se guarda por UID en preferencias locales y filtra rutas y pedidos por el lado comprador o productor. No cambia las credenciales, el esquema Room ni las reglas Firestore.

## Decisiones comerciales aprobadas

| Transición de pedido | Actor propuesto | Efecto |
|---|---|---|
| Inicio → PENDING | Comprador participante, validado por la operación remota | Reserva stock y guarda pedido y primer evento |
| PENDING → CONFIRMED | Productor del pedido | Mantiene reserva |
| PENDING → CANCELED | Comprador o productor participante | Repone una vez |
| CONFIRMED → IN_PRODUCTION | Productor | Mantiene reserva |
| CONFIRMED → CANCELED | Comprador o productor participante | Repone una vez |
| IN_PRODUCTION → SHIPPED | Productor | Mantiene el descuento de stock |
| SHIPPED → DELIVERED | Comprador | Cierra la operación |

DELIVERED y CANCELED son finales. La reserva se realiza al confirmar la creación remota de PENDING; al cancelar un pedido reservado, se suman exactamente las unidades del snapshot una vez. CONFIRMED no reserva más unidades. Un pedido local no mueve inventario. Sigue pendiente la política de ajustes de inventario ajenos a pedidos.

Una propuesta PENDING puede pasar a ACCEPTED o REJECTED por el comprador dentro de su vigencia. La fecha es inclusiva en America/Lima. Las reglas verifican que expiresAt corresponda al inicio del día siguiente a las 05:00 UTC y comparan request.time contra ese límite. Aceptar comprueba el precio unitario, total, cantidad, producto y participantes, y cierra la solicitud en la misma transacción. Una oferta antigua sin expiresAt verificable requiere regularización antes de confirmarse.

## Confirmación, reintentos y conflictos

- Spark es el límite de infraestructura inicial. El prototipo usa transacción Firestore y getAfter para una línea por pedido. Firestore limita a 20 los accesos a documentos de reglas por operación atómica y a 10 por escritura individual. Cada línea adicional necesita validar su producto, su precio o propuesta y ambas versiones del stock. No hay capacidad probada para un número arbitrario de líneas. La regla actual rechaza grupos de varias líneas y el carrito los conserva.
- Cada productor tiene un pedido y una clave de operación propios. Solo se retiran las líneas confirmadas, y se conservan las de grupos fallidos. En el prototipo, los grupos con más de una línea quedan en el carrito sin subdividirse. Un mismo buyerId, sourceType y sourceId identifica un solo pedido.
- Repetir una clave válida devuelve el mismo pedido. Si identidad, origen o contenido difieren, rechazar. No reservar ni reponer stock dos veces. Registrar la decisión, el pedido, el inventario y el evento en una sola operación autorizada.
- Los estados técnicos PENDING_CREATE, PENDING_UPDATE, PENDING_DELETE y SYNCED son independientes de los estados comerciales. Room conserva los pendientes; WorkManager opera por UID con conectividad y reintentos. Aplicar una confirmación únicamente a la revisión enviada y nunca reemplazar una edición pendiente con una descarga anterior.
- Las colisiones y rechazos permanentes permanecen visibles y requieren resolución explícita. Tras logout, detener la recuperación de esa sesión y verificar UID antes de enviar y aplicar respuestas. Favoritos y descartes históricos son locales.
- Cloudinary conserva las referencias existentes. Android selecciona `tinkuyCloudinaryProductsPreset` o `tinkuyCloudinaryProfilesPreset` según la pantalla y lee `tinkuyCloudinaryCloudName`. La app limita el archivo a 5 MB antes de abrir la conexión. Confirmar el cloud name y transportes unsigned, formatos JPEG/PNG/WebP, nombres automáticos, sobrescritura desactivada y carpeta acordada para cada preset. El límite local no sustituye una restricción del servicio. El API Secret permanece fuera de Android.

## Verificación y activación

- El script `node firebase-tests/spark-commercial.emulator.cjs` solo admite un emulador en localhost. Arrancar el emulador con `firestore.integration-draft.rules`, el proyecto `demo-tinkuy-integration` y el puerto `8787`, o indicar otro puerto local en `FIRESTORE_EMULATOR_HOST`.
- Antes de habilitar `-PtinkuyCommercialSync=true` en una compilación distribuida, revisar las reglas, probar el flujo completo de Android contra un entorno aislado con Auth y Firestore y obtener autorización para publicarlas. El script prueba el protocolo Firestore; no sustituye una prueba Android de extremo a extremo.
- Las categorías son datos de referencia administrados desde Firebase Console por el equipo. Android solo puede leerlas con sesión autenticada. Los pedidos heredados fuera del contrato de una línea quedan en el historial local, y las propuestas antiguas que carecen de expiresAt requieren regularización autorizada.
- Los rechazos de pedidos quedan visibles. Una línea vinculada a una operación pendiente se conserva y permanece bloqueada para edición hasta conciliación, evitando que una modificación vuelva a utilizar el mismo origen con cantidades distintas.

## Configuración para la entrega

Configurar los valores locales en `C:\Users\Administrador\.gradle\gradle.properties` (el Gradle User Home que use Android Studio):

```properties
tinkuyCloudinaryCloudName=mqs2lxbl
tinkuyCloudinaryProductsPreset=tinkuy_products
tinkuyCloudinaryProfilesPreset=tinkuy_profiles
tinkuyFirebaseEmulators=false
tinkuyCommercialSync=false
```

Confirmar el valor de `tinkuyCloudinaryCloudName` en Cloudinary Console antes de usar el valor mostrado. Revisar que el preset de perfiles apunte a `tinkuy/profiles`. Comprobar ambas cargas por separado con Firebase Emulator Suite desactivado. El modo demo desactiva las cargas a Cloudinary.

Para probar el flujo comercial en un AVD dedicado:

1. En la raíz, iniciar la suite con `firebase emulators:start --only auth,firestore --project demo-tinkuy-integration --config firebase.emulator.json`. Usar el panel local en `http://127.0.0.1:4000`.
2. En las propiedades de usuario, poner `tinkuyFirebaseEmulators=true` y `tinkuyCommercialSync=true`. Hacer Gradle Sync y ejecutar **debug** desde Android Studio. La app usa un FirebaseApp demo, `10.0.2.2:9099` para Auth, `10.0.2.2:8080` para Firestore y la base separada `tinkuy-emulator.db`. La opción de emuladores no se aplica a release.
3. Cargar las tres categorías en Firestore local desde `CATEGORIAS_FIRESTORE.json`. Crear cuentas de prueba de comprador y productor y verificar el correo mediante el enlace local que genera Auth Emulator. Como productor, crear un producto con stock positivo y esperar su sincronización. Como comprador, agregar una sola línea y comprobar pedido, reducción de stock y evento. Cancelar y comprobar una sola reposición.
4. Para volver al entorno real, poner ambas propiedades en `false` y recompilar. Mantener `tinkuyCommercialSync=false` hasta que el equipo autorice publicar `firestore.integration-draft.rules`, termine la prueba aislada y dé autorización de activación. Entonces, usar `tinkuyFirebaseEmulators=false` y `tinkuyCommercialSync=true`.

Las reglas definitivas para revisión y publicación manual en Firebase Console están en `firestore.integration-draft.rules`. El `firebase.json` normal sigue apuntando a `firestore.rules`, así que no usarlo para publicar el borrador de integración.

Con la prueba aislada aprobada y autorización del equipo, abrir el proyecto correcto en **Firebase Console → Firestore Database → Reglas**, guardar una copia de las reglas vigentes y comparar. Pegar el contenido completo de `firestore.integration-draft.rules` y publicar desde esa pantalla. Mantener el modo comercial desactivado hasta comprobar la versión publicada y confirmar que los documentos existentes que se usarán en operaciones cumplen el contrato.

Para una propuesta antigua sin `expiresAt`, comprobar estado y vigencia original con el productor o una fuente verificable. Si sigue pendiente y vigente, el productor puede emitir una nueva propuesta vinculada a la misma solicitud abierta, con su vigencia real; anotar la sustitución y conservar el documento antiguo. Si el equipo necesita regularizar el documento original en vez de reemitirlo, hacerlo solo con autorización, usando como `expiresAt` el inicio del día posterior a la fecha original en America/Lima (05:00 UTC), preservando ID, importe, participantes y estado. Si falta evidencia, dejar la propuesta fuera de confirmación y pedir una nueva oferta. No reabrir propuestas ya aceptadas, rechazadas o vencidas.
