"""Navegación local en el AVD de laboratorio, sin instalar copias: python -m tests.catalog_e2e."""
from tests.local_e2e import AVD, PACKAGE, Lab


def exercise(device):
    device.prepare()
    existing = device.packages()
    device.tap("Nueva copia")
    device.tap("Del sistema")
    device.find("Duplicar Clock")
    assert (PACKAGE, "Duplicar Contador") not in device.labels()
    device.tap("Duplicar Calendar")
    device.find("Solicitar acceso al calendario")
    choices = [n["checked"] for n in device.nodes() if n["checkable"] == "true"]
    assert choices and all(value == "false" for value in choices), choices
    device.tap("Cancelar")
    device.tap("Instaladas")
    device.find("Duplicar Contador")
    assert (PACKAGE, "Duplicar Clock") not in device.labels()
    device.tap("Volver a mis copias")
    device.tap("Buscar", edit=True)
    device.shell("input text zzzsinresultados")
    device.find("Sin resultados")
    device.tap("Borrar búsqueda")
    device.find("Nueva copia")
    device.tap("Cómo funciona")
    device.tap("Entendido")
    device.find("Nueva copia")
    assert device.packages() == existing
    print("OK: filtros, consentimiento, cancelación, búsqueda, ayuda y vuelta al inicio.")


if __name__ == "__main__":
    lab = Lab()
    try:
        exercise(lab)
    finally:
        lab.sdk.stop(AVD)
