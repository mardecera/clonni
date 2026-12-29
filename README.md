<h1 align="center">
  <img src="docs/assets/clonni-banner.svg" width="100%" alt="clonni — Copias independientes de apps Android">
</h1>

<p align="center">
  <a href="https://github.com/mardecera/clonni/releases/latest"><img src="https://img.shields.io/github/v/release/mardecera/clonni?style=flat-square&amp;logo=github&amp;label=Versi%C3%B3n&amp;labelColor=252054&amp;color=5542DE" alt="Última versión de clonni"></a>
  <a href="app/build.gradle.kts"><img src="https://img.shields.io/badge/Android-8.0%2B-70F0D1?style=flat-square&amp;logo=android&amp;logoColor=70F0D1&amp;labelColor=252054" alt="Android 8.0 o posterior"></a>
  <a href="app/src/main/java/dev/clonni/app/"><img src="https://img.shields.io/badge/Kotlin-Compose-BEB6FF?style=flat-square&amp;logo=kotlin&amp;logoColor=BEB6FF&amp;labelColor=252054" alt="Kotlin y Jetpack Compose"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/mardecera/clonni?style=flat-square&amp;label=Licencia&amp;labelColor=252054&amp;color=5542DE" alt="Licencia MIT"></a>
</p>

**clonni** es un proyecto experimental para ejecutar varias instancias de una aplicación Android y comprobar que cada una conserva su estado de forma independiente. El caso de referencia es una app de prueba y tres copias: modificar una no debe alterar las demás, ni siquiera después de reiniciar el dispositivo.

El repositorio implementa dos estrategias de aislamiento:

- **Android local:** clonni genera e instala un paquete distinto por copia en el mismo dispositivo. Android asigna a cada instalación un UID y almacenamiento privado propios. No requiere root, perfil de trabajo ni servicio externo.
- **Emuladores en Windows:** el [servicio Python](host/) instala la APK sin modificar en un dispositivo virtual Android (AVD) por instancia. Cada AVD conserva su disco. El controlador de PC solo está habilitado en la variante `debug`.

**Objetivo en investigación:** ejecutar varias instancias en el propio teléfono sin instalar un paquete por copia. El motor local actual todavía requiere una instalación por instancia.

## Desarrollo local

Para compilar necesitas **JDK 17** y **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0` y `platform-tools`). Define `ANDROID_HOME` con la ruta del SDK. El repositorio incluye el wrapper de Gradle.

Desde la raíz del repositorio, en PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug :fixture:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

En Git Bash, usa `bash ./gradlew` en lugar de `.\gradlew.bat`. No necesitas Python ni un emulador para ejecutar estas tareas.

### Comprobar el aislamiento con Contador

El módulo [`:fixture`](fixture/) contiene **Contador**, una app mínima que guarda un entero en `SharedPreferences`. Para reproducir el caso sin depender de apps de terceros, conecta un único dispositivo de pruebas o emulador limpio con Android 8.0 o superior:

```powershell
.\gradlew.bat :app:installDebug :fixture:installDebug
```

1. Abre Contador e incrementa el valor a `1`.
2. En clonni, selecciona **Nueva copia → Contador** y confirma la instalación en Android. Repite con **Duplicar** hasta tener tres copias.
3. Comprueba que cada copia empieza en `0`. Incrementa solo la primera hasta `2` y reinicia el dispositivo.

**Resultado esperado:** el original conserva `1` y las copias muestran `2`, `0` y `0`. Si tienes `adb` en el `PATH`, ejecuta `adb shell pm list packages -U dev.clonni` para comprobar que `dev.clonni.fixture` y los tres paquetes `dev.clonni.copy.*` tienen cuatro UID distintos.

## Motor local

El punto de entrada es [`LocalPackages.kt`](app/src/main/java/dev/clonni/app/local/LocalPackages.kt). `preview()` analiza la aplicación seleccionada y `buildCopy()` comprueba que no haya cambiado desde la revisión antes de generar el paquete.

1. **Lectura y transformación.** [`BinaryManifest.kt`](app/src/main/java/dev/clonni/app/local/BinaryManifest.kt) lee el manifiesto binario de la base y sus APK de configuración. [`ManifestTransform.kt`](app/src/main/java/dev/clonni/app/local/ManifestTransform.kt) adapta la identidad del paquete, los componentes y las autoridades de los proveedores.
2. **Permisos.** [`PermissionPolicy.kt`](app/src/main/java/dev/clonni/app/local/PermissionPolicy.kt) clasifica los permisos declarados por la original. Incluir una solicitud opcional en el manifiesto no concede el permiso ni transfiere autorizaciones anteriores.
3. **Firma e instalación.** clonni firma los paquetes con una clave local de Android Keystore. [`VerifyCopy.kt`](app/src/main/java/dev/clonni/app/local/VerifyCopy.kt) comprueba cómo interpreta Android la APK base antes de solicitar la instalación al usuario.

El motor admite APK de configuración `config.*` sin DEX adicional, pero no módulos de funciones dinámicas. El cambio de firma e identificador puede romper integraciones aunque Android acepte la instalación. El aislamiento del almacenamiento privado tampoco separa datos compartidos por el sistema o sincronizados mediante una misma cuenta.

## Pruebas de integración en Windows

El host y las pruebas en Python requieren **Python 3.11+** sin dependencias externas. Para ejecutar las pruebas unitarias del host, sin arrancar emuladores:

```powershell
python -m unittest discover -s tests
```

Para las pruebas de extremo a extremo, compila ambas APK `debug`, habilita la aceleración del emulador e instala `emulator`, `cmdline-tools;latest` y la imagen correspondiente en el SDK. Ejecuta los escenarios por separado.

- **Motor local** · `system-images;android-36;google_apis;x86_64`. Con el sistema en inglés y un solo usuario, `python -m tests.local_e2e` automatiza la comprobación de UID y persistencia. `python -m tests.engine_v2_e2e` verifica además el arranque en frío, los permisos y los servicios de la copia.
- **Instancias en PC** · `system-images;android-36;google_apis_playstore;x86_64`. `python -m tests.e2e` comprueba la persistencia en tres AVD independientes. El puerto `127.0.0.1:8765` debe estar libre.

Para inspeccionar el flujo de PC manualmente, inicia el host con Contador:

```powershell
python -m host --apk .\fixture\build\outputs\apk\debug\fixture-debug.apk
```

El host inicia el AVD de control y conecta la app `debug` a la [API local](host/api.py) mediante `adb reverse`. **Crear** registra la instancia; **Abrir** inicia su emulador. Detén las instancias antes de cerrar el host con `Ctrl+C`. El catálogo y los discos persisten en `.clonador/local/`, fuera de Git.

## Licencia

clonni se distribuye bajo la [licencia MIT](LICENSE).
