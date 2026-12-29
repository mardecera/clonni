"""Adaptador síncrono del Android SDK para Windows."""

import os
from pathlib import Path
import re
import shlex
import socket
import subprocess
import time


_IMAGE = "system-images;android-36;google_apis_playstore;x86_64"
_NAME = re.compile(r"cl_(?:control|[0-9a-fA-F]{32})")
_SERIAL = re.compile(r"emulator-[0-9]{1,5}")
_PACKAGE = re.compile(r"[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)*")
_LAUNCHER = ("-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
_NO_CONSOLE = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def _ports_free(port: int) -> bool:
    # La consola y adb necesitan dos puertos consecutivos, simultáneamente.
    try:
        with socket.socket() as console, socket.socket() as adb:
            for sock, number in ((console, port), (adb, port + 1)):
                if hasattr(socket, "SO_EXCLUSIVEADDRUSE"):
                    sock.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
                sock.bind(("127.0.0.1", number))
        return True
    except OSError:
        return False


class AndroidSdk:
    def __init__(self, home: Path, *, play_store: bool = True):
        if not home.is_absolute():
            raise RuntimeError("La carpeta de datos debe ser absoluta")
        root = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
        self.root = Path(root) if root else Path(os.environ.get("LOCALAPPDATA", Path.home() / "AppData/Local")) / "Android/Sdk"
        self.avds = home.resolve() / "avds"
        self._image = _IMAGE if play_store else "system-images;android-36;google_apis;x86_64"
        self._env = {**os.environ, "ANDROID_AVD_HOME": str(self.avds)}
        self._adb = self.root / "platform-tools/adb.exe"

    def _run(self, tool: Path, *args: str, timeout=30, stdin=None) -> str:
        try:
            result = subprocess.run(
                [str(tool), *args], env=self._env, input=stdin, timeout=timeout,
                capture_output=True, encoding="utf-8", errors="replace",
                creationflags=_NO_CONSOLE,
            )
        except subprocess.TimeoutExpired as exc:
            raise RuntimeError(f"{tool.name} superó {timeout} s") from exc
        except (OSError, ValueError) as exc:
            raise RuntimeError(f"No se pudo ejecutar {tool.name}: {exc}") from exc
        if result.returncode or (args[2:3] == ("emu",) and result.stdout.startswith("KO:")):
            detail = (result.stderr + "\n" + result.stdout).strip()
            raise RuntimeError(f"{tool.name}: {detail or result.returncode}")
        return result.stdout

    def inspect_apk(self, path: Path) -> tuple[str, str]:
        tools = [
            p for p in (self.root / "build-tools").glob("*/aapt2.exe")
            if re.fullmatch(r"\d+(?:\.\d+)*", p.parent.name)
        ]
        if not tools:
            raise RuntimeError("No se encontró aapt2.exe en build-tools")
        aapt = max(tools, key=lambda p: tuple(map(int, p.parent.name.split("."))))
        data = self._run(aapt, "dump", "badging", str(path.resolve()))
        package = re.search(r"^package: name='([^']+)'", data, re.M)
        if not package or not _PACKAGE.fullmatch(package[1]):
            raise RuntimeError("No se pudo identificar el paquete del APK")
        label = re.search(r"^application-label:'(.+)'$", data, re.M)
        if not label:
            label = re.search(r"^application: label='(.+?)' icon=", data, re.M)
        if not label:
            label = re.search(r"^application-label-[^:]+:'(.+)'$", data, re.M)
        return package[1], label[1].replace("\\'", "'") if label else package[1]

    def _directory(self, name: str) -> Path:
        if not _NAME.fullmatch(name):
            raise RuntimeError("Nombre de AVD no válido")
        folder = self.avds / f"{name}.avd"
        if folder.resolve() != folder:
            raise RuntimeError("El directorio del AVD está redirigido")
        return folder

    def _identity(self, serial: str) -> str | None:
        # Los puertos se reutilizan y el nombre puede repetirse en otro AVD_HOME.
        if not _SERIAL.fullmatch(serial) or not 1 <= int(serial[9:]) <= 65534:
            raise RuntimeError("Serial de emulador no válido")
        prefix = ("-s", serial, "emu", "avd")
        name = self._run(self._adb, *prefix, "name", timeout=5).partition("\n")[0].strip()
        if not _NAME.fullmatch(name):
            return None
        raw = self._run(self._adb, *prefix, "path", timeout=5).partition("\n")[0].strip()
        path = Path(raw)
        if path.is_absolute() and path.resolve() == self._directory(name):
            return name
        return None

    def adb(self, serial: str, *args: str, timeout=30, stdin=None) -> str:
        """Solo para órdenes internas del motor, nunca para órdenes de la API."""
        if self._identity(serial) is None:
            raise RuntimeError(f"{serial} no pertenece a esta carpeta de datos")
        return self._run(self._adb, "-s", serial, *args, timeout=timeout, stdin=stdin)

    def _devices(self) -> list[str]:
        output = self._run(self._adb, "devices")
        return re.findall(r"^(emulator-[0-9]{1,5})\s+\S+", output, re.M)

    def running(self, name: str) -> str | None:
        self._directory(name)
        for serial in self._devices():
            try:
                if self._identity(serial) == name:
                    return serial
            except RuntimeError:
                # Una consola puede desaparecer entre devices y la consulta.
                continue
        return None

    def _prepare(self, name: str) -> None:
        folder = self._directory(name)
        ini = self.avds / f"{name}.ini"
        try:
            self.avds.mkdir(parents=True, exist_ok=True)
            if ini.resolve() != ini:
                raise RuntimeError("El descriptor del AVD está redirigido")
            if not ini.exists() and not folder.exists():
                manager = self.root / "cmdline-tools/latest/bin/avdmanager.bat"
                self._run(
                    manager, "create", "avd", "--name", name, "--package", self._image,
                    "--device", "pixel_6", stdin="no\n", timeout=120,
                )
            paths = re.findall(r"^path\s*=\s*(.+)$", ini.read_text(encoding="utf-8"), re.M)
            if len(paths) != 1 or Path(paths[0].strip()) != folder:
                raise RuntimeError(f"Ruta del descriptor ajena al AVD {name}")
            config = folder / "config.ini"
            if not config.is_file() or config.resolve() != config:
                raise RuntimeError(f"Configuración no válida para {name}")
        except (OSError, UnicodeError) as exc:
            raise RuntimeError(f"No se pudo preparar el AVD {name}: {exc}") from exc

    def start(self, name: str) -> str:
        serial = self.running(name)
        process = None
        if serial is None:
            self._prepare(name)
            occupied = set(self._devices())
            for port in range(5554, 5683, 2):
                if f"emulator-{port}" not in occupied and _ports_free(port):
                    break
            else:
                raise RuntimeError("No hay puertos libres para el emulador")
            serial = f"emulator-{port}"
            try:
                process = subprocess.Popen(
                    [str(self.root / "emulator/emulator.exe"), "-avd", name,
                     "-port", str(port), "-memory", "2048", "-no-snapshot"],
                    env=self._env, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL, creationflags=_NO_CONSOLE,
                )
            except OSError as exc:
                raise RuntimeError(f"No se pudo iniciar {name}: {exc}") from exc

        deadline = time.monotonic() + 300
        last_error = "Android aún no está listo"
        while time.monotonic() < deadline:
            if process is not None and process.poll() not in (None, 0):
                raise RuntimeError(f"El emulador {name} terminó con código {process.returncode}")
            try:
                owner = self._identity(serial)
            except RuntimeError as exc:
                last_error = str(exc)
            else:
                if owner != name:
                    raise RuntimeError(f"El puerto de {serial} no corresponde a {name}")
                try:
                    boot = self.adb(serial, "shell", "getprop", "sys.boot_completed", timeout=10)
                    if boot.strip() == "1" and self.adb(
                        serial, "shell", "pm", "path", "android", timeout=10
                    ).startswith("package:"):
                        self.adb(serial, "shell", "input", "keyevent", "KEYCODE_WAKEUP")
                        self.adb(serial, "shell", "wm", "dismiss-keyguard")
                        return serial
                except RuntimeError as exc:
                    last_error = str(exc)
            time.sleep(2)
        raise RuntimeError(f"Tiempo agotado al iniciar {name}: {last_error}")

    def install(self, serial: str, path: Path) -> None:
        output = self.adb(serial, "install", "-r", str(path.resolve()), timeout=180)
        if "Success" not in output.splitlines():
            raise RuntimeError(f"Instalación fallida: {output.strip()}")

    def launch(self, serial: str, package: str) -> None:
        if not _PACKAGE.fullmatch(package):
            raise RuntimeError("Nombre de paquete no válido")
        resolved = self.adb(
            serial, "shell", "cmd", "package", "resolve-activity", "--brief",
            *_LAUNCHER, "-p", package,
        )
        component = re.search(rf"^{re.escape(package)}/[A-Za-z0-9_.$]+$", resolved, re.M)
        if not component:
            raise RuntimeError(f"No se encontró una actividad de inicio de {package}")
        output = self.adb(
            serial, "shell", "am", "start", "-W", *_LAUNCHER, "-n",
            shlex.quote(component[0]), timeout=60,
        )
        if not re.search(r"^Status:\s*ok\s*$", output, re.M):
            raise RuntimeError(f"No se pudo abrir {package}: {output.strip()}")
        foreground = re.compile(
            rf"^\s*(?:mResumedActivity|topResumedActivity|mTopResumedActivity|ResumedActivity)"
            rf"[:=].*?\s{re.escape(package)}/", re.M,
        )
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            activities = self.adb(serial, "shell", "dumpsys", "activity", "activities", timeout=10)
            if foreground.search(activities):
                return
            time.sleep(0.5)
        raise RuntimeError(f"{package} no llegó a primer plano")

    def stop(self, name: str) -> None:
        serial = self.running(name)
        if serial is None:
            return
        if self._identity(serial) != name:
            raise RuntimeError(f"Cambió el AVD de {serial}; se canceló el cierre")
        self._run(self._adb, "-s", serial, "emu", "kill")
        deadline = time.monotonic() + 45
        while time.monotonic() < deadline:
            if serial not in self._devices() and _ports_free(int(serial[9:])):
                return
            time.sleep(0.5)
        raise RuntimeError(f"Tiempo agotado al cerrar {name}")
