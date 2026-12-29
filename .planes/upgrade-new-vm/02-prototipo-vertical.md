# F02 · Probar tres copias reales antes de integrar

**Entrada:** G1 con candidato y prueba de arranque. **Salida:** G2 y D02. **Ámbito:** solo laboratorio. No empezar por rediseñar el catálogo ni implementar una base de producción.

## F02.1 · Mínimo que hay que construir

- [ ] Preparar una pantalla de laboratorio con selector de los dos orígenes de F01, botones Crear, Abrir, Detener, Eliminar y lista de estados por ID. Permitir **una** sesión activa para acotar memoria. No precargar valores de la prueba ni reproducir la interfaz del invitado.
- [ ] Persistir temporalmente `sourceId`, `instanceId`, etiqueta, referencia privada al estado y revisión del motor. Separar plantilla inmutable, estado escribible por instancia y sesión efímera. Si el motor no ofrece esta distinción, reevaluar D01.
- [ ] Registrar el inicio y el final de cada operación. Capturar «motor preparado», «primera imagen», «primer toque con respuesta» y «estado persistido». Verificar el toque con un cambio propio del invitado; una imagen estática no cuenta.
- [ ] Garantizar que Crear no inicia automáticamente otra sesión, que Abrir dos veces reutiliza la misma y que cambiar A → B espera el cierre seguro de A. Una copia inactiva no necesita un proceso reservado.
- [ ] Para una VM completa, usar discos de estado independientes y conservar inmutable el sistema común; para un entorno integrado, exigir identificadores de almacenamiento realmente separados. En ambos casos medir cuánto crece el almacenamiento tras cada acción.

## F02.2 · Secuencia obligatoria en el AVD

1. Registrar el estado inicial V01 después de instalar el laboratorio y los controles. Desconectar cualquier motor PC. No usar ADB para crear instancias dentro del producto.
2. Ejecutar el vector de F00: original 9, A 1, B 3, C 7. Hacer diez cambios consecutivos `A → B → C → A`, alternando Atrás, Inicio y reentrada. Incluir doble toque sobre una sola tarjeta.
3. Dejar B en primer plano, terminar el proceso de prueba de forma controlada y recuperar. Repetir tras reiniciar el AVD. Verificar A y C antes de volver a B. No inferir persistencia de un contador basado en memoria.
4. Eliminar B con confirmación. Comprobar que su referencia ya no permite abrirla. Crear D, comprobar 0; A/C/original deben conservar 1/7/9. Revisar el incremento de disco y los recursos liberados.
5. Repetir el ciclo con el segundo APK de F01 y una acción distinta de «Incrementar». Si no dispone de un dato persistente, registrar el límite y añadir un segundo control persistente sin integración con la VM.
6. Repetir V01. Comprobar usuarios, paquetes, firma y datos observables del original, y conteos de modales internos y externos. Desactivar la red del entorno de laboratorio si la app de prueba es local y demostrar que la VM sigue funcionando.

## F02.3 · Pruebas que deben hacer fallar una implementación incorrecta

- [ ] Simular referencias de sesión caducadas con un doble del adaptador. Una respuesta de A nunca puede actualizar B.
- [ ] Abrir dos instancias con el mismo nombre visible. El cambio de nombre no puede cambiar el disco ni la sesión elegida.
- [ ] Interrumpir la creación antes de publicar la referencia persistente. Tras recuperar, se completa o se limpia el provisional. No aparece una tarjeta válida sin estado propio.
- [ ] Probar un recurso exclusivo de A con datos ficticios, comprobar ausencia en B y C y controlar que el motor no recibe acceso a todo el directorio del anfitrión. Ante cualquier lectura cruzada, detener la evaluación.
- [ ] Mostrar que una implementación falsa que solo abre la original no pasa V03. Para ello basta comprobar que la original conserva el 9 y que los valores diferentes persisten tras reiniciar, más la identidad de la ejecución.

## F02.4 · Móvil y presupuesto de experiencia

Una vez probada la ruta en el AVD o acreditado un límite específico, pedir el Xiaomi con una compilación de laboratorio distinguible. Informar de tamaño y espacio previsto. No tocar clonni instalado. Probar únicamente datos sintéticos. Confirmar que el usuario puede ejecutar una vuelta sin cable ni servidor y devolver el teléfono a su configuración previa.

- [ ] Medir preparación inicial, creación adicional y arranque como tiempos **distintos**. Separar arranque frío de reanudación. Hacer al menos 5 muestras de cada uno en la prueba de viabilidad; reportar valores individuales, mediana y peor caso, no un p95 fiable con tan pocas muestras.
- [ ] Objetivos provisionales para una utilidad ligera ya preparada en el móvil: crear otra copia en ≤2 s, abrir en frío hasta interacción en ≤5 s y reanudar en ≤2 s de mediana. No son resultados actuales ni requisitos fijados por el usuario. Comparar con los datos reales de referencia si existen.
- [ ] Medir tamaño de descarga/imagen, espacio adicional de A/B/C, pico de memoria del conjunto, actividad con pantalla en reposo, cierres por presión y avisos térmicos. Registrar si cambiar de instancia exige otro arranque completo.
- [ ] Si las mediciones muestran decenas de segundos por apertura, grandes descargas o inestabilidad, no esconderlo con una animación. Registrar D02 con el coste por alternativa y pedir una decisión antes de transformar la experiencia solicitada.

## G2 · Criterio de salida

Pruebas V01–V05 con resultados explícitos; tres copias del mismo paquete independientes, no solo abiertas una vez; segunda aplicación real; ningún paquete o usuario adicional por copia; comprobación física arm64 y una vuelta autónoma. Una limitación del AVD se puede documentar con una prueba alternativa del mismo comportamiento en dispositivo compatible, nunca con un doble como única evidencia.

Si falta el móvil, dejar `PARCIAL`. Si hay datos compartidos o dependencia de permisos no disponibles, volver a F01. Si el motor solo funciona para su propia demo, no continuar a [F03](03-dominio-y-coexistencia.md). Mantener los ensayos reproducibles separados del producto.

**Reversión:** detener el laboratorio; eliminar exclusivamente material sintético autorizado. La instalación normal y sus copias no intervienen en el experimento.
