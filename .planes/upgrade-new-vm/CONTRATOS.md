# Contratos propuestos para los equipos de implementación

Son especificaciones, no clases existentes. Ratificarlas tras G2. Los nombres de tipos son sugeridos; mantener sus invariantes o documentar una decisión equivalente en [ESTADO](ESTADO.md). No exponer detalles de un proveedor a Compose.

## 1. Límites entre componentes

- `:app`: interfaz, navegación, integración con las solicitudes del sistema, selección de motor y adaptación del modo instalado. Conserva el cliente PC en su flujo separado.
- `:vm-core`: Kotlin sin Android si es compatible con la configuración real. Modelos, transiciones, casos de uso, validación de comandos y puertos. No importa `Activity`, `Context`, `PackageManager`, SQLite ni JNI.
- `:vm-android`: catálogo de fuentes, persistencia, coordinador de sesiones, presentación Android y adaptador del motor elegido. Solo si lo justifica D01, aislar el proveedor nativo en otro módulo para evitar que afecte al modo instalado.
- `:vm-lab` y `tests/vm_*`: ensayos y controles. Ningún botón de diagnóstico, servidor de depuración o componente de prueba llega al producto distribuido.
- Dependencias: `app → vm-core`, `app → vm-android → vm-core`. El repositorio de dominio no llama a Compose. El invitado no recibe un `Context` del clonador ni acceso directo al catálogo.

## 2. Identidades y registros

- **AppKey:** nombre de paquete de origen y procedencia verificada del firmante. Sirve para agrupar versiones compatibles, no para dirigir una entrada a una sesión.
- **SourceVersion:** `sourceId`, `appKey`, `versionCode`, `versionName`, `base`, lista ordenada de splits, huellas y tamaños, ABI, SDK requerido, motor/formato compatible, fecha, estado de verificación. Inmutable al publicarse. Una etiqueta o icono no es una identidad.
- **Instance:** `instanceId` aleatorio estable, `sourceId`, `engineId`, `ordinal`, `alias?`, `storageRef`, `formatVersion`, `createdAt`, `lastOpenedAt?`, `revision`, `state`, `lastErrorCode?`. No guardar PID, referencia gráfica o conexión viva como verdad persistente.
- **Session:** `sessionId`, `instanceId`, `generation`, `runtimeHandle`, `displayHandle?`, `startedMonotonic`, `lastSignal`, `state`. Nueva generación por arranque, nunca reutilizada para otra instancia. El identificador del proceso no identifica al usuario.
- **Operation:** `operationId`, `requestId` único, `instanceId?`, `kind`, `expectedRevision`, `phase`, `startedAt`, `updatedAt`, `result?`. Una pulsación repetida mientras está pendiente comparte el `requestId`; una nueva intención deliberada genera otro.
- **Grant:** `instanceId`, `capability`, alcance, expiración y estado de decisión. El permiso real del sistema se comprueba en cada uso. Una concesión del host no autoriza por sí sola a otra copia.
- **Referencia de UI:** unión tipada `Installed(packageName)` o `Virtual(instanceId)`; el modo PC usa su propia navegación. No resolver a partir de «Copia 1», posición en lista, nombre de proceso ni UUID sin identificar el motor.

Restricciones mínimas: clave única de instancia, una sola referencia de disco escribible por instancia, `requestId` único, relación válida con la versión, ordinal único por app dentro de VM y ningún borrado en cascada de una fuente con instancias vivas. A y B pueden usar versiones distintas del mismo origen.

## 3. Operaciones públicas de dominio

El método exacto puede ser `suspend` o devolver un identificador de operación observable. Las lecturas de catálogo, estado y progreso deben ser reactivas y sobrevivir a una recreación de la pantalla. No almacenar launchers de Android en el dominio.

