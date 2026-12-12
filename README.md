# Tinkuy

Tinkuy es una aplicación móvil desarrollada en Android que busca facilitar la compra y venta de productos artesanales, permitiendo que los productores puedan ofrecer sus productos y llegar a más compradores.

La aplicación cuenta con dos modos de uso: comprador y productor. El usuario puede cambiar de modo desde su perfil.

## Funcionalidades

### Comprador

- Explorar, buscar y filtrar productos por categoría y ubicación.
- Guardar productos favoritos.
- Agregar productos al carrito y realizar pedidos.
- Solicitar cotizaciones y aceptar propuestas.
- Consultar el estado de sus pedidos.
- Dejar opiniones sobre los productos y productores después de recibir su pedido.

### Productor

- Registrar y editar productos con fotografías.
- Gestionar el stock de sus productos.
- Responder solicitudes de cotización.
- Gestionar pedidos y actualizar su estado.
- Consultar las opiniones de sus compradores.

La aplicación también muestra los productos destacados según la cantidad de unidades vendidas.

## Tecnologías utilizadas

| Tecnología | Uso |
| --- | --- |
| Kotlin | Lenguaje de programación. |
| Jetpack Compose | Diseño de las interfaces. |
| Room | Almacenamiento local de datos. |
| Firebase Authentication | Registro e inicio de sesión. |
| Cloud Firestore | Almacenamiento y sincronización de datos en la nube. |
| Cloudinary | Almacenamiento de fotografías. |
| WorkManager | Sincronización de datos en segundo plano. |
| Hilt | Gestión de dependencias. |

## Arquitectura del proyecto

Utilizamos la arquitectura MVVM para separar las interfaces, la lógica de la aplicación y el acceso a los datos.

El código está organizado principalmente en las siguientes carpetas:

- `ui`: pantallas, componentes visuales y ViewModels.
- `model`: modelos de datos.
- `data`: repositorios y acceso a las bases de datos.
- `sync`: procesos de sincronización.
- `di`: configuración de dependencias.
- `test` y `androidTest`: pruebas de la aplicación.
- `firebase-tests`: pruebas de Firebase y sus reglas de seguridad.

Utilizamos Room en su versión 16, Firebase con el plan gratuito Spark y Cloudinary para las imágenes.

## Requisitos

- Android Studio.
- JDK 17 o superior.
- Android SDK Platform 37.
- Dispositivo o emulador con Android 8 o superior.
- Configuración de Firebase y Cloudinary.

## Ejecución del proyecto

1. Clonar el repositorio.
2. Abrir el proyecto en Android Studio.
3. Colocar el archivo `google-services.json` en la carpeta `app`.
4. Configurar los datos de Cloudinary en el archivo local de propiedades de Gradle.
5. Sincronizar Gradle.
6. Ejecutar la aplicación en un emulador o dispositivo Android.

Para generar el APK conectado a Firebase real:

```powershell
.\gradlew.bat :app:assembleDebug -PtinkuyCommercialSync=true -PtinkuyFirebaseEmulators=false
```

El APK se genera en:

`app/build/outputs/apk/debug/app-debug.apk`

## Pruebas

Realizamos pruebas unitarias, instrumentadas y de seguridad para comprobar el funcionamiento de la aplicación.

En la última validación obtuvimos 116 pruebas aprobadas, ninguna fallida y una omitida.

## Consideraciones

Actualmente, cada pedido permite hasta tres productos diferentes de un mismo productor, con varias unidades por producto según el stock disponible.
