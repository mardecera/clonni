# F04 · Preparar fuentes y mantener estados independientes

**Entrada:** G3 y formato aprobado en D01. **Salida:** G4 y D03. **Responsable:** persistencia. El diseño debe tolerar que Android termine el proceso entre dos instrucciones de escritura.

## F04.1 · Selección e importación

- [ ] Consultar apps visibles con lanzador y solo metadatos necesarios. No solicitar visibilidad global por comodidad. Excluir el clonador, sus copias instaladas y los componentes de laboratorio salvo en pruebas. No enviar el inventario fuera del dispositivo.
- [ ] Evaluar por separado `soporteInstalado` y `soporteVm`. Para VM registrar base, splits requeridos, ABI disponibles, SDK mínimo, tamaño estimado, firmante verificable, recursos y dependencias específicas. Ser una app de sistema no implica que funcione fuera de su ROM.
- [ ] Adquirir solo paquetes de prueba o aplicaciones para las que haya autorización y una vía de lectura permitida. Si falta acceso, dar un motivo; no intentar leer el almacenamiento privado de la original. Un selector de archivos debe limitarse a lo que el usuario seleccionó.
- [ ] Preparar en ubicación privada provisional. Verificar consistencia de paquete, versión y firmantes del conjunto con herramientas mantenidas. Registrar huellas de contenido, no solo rutas. Volver a consultar el origen antes de publicar. Ante actualización concurrente eliminar solo el temporal de esa operación y pedir repetir.
- [ ] Validar tamaños, espacio, entradas duplicadas o ambiguas, rutas fuera del directorio, splits faltantes y ABI. No ejecutar código para obtener una etiqueta. No modificar APK, certificados, nombres de paquete o manifiestos. No descargar código ejecutable para completar una app.

## F04.2 · Persistencia de catálogo y disco

Propuesta inicial: Room con migraciones explícitas si es compatible con la compilación; en caso contrario SQLite con transacciones, restricciones y pruebas equivalentes. No usar migración destructiva. Mantener separado el almacén VM de `cacheDir/copies` del instalador anterior.

- [ ] Definir tablas `sources`, `source_parts`, `instances`, `operations`, `grants` y `ordinals` según [CONTRATOS](CONTRATOS.md). Índices por `sourceId`, estado y solicitud. Claves externas activas. Guardar versión del esquema y del formato del motor por separado.
- [ ] Separar metadatos recuperables, datos duraderos y caché descartable. Propuesta bajo almacenamiento interno privado excluido de copias de seguridad: `vm/sources/<sourceId>/`, `vm/instances/<instanceId>/`, `vm/staging/<operationId>/`, `vm/quarantine/<id>/`. No interpolar nombres visibles o rutas del invitado. Si el motor exige otro formato, documentar equivalencia.
- [ ] Asegurar una base inmutable por versión y estado escribible exclusivo por copia. Si el proveedor soporta copia al escribir, probar que dos ramas no se modifican entre sí. No usar enlaces duros a archivos que puedan escribirse. No duplicar memoria viva, tokens, almacenes de claves o identificadores de una sesión inicializada.
- [ ] Contabilizar bytes reales y estimación futura: base compartida, espacio marginal de cada copia, almacenamiento temporal de actualización y reserva para recuperación. Rechazar antes de empezar si falta espacio. No importar el límite de 256 MiB del reempaquetado sin medir su relevancia.

## F04.3 · Creación recuperable

1. En una transacción, validar fuente, consultar `requestId`, reservar UUID y ordinal, registrar operación `CREATING`. Si ya se publicó, devolver la misma instancia.
2. Fuera de la transacción, reservar espacio, inicializar estado vacío en `staging` y pedir al motor comprobar que pertenece al ID esperado. Guardar un marcador de formato y finalización.
3. Cerrar y sincronizar escrituras. Publicar en el mismo volumen mediante operación atómica cuando esté disponible. Si el motor tiene una API transaccional propia, probar su recuperación explícita.
4. En una segunda transacción, comprobar revisión y existencia del estado finalizado, publicar `STOPPED` y completar la operación. Solo ahora mostrar «Copia creada».
5. Al reconciliar: reserva sin material → cancelar; temporal incompleto → limpiar el temporal propio; material completo sin publicación → verificar y finalizar una única vez; fila publicada sin disco → bloquear y ofrecer diagnóstico, nunca crear una copia vacía sobre esa fila.

## F04.4 · Actualizar, retirar y eliminar

- [ ] **Actualización del original:** registrar otra `SourceVersion`, no sustituir la base utilizada por A/B/C. Para actualizar A verificar continuidad de procedencia, compatibilidad de formato y espacio de recuperación. Probar primero sobre datos sintéticos. Conservar una vía de retorno previa a la migración; no abrir datos ya migrados con código anterior.
- [ ] **Original desinstalada:** aplicar D03 según derechos y disponibilidad. Si falta una fuente necesaria, conservar la instancia como bloqueada y permitir seleccionar de nuevo una versión autorizada compatible. No tratar un filtrado temporal del catálogo como desinstalación.
- [ ] **Borrado:** confirmación específica del ID, detener y revocar recursos, registrar `DELETING`, eliminar únicamente el estado de ese ID, confirmar; reintentar tareas incompletas tras reinicio. No borrar automáticamente originales, hermanas o plantillas referenciadas. Verificar referencias pendientes de creación, actualización y recuperación antes de retirar una base.
- [ ] **Desinstalación de clonni:** explicar que las VM internas pueden perderse con sus datos; las copias instaladas son paquetes externos distintos. No prometer recuperación tras borrar datos o restaurar en otro teléfono. Exportación de sesiones y datos personales queda fuera de alcance.

## G4 · Pruebas de persistencia

Ejecutar V03, V04, V05 y V09 con fallos inyectados tras cada paso de creación y borrado. Añadir dos altas simultáneas, nombre repetido, disco casi lleno, split ausente, fuente reemplazada durante lectura, actualización solo de A, retirada de la original y recuperación de una migración interrumpida. Confirmar con V01 que ninguna operación instala paquetes externos.

**Aceptación:** ningún estado compartido escribible, cero altas duplicadas por reintento, cero borrados ajenos y ninguna pérdida al limpiar caché. Registrar la política D03, pruebas de migración y medidas de espacio. **Reversión:** bloquear escrituras y volver al último formato compatible solo con un punto de recuperación probado; no vaciar la base. Siguiente: [F05](05-ejecucion-y-ciclo-de-vida.md).