- `probe(device, source?) → SupportReport`: `Supported`, `Limited`, `Unsupported` o `Unknown`, versión evaluada, motivos, capacidades faltantes y verificación necesaria. Sin instalar ni ejecutar al listar.
- `prepare(selection, requestId) → SourceVersion`: verificar, copiar solo material permitido y publicar atómicamente. Si cambia el origen, no continuar con otro contenido sin nueva revisión.
- `create(sourceId, requestId, alias?) → Instance`: reserva ID y ordinal, crea estado en blanco, publica la tarjeta una sola vez. No copia la sesión activa. Devuelve el mismo resultado si se repite la misma solicitud.
- `observeInstances()` y `observeOperation(id)`: estados inmutables para UI; una observación no inicia un segundo trabajo.
- `open(instanceId, requestId) → Session`: reanudar o adquirir turno, comprobar formato y capacidad, arrancar y enlazar la salida visual. Separar aceptación del comando de la confirmación interactiva.
- `attach(sessionId, generation, surface)` / `detach(...)`: solo en el adaptador gráfico. La rotación cambia la superficie, no el propietario de la sesión. No enviar mapas de bits por el canal de control.
- `stop(instanceId, requestId)`: solicitar cierre, esperar persistencia y liberar recursos. Repetir sobre detenida es éxito sin efecto. No borrar datos.
- `rename(instanceId, alias, expectedRevision)`: validar nombre visible; no mover rutas. `delete(instanceId, expectedRevision, confirmation)` requiere confirmación ligada a la instancia afectada y detención previa.
- `upgrade(instanceId, targetSourceId, requestId)`: preparar nueva versión, probarla de forma recuperable, confirmar o revertir. No actualizar otras copias sin decisión específica.
- `reconcile(reason)`: contrastar operaciones pendientes, almacenamiento y sesiones realmente vivas al arrancar, volver al frente o recuperar de un fallo. No crear ni reabrir copias sin intención del usuario.

## 4. Estados por objeto

**Fuente:** `PREPARING → VERIFIED → RETIRED`. Si falla: `REJECTED` con motivo. `RETIRED` impide nuevas altas; no equivale a borrar el disco de una copia existente.

**Instancia:** `CREATING → STOPPED → STARTING → RUNNING → STOPPING → STOPPED`. Desde `STOPPED` se puede pasar a `UPDATING` o `DELETING`. `DELETING → DELETED` solo cuando ya no queda estado accesible. `UPDATING → STOPPED` tras confirmar o volver a la versión anterior.

**Excepciones:** `RECOVERING` implica reconciliación antes de aceptar operaciones incompatibles. `BLOCKED` indica una condición que el usuario o el sistema debe resolver. `FAILED` admite reintentar cuando sea seguro. Las dos últimas conservan los datos. No convertir un cierre inesperado en `DELETED`.

**Sesión:** `ALLOCATED → BOOTING → SURFACE_READY → INTERACTIVE → CLOSING → CLOSED`; puede terminar en `LOST`. `SURFACE_READY` no basta para `RUNNING` interactivo. En producción usar una señal verificable del motor; si no existe, mostrar «Ventana abierta» sin asegurar que la app funciona. En pruebas exigir siempre una interacción externa verificable.

**Invariantes de concurrencia:**

1. El coordinador posee la única escritura de estado. Serializar operaciones incompatibles por instancia; para una sola sesión activa serializar también la adquisición global. No mantener transacciones abiertas mientras arranca un proceso.
2. Cada respuesta asíncrona incluye identidad y generación. Descartar respuestas antiguas después de reinicio, cancelación o cambio de copia.
3. `open(A)` seguido de `open(A)` comparte sesión. `open(B)` mientras A está cerrando espera o informa ocupado. Si el cierre no se confirma, no ceder a B un recurso que aún pertenezca a A.
4. Un timeout inicia reconciliación, no repetición ciega. Una operación cancelada después de publicar debe devolver el resultado publicado o iniciar una compensación explícita.
5. La desaparición del original, un filtro vacío o la ausencia temporal del motor nunca elimina una instancia.

## 5. Errores accionables

- `ENGINE_UNAVAILABLE`, `UNSUPPORTED_ABI`, `MISSING_COMPONENT`: explicar el requisito faltante. Ofrecer otro modo únicamente mediante elección explícita y sin cambiar la instancia.
- `SOURCE_CHANGED`, `SOURCE_INCOMPLETE`, `SIGNER_MISMATCH`: detener preparación; volver a seleccionar una versión válida. No reasignar datos a un origen desconocido.
- `STORAGE_LOW`, `RESOURCE_BUSY`: mostrar espacio necesario o instancia activa. No borrar automáticamente una copia para hacer sitio.
- `START_TIMEOUT`, `GUEST_EXITED`, `DISPLAY_LOST`: separar fallo de arranque, cierre del invitado y pérdida de superficie. Ofrecer reintento después de recuperar el estado.
- `ACCESS_DENIED`, `CAPABILITY_UNAVAILABLE`: continuar sin la función opcional o explicar el bloqueo; no entrar en un bucle de permisos.
- `STATE_INCONSISTENT`, `FORMAT_UNSUPPORTED`, `ISOLATION_FAILURE`: impedir nuevas escrituras, preservar datos y pedir revisión. Si hay posible fuga, desactivar el motor completo.

Los errores llevan código estable, operación, fase, si se puede reintentar y texto localizable. Nunca incluir mensajes sin filtrar del proveedor, rutas privadas, contenido de pantalla o datos personales en la UI o registros exportados.
