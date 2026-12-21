"""Motor de VirdCam: captura → efectos → cámara virtual, en un hilo aparte.

La interfaz se comunica con el motor por señales de Qt, así que nunca se congela
aunque un efecto tarde.
"""
from __future__ import annotations

import json
import threading
import time
from datetime import datetime
from pathlib import Path

import cv2
import numpy as np
from PySide6.QtCore import QObject, Signal
from PySide6.QtGui import QImage

from camara import Captura, ErrorCamara
from effects import EFECTOS

from rutas import DATOS, RECURSOS

CARPETA = RECURSOS          # ícono y recursos de solo lectura
ARCHIVO_CONFIG = DATOS / "config.json"
CARPETA_CAPTURAS = DATOS / "capturas"

AJUSTES_POR_DEFECTO = {
    "camara": None,          # nombre del dispositivo; None = primera webcam real
    "ancho": 1280,
    "alto": 720,
    "fps": 30,
    "salida_virtual": True,
    "espejo_vista": False,   # voltea solo la vista previa, no lo que se transmite
    "fondo": 0,
    "seccion": 0,
    "geometria": None,
}


# --------------------------------------------------------------------------
# Configuración
# --------------------------------------------------------------------------

def cargar_config() -> tuple[dict, dict]:
    """Devuelve (estado de efectos, ajustes de la app)."""
    efectos = {ef.tecla: {"activo": False, "intensidad": 0.5} for ef in EFECTOS}
    ajustes = dict(AJUSTES_POR_DEFECTO)
    if ARCHIVO_CONFIG.exists():
        try:
            datos = json.loads(ARCHIVO_CONFIG.read_text(encoding="utf-8"))
            for tecla, valores in datos.get("efectos", {}).items():
                if tecla in efectos:
                    efectos[tecla]["activo"] = bool(valores.get("activo", False))
                    efectos[tecla]["intensidad"] = float(np.clip(valores.get("intensidad", 0.5), 0, 1))
            for clave, valor in datos.get("app", {}).items():
                if clave in ajustes:
                    ajustes[clave] = valor
        except (OSError, ValueError, AttributeError, TypeError):
            print("Aviso: config.json está dañado, uso los valores por defecto.")
    # Solo un efecto de fondo a la vez.
    vistos: set[str] = set()
    for ef in EFECTOS:
        if ef.grupo and efectos[ef.tecla]["activo"]:
            if ef.grupo in vistos:
                efectos[ef.tecla]["activo"] = False
            vistos.add(ef.grupo)
    return efectos, ajustes


def guardar_config(efectos: dict, ajustes: dict) -> None:
    try:
        ARCHIVO_CONFIG.write_text(
            json.dumps({"efectos": efectos, "app": ajustes}, indent=2, ensure_ascii=False), encoding="utf-8"
        )
    except OSError as e:
        print(f"No se pudo guardar config.json: {e}")


def aplicar_efectos(frame: np.ndarray, efectos: dict) -> np.ndarray:
    salida = frame
    for ef in EFECTOS:
        datos = efectos[ef.tecla]
        if datos["activo"]:
            salida = ef.funcion(salida, datos["intensidad"])
    return np.ascontiguousarray(salida)


# --------------------------------------------------------------------------
# Motor
# --------------------------------------------------------------------------

