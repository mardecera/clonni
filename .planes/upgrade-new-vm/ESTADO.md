# Registro de ejecución y traspaso entre sesiones

[Índice](README.md) · [Contratos](CONTRATOS.md) · [Validación](VALIDACION.md)

**Siguiente acción: F00.1.** Solo se ha redactado la planificación. Ningún experimento de esta VM se ha ejecutado. No hay motor, proveedor ni licencia seleccionados. La instalación local y las pruebas del proyecto anterior son referencias, no evidencia de G1 o G2.

## Registro único de fases

Estados: `PENDIENTE` (puede empezar), `ESPERA` (falta requisito), `EN CURSO`, `BLOQUEADA` (hay evidencia de impedimento), `PARCIAL` (falta validación) y `VALIDADA` (cumple el criterio de salida). No marcar una fase como validada por el mero hecho de compilar.

- [ ] F00 · PENDIENTE · sin requisito · [Referencia](00-contrato-y-referencia.md).
- [ ] F01 · ESPERA · requiere G0 · [Viabilidad](01-viabilidad-del-motor.md).
- [ ] F02 · ESPERA · requiere G1 · [Prototipo](02-prototipo-vertical.md).
- [ ] F03 · ESPERA · requiere G2 · [Dominio](03-dominio-y-coexistencia.md).
- [ ] F04 · ESPERA · requiere G3 · [Almacenamiento](04-fuentes-y-almacenamiento.md).
- [ ] F05 · ESPERA · requiere G4 para integración · [Ejecución](05-ejecucion-y-ciclo-de-vida.md).
- [ ] F06 · ESPERA · requiere G5 · [Aislamiento](06-aislamiento-y-permisos.md).
- [ ] F07 · ESPERA · requiere G6 para integración · [Interfaz](07-interfaz-y-flujos.md).
- [ ] F08 · ESPERA · requiere G7 · [Compatibilidad](08-compatibilidad.md).
- [ ] F09 · ESPERA · requiere G8 del conjunto a distribuir · [Entrega](09-entrega-y-operacion.md).

Al completar una tarea, actualizar la casilla en el plan de la fase. Al completar una fase, actualizar su línea aquí, adjuntar la referencia de evidencia, habilitar la siguiente y cambiar **Siguiente acción**. No alterar los criterios históricos para que coincidan con un resultado.

## Decisiones abiertas

- **D01 · Motor.** Resolver en F01: candidato, versión fijada, licencias, requisitos del anfitrión, compatibilidad gráfica, ABI y aislamiento. Debe existir una prueba ejecutable, no solo documentación comercial.
- **D02 · Coste y experiencia.** Resolver en F02: arranque aceptable comparado con la referencia, disco por app y por copia, tiempo de preparación, consumo y límite de instancias activas. Si los costes cambian sustancialmente el producto, consultar antes de continuar.
- **D03 · Ciclo de fuentes.** Resolver en F04: qué puede conservarse legalmente cuando se desinstala el original, versiones fijadas y política de eliminación. Por defecto no eliminar datos de copias ni actualizar automáticamente.
- **D04 · Capacidades.** Resolver en F06 por función: red, archivo elegido, calendario, notificaciones. Por defecto denegadas. La capacidad no se habilita por pertenecer a un paquete conocido.
- **D05 · Alcance de piloto.** Resolver en F08: lista exacta de apps, acciones, dispositivos y funciones probadas. La ausencia de prueba no equivale a compatibilidad.
- **D06 · Distribución.** Filtrar inviabilidades legales en F01 y confirmar en F09. Separar instalación local de desarrollo de publicación en una tienda. Una no prueba que la otra esté permitida.

## Cómo guardar resultados

Crear en el futuro `evidencias/Fxx/<fecha>-<caso>.md` dentro de esta carpeta solo para resúmenes revisados. Para compilaciones, informes voluminosos, imágenes y registros temporales usar `.clonador/vm-lab/` en la raíz, que ya está excluida por `.gitignore`. No almacenar APK de terceros, cuentas, identificadores de dispositivo, historiales, datos personales ni volcados completos. Un documento debe poder leerse sin acceder al teléfono original.

### Plantilla de evidencia por ejecución

```text
ID / fecha / responsable / versión del árbol o huella de la compilación:
Fase, tarea y prueba Vxx:
Hipótesis y condición objetiva de éxito:
Motor, versión, ABI, API, tipo de dispositivo y configuración:
Origen autorizado, versión y huella de la app de laboratorio:
Precondiciones, comandos reproducibles y pasos manuales:
Conteos antes/después: paquetes de prueba, usuarios, instancias, diálogos:
Observaciones: entrada, respuesta, persistencia, errores, recursos:
Resultado: PASA | FALLA | NO EJECUTADA | NO APLICA (justificar)
Qué se restauró y qué quedó instalado:
Límites, enlace al resumen o prueba automatizada, próxima tarea:
```

### Plantilla de decisión técnica

```text
Dxx · fecha · propuesta/aceptada/descartada/sustituida
Problema y requisitos R afectados:
Opciones realmente ensayadas y evidencia (incluidos fallos):
Elección, motivos, limitaciones y plazo de revisión:
Qué no se hará y por qué:
Coste de cambiar el motor / formato de datos / plan de reversión:
Pruebas que invalidarían la elección:
```

### Cierre de sesión

```text
Última tarea terminada y evidencia:
Trabajo parcial, archivos modificados y forma de reproducir:
Pruebas aprobadas / no realizadas / discrepancias:
Cambios en contratos o decisiones:
Estado del AVD y del móvil (sin números de serie):
Bloqueo específico, si lo hay; qué se necesita del usuario:
Primera tarea ejecutable de la próxima sesión:
```

## Reglas de bloqueo

- Si G1 falla, no empezar F02–F09 como si existiera un motor. Entregar el informe de candidatos, el mínimo que falta y las alternativas que cambian el alcance.
- Si un dispositivo no está disponible, marcar `PARCIAL`, precisar cuál y qué prueba falta. No sustituir arm64 por x86_64 ni un invitado de escritorio por ejecución en el teléfono.
- Si aparece acceso cruzado, pérdida de datos, apertura del original en vez del clon o una instalación inesperada, parar ese motor. Conservar datos, desactivar solo la ruta experimental y repetir desde la fase que introdujo el defecto.
- Un cambio de versión del motor, formato de disco, política de permisos o imagen requiere repetir las pruebas afectadas. Una actualización de Android o ROM invalida la afirmación de compatibilidad para esa combinación hasta volver a probarla.
