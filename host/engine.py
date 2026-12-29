"""Catálogo local y ciclo de vida de los emuladores administrados."""
import hashlib
import logging
import shutil
import sqlite3
import threading
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path


def fingerprint(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


class Engine:
    def __init__(self, home: Path, sdk):
        self.sdk = sdk
        self.apks = home / "apks"
        self.apks.mkdir(parents=True, exist_ok=True)
        self.lock = threading.RLock()
        # Solo una operación pesada a la vez: reserva de puertos y arranque de AVD.
        self.jobs = ThreadPoolExecutor(max_workers=1, thread_name_prefix="avd")
        self.db = sqlite3.connect(home / "catalog.db", check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.db.executescript("""
            PRAGMA foreign_keys = ON;
            CREATE TABLE IF NOT EXISTS apps (
                id TEXT PRIMARY KEY, package TEXT NOT NULL, name TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS instances (
                id TEXT PRIMARY KEY, appId TEXT NOT NULL REFERENCES apps(id),
                name TEXT UNIQUE COLLATE NOCASE NOT NULL,
                status TEXT NOT NULL, serial TEXT, error TEXT
            );
        """)
        self.reconcile(recover=True)

    def close(self):
        self.jobs.shutdown(wait=True)
        self.db.close()

    def register(self, source: Path):
        if not source.is_file() or source.suffix.lower() != ".apk":
            raise ValueError(f"Se requiere un archivo APK: {source}")
        app_id = fingerprint(source)
        target = self.apks / f"{app_id}.apk"
        if not target.exists() or fingerprint(target) != app_id:
            tmp = target.with_suffix(".tmp")
            shutil.copyfile(source, tmp)
            if fingerprint(tmp) != app_id:
                raise ValueError("El archivo cambió durante la importación")
            tmp.replace(target)
        package, label = self.sdk.inspect_apk(target)
        with self.lock, self.db:
            self.db.execute("INSERT INTO apps VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET name=excluded.name",
                            (app_id, package, label or package))
        return app_id

    def state(self):
        with self.lock:
            return {
                "apps": [dict(row) for row in self.db.execute("SELECT * FROM apps ORDER BY rowid")],
                "instances": [dict(row) for row in self.db.execute("SELECT * FROM instances ORDER BY rowid")],
            }

    def create(self, app_id, name):
        if not isinstance(app_id, str) or not isinstance(name, str):
            raise ValueError("Se requieren appId y name")
        name = name.strip()
        if not 1 <= len(name) <= 48 or not name.isprintable():
            raise ValueError("Usa un nombre de 1 a 48 caracteres visibles")
        key = uuid.uuid4().hex
        with self.lock, self.db:
            if not self.db.execute("SELECT 1 FROM apps WHERE id=?", (app_id,)).fetchone():
                raise ValueError("La APK no está registrada en este PC")
            try:
                self.db.execute("INSERT INTO instances VALUES (?,?,?,'stopped',NULL,NULL)",
                                (key, app_id, name))
            except sqlite3.IntegrityError as exc:
                raise ValueError("Ya existe una copia con ese nombre") from exc
        return key

    def _set(self, key, status, serial=None, error=None):
        with self.lock, self.db:
            self.db.execute("UPDATE instances SET status=?,serial=?,error=? WHERE id=?",
                            (status, serial, error, key))
        logging.info("%s %s %s %s", key, serial or "-", status, error or "")

    def reconcile(self, *, recover=False):
        for row in self.state()["instances"]:
            if not recover and row["status"] != "running":
                continue
            key = row["id"]
            try:
                serial = self.sdk.running("cl_" + key)
                status, error = ("running" if serial else "stopped"), None
                if row["status"] == "error":
                    status, error = "error", row["error"]
                elif row["status"] in ("starting", "stopping"):
                    status, error = "error", "Operación interrumpida. Vuelve a abrir o detener."
            except (RuntimeError, OSError) as exc:
                status, serial, error = "error", None, str(exc)
            with self.lock:
                current = self.db.execute("SELECT * FROM instances WHERE id=?", (key,)).fetchone()
                if dict(current) == row and (status, serial) != (row["status"], row["serial"]):
                    self._set(key, status, serial, error)

    def submit(self, key, action):
        if action not in ("open", "stop"):
            raise ValueError("Acción no admitida")
        with self.lock:
            row = self.db.execute(
                "SELECT i.*, a.package FROM instances i JOIN apps a ON i.appId=a.id WHERE i.id=?",
                (key,)).fetchone()
            if not row:
                raise KeyError(key)
            if row["status"] in ("starting", "stopping"):
                raise ValueError("La copia tiene una operación en curso")
            self._set(key, "starting" if action == "open" else "stopping", row["serial"])
            return self.jobs.submit(self._operate, row, action)

    def _operate(self, row, action):
        key = row["id"]
        name = "cl_" + key
        serial = row["serial"]
        try:
            if action == "stop":
                self.sdk.stop(name)
                self._set(key, "stopped")
                return
            path = self.apks / (row["appId"] + ".apk")
            if fingerprint(path) != row["appId"]:
                raise ValueError("El archivo del catálogo cambió; vuelve a registrarlo")
            serial = self.sdk.start(name)
            self._set(key, "starting", serial)
            if row["status"] != "running" or serial != row["serial"]:
                self.sdk.install(serial, path)
            self.sdk.launch(serial, row["package"])
            self._set(key, "running", serial)
        except Exception as exc:
            logging.exception("Fallo en %s de %s", action, key)
            self._set(key, "error", serial, str(exc)[:600] or type(exc).__name__)
