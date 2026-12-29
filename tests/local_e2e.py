"""Prueba de instalación local sin servidor ni perfiles: python -m tests.local_e2e."""
import re
import time
import xml.etree.ElementTree as ET

from host.sdk import AndroidSdk
from tests.e2e import ROOT, PACKAGE, FIXTURE, GUEST, Screen

HOME = ROOT / ".clonador/local-e2e"
APP = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
AVD = "cl_control"
PREFIX = "dev.clonni.copy."


class Lab(Screen):
    def __init__(self):
        sdk = AndroidSdk(HOME, play_store=False)
        super().__init__(sdk, sdk.start(AVD), PACKAGE)

    def labels(self):
        for _ in range(4):
            xml = self.shell('f=/data/local/tmp/cl-local.xml; uiautomator dump "$f" >/dev/null '
                             '&& cat "$f"; rm -f "$f"')
            try:
                labels = [(n.get("package"), n.get("text") or n.get("content-desc"))
                          for n in ET.fromstring(xml).iter("node")
                          if n.get("text") or n.get("content-desc")]
            except ET.ParseError:
                continue
            if labels:
                return labels
        raise AssertionError("No se pudo leer la ventana de Android")

    def prepare(self):
        assert self.shell("pm list users").count("UserInfo{") == 1
        self.shell("wm density 300")
        self.sdk.install(self.serial, FIXTURE)
        self.sdk.install(self.serial, APP)
        self.sdk.launch(self.serial, PACKAGE)

    def duplicate(self, name="Contador"):
        self.tap("Duplicar " + name)
        self.tap("Continuar")
        labels = self.labels()
        if ("com.android.settings", "Allow from this source") in labels:
            assert ("com.android.settings", "clonni") in labels
            Screen(self.sdk, self.serial, "com.android.settings").tap("Allow from this source")
            self.shell("input keyevent BACK")

    def packages(self):
        listing = self.shell("pm list packages -U dev.clonni")
        return {pkg: uid for pkg, uid in re.findall(r"package:(\S+) uid:(\d+)", listing)
                if pkg == GUEST or pkg.startswith(PREFIX)}

    def counters(self):
        # Las pruebas de utilidades pueden compartir el AVD sin contar como copias de Contador.
        launchers = self.shell("cmd package query-activities --brief -a android.intent.action.MAIN "
                               "-c android.intent.category.LAUNCHER")
        return {pkg: uid for pkg, uid in self.packages().items()
                if pkg == GUEST or f"{pkg}/{GUEST}.MainActivity" in launchers}

    def confirm(self, index, name="Contador"):
        expected = f"Copia {index} · {name}"
        # El instalador muestra el nombre interno ASCII; el lanzador conserva el nombre visible.
        installer_label = f"Copia {index} - {name}"
        deadline = time.monotonic() + 45
        while True:
            labels = self.labels()
            installer = next((p for p, text in labels if text == installer_label and p in
                              ("com.android.packageinstaller", "com.google.android.packageinstaller")), None)
            if installer:
                break
            assert time.monotonic() < deadline, labels
        Screen(self.sdk, self.serial, installer).tap("Install")
        self.find(f"Abrir {expected}")
        print(f"Instalada {expected}", flush=True)

    def counter(self, index, *, increment=0, expected=None):
        button = f"Abrir Copia {index} · Contador" if index else "Original Contador"
        self.tap(button)
        deadline = time.monotonic() + 10
        while True:
            active = self.shell("dumpsys activity activities")
            foreground = re.search(r"topResumedActivity=.*? u0 (\S+?)/", active)
            if foreground and foreground[1] != PACKAGE:
                break
            assert time.monotonic() < deadline, "La aplicación no llegó a primer plano"
        pkg = foreground[1]
        assert (pkg.startswith(PREFIX) if index else pkg == GUEST), (button, pkg)
        guest = Screen(self.sdk, self.serial, pkg)
        before = guest.count()
        if expected is not None:
            assert before == expected, (button, before, expected)
        for _ in range(increment):
            guest.tap("Incrementar")
        after = guest.count() if increment else before
        assert after == before + increment, (button, before, after)
        self.shell("input keyevent BACK")
        print(f"{button}: {before} -> {after}, {pkg}", flush=True)
        return pkg, after


def exercise(d):
    d.prepare()
    existing = d.counters()
    print("Inicial:", existing, flush=True)
    values = [d.counter(0, increment=1)]
    for i in range(1, 4):
        fresh = len(existing) <= i
        if fresh:
            d.duplicate()
            d.confirm(i)
        values.append(d.counter(i, increment=i + 1, expected=0 if fresh else None))
    installed = d.counters()
    assert len(installed) == len(set(installed.values())) == 4, installed
    assert {pkg for pkg, _ in values} == set(installed), values
    print("Cuatro UID distintos:", installed, flush=True)
    d.sdk.stop(AVD)
    d.serial = d.sdk.start(AVD)
    d.sdk.launch(d.serial, PACKAGE)
    assert d.counters() == installed
    for i in (1, 0, 2, 3):
        pkg, before = values[i]
        opened, _ = d.counter(i, expected=before, increment=int(i == 1))
        assert opened == pkg
    print("OK: tres copias locales independientes del original tras reiniciar.", flush=True)


if __name__ == "__main__":
    device = Lab()
    try:
        exercise(device)
    finally:
        device.sdk.stop(AVD)
