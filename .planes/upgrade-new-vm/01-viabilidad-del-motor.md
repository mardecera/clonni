# F01 · Elegir un motor mediante pruebas de descarte

**Entrada:** G0. **Salida:** G1 o informe de inviabilidad. **Responsable:** arquitectura Android, con revisión independiente de aislamiento, licencias y resultados. **Presupuesto:** un experimento acotado por hipótesis; no desarrollar un Android completo antes de confirmar los requisitos mínimos.

## Problema que hay que resolver

Una app Android ordinaria no adquiere otra identidad del sistema por cambiar su `Context`, crear un directorio o declarar `android:process=":p00"`. Tampoco basta con cargar clases: una aplicación Android depende de recursos, ventanas, gestores del sistema, actividades, proveedores, ciclo de vida, permisos y posiblemente código nativo. Un proceso privado puede compartir el UID y los permisos del anfitrión. Las rutas siguientes **son hipótesis**, no motores ya disponibles en este repositorio.

## F01.1 · Descartar antes de integrar

- [ ] Para cada candidato elaborar una ficha D01: proyecto y mantenedor, revisión fija, fuentes auditables o garantías del proveedor, licencia de cada componente e imagen, canal de distribución, API mínima, ABI, tamaño, dependencias, prueba sin red y funciones que no ofrece.
- [ ] Comprobar en el SDK público objetivo si las clases, permisos y capacidades necesarias están disponibles para una aplicación ordinaria firmada por el desarrollador. Distinguir documentación de AOSP, API pública, API interna, herramientas de depuración y capacidades de sistema. Probar desde el APK, no desde un proceso con privilegios de shell.
- [ ] Rechazar si requiere root, acceso a recursos protegidos del sistema, modificación de Android, interfaces privadas imprescindibles, permisos de firma del fabricante, control de otros usuarios, delegación persistente en ADB o desactivar protecciones. Rechazar si ejecuta código de la app invitada con acceso libre a los datos y permisos del clonador.
- [ ] No aceptar un SDK que exija enviar las APK o sesiones a un servidor, no permita trabajar sin conexión o impida verificar qué datos recibe. No incorporar binarios de procedencia o redistribución inciertas.

## F01.2 · Rutas que merece la pena medir

### A. Entorno de ejecución Android integrado y mantenido

Es el candidato preferible por rapidez **solo si** ofrece una frontera de aislamiento demostrable. Investigar SDK o motores con licencia compatible que admitan APK Android normales, sin adaptar la aplicación invitada. No dar por válida una librería por mostrar una actividad de ejemplo.

1. Identificar qué componente recibe la APK, dónde se ejecuta y qué identidad, permisos y sistema de archivos observa. Comparar el manifiesto combinado del host antes y después de integrarlo.
2. Verificar que una Activity normal mantiene tema, recursos e interacción. Comprobar que dos aperturas no redirigen a la original. Probar muerte del proceso del motor y retirada de la superficie gráfica.
3. Exigir separación efectiva también para componentes nativos y accesos fuera de las abstracciones de Kotlin. Si solo separa nombres de archivo por convención, limitarlo a software propio cooperativo y descartarlo para R1/R3.
4. Medir si puede crear una instancia limpia sin diálogos de instalación por instancia y si permite cancelar, cerrar y eliminar una sola copia de forma verificable.

### B. Android invitado completo en el teléfono

Realizar dos evaluaciones distintas: virtualización asistida si el dispositivo y una API pública lo permiten, y emulación local por software si no. No confundir que un teléfono soporte virtualización con que una APK de terceros tenga acceso a ella.

1. **AVF:** comprobar API y permisos en SDK y dispositivo comercial. Confirmar que se puede arrancar una imagen gráfica autorizada, proporcionar almacenamiento persistente, recibir imagen y enviar entrada. Un comando de shell del sistema o una carga nativa en Microdroid no demuestra esto. Microdroid por sí solo carece de las API Java `android.*`, Zygote y SystemServer que necesita una Activity normal.
2. **Emulación por software:** identificar un núcleo mantenido y redistribuible que pueda ejecutarse dentro de una aplicación Android sin acceso privilegiado. Verificar que funciona con las restricciones del proceso, con el ABI real y sin asumir acceso a aceleración de hardware. Descartar si solo hay binarios de escritorio. Medir primero arranque, memoria y latencia de entrada; no construir aún puentes de cámara o notificaciones.
3. **Imagen:** usar únicamente una imagen Android con licencia y procedencia comprobadas, sin cuentas, datos, servicios propietarios no autorizados ni herramientas de depuración necesarias en producción. Registrar versión de Android, mantenimiento y método de reproducción. Las imágenes del SDK de escritorio no se presumen redistribuibles.
4. **Unidades de almacenamiento:** base común inmutable del sistema; si se permite, una plantilla de aplicación preparada con consentimiento antes de su primer uso. Estado privado por copia. La plantilla no puede contener identificadores de usuario ya inicializados, permisos concedidos, claves privadas, sesiones, memoria viva ni datos de otra copia. Validar inicialización independiente dentro del invitado; clonar un disco con claves ya creadas no es aceptable.
5. **Experiencia de instalación:** inventariar exactamente qué debe autorizarse en el invitado. Si requiere instalación interactiva por copia, no ocultar el diálogo: registrar fallo de R4/R6. Una preparación única por origen solo es admisible si la arquitectura lo soporta legítimamente y el usuario entiende el coste.
6. **Gráficos y control:** comprobar presentación en una superficie propiedad del host, entrada táctil confinada, rotación y Atrás. La imagen debe provenir del invitado local, no del escritorio, pantalla original, streaming externo o captura de otras apps.

