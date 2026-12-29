# Actualización del motor local de APK

Objetivo: que la compatibilidad dependa de las declaraciones del APK y no del nombre comercial de la app. No modifica `app-legacy`, la VM planificada ni el controlador de PC. La versión de formato de una copia se guarda en `dev.clonni.engine` dentro de su manifiesto. Ausente = formato anterior; 2 = transformador actual.

## Fase 1 · Leer y transformar el manifiesto

- `BinaryManifest.kt` lee el XML compilado de la base y de cada configuración, con límites de tamaño, profundidad, cadenas y nodos. Mantiene tipos, identificadores de atributos, orden de hijos y referencias a recursos.
- `ManifestTransform.kt` selecciona atributos y nodos por su función. Resuelve los nombres de clase relativos contra el paquete fuente antes de cambiar de identidad. Sustituye el paquete y las autoridades, fija la firma local en el empaquetador y usa el icono del lanzador que Android resolvió.
- `CopyManifest.encodeTree` genera el XML binario. La lectura de vuelta debe reproducir el árbol transformado. Si falla, no se envía la copia al instalador.
- Criterio de salida: no hay ramas por aplicación en el transformador. `CopySpec` y `CopyManifest.encode` conservan las reglas antiguas exclusivamente para reconocer manifiestos v1 durante la migración. No añadir nuevas excepciones ahí.

## Fase 2 · Decidir los permisos

- `PermissionPolicy.kt` separa el conjunto declarado en permisos normales, grupos opcionales y excluidos. En el dispositivo usa el nivel de protección de Android; en pruebas usa una tabla de respaldo. El catálogo usa la misma política que la construcción. Nunca consultar los permisos concedidos del original para asignarlos a la copia. Los permisos definidos por la propia app se reescriben al paquete de la copia.
- Solo se permite una declaración presente en la APK original. Los opcionales comienzan desmarcados en copias nuevas. No solicitar grupos sensibles si el `targetSdk` es anterior a 23. Mantener los límites `maxSdkVersion` y `usesPermissionFlags`.
- La inclusión de una solicitud no equivale a conceder el acceso. La autorización de instalación y los permisos en ejecución pasan por Android. No sustituir controles de Android ni ampliar automáticamente la política cuando falle un arranque.
- Criterio de salida: la copia de Contador tiene estado de Wi-Fi, pero no cámara por defecto. Una solicitud de cámara explícita solo modifica esa copia. Otros permisos de firma, administrativos o de instalación no se importan.

## Fase 3 · Conservar dependencias y aislamiento

- Conservar bibliotecas declaradas, metadatos tipados, alias, filtros privados compatibles, procesos privados, tipos de servicio, receptores y proveedores. El lanzador es el único componente público. `BIND_JOB_SERVICE` protege al servicio, no se pide como permiso.
- No copiar filtros públicos de enlaces ni servicios privilegiados. Si no se pueden reproducir restricciones de delegación de URI, no ampliar la delegación. No trasladar cuentas, datos, UID compartidos o permisos ya concedidos.
- Reutilizar DEX, recursos, entradas auxiliares no firmantes y bibliotecas de la ABI admitida. Empaquetar juntos la base y los `config.*` verificados; rechazar módulos de funciones y configuraciones con código.
- Criterio de salida: validar una app sin tratamiento especial, un alias con nombre relativo, un servicio de trabajo protegido y una configuración sin código. No suponer que una biblioteca opcional está disponible en todos los dispositivos.

## Fase 4 · Verificar antes de instalar

- Analizar solo la app seleccionada en un hilo de E/S. Mostrar el resumen, categorías omitidas y posibles pérdidas de integración. Bloquear si faltan bibliotecas obligatorias, si el manifiesto no es compatible o si no se resuelve el lanzador.
- Revalidar la fecha de actualización y los permisos al confirmar. Tras firmar, `VerifyCopy.kt` comprueba con `PackageManager` la identidad, el marcador, el icono, los componentes, las autoridades, las protecciones y los tipos de servicio. Limpiar los temporales en caso de error.
- Criterio de salida: ante una discrepancia, mantener intacta la copia instalada y explicar la causa. La validación estática no garantiza la ejecución de código ni la aceptación del paquete por servicios externos.

## Fase 5 · Migrar y prevenir regresiones

- **Actualizar copia** exige firma local, origen registrado y manifiesto anterior verificable byte a byte. Se reconstruye la declaración usando la original, pero se vuelven a empaquetar el código y los recursos instalados de la copia. **Revisar permisos** permite incorporar grupos omitidos sin retirar los ya declarados. Para revocar accesos utilizar Ajustes.
- Compilar con `bash ./gradlew :app:assembleDebug :fixture:assembleDebug :app:testDebugUnitTest :app:lintDebug`. Ejecutar `python -m unittest discover -s tests` y `python -m tests.engine_v2_e2e`. Este último utiliza un AVD específico en `.clonador/engine-v2`. Para una migración desde cero, usar `--previous RUTA_APK_V1` sobre un laboratorio nuevo con la misma firma de depuración.
- Ejecutar por separado `python -m tests.catalog_e2e`, `python -m tests.local_e2e` y `python -m tests.system_e2e` en el laboratorio habitual. El ensayo de sistema requiere Reloj de Google en inglés. Nunca usar estos ensayos sobre cuentas o datos privados.
- En una incidencia nueva: registrar versión de Android y de la app, etapa y clase de excepción sin datos personales. Reproducir la categoría en la fixture y añadir primero una prueba de regresión. Para cambios de formato que alteren el manifiesto ya instalado, incrementar la versión y mantener un verificador del anterior.

## Fuera de alcance

Módulos dinámicos con DEX, bibliotecas estáticas versionadas, todos los filtros externos, la compatibilidad con dependencias que exigen firma o identidad originales y la migración entre versiones distintas de la aplicación. No considerar una apertura correcta como prueba de autenticación, pagos, notificaciones o reproducción.
