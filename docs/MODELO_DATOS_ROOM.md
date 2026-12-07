# Modelo de datos Room

## Esquema base v12 y extensión v13

Fuente: `AppDatabase.kt`, las entidades de `data/local/entity` y las migraciones registradas. Base `tinkuy.db`. T = TEXT, I = INTEGER (Kotlin Int o Long según se indica), B = Boolean almacenado como INTEGER, ? = admite NULL. Los campos sin ? son obligatorios. PK compuesta en el orden indicado.

| Tabla | Columnas | PK |
|---|---|---|
| buyer_profiles | owner_id T, name T, phone T, department T, province T, district T, names T?, surnames T?, email T?, photo_path T?, created_at I? Long, updated_at I? Long, sync_status T?, revision T? | owner_id |
| categories | id T, name T, description T, is_active B, updated_at I Long | id |
| products | id T, owner_id T, category_id T?, name T, description T, price_cents I Long, stock I Int, unit T, image_path T, is_active B, producer T, region T | id |
| favorites | owner_id T, product_id T | owner_id, product_id |
| dismissed_proposals | owner_id T, proposal_id T | owner_id, proposal_id |
| carts | owner_id T, checkout_id T | owner_id |
| cart_items | owner_id T, product_id T, quantity I Int, id T DEFAULT '', updated_at I Long DEFAULT 0, sync_status T DEFAULT 'PENDING_CREATE' | owner_id, product_id |
| quotes | owner_id T, request_id T, product_id T, product_title T, producer T, quantity I Int, note T, created_at_millis I Long, producer_id T DEFAULT '', status T DEFAULT 'PENDING', updated_at I Long DEFAULT 0, sync_status T DEFAULT 'PENDING_CREATE' | owner_id, request_id |
| proposals | id T, request_id T, buyer_id T, producer_id T, unit_price_cents I Long, total_cents I Long, estimated_days I Int, valid_until T (ISO), status T, created_at I Long, updated_at I Long, sync_status T, last_sync_error T? | id |
| orders | id T, buyer_id T, producer_id T, source_type T, source_id T, created_epoch_day I Long, status T, shipping_cents I Long, sync_status T | id |
| order_items | order_id T, position I Int, product_id T, quantity I Int, product_name T, unit_price_cents I Long | order_id, position |
| order_events | id T, order_id T, from_status T?, to_status T, actor_id T, created_at I Long | id |

Índices declarados adicionales: `index_quotes_owner_id_created_at_millis`; `index_proposals_request_id`, `index_proposals_buyer_id`, `index_proposals_producer_id`; `index_orders_buyer_id_source_type_source_id` (único); `index_order_events_order_id`. Las PK aportan la unicidad propia de SQLite. Las únicas FK son `cart_items.owner_id → carts.owner_id`, `order_items.order_id → orders.id` y `order_events.order_id → orders.id`, todas con ON DELETE CASCADE y ON UPDATE NO ACTION.

```mermaid
erDiagram
    carts ||--o{ cart_items : FK
    orders ||--o{ order_items : FK
    orders ||--o{ order_events : FK
    categories o|..o{ products : categoria
    buyer_profiles o|..o{ products : propietario
    buyer_profiles o|..o| carts : cuenta
    buyer_profiles o|..o{ favorites : cuenta
    buyer_profiles o|..o{ dismissed_proposals : cuenta
    buyer_profiles o|..o{ quotes : participante
    buyer_profiles o|..o{ proposals : participante
    buyer_profiles o|..o{ orders : participante
    products o|..o{ cart_items : producto
    products o|..o{ favorites : producto
    products o|..o{ quotes : producto
    products o|..o{ order_items : referencia_historica
    quotes o|..o{ proposals : solicitud
    proposals o|..o{ dismissed_proposals : propuesta
    proposals o|..o| orders : origen_propuesta_por_comprador
    carts o|..o{ orders : origen_por_checkout_historico
```

Las líneas punteadas representan referencias lógicas. Una cuenta puede participar como comprador o productor sin que su perfil se haya descargado. La propuesta referencia una solicitud por comprador y requestId. El checkout es una referencia histórica: el carrito puede rotar su checkout_id tras una modificación. Un pedido comercial requiere al menos una línea, aunque la FK permite cero; solo el repositorio impone el mínimo. Los descartes históricos pueden usar identificadores de muestra.

## Migraciones

| Paso | Cambio |
|---|---|
| 1→2 | Crea orders y order_items con identificador entero de pedido. |
| 2→3 | Añade carrito, cotizaciones, perfiles, favoritos y descartes. |
| 3→4 | Migra a UUID String los pedidos y preserva sus líneas mediante una correspondencia de IDs. La variante v4 de Sunmy añadía proposals y mantenía pedidos enteros. |
| 4→5 | Normaliza nombres de estados de pedidos. |
| 5→6 | Convierte importes a céntimos y guarda nombres históricos de producto. |
| 6→7 | Añade comprador, productor y origen. Reconoce sample-proposal: y conserva productores antiguos como unassigned. |
| 7→8 | Añade estado de sincronización e historial con evento inicial. |
| 8→9 | Añade categorías y adapta el catálogo. |
| 9→10 | Alinea el contrato de productos, incluidos precio en céntimos y ruta de imagen. |
| 10→11 | Amplía perfiles con campos de autenticación, fotografía y sincronización. |
| 11→12 | Incorpora proposals, agrega metadatos de carrito y solicitudes, genera UUID para líneas existentes y enlaza referencias históricas proposal: verificables. |
| 4→12 directa | Distingue el esquema v4 oficial y el de Sunmy. Solo este último ejecuta primero la conversión histórica de pedidos. Un esquema desconocido aborta. |
| 12→13 | Añade metadatos técnicos durables para sincronización de productos y errores de pedidos. Normaliza updated_at de líneas antiguas de carrito cuyo valor era cero. Conserva tablas, claves, favoritos, registros e IDs. |

## Esquema objetivo

Room v13 conserva las PK compuestas de carrito y solicitudes. La migración es necesaria para persistir revisiones y rechazos junto a las filas después de cierres o reintentos. Añade a `products` los campos `sync_status` TEXT NOT NULL DEFAULT 'SYNCED', `write_revision` TEXT nullable, `remote_updated_at` INTEGER Long nullable (µs) y `last_sync_error` TEXT nullable. Añade `last_sync_error` TEXT nullable a `orders`. No añade tablas, índices ni FK.

Un producto antiguo con propietario identificado se reconcilia por su mismo ID y sin sobrescribir documentos remotos sin una revisión base. Los ejemplos sin UID quedan locales. El repositorio conserva el stock remoto de productos publicados cuando edita descripción, precio o foto. El prototipo utiliza el UUID de la línea del carrito como origen y deriva un UUID estable de comprador, tipo y origen para reintentos del pedido.
