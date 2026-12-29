# Protocolo de pruebas reproducibles · V00–V12

[Índice](README.md) · [Registro de evidencias](ESTADO.md) · [Estados](CONTRATOS.md)

Este documento distingue pruebas existentes de pruebas por construir. **No ejecutar comandos de laboratorio en un móvil personal.** En futuras sesiones comprobar rutas, entorno y versión antes de empezar. Los ejemplos son para Git Bash en Windows, desde la raíz.

## Entorno y separación de dispositivos

1. Confirmar Java 17, SDK/Build Tools y Android Emulator, espacio y ABI. Revisar `adb devices -l`. Seleccionar siempre el serial de destino; no guardar números de serie en evidencias.
2. Controles del repositorio: [local_e2e](../../tests/local_e2e.py), [catalog_e2e](../../tests/catalog_e2e.py) y [system_e2e](../../tests/system_e2e.py) comparten laboratorio `cl_control` y lo apagan. Ejecutar secuencialmente. No modificarlos para simular que una VM tiene un paquete Android por copia.
3. Laboratorio VM nuevo en `.clonador/vm-lab/`. Verificar AVD, directorio de datos y paquete antes de cada mutación. Usar un bloqueo exclusivo para el dispositivo. Si no se puede confirmar la identidad, detenerse. No usar el móvil como sustituto automático.
4. Primero AVD Android 16 x86_64. Segundo Xiaomi Android 16 arm64 para ABI, rendimiento, ROM y autonomía. Si el motor no admite virtualización anidada, probar los componentes portables y registrar exactamente qué verificación no es posible antes de solicitar el móvil.
5. En el teléfono usar solo datos de laboratorio consentidos. No automatizar aceptaciones de permisos, cuentas, instalaciones sensibles o cambios de ajustes. No desinstalar, reiniciar, forzar detención de apps personales ni limpiar datos para obtener una prueba verde.

## V00 · Línea base existente

```bash
bash ./gradlew :app:assembleDebug :fixture:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain
python -m unittest discover -s tests
python -u -X utf8 -m tests.local_e2e
python -u -X utf8 -m tests.catalog_e2e
python -u -X utf8 -m tests.system_e2e
```

Los tres últimos comandos interactúan con el AVD anterior y sus fixtures; no son unitarios. `tests.catalog_e2e` presupone Reloj y Calendar en inglés; `tests.system_e2e` presupone el Reloj original sin Madrid. Registrar si la imagen no cumple los prerrequisitos. Solo si cambia PC: `python -u -X utf8 -m tests.e2e` con sus recursos y servidor de laboratorio independientes.

## Nuevas suites a implementar, no disponibles aún

- `tests/vm_lab.py`: contexto exclusivo del AVD, identificación de ventana, selección del motor de laboratorio, límites temporales, restauración y resumen anonimizado. Reutilizar helpers seguros del repositorio, no suponer que `tests.e2e.Screen` ve los nodos internos de una superficie gráfica.
- `tests/vm_smoke_e2e.py`: V01–V03. `tests/vm_recovery_e2e.py`: V04–V05 y V09. `tests/vm_ui_e2e.py`: V06–V07 y V10. `tests/vm_isolation_e2e.py`: V08. `tests/vm_compat_e2e.py`: V11. `tests/vm_soak_e2e.py`: V12.
- `:vm-core` debe tener pruebas deterministas de transición y concurrencia con reloj y proveedor falsos. `:vm-android` debe tener pruebas de integración de almacenamiento, IPC, recreación y muerte del runtime en dispositivo. Confirmar las tareas Gradle disponibles antes de fijar comandos en CI.
- Adaptar los nombres si cambia la arquitectura, conservando los IDs Vxx y los resultados. Las pruebas con dobles y con motor real deben generar resultados distintos y explícitos.

## Cuándo se exige cada nivel de prueba

- F00 establece los controles sin VM. En F01 una parte de V03 comprueba una escritura real y el estado de la original. En F02 completar V01–V05 sobre el prototipo, incluidos los puntos de interrupción presentes en ese prototipo.
- En F03 ejecutar V10 sobre la ruta instalada y el enrutamiento de prueba con un conjunto mixto simulado. El recorrido interno de producción se marca pendiente hasta F07, no como aprobado.
- En F04 conectar el almacén nuevo al adaptador de laboratorio de G2. Ejecutar V03–V05 y V09 sobre disco real y repetir interrupciones con los nuevos estados transaccionales. En F05 sustituir el supervisor temporal por el definitivo y repetir sobre él.
- En F06 validar V07 en la pantalla de laboratorio y V08 en el motor real. En F07 repetir V07 y completar V10 sobre la interfaz del producto. En F08 registrar V11 por combinación. F09 exige resultados del artefacto de entrega; las pruebas de componentes de fases tempranas no lo sustituyen.

## Casos obligatorios

### V01 · Sin instalaciones ni perfiles por copia — R4, R5

En el AVD aislado, tras preparar el laboratorio y los orígenes, registrar conjuntos de paquetes y usuarios en memoria antes y después de cada operación. Registrar también eventos de instalación durante la acción para detectar altas temporales. Comparar diferencias, no solo cantidades. Separar actualizaciones ajenas del sistema. En el móvil no recolectar el inventario personal: observar únicamente el alcance autorizado y declarar límites de medición.

**Pasa:** ninguna instalación, desinstalación, usuario o perfil atribuible a una copia VM; ningún diálogo de instalación por instancia. Comprobar que el laboratorio sin `REQUEST_INSTALL_PACKAGES` funciona. Repetir creación y apertura sin PC; una sesión de prueba conectada a ADB por sí sola no acredita autonomía.

