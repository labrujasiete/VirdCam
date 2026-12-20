"""Acceso a las webcams con captura en un hilo aparte.

Se intenta primero Media Foundation (MSMF): con muchas webcams USB entrega 30 fps
en HD porque usa el formato comprimido MJPG automáticamente. DirectShow queda
como respaldo (y es el único que ve las cámaras virtuales como OBS Virtual Camera).
"""
from __future__ import annotations

import os

# Evita que Media Foundation tarde varios segundos en abrir la cámara.
os.environ.setdefault("OPENCV_VIDEOIO_MSMF_ENABLE_HW_TRANSFORMS", "0")

import threading  # noqa: E402
import time  # noqa: E402

import cv2  # noqa: E402
import numpy as np  # noqa: E402


def nombres_camaras() -> list[str]:
    """Nombres de las cámaras DirectShow (mismo orden que los índices de OpenCV)."""
    try:
        from pygrabber.dshow_graph import FilterGraph
        return list(FilterGraph().get_input_devices())
    except Exception:
        return []


def es_virtual(nombre: str) -> bool:
    n = nombre.lower()
    return any(palabra in n for palabra in ("virtual", "obs", "vtube", "snap camera", "xsplit"))


def elegir_camara_por_defecto(nombres: list[str] | None = None) -> int:
    for i, nombre in enumerate(nombres if nombres is not None else nombres_camaras()):
        if not es_virtual(nombre):
            return i
    return 0


def _indice_msmf(nombre: str | None) -> int | None:
    """Índice de la cámara en Media Foundation, buscándola por nombre."""
    if not nombre:
        return None
    try:
        from cv2_enumerate_cameras import enumerate_cameras
        for cam in enumerate_cameras(cv2.CAP_MSMF):
            if cam.name == nombre:
                return cam.index
    except Exception:
        pass
    return None


class ErrorCamara(RuntimeError):
    pass


class Captura:
    """Lee la webcam en un hilo aparte y avisa cada vez que llega un cuadro nuevo."""

    def __init__(self, indice: int, ancho: int, alto: int, fps: int, nombre: str | None = None):
        self.cap, self.sistema = self._abrir(indice, nombre, ancho, alto, fps)
        ok, frame = self.cap.read()
        if not ok:
            self.cap.release()
            raise ErrorCamara("La cámara se abrió pero no entrega imagen. ¿La está usando otro programa?")
        self.frame = frame
        self._numero = 0
        self._cond = threading.Condition()
        self._activo = True
        self._hilo = threading.Thread(target=self._bucle, daemon=True)
        self._hilo.start()

    @staticmethod
    def _abrir(indice: int, nombre: str | None, ancho: int, alto: int, fps: int):
        intentos = []
        msmf = _indice_msmf(nombre)
        if msmf is not None:
            intentos.append(("Media Foundation", msmf, cv2.CAP_MSMF, [
                cv2.CAP_PROP_FRAME_WIDTH, ancho, cv2.CAP_PROP_FRAME_HEIGHT, alto, cv2.CAP_PROP_FPS, fps,
            ]))
        intentos.append(("DirectShow", indice, cv2.CAP_DSHOW, [
            cv2.CAP_PROP_FOURCC, cv2.VideoWriter_fourcc(*"MJPG"),
            cv2.CAP_PROP_FRAME_WIDTH, ancho, cv2.CAP_PROP_FRAME_HEIGHT, alto, cv2.CAP_PROP_FPS, fps,
        ]))
        for sistema, idx, backend, parametros in intentos:
            cap = cv2.VideoCapture(idx, backend, parametros)
            if cap.isOpened():
                cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)
                return cap, sistema
            cap.release()
        raise ErrorCamara(
            "No se pudo abrir la cámara. Si OBS, TikTok LIVE Studio u otro programa la está "
            "usando, quítala de ahí y usa «OBS Virtual Camera» en su lugar."
        )

    @property
    def tamano(self) -> tuple[int, int]:
        return self.frame.shape[1], self.frame.shape[0]

    def _bucle(self) -> None:
        while self._activo:
            ok, frame = self.cap.read()
            if ok:
                with self._cond:
                    self.frame = frame
                    self._numero += 1
                    self._cond.notify_all()
            else:
                time.sleep(0.01)

    def esperar_cuadro(self, ultimo: int, espera: float = 0.5) -> tuple[np.ndarray | None, int]:
        """Espera un cuadro más nuevo que `ultimo`. Devuelve (cuadro o None, número)."""
        with self._cond:
            if self._numero == ultimo:
                self._cond.wait(espera)
            if self._numero == ultimo:
                return None, ultimo
            return self.frame, self._numero

    def leer(self) -> np.ndarray:
        with self._cond:
            return self.frame

    def cerrar(self) -> None:
        self._activo = False
        self._hilo.join(timeout=1)
        self.cap.release()
