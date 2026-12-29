# clonni

clonni tiene dos modos: **local**, para crear varias instalaciones independientes en el mismo Android, y **PC**, para ejecutar APK en emuladores separados de Windows.

## Varias copias en el mismo Android

1. Compilar con `.\gradlew.bat :app:assembleDebug :fixture:assembleDebug`. Instalar `app/build/outputs/apk/debug/app-debug.apk` en el dispositivo. Para reproducir la prueba instalar también `fixture/build/outputs/apk/debug/fixture-debug.apk` (Contador).
2. Abrir clonni. Sin una sesión de PC se inicia el modo local. Buscar la app, tocar **Duplicar** y revisar la confirmación. La primera vez Android solicitará autorización para instalar desde esta fuente. Android puede exigir verificaciones adicionales o rechazar la instalación.
3. Confirmar la instalación de **Copia 1** en el diálogo de Android. Repetir **Duplicar** en el original para crear más copias. Cada una tiene su botón **Abrir** y también aparece en el lanzador. Se pueden desinstalar individualmente en los ajustes de Android.

Las copias usan el icono del original y mantienen el nombre numerado. Algunos lanzadores reservan funciones dinámicas (hora o fecha en vivo) para el paquete original. El instalador muestra un nombre interno ASCII, por ejemplo `Copia 1 - Pluto TV`, para que sea compatible con cabeceras HTTP; el lanzador muestra `Copia 1 · Pluto TV`.

**Para migrar una copia anterior:** en **Mis copias → Actualizar copia**, revisa las limitaciones y los permisos, luego confirma en Android. La actualización conserva el paquete, código, recursos y datos de la copia instalada. Requiere poder verificar la firma local y reproducir el manifiesto anterior con la original instalada. Si la comprobación falla, la copia no se modifica. No se reinstalan copias automáticamente.

**Para añadir una solicitud opcional:** usa **Revisar permisos** en una copia del motor actual. Solo aparece si quedan grupos compatibles sin declarar. Para denegar o revocar un permiso ya declarado utiliza los ajustes de Android.

El modo local no usa un perfil de trabajo, un servidor, root ni una VM. Construye un paquete nuevo por copia con identificador aleatorio, etiqueta numerada y firma local de Android Keystore. No cambia el paquete original. No lee cuentas ni datos privados. Android asigna un UID y almacenamiento propios a cada instalación. La app solo lista como copias los paquetes instalados que reconoce por firma y metadatos. Si se borra el almacenamiento del clonador o se desinstala, se puede perder esa asociación. Las copias no se actualizan al actualizar la original.

### Compatibilidad local

Usar únicamente apps de confianza que se tenga autorización para duplicar. El [motor local v2](.planes/upgrade-clone-engine/README.md) lee el manifiesto binario del original y transforma sus declaraciones compatibles. Conserva clases, actividades, alias, bibliotecas compartidas, metadatos, propiedades, consultas de paquetes, tipos de servicio, filtros privados, receptores y proveedores. Los permisos que define la propia app se reescriben al paquete de la copia. Solo exporta el lanzador. Antes de instalar valida el manifiesto generado y comprueba cómo lo interpreta Android. Admite bibliotecas nativas para una arquitectura del dispositivo y APK de configuración `config.*` sin DEX adicional. La base y sus configuraciones se instalan juntas. Límite conjunto de 256 MiB sin comprimir.

La confirmación indica qué permisos normales conservará la copia y qué limitaciones se detectaron. Los permisos normales se toman de las declaraciones y de su nivel de protección, no del nombre de la app. Los grupos opcionales (calendario, ubicación, teléfono, cámara, micrófono, notificaciones, contactos, archivos y otros permisos peligrosos) solo se ofrecen si la original los declara. En copias nuevas comienzan desmarcados. No se transfieren permisos concedidos, privilegios, UID compartidos ni cuentas. Algunas calculadoras, relojes y calendarios preinstalados se ofrecen como utilidades experimentales. El resto de las apps de sistema sigue excluido.

**Calendario:** la opción de solicitar acceso está desactivada por defecto. En los calendarios de sistema compatibles permite declarar la lectura de ajustes de sincronización y solicitar a Android acceso a eventos, únicamente si la original lo declara. Si se concede, los eventos del calendario de Android son compartidos: modificarlos desde una copia puede afectar al original. Sin este acceso algunas apps no pasan de la pantalla de permisos.

**Speedtest:** su asistente puede requerir que la copia pueda solicitar ubicación durante el uso y estado del teléfono. Marca ambos grupos al crearla o desde **Revisar permisos**. La decisión de conceder el acceso se toma en Android. El estado del Wi‑Fi, el tipo de servicio `dataSync` y la biblioteca opcional `org.apache.http.legacy` se conservan por sus declaraciones, no por el nombre de la aplicación.

