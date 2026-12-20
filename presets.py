"""Presets de VirdCam: combinaciones de efectos guardadas con sus intensidades.

Se guardan en presets.json, aparte de config.json, para que no se pierdan si
se borra la configuración. Cada preset solo recuerda los efectos que estaban
activos (y su intensidad); al cargarlo se apagan todos los demás. Si el preset
usa el fondo virtual, también recuerda qué imagen de fondo tenía.
"""
from __future__ import annotations

import json
from pathlib import Path

from effects import EFECTOS

CARPETA = Path(__file__).resolve().parent
ARCHIVO_PRESETS = CARPETA / "presets.json"
_TECLAS = {ef.tecla for ef in EFECTOS}


def cargar() -> list[dict]:
    """Devuelve la lista de presets: [{"nombre", "efectos": {tecla: intensidad}, "fondo"}]."""
    if not ARCHIVO_PRESETS.exists():
        return []
    try:
        datos = json.loads(ARCHIVO_PRESETS.read_text(encoding="utf-8"))
        presets = []
        for p in datos.get("presets", []):
            nombre = str(p.get("nombre", "")).strip()
            if not nombre:
                continue
            efectos = {
                tecla: min(1.0, max(0.0, float(valor)))
                for tecla, valor in dict(p.get("efectos", {})).items()
                if tecla in _TECLAS
            }
            presets.append({"nombre": nombre, "efectos": efectos, "fondo": p.get("fondo")})
        return presets
    except (OSError, ValueError, AttributeError, TypeError):
        print("Aviso: presets.json está dañado, no se cargaron los presets.")
        return []


def guardar(presets: list[dict]) -> None:
    try:
        ARCHIVO_PRESETS.write_text(
            json.dumps({"presets": presets}, indent=2, ensure_ascii=False), encoding="utf-8"
        )
    except OSError as e:
        print(f"No se pudo guardar presets.json: {e}")


def desde_estado(nombre: str, efectos: dict, fondo: str | None) -> dict:
    """Crea un preset a partir del estado actual de los efectos."""
    activos = {tecla: round(d["intensidad"], 2) for tecla, d in efectos.items() if d["activo"]}
    return {"nombre": nombre, "efectos": activos, "fondo": fondo if "x" in activos else None}


def coincide(preset: dict, efectos: dict, fondo: str | None) -> bool:
    """¿El estado actual es exactamente este preset?"""
    actual = desde_estado(preset["nombre"], efectos, fondo)
    if set(actual["efectos"]) != set(preset["efectos"]):
        return False
    if any(abs(actual["efectos"][t] - v) > 0.005 for t, v in preset["efectos"].items()):
        return False
    return not preset.get("fondo") or actual["fondo"] == preset["fondo"]
