# Contrato local v1

El servicio en Windows es el dueño de la lista de APK y de los discos de los
AVD. La APK de control usa `adb reverse` en su propio emulador para llegar a
`http://127.0.0.1:8765`. Cada arranque genera un token y lo entrega al directorio
privado del controlador debug. Todas las rutas requieren `Authorization: Bearer <token>`.
No hay rutas para ejecutar órdenes, elegir dispositivos o leer archivos arbitrarios.

- `GET /v1/state` → `{"apps":[{"id":"…","package":"dev.example","name":"Demo"}],"instances":[{"id":"…","appId":"…","name":"A","status":"stopped","serial":null,"error":null}]}`
- `POST /v1/instances` con `{"appId":"…","name":"A"}` registra una copia detenida. Solo se pueden usar APK del catálogo del PC.
- `POST /v1/instances/{id}/open` o `/stop` con `{}` encola una acción (202).
  Consultar el estado hasta que termine. Los errores HTTP devuelven `{"error":"…"}`.

Cada copia tiene un UUID estable, no un número de puerto. El estado pasa de
`stopped` a `starting` y a `running` al comprobar la actividad en primer plano.
`running` indica que la VM sigue encendida; abrir de nuevo trae la app al frente.
`stopping` termina en `stopped` y conserva los datos. `error` admite reintento.
Al reiniciar el servicio se contrastan los UUID registrados con los AVD vivos.

El diseño separa registrar una copia, arrancar su sistema y demostrar una
apertura real. Es la distinción observada en las [pruebas anteriores](../app-legacy/docs/plan/04-pruebas.md).
En lugar de los [procesos proxy históricos](../app-legacy/docs/arquitectura/motor-clonacion.md),
cada copia tiene su propio sistema Android, almacenamiento de usuario y ventana.
La prueba usa un AVD de control y tres invitados de laboratorio, sin compartir
datos con `APP`, `DEV_CLIENT` ni dispositivos físicos.
