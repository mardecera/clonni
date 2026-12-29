# F03 · Separar el dominio y preservar los motores actuales

**Entrada:** G2, D01 y D02 con evidencia. **Salida:** G3. **Responsables:** integración Gradle y dominio. Los adaptadores reales de almacenamiento y ejecución se terminan en F04–F05.

## F03.1 · Dividir en cambios revisables

- [ ] Revisar [módulos actuales](../../settings.gradle.kts) y compatibilidad de plugins. Introducir `:vm-core` y sus pruebas sin cambiar todavía la pantalla. Si Kotlin/JVM requiere otra configuración, justificarla antes de alterar Gradle global. Mantener herramientas y SDK existentes siempre que sean compatibles.
- [ ] Añadir `:vm-android` con el mínimo necesario para verificar disponibilidad. Dependencias del proveedor aisladas por variante si el tamaño, la ABI o la licencia lo exigen. El laboratorio no debe ser dependencia de `:app`.
- [ ] Usar una bandera de compilación desactivada por defecto y una elección local experimental independiente. Debe poder arrancar la app aunque falle la inicialización nativa. No cargar el motor al abrir el catálogo.
- [ ] Comparar manifiestos combinados y APK antes y después. Ningún permiso, proveedor exportado, servicio de fondo ni autoridad duplicada debe aparecer inadvertidamente.

## F03.2 · Implementar el contrato con pruebas primero

Tomar [CONTRATOS](CONTRATOS.md) como punto de partida. Proponer `model/`, `ports/`, `usecase/` y `testkit/` en el dominio. Mantener el doble de motor en fuentes de prueba.

- [ ] Implementar identidades de fuente, copia, solicitud y sesión con tipos distintos. Derivar el ordinal de un contador transaccional, no de una expresión regular sobre nombres. Rechazar nombres vacíos, de control o excesivos. Las etiquetas repetidas no deben mezclar destinos.
- [ ] Definir `RuntimePort`, `InstanceStore`, `SourceStore`, `SupportEvaluator` y un reloj inyectable. Los contratos del dominio solo llevan referencias opacas a disco, superficie y plataforma.
- [ ] Crear un validador de transiciones puro. Probar cada transición válida e inválida, doble confirmación, cancelación tardía y `expectedRevision` obsoleta. No computar la verdad del catálogo a partir de un mensaje de éxito.
- [ ] Implementar un coordinador de operaciones observable con identificadores estables. Simular indisponibilidad de proveedor, pérdida de sesión y host recreado. Ninguna cancelación por recomposición debe duplicar una operación.

## F03.3 · Adaptador de lo instalado

- [ ] Extraer de `LocalPackages.inventory()` la lectura mínima de orígenes visibles y conservar las comprobaciones de firma y metadatos del catálogo instalado. No reconocer cualquier paquete por prefijo ni adjudicar a la VM las APK ya existentes.
- [ ] Introducir una proyección común de solo lectura para tarjetas: origen, icono, tipo de copia, nombre visible, destino tipado, acciones permitidas y estado. `Installed` sigue abriendo con su `PackageManager`; `Virtual` nunca usa `getLaunchIntentForPackage` como sustituto de un arranque fallido.
- [ ] Mantener el flujo de confirmar e instalar en `LocalScreen` o en un adaptador específico del modo instalado. No mover `canRequestPackageInstalls`, `FileProvider` o `PackageInstaller` al caso de uso VM.
- [ ] `MainActivity` mantiene el acceso PC de depuración. No reutilizar `LocalApi` ni los identificadores de `CatalogViewModel` del servidor como catálogo VM. No crear una segunda navegación de producción hasta F07.

## F03.4 · Pruebas y entrega

- [ ] Pruebas de contrato contra doble y adaptador experimental: `create` idempotente, dos peticiones distintas, `stop` repetido, error de versión, callback tardío y eliminación sin confirmación.
- [ ] Probar un conjunto mixto con «Copia 1» instalada y «Copia 1» virtual. Cada acción resuelve el ID correcto incluso si cambian idioma, orden y etiqueta. Si desaparece la original, se conserva el destino de las copias.
- [ ] Probar la actualización de la app en el AVD, sin borrar datos, desde la versión estable identificada en F00. Comprobar que asignaciones instaladas y permisos concedidos no cambiaron y que PC no aparece sin sesión.
- [ ] Ejecutar V00 y V10. Si se modifican el enrutamiento PC o sus modelos, ejecutar también su E2E independiente.

**G3:** dos configuraciones compilables, ruta VM apagada sin regresiones, pruebas de dominio verdes, compatibilidad con las copias instaladas y ninguna dependencia del laboratorio en producción. Actualizar los contratos si D01 obliga a otros nombres.

**Reversión:** desactivar la integración y volver al adaptador existente. No tocar almacenes ni claves de firma. Siguiente: [F04](04-fuentes-y-almacenamiento.md).