No es una VM como la del legacy. No se reproducen todos los filtros de intents, integraciones de sistema, permisos especiales ni módulos de funciones adicionales. Una app que dependa de su firma, nombre de paquete, autoridades fijas o servicios externos puede instalarse y fallar al abrirse. No se ha validado WhatsApp.

## Modo PC

Cada copia arranca en una ventana de Android Emulator en Windows con su propio disco persistente. Este modo utiliza la APK registrada sin reconstruirla. El controlador no transmite las pantallas. En una sesión de PC se puede cambiar al modo local con **Local**.

### Requisitos de desarrollo

- Windows con virtualización y aceleración del emulador habilitadas, Java 17, Python 3.11 o posterior (sin dependencias adicionales).
- Android SDK en `%LOCALAPPDATA%\Android\Sdk` o `ANDROID_HOME`. Instalar `platform-tools`, `emulator`, `cmdline-tools;latest`, `platforms;android-36`, Build Tools 36 y `system-images;android-36;google_apis_playstore;x86_64`. La prueba local utiliza `system-images;android-36;google_apis;x86_64`.
- Espacio para un AVD de control y un disco por copia. Cada emulador activo se configura con 2 GB de RAM de invitado, más la memoria del proceso de Windows. Si hay poca memoria, detener una copia antes de abrir la siguiente.

### Compilar y usar en PC