### C. Alternativas de control, no equivalentes

- Un módulo cooperativo con `Service` aislado sirve para probar IPC y muerte de procesos. No es una solución para apps arbitrarias ni un método general para alojar una Activity.
- Un motor empaquetado que crea nuevas aplicaciones Android es el modo actual. Un perfil de trabajo vuelve a introducir el límite descartado. El motor de Windows necesita PC. Ninguno aprueba G1.
- Una adaptación de la app invitada a un SDK propio sirve como control positivo de la interfaz, nunca como única evidencia de compatibilidad.

## F01.3 · Experimento mínimo reproducible

- [ ] En un módulo experimental separado, p. ej. `:vm-lab` con `applicationId` propio de laboratorio, integrar **un** candidato por variante o compilación. No añadir permisos al producto ni dependencias transitivas al release. No usar `REQUEST_INSTALL_PACKAGES` en el laboratorio VM.
- [ ] Implementar cuatro acciones de diagnóstico: comprobar disponibilidad, preparar origen, abrir y detener. Trazas locales: identificador de ejecución, versión, transición, hora monotónica, resultado y memoria. Una indicación de «listo» del proveedor no basta.
- [ ] Usar `:fixture` sin modificar y una segunda APK permitida independiente, por ejemplo una calculadora de código abierto con licencia confirmada. No deben depender del clonador. Anotar huellas del original y de los bytes recibidos por el entorno. Verificar que no se reescriben manifiesto, firma o código.
- [ ] Desde el AVD ejecutar V01, V02 y una interacción de V03. Probar primero con la app original instalada y comparar su estado; como control adicional, en un AVD desechable usar solo el artefacto de laboratorio sin original instalada si el candidato lo admite.
- [ ] Incluir controles negativos: ausencia del motor, ABI incorrecta y denegación de una capacidad opcional. El anfitrión debe explicar el límite sin abrir la aplicación real, instalar paquetes o fingir éxito.
- [ ] Si falta virtualización anidada o ABI en el AVD, guardar el rechazo reproducible. Solicitar el arm64 físico solo para la capacidad que no se puede evaluar en ese AVD. Si tampoco está disponible en un teléfono comercial, descartar ese candidato para el Xiaomi.

## G1 · Decidir antes de diseñar el producto

Para pasar se requiere **un candidato concreto**, con compilación reproducible, licencia adecuada al experimento, APK sin adaptar que responda a una acción, segundo origen que descarte una demo específica, estado original intacto, cero instalaciones por copia, explicación verificable de la frontera de aislamiento y ausencia de requisitos prohibidos. Registrar el dispositivo donde se consiguió y los costes provisionales. Si pasan varios, priorizar aislamiento, compatibilidad, latencia, consumo y mantenibilidad, en ese orden. La calificación completa de tres copias se hace en [F02](02-prototipo-vertical.md).

Si ninguno pasa, guardar D01 con los descartes y la capacidad faltante. Presentar al usuario opciones de alcance distinto, por ejemplo conservar el modo instalado o limitarse a aplicaciones cooperativas. **No elegirlas en su nombre.** El resultado de esta fase puede ser legítimamente «no viable bajo estas condiciones».

**Reversión:** quitar la dependencia experimental del grafo de producción si se filtró; preservar el informe y la prueba aislada. No instalar el prototipo sobre `dev.clonni.app`.

## Fuentes técnicas para volver a comprobar en la fecha de implementación

- [AOSP: arquitectura AVF](https://source.android.com/docs/core/virtualization/architecture), [VirtualizationService](https://source.android.com/docs/core/virtualization/virtualization-service) y [límites de Microdroid](https://source.android.com/docs/core/virtualization/microdroid).
- [Procesos Android](https://developer.android.com/guide/components/processes-and-threads) y [atributos de Service](https://developer.android.com/guide/topics/manifest/service-element). Un servicio aislado no posee permisos propios; no equivale a un sistema Android invitado.
- [Riesgos de carga dinámica](https://developer.android.com/privacy-and-security/risks/dynamic-code-loading), [visibilidad de paquetes](https://developer.android.com/training/package-visibility) y [compatibilidad con páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes).
