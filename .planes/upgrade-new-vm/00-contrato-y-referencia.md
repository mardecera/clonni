# F00 · Delimitar lo que se quiere reproducir

**Entrada:** ninguna. **Salida:** G0, línea base reproducible. **Responsable:** integración y pruebas. **No modificar en esta fase:** motor, permisos, identificador del producto o datos del usuario.

## F00.1 · Inventario verificable

- [ ] Revisar [configuración de módulos](../../settings.gradle.kts), [Gradle de la app](../../app/build.gradle.kts) y [manifiesto](../../app/src/main/AndroidManifest.xml). Anotar versiones realmente presentes. Punto de partida: `:app` y `:fixture`, Java 17, minSdk 26, compile/target 36. No subir el mínimo global para probar una VM.
- [ ] Verificar el modo seleccionado en [MainActivity](../../app/src/main/java/dev/clonni/app/MainActivity.kt). Una sesión PC de depuración puede cambiar la pantalla inicial. Un ensayo VM con servidor de Windows activo no acredita R5.
- [ ] Seguir el flujo [LocalScreen](../../app/src/main/java/dev/clonni/app/local/LocalScreen.kt) → [LocalPackages](../../app/src/main/java/dev/clonni/app/local/LocalPackages.kt) → [CopyManifest](../../app/src/main/java/dev/clonni/app/local/CopyManifest.kt) → instalador simple o [SplitInstaller](../../app/src/main/java/dev/clonni/app/local/SplitInstaller.kt). Identificar quién muestra cada modal y qué autorización concede.
- [ ] Registrar qué se puede reutilizar de [Catalog](../../app/src/main/java/dev/clonni/app/local/Catalog.kt) y [Brand](../../app/src/main/java/dev/clonni/app/local/Brand.kt). La agrupación actual depende de `LocalCopy.source` y el número se extrae del texto. No usar esos textos como identidad VM.
- [ ] Revisar [motor PC](../../host/engine.py) solo como referencia de registro, operaciones serializadas y recuperación. No portar sus dependencias de ADB, sistema de archivos de Windows ni servidor al teléfono.
- [ ] Registrar las limitaciones existentes de [CopySpec](../../app/src/main/java/dev/clonni/app/local/CopySpec.kt). Sus reglas evalúan la **reconstrucción** de APK. No trasladar automáticamente ese veredicto al motor VM.

## F00.2 · Especificación de referencia

Leer [motor histórico](../../app-legacy/docs/arquitectura/motor-clonacion.md), [flujos](../../app-legacy/docs/arquitectura/ui-y-flujos.md) y [pruebas previas](../../app-legacy/docs/plan/04-pruebas.md). Separar hechos y supuestos:

- La versión oficial 5.9.2 de Play abrió la Calculadora en el Xiaomi, mostró `2 + 3 = 5` y se observó una actividad intermediaria `ActivityProxy$P00`. La recompilación local no demostró el mismo comportamiento. No atribuir la diferencia a una causa que no se aisló.
- Hay componentes intermediarios y procesos por índice. Eso no prueba que exista un hipervisor, que los procesos tengan UID distintos, que todo se ejecute simultáneamente ni cómo se garantiza el aislamiento. Una ranura de proceso no es una instancia persistente.
- La versión actual permite paquetes independientes. La prueba física confirmó apertura de la Calculadora, no una VM. En ese Xiaomi Android la clasificó como aplicación de usuario; no depender del filtro «Del sistema» para encontrarla.
- El proyecto histórico es referencia funcional de solo lectura. No importar sus binarios, claves, código privado o mecanismos de distribución. Para comparar, usar evidencia disponible o la versión legítima con autorización; no desinstalar nada en el móvil para repetir una medición.

- [ ] Escribir las historias observables: crear desde selector, duplicar desde tarjeta, abrir, alternar, volver, reiniciar, borrar una instancia, actualizar la original y cancelar una operación.
- [ ] Clasificar cada resultado como observado, requisito solicitado o hipótesis técnica. Marcar pendientes de medir el tiempo hasta el primer toque efectivo y cuántos avisos corresponden al primer uso frente a copias sucesivas.

## F00.3 · Preparar controles

- [ ] Ejecutar V00 y registrar cualquier fallo previo sin arreglarlo dentro de la planificación de VM. Comprobar que `:fixture` sigue usando `getSharedPreferences("counter", MODE_PRIVATE)` y `commit()` en [MainActivity.java](../../fixture/src/main/java/dev/clonni/fixture/MainActivity.java).
- [ ] Preparar un AVD distinto de los ensayos históricos, p. ej. `cl_` seguido de 32 caracteres hexadecimales dentro de `.clonador/vm-lab/`, compatible con las validaciones de [AndroidSdk](../../host/sdk.py). Confirmar nombre **y** directorio antes de cada acción. No reutilizar `cl_control` para ensayos destructivos.
- [ ] Crear un inventario inicial del laboratorio: SDK, ABI, tamaño de página, RAM, disco, usuarios, paquetes de prueba y permisos de prueba. No listar apps personales del móvil. Establecer idioma y densidad conocidos, guardar valores previos y restaurarlos.
- [ ] Ejecutar una vuelta de referencia con el motor instalado en laboratorio. Contar avisos de explicación propia, ajustes de fuente, instalador, verificación del fabricante y permisos de la copia por separado. Medir original y tres copias. Guardar los valores de control, no los datos privados.
- [ ] Definir qué hace una prueba cuando una app no es observable por UIAutomator. Usar un efecto observable dentro de la propia app de prueba o verificación manual con datos sintéticos. «No pude leer el texto» no es «la app falló».

## F00.4 · Prueba de aceptación escrita antes del prototipo

1. Original en 9; crear A, B y C; las tres comienzan en 0.
2. Dejar A en 1, B en 3 y C en 7. Cambiar entre ellas sin procesos persistentes obligatorios. Confirmar 9/1/3/7.
3. Matar únicamente el host de laboratorio, arrancar, comprobar los cuatro valores. Reiniciar el AVD y repetir.
4. Borrar B, crear D a partir de la **fuente limpia**, no de A. Esperar 9/1/7/0 en original/A/C/D. Demostrar que B no reaparece.
5. Verificar cero instalaciones por copia en el anfitrión y cero usuarios adicionales. Registrar qué autorizaciones únicas de preparación serían necesarias.
6. Repetir con una segunda APK autorizada, ajena al motor y sin llamadas específicas a la VM. Identificar al menos una acción verificable y una señal persistente.

## G0 · Criterio de salida

Guardar resumen en `evidencias/F00/` con inventario, versiones, controles, caso negativo y protocolo de medición. Aceptar referencias históricas claramente fechadas donde no sea seguro repetir en el teléfono. Si no se puede distinguir una copia real de una apertura del original, corregir el instrumento antes de [F01](01-viabilidad-del-motor.md).

**Reversión:** detener únicamente el AVD creado para esta fase; conservar su estado y restaurar la configuración temporal. No ejecutar limpiezas de usuario.
