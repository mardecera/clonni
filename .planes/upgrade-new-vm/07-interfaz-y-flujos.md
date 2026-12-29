# F07 · Integrar la VM sin multiplicar diálogos

**Entrada:** G6. Con G3 solo se permiten maquetas aisladas. **Salida:** G7. **Responsables:** Compose y pruebas de interacción. Mantener el diseño actual; el usuario no debe comprender la arquitectura para abrir una copia.

## F07.1 · Fuente de verdad de la pantalla

- [ ] Extraer un modelo de pantalla local separado del `CatalogViewModel` de PC. Observar inventario instalado, fuentes VM, instancias, disponibilidad, operaciones y decisiones del usuario. Persistir solo IDs y parámetros de navegación en estado guardado.
- [ ] Mantener lanzadores del sistema en la capa de UI. Consumir efectos de una sola vez identificados por solicitud. Volver de Ajustes, rotar o recuperar la actividad no puede crear otra copia ni lanzar dos instaladores.
- [ ] Adaptar [Catalog.kt](../../app/src/main/java/dev/clonni/app/local/Catalog.kt), [Brand.kt](../../app/src/main/java/dev/clonni/app/local/Brand.kt) y [LocalScreen.kt](../../app/src/main/java/dev/clonni/app/local/LocalScreen.kt). Conservar estilos, área táctil de la fila completa, tema, iconos reales, texto alternativo y botón Original.
- [ ] Usar claves estables de destino y no el título. Una app con una copia externa y tres VM suma cuatro, sin incluir la original. Mostrar distintivo discreto «Instalada» o «Interna» cuando convivan. Si una fuente dejó de estar disponible, mantener la fila y explicar el estado.

## F07.2 · Recorridos que se deben implementar

### Primera copia interna

1. `Nueva copia` abre el selector conocido. Buscar por nombre y paquete, filtrar por procedencia y mostrar soporte VM y límites sin cargar todo el motor en cada fila.
2. Si el origen está validado para VM, elegirlo inicia la preparación. Mostrar en la misma pantalla los costes y condiciones relevantes antes de una descarga o reserva grande. Pedir confirmación solo si existe una decisión material. Si requiere aceptar algo una vez, no repetirlo para B y C sin cambios de condiciones.
3. Progreso por etapas reales: «Preparando Calculadora», «Creando copia», «Lista». Cancelar debe dejar el catálogo coherente. Al terminar, volver a Mis copias, desplazar hasta la nueva fila y ofrecer «Abrir» una sola vez.
4. Abrir muestra la sesión correspondiente. Atrás vuelve al catálogo conservando búsqueda y posición cuando se llegó desde una búsqueda. No mostrar «Instalada» para una copia interna.

### Siguientes copias y mantenimiento

- `Duplicar` en una app preparada y compatible genera una nueva instancia **limpia** con una pulsación. El texto de ayuda aclara que no se duplican los datos. Deshabilitar repeticiones solo mientras se procesa la misma intención.
- Tocar la fila abre; no añadir una confirmación para abrir. El menú de cada VM ofrece renombrar, detener si aplica, revisar permisos, ver almacenamiento y eliminar. Confirmar el borrado mostrando nombre exacto y alcance. No ofrecer una acción que el motor no implemente.
- Si existe una sesión activa, explicar el cambio solo si se perdería trabajo no persistido o hay un bloqueo. Mostrar el nombre de la instancia en la vista de sesión sin cubrir controles de la app invitada.
- Opcional después de G7: accesos directos fijados mediante la API de Android, solo por solicitud. Resolver siempre el ID y comprobar si sigue vigente. Un acceso obsoleto no debe abrir una copia distinta.

### Modo instalado y apps no compatibles

- Conservar `Abrir` para la Calculadora instalada actual y las demás copias reconocidas. La VM no puede importar sus datos privados. No prometer convertir una instalación externa en una instancia con su sesión.
- Si la VM no es compatible y el modo instalado sí, ofrecer **«Crear como app instalada»** como alternativa explícita, con explicación breve del instalador. Nunca cambiar de método después de un error sin decisión del usuario. Mantener la confirmación y los permisos de sistema propios de esa ruta.
- Si no hay ruta, mostrar un motivo comprobado, por ejemplo «Requiere componentes de la ROM del teléfono». Si falta evaluación, usar «Sin verificar» y no presentarlo como incompatibilidad definitiva.
- Si la función VM está apagada por seguridad, conservar el catálogo de internas en modo lectura, con explicación y sin ofrecer una copia externa como si fuera la misma.

## F07.3 · Calidad, accesibilidad y regresiones

- [ ] Probar cero copias, una, decenas, nombres largos, dos motores con el mismo ordinal, icono ausente y original retirada. Verificar numeración 1, 2, 10 y ausencia de saltos al filtrar. Para listas largas no componer todas las filas de una app simultáneamente.
- [ ] Probar 320, 376 y 411 dp, fuente 100 % y 150 %, modo oscuro, teclado abierto y rotación. Objetivos táctiles de al menos 48 dp, contraste suficiente, estado no comunicado solo por color y orden de lectura útil.
- [ ] Mantener el `TextFieldState` del buscador. Repetir escritura rápida de «Clock» y «Calculadora», cierre del teclado y borrado. Usar selectores de semántica estables para distinguir original, instalada e interna sin romper [pruebas existentes](../../tests/catalog_e2e.py).
- [ ] Probar error de espacio, fallo de inicio, motor ausente, consentimiento cancelado, vuelta de Ajustes y rotación al 50 % de preparación. Si una app tarda, mostrar la fase real y una salida segura, no progreso ficticio.

## G7 · Criterio de salida

V06, V07 y V10. Una persona puede crear B y C y abrir A sin diálogos de instalación ni repetir permisos sin motivo. La app instalada previa sigue accesible. Crear una VM no requiere recorrer el flujo de instalación anterior. Comparar recuentos con F00, incluyendo avisos dentro del invitado.

**Reversión:** desactivar creación VM y volver a la presentación estable. No perder las filas internas ni los datos. Siguiente: [F08](08-compatibilidad.md).