Desde la raíz en PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug :fixture:assembleDebug
python -m host --apk .\fixture\build\outputs\apk\debug\fixture-debug.apk
```

En Git Bash, usar `bash ./gradlew` en lugar de `.\gradlew.bat`. La primera compilación puede descargar Gradle y dependencias.

1. Mantener abierta la consola de Python. Inicia el servicio local y un emulador de control, instala `app/build/outputs/apk/debug/app-debug.apk` y conecta la sesión de pruebas. El primer arranque puede tardar varios minutos.
2. Seleccionar la APK del catálogo, escribir un nombre (por ejemplo, `A`) y pulsar **Crear**. Repetir para `B` y `C`. Crear registra la copia; **Abrir** crea el dispositivo virtual bajo demanda, instala la APK y comprueba que llegue a primer plano.
3. Usar la aplicación dentro de su ventana en Windows. **Detener** apaga solo ese invitado. Al volver a abrirlo se conserva el almacenamiento. Cerrar el controlador y parar el servicio con `Ctrl+C` al terminar. Detener los invitados antes de salir si se quiere liberar memoria; cerrar el servicio no elimina sus discos.

Para registrar otras APK, cerrar el servicio y arrancarlo de nuevo con `python -m host --apk "C:\ruta\demo.apk"`. Se admite repetir `--apk`. El catálogo persiste: `python -m host` lo vuelve a cargar. Cada versión de archivo se identifica por SHA-256. Usar APK autónomas de confianza, compatibles con el invitado; no se admite importar paquetes divididos, sesiones ni datos privados de otra instalación. No se garantiza compatibilidad con apps que requieren hardware real.

## Pruebas

```powershell
python -m unittest discover -s tests
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
python -m tests.local_e2e
python -m tests.engine_v2_e2e
python -m tests.catalog_e2e
python -m tests.system_e2e
python -m tests.e2e
```

Compilar antes ambas APK. `tests.local_e2e` usa el AVD dedicado de `.clonador/local-e2e` con el sistema en inglés y un único usuario Android. Instala el original y el clonador como preparación. Las copias se generan desde la interfaz del clonador y se instalan mediante el diálogo de Android. Comprueba cuatro UID, el valor inicial de las nuevas copias y el estado de cada una después de un reinicio sin snapshots. Al repetir la prueba se reutilizan las copias existentes.

`tests.engine_v2_e2e` utiliza `.clonador/engine-v2` para verificar inicio en frío, aislamiento, biblioteca HTTP, servicio protegido y cámara excluida. En un laboratorio nuevo se puede añadir `--previous RUTA_APK_V1` para generar y migrar primero una copia con datos. Contador declara cámara solo para probar la política y nunca la solicita ni la usa.

`tests.system_e2e` emplea el laboratorio de `tests.local_e2e` con Reloj de Google preinstalado, en inglés y sin Madrid en la lista inicial. Abre el original y dos copias, comprueba sus UID y verifica que añadir Madrid a la primera copia no afecta a las demás tras cerrar y reabrir. Ejecutar las pruebas del AVD por separado.

Para `tests.e2e`, liberar el puerto local 8765 cerrando `python -m host`. El ensayo crea copias desde la interfaz y utiliza un contador de prueba. Abre A, B y C por turnos, guarda valores diferentes, apaga cada invitado y lo vuelve a iniciar. Cambia A en la segunda vuelta y verifica que B y C no cambian. La consola muestra el UUID, el serial del emulador y los valores observados; los seriales pueden reutilizarse tras apagar una instancia.

### Motor v2 en Android 16 (28 de diciembre de 2026)

En el AVD aislado de `engine-v2` se actualizó una copia de Contador creada con el motor anterior. Mantuvo el UID 10218 y el valor 2. La siguiente copia arrancó en 0 y pasó a 1 sin alterar la primera ni el original. Android reconoció `org.apache.http.legacy`, el estado del Wi‑Fi y el servicio privado protegido. La cámara quedó fuera del manifiesto por defecto.

Reloj de Google 7.5 y sus dos copias usaron tres UID distintos. Se añadió Madrid solo a la primera; después de cerrar y reabrir los tres procesos, la ciudad seguía únicamente en esa copia.

### Pruebas anteriores al motor v2 (Android 16)

En el Xiaomi, la copia de Pluto TV 17.6.0 se cerraba al incluir el punto medio en `User-Agent` (OkHttp: `Unexpected char 0xb7`). Tras actualizar la copia con el mismo paquete y UID, llegó al menú principal en dos arranques y permitió entrar y salir de Buscar. No se evaluaron el inicio de sesión ni la reproducción.

En Speedtest 7.1.6, **Continuar** volvió a mostrar el diálogo de Android tras reparar las declaraciones de permisos. La copia llegó a `MainViewActivity` con ubicación autorizada y teléfono denegado. Tras la última actualización, Android cargó la biblioteca HTTP y registró el inicio y la parada de `SpeedtestForegroundService` sin nuevos cierres. No se verificaron las cifras de la medición ni el caso de denegar ambos permisos.

En un solo AVD `google_apis` x86_64 y el usuario 0, el original de Contador y las tres copias se abrieron desde el catálogo con UID 10216, 10218, 10219 y 10220. Cada copia nueva empezó en cero. Tras el reinicio se incrementó únicamente la copia 1 de 4 a 5. El original siguió en 2, la copia 2 en 3 y la copia 3 en 4. La prueba integral tardó 2 min 50 s y reutilizó la primera copia, creada en la prueba inicial.

En la imagen con Play Store se probó la cancelación: Play Protect solicitó enviar la copia para analizarla, se canceló sin enviarla y el catálogo no registró una instalación inexistente. La instalación completa en esa imagen no está validada.

En la imagen `google_apis`, Gastos Plus abrió su segunda actividad y Gastos Red conservó el permiso `INTERNET`. La copia de Gastos JNI instaló la base y la configuración x86_64, cargó la biblioteca nativa (resultado 42), inició el servicio y consultó su propio proveedor (`text/plain`).

Reloj de Google 7.5 y sus dos copias tuvieron los UID 10170, 10233 y 10234. Solo la primera copia conservó Madrid al reabrir las tres instalaciones. Las dos copias de Google Calendar 2025.08.1 abrieron con UID independientes. La primera, sin acceso, quedó en la solicitud de permisos; la segunda llegó al inicio de sesión de Google tras autorizar el calendario en el emulador sin cuentas. No se inició sesión ni se verificó la sincronización. La imagen no incluye Calculadora.

### Resultado en Windows (28 de diciembre de 2026)

Con Android 16 x86_64 y WHPX, la prueba completa terminó en 10 min 36 s. El controlador (`emulator-5554`) creó A, B y C desde Compose. Cada invitado abrió el contador desde cero y guardó, respectivamente, **1, 3 y 4**. Tras apagarlos y arrancarlos sin snapshots, se incrementó solo A. Los valores leídos en pantalla fueron **2, 3 y 4**. Los tres discos eran distintos; `emulator-5556` se reutilizó por turnos. Al reiniciar el servicio, el catálogo conservó las tres copias detenidas sin duplicados.

Para volver a ver esas copias en este equipo, usar `python -m host --home .clonador/e2e`. Para el uso diario, dejar la ruta predeterminada y reservar ese laboratorio para pruebas.

## Estructura y datos

- [app/](app/): aplicación Kotlin/Compose con [motor local](app/src/main/java/dev/clonni/app/local/) y cliente de PC. [fixture/](fixture/): APK del contador.
- [host/](host/README.md): contrato de la API local y motor de instancias. [tests/](tests/): pruebas Python y ensayo de interfaz.
- `.clonador/local/`: catálogo SQLite, APK registradas y AVD propios. `--home` permite elegir otro directorio. `.clonador/e2e/` se reserva para la prueba. No borrar estas carpetas si se quieren conservar las copias.
- [app-legacy/](app-legacy/README.md): proyecto histórico, separado de Gradle y del motor nuevo. No se requiere para compilar ni ejecutar.

## Licencia

clonni se distribuye bajo la [licencia MIT](LICENSE).
