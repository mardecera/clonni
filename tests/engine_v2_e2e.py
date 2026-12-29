"""Comprueba el motor local en un AVD propio. Opcional: --previous ruta/a/clonador-v1.apk."""
import argparse
from pathlib import Path
import re

from host.sdk import AndroidSdk
from tests.e2e import ROOT, PACKAGE, FIXTURE, GUEST, Screen
from tests.local_e2e import APP, AVD, Lab


class EngineLab(Lab):
    def __init__(self):
        sdk = AndroidSdk(ROOT / ".clonador/engine-v2", play_store=False)
        Screen.__init__(self, sdk, sdk.start(AVD), PACKAGE)

    def verify(self, pkg):
        info = self.shell("dumpsys package " + pkg)
        assert "org.apache.http.legacy" in info
        assert "android.permission.ACCESS_WIFI_STATE: granted=true" in info
        assert "android.permission.FOREGROUND_SERVICE_DATA_SYNC" in info
        assert "android.permission.CAMERA" not in info
        job = self.shell(f"cmd package query-services -n '{pkg}/{GUEST}.MainActivity$Sync'")
        assert "exported=false" in job and "permission=android.permission.BIND_JOB_SERVICE" in job
        self.shell("am force-stop " + pkg)
        self.sdk.launch(self.serial, pkg)
        value = Screen(self.sdk, self.serial, pkg).count()
        # No basta con que am start acepte el intento si la aplicación se cierra al inicializarse.
        active = self.shell("dumpsys activity activities")
        assert re.search(r"topResumedActivity=.* u0 " + re.escape(pkg) + "/", active), pkg
        self.shell("input keyevent BACK")
        return value

    def migrate(self, index):
        before = self.counters()
        pkg, count = self.counter(index)
        self.tap(f"Actualizar copia de Copia {index} · Contador")
        self.tap("Continuar")
        labels = self.labels()
        installer = next(p for p, text in labels if p.endswith(".packageinstaller")
                         and text == f"Copia {index} - Contador")
        Screen(self.sdk, self.serial, installer).tap("Update")
        self.find(f"Revisar permisos de Copia {index} · Contador")
        assert self.counters() == before
        assert self.counter(index, expected=count)[0] == pkg
        print("Migrada sin cambiar paquete, UID ni contador:", before[pkg], count, flush=True)


def exercise(d, previous=None):
    assert d.shell("pm list users").count("UserInfo{") == 1
    d.shell("wm density 300")
    d.sdk.install(d.serial, FIXTURE)
    if previous:
        assert len(d.counters()) == 1, "Usar un laboratorio nuevo para crear la copia de referencia v1."
        d.sdk.install(d.serial, previous)
        d.sdk.launch(d.serial, PACKAGE)
        d.duplicate()
        d.confirm(1)
        d.counter(1, expected=0, increment=2)
    d.sdk.install(d.serial, APP)
    d.sdk.launch(d.serial, PACKAGE)
    d.tap("Buscar", edit=True)
    d.shell("input text Contador")
    d.find("Resultados")
    d.shell("input keyevent BACK")
    d.find("Duplicar Contador")
    if previous:
        d.migrate(1)
    for index in range(len(d.counters()), 3):
        d.duplicate()
        d.confirm(index)
        d.counter(index, expected=0)
    original, base = d.counter(0)
    first, value = d.counter(1, increment=1)
    second, other = d.counter(2)
    ids = d.counters()
    assert len({ids[original], ids[first], ids[second]}) == 3
    assert d.verify(first) == value
    assert d.verify(second) == other
    assert d.counter(0, expected=base)[0] == original
    print("OK: biblioteca, servicio protegido, permisos, apertura en frío y aislamiento.", flush=True)


if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--previous", type=Path)
    lab = EngineLab()
    try:
        exercise(lab, args.parse_args().previous)
    finally:
        lab.sdk.stop(AVD)
