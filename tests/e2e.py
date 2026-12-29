"""Prueba en dispositivos de laboratorio: python -m tests.e2e."""
import logging
import re
import time
import xml.etree.ElementTree as ET

from host.__main__ import ROOT, PACKAGE, serve

FIXTURE = ROOT / "fixture/build/outputs/apk/debug/fixture-debug.apk"
HOME = ROOT / ".clonador/e2e"
GUEST = "dev.clonni.fixture"


class Screen:
    def __init__(self, sdk, serial, package):
        self.sdk, self.serial, self.package = sdk, serial, package

    def shell(self, *args):
        return self.sdk.adb(self.serial, "shell", *args)

    def nodes(self):
        # Leer únicamente el árbol de la app probada, sin capturar datos del PC.
        for attempt in range(3):
            xml = self.shell("f=/data/local/tmp/cl-ui.xml; uiautomator dump \"$f\" >/dev/null "
                             "&& cat \"$f\"; rm -f \"$f\"")
            try:
                root = ET.fromstring(xml)
                break
            except ET.ParseError:
                if attempt == 2:
                    raise
        return [n.attrib for n in root.iter("node") if n.get("package") == self.package]

    def find(self, text, *, edit=False, scroll=False):
        for attempt in range(5):
            nodes = self.nodes()
            for node in nodes:
                if node.get("enabled") != "true":
                    continue
                is_field = node["class"] == "android.widget.EditText"
                if (edit and is_field) or (not edit and text in (node["text"], node["content-desc"])):
                    return node
            if scroll:
                swipe = "840 720 840 1690" if attempt % 2 else "840 1850 840 800"
                self.shell("input swipe " + swipe + " 400")
        labels = [(n["text"], n["content-desc"]) for n in nodes if n["text"] or n["content-desc"]]
        foreground = [line for line in self.shell("dumpsys", "activity", "activities").splitlines()
                      if "topResumedActivity" in line]
        raise AssertionError(f"{self.serial}: falta {text} en {labels}, actividad {foreground}")

    def tap(self, text, **kwargs):
        node = self.find(text, **kwargs)
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node["bounds"]))
        self.shell("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))

    def enter_name(self, name):
        self.find("Conectado")
        self.tap("Nombre", edit=True)
        field = self.find("Nombre", edit=True)
        if field["focused"] != "true":
            raise AssertionError(f"El campo no recibió el foco en {self.serial}: {field}")
        self.shell("input", "text", name)
        field = self.find("Nombre", edit=True)
        if field["text"] != name:
            raise AssertionError(f"No se escribió {name} en {self.serial}: {field}")

    def count(self):
        for node in self.nodes():
            if match := re.fullmatch(r"Contador: (\d+)", node["text"]):
                return int(match[1])
        raise AssertionError(f"{self.serial}: no se mostró el contador")


def wait_for(engine, name, expected):
    deadline = time.monotonic() + 15
    in_progress = False
    while time.monotonic() < deadline:
        for row in engine.state()["instances"]:
            if row["name"] == name:
                if row["status"] == expected:
                    return row
                if row["status"] in ("starting", "stopping") and not in_progress:
                    in_progress = True
                    deadline = time.monotonic() + 650
                if row["status"] == "error":
                    raise AssertionError(f"{name}: {row['error']}")
        time.sleep(1)
    raise AssertionError(f"{name}: no se alcanzó {expected}")


def exercise(engine, control):
    sdk = engine.sdk
    ui = Screen(sdk, control, PACKAGE)
    sdk.adb(control, "shell", "wm", "density", "300")
    sdk.launch(control, PACKAGE)
    existing = {i["name"]: i for i in engine.state()["instances"]}
    for name in "ABC":
        if name in existing:
            if existing[name]["status"] != "stopped":
                engine.submit(existing[name]["id"], "stop").result()
            continue
        ui.enter_name(name)
        ui.tap("Crear")
        wait_for(engine, name, "stopped")
        print(f"Copia {name} creada desde la interfaz", flush=True)
    rows = engine.state()["instances"]
    assert len(rows) == 3 and len({i["appId"] for i in rows}) == 1, rows
    assert len({i["id"] for i in rows}) == 3
    values = {}
    # Un solo invitado activo: se prueban discos persistentes, no RAM compartida.
    for cycle in (1, 2):
        for name in "ABC":
            ui.tap("Abrir " + name, scroll=True)
            row = wait_for(engine, name, "running")
            guest = Screen(sdk, row["serial"], GUEST)
            before = guest.count()
            if cycle == 1 and name not in existing:
                assert before == 0, (name, before)
            if cycle == 2:
                assert before == values[name], (name, before, values[name])
            increments = (1 if name == "A" else 0) if cycle == 2 else 1
            if cycle == 1:
                while before + increments in values.values() or before + increments == values.get("A", -10) + 1:
                    increments += 1
            for _ in range(increments):
                guest.tap("Incrementar")
            after = guest.count()
            assert after == before + increments, (name, before, increments, after)
            values[name] = after
            print(f"Ciclo {cycle} {name} {row['serial']} {row['id']}: {before} -> {after}", flush=True)
            ui.tap("Detener " + name, scroll=True)
            wait_for(engine, name, "stopped")
        if cycle == 1:
            assert len(set(values.values())) == 3
    print("OK: tres copias aisladas, reinicio y modificación independiente de A", flush=True)


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    with serve(HOME, [FIXTURE]) as (engine, control):
        try:
            exercise(engine, control)
        finally:
            for row in engine.state()["instances"]:
                if row["status"] in ("running", "error"):
                    engine.submit(row["id"], "stop").result()
            engine.sdk.stop("cl_control")
