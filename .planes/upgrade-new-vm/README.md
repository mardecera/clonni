# clonni · Plan de motor local multiinstancia

**Estado: diseño para implementación futura.** No existe todavía un motor VM local validado. Empezar por [el seguimiento](ESTADO.md) y [F00](00-contrato-y-referencia.md). Las casillas de estos documentos describen trabajo pendiente, no resultados.

## Qué debe poder hacer el usuario

En su Xiaomi con Android 16, abrir **Nueva copia → Calculadora** y crear A, B y C sin instalar tres APK en el teléfono. Abrir A, hacer una operación, volver al clonador, abrir B y encontrarla limpia. Poder volver a A tras cerrar clonni o reiniciar el móvil. Borrar B sin perder A, C ni la app original. Repetir con otras apps compatibles, incluidas utilidades del sistema. Todo desde la interfaz actual, sin PC, red obligatoria, root ni perfil de trabajo.

El objetivo es el comportamiento de la versión oficial de referencia, no reproducir su implementación privada. «VM» nombra el resultado de producto; hasta F01 no se decide si será un entorno Android invitado completo u otro mecanismo de ejecución que demuestre las mismas garantías.

### Requisitos que no se pueden rebajar sin decisión del usuario

- **R1 · Ejecución real.** Ejecutar la aplicación seleccionada sin modificarla. No cuenta abrir la original, recrear su UI, duplicar accesos directos ni implementar solo apps adaptadas a un SDK propio.
- **R2 · Multiinstancia.** Original + al menos tres copias persistentes del mismo paquete en el mismo usuario Android. Crear una cuarta si hay recursos. El límite de procesos simultáneos no debe limitar el número de copias guardadas.
- **R3 · Independencia.** Cada copia empieza sin datos ni sesiones de la original o de sus hermanas. Separar preferencias, archivos, bases, caché, procesos, permisos mediados y tareas. No prometer aislamiento de datos que el usuario decida compartir explícitamente, ni de servicios remotos de una misma cuenta.
- **R4 · Sin instalación por copia.** Cero paquetes nuevos, perfiles o usuarios en el Android anfitrión por crear, abrir, actualizar internamente o borrar una VM. Cero peticiones de instalar desde fuentes desconocidas en el flujo VM. Medir también los avisos dentro del invitado: mover el instalador a otra pantalla no resuelve la UX.
- **R5 · Autonomía.** El APK de producción debe funcionar con depuración USB desactivada, sin servicio en Windows, cuenta del desarrollador, privilegios del fabricante ni cambios de seguridad en el teléfono. Se admite preparación local inicial explícita, cuantificada y documentada.
- **R6 · Experiencia.** Conservar Mis copias, búsqueda, iconos, tema claro/oscuro y apertura con un toque. Una vez preparado el origen, «Duplicar» crea otra instancia limpia sin preguntar de nuevo por permisos no usados. Respetar solicitudes obligatorias y decisiones sensibles.
- **R7 · Compatibilidad honesta.** Distinguir creación, arranque, interacción, persistencia y funcionamiento de una función concreta. No declarar compatible WhatsApp, una app de sistema o toda una familia por haber visto una pantalla inicial.
- **R8 · Continuidad.** La Calculadora ya instalada debe seguir apareciendo y abriendo. No convertir, eliminar o reemplazar las copias existentes. El modo PC queda separado. Nada de esta ruta exige editar `app-legacy/`.

**Primera versión:** tres copias, una activa a la vez con cambio seguro entre ellas. La ejecución concurrente, notificaciones y segundo plano se evalúan en F08; no llamar a esto paridad total mientras queden funciones de referencia sin demostrar. No se promete compatibilidad universal.

## Orden de trabajo

