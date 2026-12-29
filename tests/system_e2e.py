"""Reloj preinstalado en el AVD de laboratorio: python -m tests.system_e2e."""
import re

from tests.local_e2e import APP, AVD, PACKAGE, PREFIX, Lab, Screen

CLOCK = "com.google.android.deskclock"


def catalog(device):
    device.shell("am force-stop " + PACKAGE)
    device.sdk.launch(device.serial, PACKAGE)
    device.tap("Buscar", edit=True)
    assert device.find("Buscar", edit=True)["focused"] == "true"
    device.shell("input text Clock")
    device.find("Resultados")
    device.shell("input keyevent BACK")
    assert device.find("Buscar", edit=True)["text"] == "Clock"
    device.find("Duplicar Clock")


def clock(device, index):
    catalog(device)
    button = f"Abrir Copia {index} · Clock" if index else "Original Clock"
    if index and (PACKAGE, button) not in device.labels():
        device.duplicate("Clock")
        device.confirm(index, "Clock")
    device.tap(button)
    labels = device.labels()
    package = next((pkg for pkg, text in labels if text == "Add city"), None)
    assert package, (button, labels)
    assert package.startswith(PREFIX) if index else package == CLOCK, package
    active = device.shell("dumpsys activity activities")
    assert re.search(r"topResumedActivity=.* u0 " + re.escape(package) + r"/com.android.deskclock.DeskClock", active)
    return package, [text for pkg, text in labels if pkg == package]


def exercise(device):
    assert device.shell("pm list users").count("UserInfo{") == 1
    assert f"package:{CLOCK}" in device.shell("pm list packages -s " + CLOCK)
    device.shell("wm density 300")
    device.sdk.install(device.serial, APP)
    original, labels = clock(device, 0)
    assert "Madrid" not in labels, "Se necesita un Reloj original sin Madrid en el laboratorio"
    first, labels = clock(device, 1)
    if "Madrid" not in labels:
        screen = Screen(device.sdk, device.serial, first)
        screen.tap("Add city")
        device.shell("input text Madrid")
        screen.tap("Madrid, Spain")
        screen.find("Madrid")
    second, labels = clock(device, 2)
    assert "Madrid" not in labels
    uids = dict(re.findall(r"package:(\S+) uid:(\d+)", device.shell("pm list packages -U")))
    assert len({uids[original], uids[first], uids[second]}) == 3
    print("Reloj, copia 1 y copia 2:", uids[original], uids[first], uids[second], flush=True)
    for index, pkg in enumerate((original, first, second)):
        device.shell("am force-stop " + pkg)
        reopened, labels = clock(device, index)
        assert pkg == reopened and ("Madrid" in labels) == (index == 1), (pkg, labels)
    print("OK: solo la primera copia conserva Madrid tras cerrar y reabrir las tres.", flush=True)


if __name__ == "__main__":
    lab = Lab()
    try:
        exercise(lab)
    finally:
        lab.sdk.stop(AVD)
