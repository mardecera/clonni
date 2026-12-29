# F05 · Convertir el prototipo en un motor fiable

**Entrada:** G4; tras G3 se pueden escribir pruebas contra dobles. **Salida:** G5. **Responsables:** ejecución y presentación Android. No reconstruir el motor descartado en F01.

## F05.1 · Supervisor de sesiones

- [ ] Adaptar el candidato de G2 a `RuntimePort`. Separar sondeo de disponibilidad, preparación, adquisición de sesión, salida visual, entrada, detención y limpieza. Comprobar versión de protocolo y de disco al conectar.
- [ ] Mantener un único supervisor del producto en el proceso responsable. Si hay otro proceso o servicio, usar componentes internos no exportados y mensajes tipados. No crear un supervisor nuevo por recomposición. Mantener una sesión activa por defecto y una cola limitada de comandos.
- [ ] Identificar cada turno con `instanceId + sessionId + generation`. Los recursos compartidos se asignan temporalmente. Nunca derivar una ruta de datos del índice del proceso. Al liberar un turno invalidar superficie, callbacks, canales y concesiones del ocupante previo.
- [ ] Empezar sin ejecución persistente en segundo plano. Acordar si al salir se pausa o se solicita cierre una vez guardado el estado. Nunca depender de `onDestroy()` para la última escritura. No arrancar actividades desde el fondo.

## F05.2 · Abrir y cambiar de instancia

1. Resolver destino tipado. Verificar que la instancia no se está borrando/actualizando, que sigue disponible su fuente y que tiene espacio y formato compatibles.
2. Si A ya está activa, llevar su vista al frente. Si se pide B, solicitar cierre de A y esperar confirmación o informar que hay una operación pendiente. No bloquear el hilo principal.
3. Reservar recursos, persistir intención `STARTING` y generar sesión. Entregar al adaptador solo la fuente verificada de lectura y la referencia escribible de la instancia correcta.
4. Adjuntar la presentación al host visible. Esperar hitos diferenciados: motor en marcha, ventana disponible, primer fotograma y señal de interacción, con límites de tiempo por etapa derivados de D02.
5. Si se cancela o vence un plazo, invalidar esa generación, cerrar sus recursos y reconciliar antes de reintentar. Mostrar «Preparando», «Abriendo» o el motivo real. No registrar «abierta» al aceptar `open`.
6. Actualizar `lastOpenedAt` al comprobar la presentación. Si el invitado se cierra, registrar la etapa y devolver al catálogo, sin lanzar como sustituto el paquete original.

## F05.3 · Ventana, teclado y navegación

- [ ] Utilizar una pantalla del host dedicada a la sesión, sin exportar. Para un motor gráfico enlazar la superficie propia que la API admita; para otro tipo de entorno, pedir las mismas garantías de pertenencia. No reutilizar imágenes del último invitado como vista previa de otro.
- [ ] Definir transformación entre área útil y resolución del invitado. Probar recortes, barras del sistema, distintas densidades, teclado en pantalla, orientación, multiventana y cambios de tamaño. Rechazar eventos fuera de la superficie activa y cancelar gestos en curso al cambiar de sesión.
- [ ] Manejar entrada exclusivamente desde la vista enfocada; no registrar pulsaciones ni leer texto de otras apps. Probar dígitos, ñ, acentos, eliminación, selección y cierre de teclado. El primer Atrás cierra teclado si corresponde, el siguiente navega dentro de la invitada y el último devuelve a Mis copias.
- [ ] Rotar o recrear la actividad debe reemplazar la superficie, no crear otra instancia. Poner el dispositivo en reposo, volver desde recientes y comprobar que no se presentan datos de la copia anterior. Si la política de privacidad lo requiere, ocultar previsualizaciones.
- [ ] Decidir con evidencia si la accesibilidad del invitado se puede ofrecer. Un lienzo renderizado sin semántica no equivale a controles accesibles. No atribuir al clonador controles internos que no pueda representar.

## F05.4 · Cierre, muerte de procesos y recuperación

- [ ] `stop` es idempotente. Dejar de enviar entrada, solicitar cierre normal, esperar vaciado autorizado por el motor, desasociar presentación y liberar recursos. Verificar que disco y referencias queden cerrados antes de permitir actualizar o borrar.
- [ ] Si se pierde la conexión al proceso, marcar `LOST`. Comprobar el estado físico de los recursos y del almacenamiento. Nunca matar procesos ajenos ni borrar datos por un timeout. No reanudar silenciosamente una operación destructiva no confirmada.
- [ ] Al volver a abrir el host, contrastar los registros con el proveedor. Un PID existente no prueba identidad. Invalidar canales previos, descartar respuestas antiguas y ofrecer recuperación sin bucle de relanzamiento.
- [ ] Separar métricas del proceso de UI, del motor y de los invitados. Controlar memoria combinada, descriptores, superficies y tamaño de cola. Bajo presión limitar nuevas sesiones antes de perder datos.

## G5 · Criterio de salida

V02–V06: veinte aperturas alternando A/B/C, rotación, botón Atrás, cierre desde recientes, proceso terminado mientras arranca, pérdida de superficie, respuesta tardía, bajo espacio y reinicio del dispositivo. Conservar datos confirmados, mantener como máximo una sesión activa y ningún recurso asociado a una copia equivocada. Clasificar cierres del host y del invitado por separado.

**Reversión:** deshabilitar nuevos arranques y devolver el catálogo en modo lectura si falla la salud del proveedor. No sustituir automáticamente una VM por una copia instalada. Siguiente: [F06](06-aislamiento-y-permisos.md).
