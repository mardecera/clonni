# F08 · Compatibilidad progresiva sin perder independencia

**Entrada:** G7. **Salida:** G8 para conjuntos concretos, no para «todas las apps». **Responsables:** compatibilidad y QA por dispositivo. Ejecutar los bloques en orden; una función opcional puede quedar fuera del piloto si se documenta.

## F08.1 · Inventario de soporte

- [ ] Crear fichas versionadas por app, versión, huella de origen, versión del motor/imagen, Android anfitrión, ABI, ROM, tamaño de página y capacidades activadas. No registrar identificadores de cuentas, seriales ni contenido real.
- [ ] Para cada ficha distinguir `NO PROBADA`, `RECHAZADA AL PREPARAR`, `CREADA`, `ABRE`, `INTERACTIVA`, `PERSISTENTE`, `LIMITADA` y `VALIDADA PARA <acción>`. Adjuntar evidencia por acción; una limitación puede coexistir con una operación aprobada.
- [ ] Clasificar la etapa del fallo: lectura, dependencias, motor, presentación, entrada, datos, permisos, integración externa o rechazo explícito de la propia app. No deducir que todo fallo proviene de la firma.
- [ ] Invalidar la ficha al cambiar versión relevante. No confundir reglas de la ruta instalada con compatibilidad de una versión VM ni con la posibilidad de distribuir sus componentes.

## F08.2 · Bloque A: aplicaciones controladas

1. **Contador sin adaptar:** V03 completo. Conservar la implementación original para evitar que una mejora solo funcione para un huésped diseñado a medida.
2. **Navegación:** una app de laboratorio con dos actividades, resultado de la segunda, tema propio, cadenas traducidas, estado guardado y enlace interno. Abrir la segunda en A, alternar a B, volver, girar y regresar. El resultado no puede aparecer en B.
3. **Persistencia:** usar nombres internos idénticos en A/B/C para preferencias, archivos, caché y SQLite. Cambiar el esquema de una versión de prueba; actualizar solo A. Diferenciar caché descartable y datos duraderos.
4. **Componentes:** prueba con servicio acotado, proveedor privado, recurso referenciado por URI y receptor interno. Comprobar que una acción del invitado no se entrega accidentalmente al proveedor de la instalación original.
5. **APK dividida y JNI:** producir muestras propias con base y splits de idioma, densidad y ABI; biblioteca nativa que devuelve un valor conocido. Verificar conjunto completo y rechazo explicable si falta una parte. Ejecutar x86_64 y arm64 según disponibilidad, incluyendo entornos de páginas de 16 KB si hay código nativo. No asumir traducción de ABI.
6. **Red/WebView opcionales:** contenido de laboratorio sin cuentas ni secretos. A y B deben conservar preferencias web distintas; comprobar comportamiento sin conexión. Si no hay aislamiento, retirar la función y limitar las apps que dependan de ella.

## F08.3 · Bloque B: aplicaciones reales y del sistema

- [ ] **Calculadora independiente autorizada:** original y tres instancias. Probar `2 + 3 = 5`, otra operación en B, cambio de teclado si existe y vuelta al clonador. Verificar historial solo con datos de laboratorio y si la app realmente lo guarda.
- [ ] **Calculadora de Xiaomi:** evaluar en el móvil tras el AVD. Buscar `com.miui.calculator` por paquete, no solo por categoría. Comparar explícitamente original, copia instalada anterior e interna. No limpiar historial del propietario. Si la lectura automatizada no corresponde a la imagen, pedir comprobación manual antes de clasificar el resultado.
- [ ] **Reloj en el AVD:** usar la prueba de Madrid como referencia de [system_e2e](../../tests/system_e2e.py), con verificación adaptada al invitado. Añadir una ciudad solo en A, abrir B y C, reiniciar y comparar. No programar alarmas en el teléfono del usuario. Probar alarmas solo en laboratorio y calificarlas aparte.
- [ ] **Calendario:** primero sin permisos y sin cuenta. Comprobar denegación sin bucles. Si existe calendario privado del invitado, crear un evento sintético y comprobar separación. Si se habilita calendario del dispositivo, marcarlo como recurso compartido explícito y probar solo con un calendario desechable. Una pantalla de inicio de sesión no demuestra sincronización.
- [ ] **Otras apps preinstaladas:** admitir caso por caso. Algunas dependen de recursos, firmas, servicios, hardware o permisos exclusivos de la ROM. Si no están disponibles en el invitado, no intentar replicar sus privilegios y no clasificarlas como compatibles.

## F08.4 · Bloque C: aplicaciones complejas y mensajería

- [ ] Empezar por una app de mensajería de prueba con servidor y datos sintéticos autorizados. Evaluar arranque, navegación, teclado, enlaces, subida de archivo elegido, notificación, reinicio y desconexión. Cada función es una prueba separada.
- [ ] Para WhatsApp u otro servicio real, revisar antes sus condiciones y las del motor. Únicamente con permiso específico del usuario y una cuenta de prueba adecuada. No iniciar sesión con cuentas personales, leer mensajes, recuperar credenciales, copiar sesiones ni registrar números o códigos. Si hay una confirmación personal, el usuario la realiza.
- [ ] Distinguir arranque, registro admitido, envío/recepción de prueba, notificaciones en reposo y persistencia. Si la aplicación rechaza el entorno o exige un servicio certificado no disponible, registrar el límite. No eludir verificaciones de integridad ni atribuir soporte por haber llegado a la bienvenida.
- [ ] Si no hay cuenta de prueba o autorización, marcar esa parte `NO PROBADA`; no bloquear por ello un piloto limitado a utilidades ya verificadas ni anunciar paridad completa.

## F08.5 · Bloque D: concurrencia y segundo plano

- [ ] Comparar una ranura reutilizable con dos sesiones activas A+B, solo si D01 garantiza separación y D02 permite el coste. No hacer depender la cantidad de copias persistentes del número de ranuras.
- [ ] Probar notificación dirigida exactamente a B mientras se ve A, y una notificación antigua tras eliminar B. Verificar que no se abre C aunque reutilice el ordinal. Probar revocación del permiso de notificaciones.
- [ ] Evaluar reposo, ahorro de batería y retorno desde recientes en laboratorio. Cumplir límites Android sobre trabajo en segundo plano y servicios en primer plano. No exigir desactivar la gestión de batería del teléfono. Si no se reciben avisos al cerrar, explicitarlo en la ficha.
- [ ] Medir memoria, latencia, cierres y estado retenido. Ante presión retirar concurrencia antes que comprometer aislamiento. Mantener una sola activa si esa es la única modalidad demostrada.

## G8 · Criterio de salida

Ejecutar V08–V11. Como mínimo para un piloto: Contador, una aplicación independiente sin adaptar y una utilidad real validada físicamente, con original + tres copias independientes para los casos de referencia. Registrar por separado el estado de Calculadora Xiaomi, Reloj, Calendario, mensajería, simultaneidad y notificaciones. Definir D05 con versiones y límites exactos.

**Reversión:** limitar la función o combinación que falla sin modificar las demás instancias. Si falla la separación de datos, bloquear el motor y regresar a F06. Siguiente: [F09](09-entrega-y-operacion.md).
