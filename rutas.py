"""Dónde están los archivos de VirdCam.

- RECURSOS: archivos de solo lectura que vienen con la app (ícono, modelos).
- DATOS: lo que la app escribe (config.json, presets.json, capturas/, fondos/, log).

Desde el código fuente las dos son la carpeta del proyecto. En la versión .exe los
recursos van dentro del paquete y los datos junto a VirdCam.exe (o en
%LOCALAPPDATA%\\VirdCam si esa carpeta no se puede escribir, p. ej. Archivos de programa).
"""
from __future__ import annotations

import os
import sys
from pathlib import Path

EMPAQUETADA = bool(getattr(sys, "frozen", False))

if EMPAQUETADA:
    RECURSOS = Path(getattr(sys, "_MEIPASS", Path(sys.executable).parent))
    _junto_al_exe = Path(sys.executable).resolve().parent

    def _se_puede_escribir(carpeta: Path) -> bool:
        try:
            prueba = carpeta / ".virdcam_prueba"
            prueba.write_text("ok", encoding="utf-8")
            prueba.unlink()
            return True
        except OSError:
            return False

    if _se_puede_escribir(_junto_al_exe):
        DATOS = _junto_al_exe
    else:
        DATOS = Path(os.environ.get("LOCALAPPDATA", Path.home())) / "VirdCam"
        DATOS.mkdir(parents=True, exist_ok=True)
else:
    RECURSOS = DATOS = Path(__file__).resolve().parent
