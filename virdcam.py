"""VirdCam: lee tu webcam, le aplica efectos y la manda a una cámara virtual
(OBS Virtual Camera) para usarla en OBS, TikTok LIVE Studio, Zoom, Discord, etc.

Uso:
    pythonw virdcam.py                 # abre la app
    python virdcam.py --listar         # muestra las cámaras disponibles
    python virdcam.py --camara 1 --ancho 1920 --alto 1080 --fps 30
"""
from __future__ import annotations

import argparse
import os
import sys
import traceback
from pathlib import Path

CARPETA = Path(__file__).resolve().parent


def _registro_si_no_hay_consola() -> None:
    """Con pythonw no hay consola: los mensajes van a virdcam.log."""
    if sys.stdout is None or sys.stderr is None:
        archivo = open(CARPETA / "virdcam.log", "w", encoding="utf-8", buffering=1)  # noqa: SIM115
        sys.stdout = sys.stdout or archivo
        sys.stderr = sys.stderr or archivo


def main() -> int:
    _registro_si_no_hay_consola()
    # Debe ir antes de importar OpenCV: evita que Media Foundation tarde en abrir la cámara.
    os.environ.setdefault("OPENCV_VIDEOIO_MSMF_ENABLE_HW_TRANSFORMS", "0")
    parser = argparse.ArgumentParser(description="Webcam con efectos hacia una cámara virtual.")
    parser.add_argument("--camara", type=int, default=None, help="índice de la webcam (ver --listar)")
    parser.add_argument("--ancho", type=int, default=None)
    parser.add_argument("--alto", type=int, default=None)
    parser.add_argument("--fps", type=int, default=None)
    parser.add_argument("--listar", action="store_true", help="mostrar cámaras disponibles y salir")
    parser.add_argument("--sin-virtual", action="store_true", help="no enviar a la cámara virtual")
    opciones = parser.parse_args()

    if opciones.listar:
        from camara import es_virtual, nombres_camaras
        for i, nombre in enumerate(nombres_camaras()):
            print(f"  [{i}] {nombre}{'  (virtual)' if es_virtual(nombre) else ''}")
        return 0

    if sys.platform == "win32":
        # Para que Windows muestre el ícono de VirdCam en la barra de tareas.
        import ctypes
        ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("VirdCam.App")

    from PySide6.QtGui import QFont
    from PySide6.QtWidgets import QApplication, QMessageBox

    from estilo import FUENTE, QSS

    app = QApplication(sys.argv)
    app.setApplicationName("VirdCam")
    app.setFont(QFont(FUENTE, 10))
    app.setStyle("Fusion")
    app.setStyleSheet(QSS)

    def error_no_controlado(tipo, valor, tb):
        texto = "".join(traceback.format_exception(tipo, valor, tb))
        print(texto, file=sys.stderr)
        QMessageBox.critical(None, "VirdCam: error inesperado", f"{valor}\n\nEl detalle completo quedó en virdcam.log (o en la consola).")

    sys.excepthook = error_no_controlado

    from interfaz import VentanaPrincipal

    ventana = VentanaPrincipal(opciones)
    ventana.show()
    return app.exec()


if __name__ == "__main__":
    sys.exit(main())
