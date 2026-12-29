"""Arranque local: python -m host --apk demo.apk"""
import argparse
import logging
import threading
import time
from contextlib import contextmanager
from pathlib import Path

from .api import LocalApi, PORT
from .engine import Engine
from .sdk import AndroidSdk

ROOT = Path(__file__).resolve().parent.parent
CONTROLLER = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
PACKAGE = "dev.clonni.app"


def connect(sdk, api):
    if not CONTROLLER.is_file():
        raise RuntimeError("Primero compila :app:assembleDebug")
    serial = sdk.start("cl_control")
    sdk.install(serial, CONTROLLER)
    sdk.adb(serial, "reverse", f"tcp:{PORT}", f"tcp:{PORT}")
    # El token no pasa por argumentos de proceso, preferencias públicas ni logcat.
    sdk.adb(
        serial, "shell", "-T",
        f"run-as {PACKAGE} sh -c 'mkdir -p files && cat > files/session.txt'",
        stdin=api.token, timeout=15,
    )
    sdk.launch(serial, PACKAGE)
    logging.info("Controlador listo en %s", serial)
    return serial


@contextmanager
def serve(home, apks):
    sdk = AndroidSdk(home)
    # Reservar el puerto antes de consultar el registro o iniciar emuladores.
    with LocalApi(None) as api:
        engine = Engine(home, sdk)
        api.engine = engine
        try:
            for apk in apks:
                engine.register(apk)
            thread = threading.Thread(target=api.serve_forever, daemon=True)
            thread.start()
            try:
                control = connect(sdk, api)
                yield engine, control
            finally:
                api.shutdown()
                thread.join()
        finally:
            engine.close()


def main():
    parser = argparse.ArgumentParser(description="clonni para Android Emulator")
    parser.add_argument("--home", type=Path, default=ROOT / ".clonador/local")
    parser.add_argument("--apk", type=Path, action="append", default=[],
                        help="Registrar una APK local; se puede repetir")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    try:
        with serve(args.home.resolve(), args.apk) as (engine, _):
            logging.info("Servicio en 127.0.0.1:%s. Ctrl+C para salir.", PORT)
            while True:
                time.sleep(15)
                engine.reconcile()
    except KeyboardInterrupt:
        logging.info("Servicio detenido; las instancias conservan sus datos.")
    except (OSError, RuntimeError, ValueError) as exc:
        parser.exit(1, f"No se pudo iniciar el servicio: {exc}\n")


if __name__ == "__main__":
    main()