1. [F00 · Contrato y medición de referencia](00-contrato-y-referencia.md). Fijar dispositivos, casos, línea base y qué se considera una copia. Salida: G0.
2. [F01 · Viabilidad y elección de motor](01-viabilidad-del-motor.md). Probar una APK sin adaptar y descartar rutas que dependan de privilegios. Salida: G1 o bloqueo explícito.
3. [F02 · Prototipo vertical A/B/C](02-prototipo-vertical.md). Antes de una gran refactorización, demostrar uso real y medir coste en Android 16. Salida: G2.
4. [F03 · Dominio y coexistencia](03-dominio-y-coexistencia.md). Separar motor instalado, VM y PC; contratos estables y migraciones. Salida: G3.
5. [F04 · Fuentes, almacenamiento y recuperación](04-fuentes-y-almacenamiento.md). Importación verificable, creación en frío, gestión de versiones y borrado. Salida: G4.
6. [F05 · Ejecución, interfaz del invitado y ciclo de vida](05-ejecucion-y-ciclo-de-vida.md). Supervisión, procesos, navegación, entrada y fallos. Salida: G5.
7. [F06 · Aislamiento, capacidades y consentimiento](06-aislamiento-y-permisos.md). Demostrar separación e integrar solo recursos necesarios. Salida: G6.
8. [F07 · Integración con la interfaz actual](07-interfaz-y-flujos.md). Integrar sin duplicar diálogos ni confundir motores. Salida: G7.
9. [F08 · Compatibilidad progresiva](08-compatibilidad.md). Utilidades, aplicaciones complejas, ABI, concurrencia y límites. Salida: G8 por aplicación y función.
10. [F09 · Rendimiento, piloto y entrega](09-entrega-y-operacion.md). Pruebas largas, actualizaciones, reversión y distribución. Salida: G9 por configuración admitida.

**Documentos transversales:** [contratos y estados](CONTRATOS.md), [protocolo reproducible de pruebas](VALIDACION.md) y [registro de avance, decisiones y relevo](ESTADO.md).

## Reglas para implementar con agentes en distintas sesiones

1. Leer `ESTADO.md`, esta página, la fase activa y los contratos relacionados. Revisar la realidad del código antes de usar las rutas sugeridas. No abrir una fase si su requisito de entrada sigue pendiente.
2. Tomar una tarea por ID. Indicar responsable, archivos y prueba que se ejecutará. No crear listas paralelas con los mismos pendientes. Marcar `[x]` solo con evidencia reproducible; si cambia el contrato, registrar la decisión y las fases que se deben repetir.
3. Un responsable integra las interfaces, Gradle, manifiesto y cambios de esquema. Otros pueden trabajar en pruebas, almacenamiento o UI con dobles claramente identificados. No usar dos automatizaciones sobre el mismo AVD o teléfono.
4. F00–F02 son secuenciales. Tras G3 se pueden preparar en paralelo F04, las pruebas de ciclo de F05 y maquetas de F07; para cerrar G5 se necesita G4. La separación es obligatoria desde el primer experimento; F06 valida y amplía, no añade seguridad al final. No habilitar F07 para apps externas antes de G6.
5. Probar primero en el AVD dedicado. Pedir el móvil cuando falte evidencia física concreta y explicar por qué. Sin autorización actual no usar cuentas personales, instalar apps de prueba en el teléfono, borrar datos ni modificar configuraciones del dispositivo.
6. Si falta una capacidad pública esencial, documentar el bloqueo y detener el trabajo dependiente. No reemplazar un resultado fallido por una demo distinta. No invertir en una segunda UI hasta pasar G2.

## Instrucción para retomar

> Lee `.planes/upgrade-new-vm/README.md` y `ESTADO.md`. Implementa únicamente la primera fase habilitada, empezando por su primera tarea pendiente. Mantén intactas las copias instaladas, prueba primero en el emulador, guarda evidencias mínimas y actualiza el registro. Comunica qué se demostró, qué sigue sin probarse y qué condición habilita la fase siguiente. Si no pasa el criterio de salida, no avances por suposición.
