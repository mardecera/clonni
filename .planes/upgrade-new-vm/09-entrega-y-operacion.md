# F09 · Rendimiento, piloto, actualización y reversión

**Entrada:** G8 para las funciones que se quieren ofrecer. **Salida:** G9 por versión y dispositivo admitidos. **Responsables:** integración, QA y publicación. Publicar o distribuir requiere una solicitud expresa adicional.

## F09.1 · Medir antes de optimizar

- [ ] Compilar una variante equivalente a la de entrega, sin servidor de depuración, modo PC automático, datos de laboratorio ni trazas sensibles. Verificar comportamiento con optimización y reducción de código, recursos nativos empaquetados y carga opcional del motor.
- [ ] Separar primera preparación, nueva copia de origen preparado, inicio frío, reanudación, cambio A/B y tiempo de cierre. Usar reloj monotónico, medir hasta el primer toque efectivo, contar muestras fallidas y anotar versiones, carga y estado térmico.
- [ ] En cada configuración prioritaria hacer al menos 20 muestras válidas por recorrido para mediana y p95 descriptivos, junto con mínimo, máximo, número total e intentos fallidos. Si no hay suficientes datos, publicar las muestras, no una afirmación estadística.
- [ ] Medir CPU, PSS total de procesos relevantes, máximo de memoria, espacio compartido y marginal, tamaño distribuido, entrada/salida y signos de presión. Comparar con D02 y con el modo instalado bajo condiciones similares. Comparar con la app oficial solo cuando existan mediciones equivalentes.
- [ ] Verificar páginas de memoria de 4/16 KB y alineación de bibliotecas nativas donde corresponda. Probar una combinación real por ABI anunciada. Las simulaciones y el AVD no sustituyen el resultado del teléfono objetivo.

## F09.2 · Resistencia y optimizaciones acotadas

- [ ] Realizar 100 cambios de sesión entre A/B/C con pausas por condición, comprobaciones de datos periódicas, 10 rotaciones, 5 recuperaciones de proceso y al menos 2 reinicios del AVD. No automatizar reinicios ni ensayos térmicos prolongados en el teléfono personal.
- [ ] Crear y borrar repetidamente una instancia sintética. Comprobar si crecen sin límite discos provisionales, procesos, descriptores, conexiones o superficies. Descontar cachés documentadas; no dar por liberado espacio solo por desaparecer la tarjeta.
- [ ] Estresar el límite de espacio en laboratorio. Verificar que no se toca la base de otras instancias. Probar fallo al preparar la siguiente versión y recuperación tras un cierre inesperado.
- [ ] Optimizar únicamente cuellos demostrados. Posibilidades: aplazar carga nativa, leer iconos bajo demanda, reutilizar bases **inmutables**, limitar procesos y liberar superficies ocultas. No compartir memoria de sesión, permisos, identificadores ni datos para ganar velocidad.
- [ ] Fijar límites operativos con evidencia: mínimo de espacio, recomendación de memoria, número de sesiones activas y tiempos de espera por etapa. Documentar dispositivos fuera de presupuesto en vez de ocultar fallos.

## F09.3 · Actualización de la instalación del usuario

1. En AVD, instalar la versión anterior identificada en F00, crear una copia instalada y registrar únicamente su identidad y un dato sintético. Probar actualización con el mismo `applicationId`, firma compatible y `versionCode` adecuado. No desinstalar para resolver una incompatibilidad de firma.
2. Abrir la copia anterior desde el catálogo nuevo. Verificar que se mantienen las asociaciones de firma del clonador y los datos de la copia instalada. Crear VM sin reutilizar sus datos.
3. Actualizar una versión piloto con A/B/C existentes. Recorrer migraciones de esquema, formato de disco y proveedor. Interrumpir cada etapa y recuperar. Si se necesita espacio para un punto de retorno, comprobarlo antes de escribir.
4. Deshabilitar la creación y después el arranque VM. Confirmar que las instalaciones previas siguen accesibles y las VM se conservan en modo lectura. Rehabilitar solo con una versión compatible y repetir V03.
5. Solicitar prueba en el móvil cuando las anteriores pasen. Explicar cambios, permisos y coste. Conservar la Calculadora instalada antes de la prueba; no quitar el clonador existente ni limpiar su almacenamiento. Si la firma no coincide, detenerse y proponer un piloto con identidad separada.

## F09.4 · Revisión de distribución

- [ ] Confirmar D06: licencias de imagen, código Android, librerías, SDK y dependencias; avisos y obligaciones de redistribución. No empaquetar aplicaciones de terceros, servicios propietarios no licenciados, datos de pruebas ni activos de `app-legacy`.
- [ ] Revisar requisitos de la tienda o canal elegido en la fecha de entrega. Evaluar carga de código, visibilidad de paquetes, tratamiento del inventario, solicitudes de instalación y permisos sensibles. Si no se cumplen, no declarar publicable. Una variante únicamente VM debe excluir el instalador y sus permisos innecesarios.
- [ ] Verificar el APK final con herramientas Android, revisar permisos y componentes exportados, seguridad de almacenamiento, reglas de respaldo y ausencia de claves privadas del proyecto en el artefacto.
- [ ] Preparar guía en español: diferencias de Interna e Instalada, espacio, eliminación, permisos, datos compartidos, pérdida posible al desinstalar el clonador y limitaciones de compatibilidad. Añadir cómo recuperar un error sin borrar datos.

## F09.5 · Despliegue y parada segura

- [ ] Secuencia propuesta: laboratorio → piloto cerrado con utilidades verificadas → uso ampliado por combinación validada. Activación local y explícita; ninguna migración masiva. El modo instalado no se elimina en esta fase.
- [ ] Criterios de parada: cualquier cruce de estado, pérdida de datos confirmados, instalación no solicitada, bloqueo repetible del host, incompatibilidad de formato o solicitud de privilegios inesperada. Para problemas limitados a una app, deshabilitar solo esa combinación si el aislamiento sigue intacto.
- [ ] Preparar una corrección compatible con versión superior para revertir comportamiento, sin suponer que Android permita instalar una versión anterior. No abrir una base nueva con un lector antiguo. Recuperar copias solo desde puntos de retorno verificados.

## G9 · Definición de terminado

V00–V12 revisadas; R1–R8 con evidencia o limitaciones explícitas, sin excepciones a independencia, consentimiento o autonomía. Sin pérdidas de datos, bloqueos del host ni instalaciones por copia durante los ensayos aprobados. D01–D06 registradas. Entregar artefacto identificado, cambios, resultados reproducibles, alcance del piloto, limitaciones pendientes y reversión ensayada.

**G9 no equivale a paridad total.** Reportar por separado si funcionan utilidades del sistema, aplicaciones no adaptadas, mensajería, concurrencia, segundo plano y notificaciones. No presentar una función pendiente como resuelta por la existencia del nuevo motor.