class Motor(QObject):
    cuadro = Signal(QImage)
    estadisticas = Signal(float, int, int, float)   # fps, ancho, alto, ms de proceso por cuadro
    estado_camara = Signal(str, str)                # "abriendo" | "ok" | "error", mensaje
    estado_salida = Signal(str, str)                # "activa" | "inactiva" | "error", mensaje
    captura_guardada = Signal(str)

    def __init__(self, efectos: dict):
        super().__init__()
        self.efectos = efectos
        self.salida_virtual = True
        self.espejo_vista = False
        self._hilo: threading.Thread | None = None
        self._activo = False
        self._pedir_captura = False
        self._pendientes = 0
        self._lock = threading.Lock()

    # -- control desde la interfaz ------------------------------------------

    def iniciar(self, indice: int, ancho: int, alto: int, fps: int, nombre: str | None = None) -> None:
        self.detener()
        self._activo = True
        self._hilo = threading.Thread(target=self._bucle, args=(indice, ancho, alto, fps, nombre), daemon=True)
        self._hilo.start()

    def detener(self) -> None:
        self._activo = False
        if self._hilo:
            self._hilo.join(timeout=3)
            self._hilo = None

    def capturar(self) -> None:
        self._pedir_captura = True

    def cuadro_mostrado(self) -> None:
        with self._lock:
            self._pendientes = max(0, self._pendientes - 1)

    # -- hilo de trabajo -------------------------------------------------------

    def _abrir_virtual(self, ancho: int, alto: int, fps: int):
        try:
            import pyvirtualcam
            cam = pyvirtualcam.Camera(width=ancho, height=alto, fps=fps,
                                      fmt=pyvirtualcam.PixelFormat.BGR, backend="obs")
            self.estado_salida.emit("activa", cam.device)
            return cam
        except Exception as e:
            texto = (str(e) or "No se pudo abrir OBS Virtual Camera.") + (
                "\nRevisa que OBS Studio esté instalado y que «Iniciar cámara virtual» "
                "esté desactivado en OBS."
            )
            self.estado_salida.emit("error", texto)
            return None

    def _bucle(self, indice: int, ancho: int, alto: int, fps: int, nombre: str | None) -> None:
        self.estado_camara.emit("abriendo", "Abriendo cámara…")
        try:
            captura = Captura(indice, ancho, alto, fps, nombre)
        except ErrorCamara as e:
            self.estado_camara.emit("error", str(e))
            self.estado_salida.emit("inactiva", "Sin cámara")
            return
        ancho, alto = captura.tamano
        self.estado_camara.emit("ok", f"{ancho}×{alto} · {captura.sistema}")

        virtual = None
        quiso_virtual = None
        numero = -1
        cuadros, tiempo_proceso = 0, 0.0
        inicio_ventana = time.perf_counter()

        try:
            while self._activo:
                # Encender/apagar la cámara virtual según lo pida la interfaz.
                if self.salida_virtual != quiso_virtual:
                    quiso_virtual = self.salida_virtual
                    if quiso_virtual and virtual is None:
                        virtual = self._abrir_virtual(ancho, alto, fps)
                    elif not quiso_virtual:
                        if virtual:
                            virtual.close()
                            virtual = None
                        self.estado_salida.emit("inactiva", "Salida desactivada")

                # Se procesa cada cuadro justo cuando la cámara lo entrega: así no se
                # repiten ni se saltan cuadros y el movimiento se ve fluido.
                frame, numero = captura.esperar_cuadro(numero)
                if frame is None:
                    continue
                t0 = time.perf_counter()
                salida = aplicar_efectos(frame, self.efectos)
                if virtual:
                    virtual.send(salida)

                if self._pedir_captura:
                    self._pedir_captura = False
                    CARPETA_CAPTURAS.mkdir(exist_ok=True)
                    ruta = CARPETA_CAPTURAS / f"virdcam_{datetime.now():%Y%m%d_%H%M%S}.png"
                    cv2.imwrite(str(ruta), salida)
                    self.captura_guardada.emit(str(ruta))

                # Vista previa (si la interfaz va atrasada, se salta cuadros).
                with self._lock:
                    enviar = self._pendientes < 2
                    if enviar:
                        self._pendientes += 1
                if enviar:
                    vista = cv2.flip(salida, 1) if self.espejo_vista else salida
                    h, w = vista.shape[:2]
                    imagen = QImage(vista.data, w, h, 3 * w, QImage.Format.Format_BGR888).copy()
                    self.cuadro.emit(imagen)

                cuadros += 1
                tiempo_proceso += time.perf_counter() - t0
                ahora = time.perf_counter()
                if ahora - inicio_ventana >= 0.5:
                    self.estadisticas.emit(cuadros / (ahora - inicio_ventana), ancho, alto,
                                           tiempo_proceso / cuadros * 1000)
                    cuadros, tiempo_proceso, inicio_ventana = 0, 0.0, ahora
        finally:
            captura.cerrar()
            if virtual:
                virtual.close()
