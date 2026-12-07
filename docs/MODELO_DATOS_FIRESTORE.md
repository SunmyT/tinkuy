# Modelo de datos Firestore

## Contrato observable en el cliente

Este inventario describe el código y los documentos que puede leer o escribir; el contenido y las reglas de producción requieren una verificación autorizada. Los campos listados son obligatorios para escrituras nuevas salvo donde se indica.

| Ruta y Document ID | Campos y tipos | Estado |
|---|---|---|
| users/{uid}, UID Auth | uid, names, surnames, email, phone String; createdAt y updatedAt Timestamp; photoPath String opcional | ProfileSync. El lector admite createdAt ausente y fechas numéricas heredadas en segundos, ms o µs. El correo deriva de Auth. |
| users/{uid}/cartItems/{id}, UUID de línea | id, userId, productId String; quantity entero 1–999; updatedAt entero ms | SunmySync. El padre y userId identifican el mismo UID; la baja se envía como delete. |
| quoteRequests/{id}, UUID de solicitud | id, buyerId, producerId, productId, details, status String; quantity entero positivo; createdAt y updatedAt entero ms | SunmySync. Una solicitud sin productor verificable se mantiene local. |
| proposals/{id}, UUID de propuesta | id, requestId, buyerId, producerId, validUntil, status String; unitPriceCents, totalCents y estimatedDays enteros positivos; createdAt y updatedAt entero ms; expiresAt Timestamp para propuestas nuevas | SunmySync. expiresAt representa el primer instante fuera de vigencia en America/Lima. |

## Contrato objetivo

| Ruta | Campos y restricciones propuestos |
|---|---|
| categories/{id} | id, name, description String, isActive Boolean, updatedAt. Catálogo de referencia administrado por el equipo desde Firebase Console. Usuarios autenticados solo leen. |
| products/{id} | id UUID, ownerId UID, categoryId String, name, description, unit String; priceCents y stock enteros; isActive Boolean; imagePath, producer y region opcionales; updatedAt Timestamp de edición, writeRevision UUID opcional y stockOrderId UUID opcional ligado a la última operación de stock. id y ownerId inmutables. Una actualización de metadatos nunca escribe stock. |
| orders/{id} | id UUID, buyerId y producerId UID, sourceType CART o PROPOSAL, sourceId UUID (línea de carrito o propuesta), items lista de snapshots, totalCents entero, status comercial, createdAt y updatedAt Timestamp, lastEventId UUID. Cada línea conserva productId, productName, quantity, unitPriceCents. Prototipo de una sola línea y envío cero. |
| orders/{id}/events/{eventId} | Document ID UUID, actorId UID, fromStatus String o null en creación, toStatus String, createdAt Timestamp de servidor. Padre y evento cambian juntos en transacción y el evento no admite edición ni baja. |
| users/{uid}/orderOperations/{sourceType}_{sourceId} | orderId UUID. La clave es por origen y comprador. Es inmutable y solo puede nacer junto con su pedido. |

Una aceptación remota también marca ACCEPTED la propuesta y la solicitud, con su orderId. El stock del producto y el evento inicial se escriben en la misma transacción. La sincronización comercial Android se mantiene desactivada por defecto hasta revisar y publicar las reglas y aprobar la prueba de integración con una compilación habilitada.

```mermaid
flowchart LR
    U["users/{uid}"] --> C["cartItems/{id}"]
    K["categories/{id}"] -. categoryId .-> P["products/{id}"]
    U -. ownerId .-> P
    U -. buyerId / producerId .-> Q["quoteRequests/{id}"]
    C -. productId .-> P
    Q -. productId .-> P
    Q -. requestId .-> S["proposals/{id}"]
    S -. sourceId .-> O["orders/{id}"]
    O --> E["events/{eventId}"]
    O -. snapshots .-> P
```

Firestore usa referencias lógicas y documentos padre/hijo, sin FK. Las líneas de pedido se normalizan al descargar a Room. UID y UUID viajan sin cambios; los clientes heredados conservan IDs, URLs, formatos de fecha reconocidos y referencias de origen. Validar estrictamente las escrituras nuevas y compatibilizar lectores antes de endurecer reglas. Para fechas comerciales elegir el tipo por colección y no confundir la fecha ISO de vigencia con una fecha de auditoría. La validación remota de vigencia necesita un límite temporal verificable por reglas.

Permanecen locales favoritos, descartes históricos, cabecera y token de checkout de Room, datos de ejemplo, campos locales de ubicación de perfil y metadatos técnicos como syncStatus, revision y lastSyncError. Firestore guarda referencias de imagen, nunca los bytes.

## Índices

- Implementados en cliente: lectura directa de perfil, subcolección de carrito por UID y dos filtros de igualdad separados por buyerId y producerId en solicitudes/propuestas. Bastan los índices de campo único por defecto; no se observa una consulta compuesta.
- Objetivo: si pedidos utiliza los dos filtros por participante sin ordenar en Firestore, los índices simples bastan. Si cada filtro añade orden descendente por createdAt, verificar los compuestos buyerId + createdAt DESC y producerId + createdAt DESC. Eventos por padre ordenados solo por createdAt usan índice simple. Declarar índices adicionales únicamente después de fijar la consulta.

## Datos iniciales para la entrega

Cargar manualmente los documentos `textiles`, `ceramics` y `food` en la colección `categories`, conforme a [CATEGORIAS_FIRESTORE.json](CATEGORIAS_FIRESTORE.json). El JSON es una referencia para ingresar documentos en la consola, no un archivo de importación del emulador. Usar campos de texto para id, name y description, booleano para isActive y número para updatedAt inicial. «Todos» es un filtro local. No duplicar ni sobrescribir categorías existentes con el mismo ID.

No hace falta crear colecciones vacías. Firebase Auth crea los UID y la app escribe el perfil tras verificar la cuenta. Para el circuito comercial debe existir al menos un producto activo con categoría válida, stock positivo y ownerId de un productor real. Los carritos, propuestas, solicitudes, pedidos y eventos nacen por las operaciones de la app. Las consultas implementadas de participantes usan filtros de igualdad separados y orden local, por lo que la entrega no requiere índices compuestos personalizados.