### V02 · Apertura auténtica — R1

Comprobar procedencia de APK sin adaptar, actividad o superficie del entorno, identidad de sesión y respuesta a un toque. Validar un efecto propio del invitado y que la original no cambió. Si solo hay una superficie, usar un oráculo visual local de laboratorio o una comprobación manual anotada; no exportar pantallas personales. No basta un PID, un `am start` correcto, una tarjeta o el primer fotograma.

### V03 · Independencia y persistencia — R1, R2, R3

Fijar la original en 9 una sola vez. En cada copia, leer 0 **antes** de escribir. Dejar A=1, B=3 y C=7. Abrir C, A, original, B, A; después de cada apertura comprobar el valor correspondiente. Reiniciar primero el proceso del laboratorio y después el AVD. Comprobar en otro orden sin volver a sembrar. Para una VM el UID del anfitrión puede ser compartido; exigir evidencia de la frontera real y del comportamiento, no cuatro UID externos.

### V04 · Eliminación y reutilización — R2, R3

Cancelar el borrado de B y verificar estado intacto. Confirmar el borrado de B, volver a abrir A y C, comprobar que una acción antigua de B no abre nada. Crear D y comprobar 0 e identificador nuevo, incluso si reutiliza una ranura. Mantener `original=9, A=1, C=7`. Repetir después de recuperar un borrado interrumpido.

### V05 · Fallos intermedios — R2, R3, R8

Inyectar fallos controlados en pruebas: después de reserva, creación de temporal, publicación en disco, confirmación de metadatos, adquisición de sesión, primer fotograma, cierre y liberación. Reiniciar y reconciliar dos veces. Exigir mismo resultado tras la segunda reconciliación; sin duplicados, datos reemplazados ni indicador «Abriendo» infinito.

### V06 · Navegación e interacción — R1, R6

Abrir, escribir, cerrar teclado, navegar internamente, rotar, volver, ir a Inicio y reanudar. Probar gestos, teclado físico y virtual, aumento de fuente, modo oscuro, transición a una segunda app y pérdida de superficie. No reutilizar coordenadas después de cambiar densidad, rotar o mostrar un diálogo. Verificar que el control es visible y pertenece al destino antes de tocarlo.

### V07 · Contabilidad de permisos — R4, R6

Repetir primera preparación, primera copia, copia adicional, primer acceso a una capacidad, denegación, reapertura y revocación. Contar por separado prompts del producto, Android anfitrión, Android invitado, app invitada y fabricante. Identificar propósito y si vuelve a aparecer. Para una app sin permisos sensibles, B y C no pueden pedir instalaciones ni confirmaciones repetitivas. Los avisos necesarios se conservan y se explica su origen.

### V08 · Separación de recursos — R3

Con fixtures propios, escribir marcadores sintéticos diferentes en cada tipo de almacenamiento admitido. Otorgar a A una capacidad opcional de prueba; en B debe seguir denegada. Revocar durante el uso, rotar durante la solicitud y cerrar A antes de recibir respuesta. Probar que cambiar a C no le transfiere el recurso. Registrar también los canales no evaluados; ninguna garantía de aislamiento se infiere solo de esta prueba funcional.

### V09 · Cambios de versión y espacio — R3, R8

Preparar v1 y v2 propias con misma identidad autorizada, una variante de procedencia distinta y un conjunto incompleto de splits. Actualizar A, conservar B en v1 y comprobar que C no cambia. Probar migración interrumpida y espacio insuficiente. La variante no confiable no debe recibir datos de v1. Retirar el origen de laboratorio y comprobar la política D03 sin borrar instancias.

### V10 · Coexistencia y accesibilidad — R6, R8

Actualizar el clonador anterior sobre el AVD con una copia instalada reconocida. Verificar original, copia instalada, interna con el mismo nombre y modo PC si existe sesión. Comprobar rutas por ID, búsqueda, filtro, alias y retorno desde Ajustes. Activar y desactivar VM sin borrar información. Verificar estado y semántica con fuente grande y lector de pantalla disponible en laboratorio.

### V11 · Compatibilidad real y límites — R1, R7

Ejecutar los bloques de [F08](08-compatibilidad.md) con acciones concretas y versiones identificadas. Mantener separados `ejecutado`, `observado manualmente`, `no observable`, `rechazado` y `no probado`. El funcionamiento de Calculadora no demuestra que WhatsApp funcione. El fallo de un control de automatización tampoco basta para clasificar un cierre.

### V12 · Coste y resistencia — R2, R5, R6

Seguir [F09](09-entrega-y-operacion.md). Registrar arranque, apertura adicional, cambio, detención, espacio físico y memoria combinada. Separar el primer uso de la ejecución caliente. Reportar fallos y reintentos, además de tiempos de éxito. Confirmar parada segura bajo presión, sin cierres repetidos del anfitrión.

## Reglas para evitar falsos positivos

- Esperar una condición observable con límite de tiempo. Un retardo fijo no garantiza que una ventana esté lista. Confirmar foco antes de escribir y valor completo después. Rechazar nodos con área nula o fuera de la pantalla.
- En la prueba del modo instalado comprobar el paquete Android exacto. En VM comprobar sesión, procedencia del contenido y efecto visible; el paquete externo puede ser siempre el del clonador.
- Si una prueba falla, registrar etapa y estado antes de reintentar. No ocultar intermitencias ni descartar muestras lentas. Separar `fallo de instrumentación`, `fallo de invitado` y `fallo del motor`.
- No considerar `NO EJECUTADA` como aprobación. Guardar el resultado según [la plantilla](ESTADO.md) y actualizar la fase correspondiente. Si no hay evidencia suficiente, indicar exactamente qué falta.
