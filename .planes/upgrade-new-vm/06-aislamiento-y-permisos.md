# F06 · Validar aislamiento y reducir solicitudes de permisos

**Entrada:** G5. Las restricciones de esta fase se aplican desde F01. **Salida:** G6 y D04 por capacidad. **Responsables:** plataforma, privacidad y pruebas. No admitir apps externas de usuarios antes de superar esta revisión.

## F06.1 · Definir la frontera de confianza

- [ ] Describir quién posee los datos: Android anfitrión, clonador, motor, instancia A, instancia B y servicios externos. Documentar UID reales, procesos, canales permitidos, permisos heredados y recursos entregados a cada parte. Identificar qué garantiza Android, qué garantiza el motor y qué depende solo de una convención.
- [ ] Considerar no confiable el código invitado, aunque la procedencia se haya verificado. No cargarlo dentro del proceso de UI ni darle acceso al almacén del anfitrión, su red de control PC, claves, paquetes de instalación, otros discos o credenciales.
- [ ] Verificar que la separación cubre también bibliotecas nativas, estado global de procesos, WebView, cookies, cachés, almacenamiento compartido, trabajos diferidos, proveedores y recursos temporales. Si un mecanismo no se puede separar, deshabilitarlo y marcar dependencias incompatibles.
- [ ] Si se utiliza un servicio aislado, probar qué puede recibir por los canales autorizados y cómo se revoca. Un proceso con nombre privado que mantiene el UID del clonador no constituye por sí solo un límite de seguridad.
- [ ] Revisar manifiesto combinado, copias de seguridad, notificaciones, datos en recientes, trazas de errores y accesos a la red. No incorporar telemetría del uso de las apps invitadas. No solicitar permisos del sistema por anticipado.

## F06.2 · Política de capacidades

La autorización efectiva exige simultáneamente: función soportada por el motor, solicitud válida de la sesión activa, decisión local para esa instancia y permiso vigente del sistema cuando corresponda. Si falta una condición se deniega la operación sin afectar a otra copia. No simular en Android un permiso concedido.

- **Base sin capacidades:** Contador y Calculadora deben crear y abrir sin pedir instalación, contactos, calendario, archivos, cámara, micrófono ni notificaciones. Ningún aviso explicativo repetido por crear la siguiente copia.
- **Red:** deshabilitada inicialmente para las pruebas sin conexión. Si se habilita, exigir que el entorno realmente pueda delimitar el acceso y no exponer interfaces locales de administración. `INTERNET` es un permiso normal, no un diálogo de Android; una preferencia propia no basta si la arquitectura no puede aplicarla.
- **Archivos:** solo mediante selección expresa y alcance mínimo. Preferir una copia de trabajo privada al otorgamiento amplio. Definir lectura, escritura, duración y revocación al cerrar. No compartir directorios enteros del teléfono.
- **Calendario:** desactivado de inicio. Distinguir un calendario privado de prueba de los eventos reales del dispositivo. Si se ofrece acceso real, explicar que puede afectar a otras aplicaciones y solicitarlo al usar la función. Sin acceso, informar si la app no puede continuar. No ensayar con eventos personales.
- **Notificaciones:** evaluar en F08. Etiqueta visible con app e instancia, acción dirigida al mismo ID, consentimiento aplicable, revocación y eliminación de avisos al borrar la copia.
- **Cámara, audio, ubicación, portapapeles y enlaces externos:** fuera del mínimo. Cada integración exige caso de uso, aislamiento verificable, prueba de cancelación y revisión del permiso concreto. No exponer por defecto el portapapeles o cuentas del anfitrión.

## F06.3 · Flujos de consentimiento

1. Al crear una copia VM no solicitar permisos de instalación. Separar preparación informada de una fuente de los permisos de uso. No llamar al instalador del modo anterior.
2. Al usar por primera vez una función sensible, mostrar app, copia, acción, alcance y alternativa de continuar sin ella. No encadenar una explicación redundante si el contexto ya es suficientemente claro.
3. Si Android exige autorización, solicitarla mediante la interfaz pública desde una pantalla visible. Si fue denegada, no repetir en cada arranque. Solo ofrecer ajustes si el usuario lo solicita y Android lo admite.
4. Volver del sistema validando `instanceId`, generación y solicitud pendiente. Si el usuario pasó de A a B, no conceder a B la autorización pedida por A. No reutilizar un resultado tras cerrar o eliminar la sesión.
5. Al revocar, cerrar los recursos asociados, invalidar permisos temporales y reevaluar la siguiente llamada. Al borrar B retirar únicamente sus decisiones. Verificar revocación independiente en Android y en el clonador.

## F06.4 · Evidencia controlada

- [ ] Crear una aplicación sintética de laboratorio sin datos personales con escritura/lectura propia en preferencias, archivos, SQLite y, si procede, WebView. Sembrar marcadores distintos. Comprobar por la interfaz normal que A, B, C y original solo ven su estado. No extraer datos de una app real para verificarlo.
- [ ] Probar dos instancias que usan los mismos nombres internos y la misma versión. Alternar primero con cierre completo y luego recuperando tras fallo. Probar reutilización de un turno liberado sin volver a mostrar contenido previo.
- [ ] Usar dobles del canal de capacidades para probar denegación, revocación en caliente, expiración, mensaje tardío, instancia equivocada y pérdida de proceso. Confirmar que no queda concesión global implícita.
- [ ] Contar modales de A, B, C y reapertura, separando producto, Android anfitrión, invitado y aplicación. Registrar que no se automatizaron autorizaciones obligatorias del dispositivo.

## G6 · Criterio de salida

V03, V05, V07 y V08: evidencia del límite técnico y de las pruebas de separación; cero lecturas cruzadas o concesiones heredadas; cero diálogos de instalación para crear una copia VM; sin datos personales en registros. Ninguna capacidad se marca disponible solo porque la concede el host.

**Reversión:** con un fallo de aislamiento desactivar la ejecución, conservar el material de diagnóstico mínimo sin contenido privado y volver a D01. Un fallo limitado a una capacidad opcional permite retirarla y repetir todo el conjunto afectado antes de [F07](07-interfaz-y-flujos.md).
