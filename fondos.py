"""Efectos de fondo para VirdCam: detecta tu silueta con MediaPipe y desenfoca
o reemplaza todo lo que está detrás de ti.

Los fondos virtuales salen de:
  - unos fondos generados (verde/azul chroma y degradados), y
  - cualquier imagen .jpg/.png/.webp que pongas en la carpeta `fondos/`.
"""
from __future__ import annotations

import threading
import time
import urllib.request
from pathlib import Path

import cv2
import numpy as np

from rutas import DATOS, RECURSOS

CARPETA = DATOS
CARPETA_MODELOS = RECURSOS / "modelos"
CARPETA_FONDOS = DATOS / "fondos"
URL_MODELOS = "https://storage.googleapis.com/mediapipe-models/image_segmenter/{0}/float16/latest/{0}.tflite"
EXTENSIONES = {".jpg", ".jpeg", ".png", ".webp", ".bmp"}


# --------------------------------------------------------------------------
# Segmentación de persona
# --------------------------------------------------------------------------

class Segmentador:
    """Devuelve una máscara float32 chica (0 = fondo, 1 = persona) del tamaño del modelo."""

    def __init__(self) -> None:
        self._segmentadores: dict[str, object] = {}
        self._mp = None
        self._fallo: str | None = None
        self._previa: np.ndarray | None = None
        self._ultimo_ts = 0
        self._lock = threading.Lock()

    def _modelo(self, nombre: str) -> Path:
        ruta = CARPETA_MODELOS / f"{nombre}.tflite"
        if not ruta.exists():
            CARPETA_MODELOS.mkdir(exist_ok=True)
            print(f"Descargando modelo de segmentación ({nombre})...")
            urllib.request.urlretrieve(URL_MODELOS.format(nombre), ruta)
        return ruta

    def _obtener(self, apaisado: bool):
        nombre = "selfie_segmenter_landscape" if apaisado else "selfie_segmenter"
        if nombre not in self._segmentadores:
            import mediapipe as mp
            from mediapipe.tasks import python as mp_tasks
            from mediapipe.tasks.python import vision

            self._mp = mp
            opciones = vision.ImageSegmenterOptions(
                base_options=mp_tasks.BaseOptions(model_asset_path=str(self._modelo(nombre))),
                running_mode=vision.RunningMode.VIDEO,
                output_confidence_masks=True,
                output_category_mask=False,
            )
            self._segmentadores[nombre] = vision.ImageSegmenter.create_from_options(opciones)
        return self._segmentadores[nombre]

    def mascara(self, frame: np.ndarray) -> np.ndarray | None:
        with self._lock:
            return self._mascara(frame)

    def precargar(self) -> None:
        """Carga el modelo antes de que se use, para que activar el fondo no dé un tirón."""
        self.mascara(np.zeros((720, 1280, 3), np.uint8))
        with self._lock:
            self._previa = None

    def _mascara(self, frame: np.ndarray) -> np.ndarray | None:
        if self._fallo:
            return None
        h, w = frame.shape[:2]
        apaisado = w / h > 1.3
        try:
            segmentador = self._obtener(apaisado)
        except Exception as e:  # sin mediapipe, sin internet para el modelo, etc.
            self._fallo = str(e)
            print(f"\nLos efectos de fondo no están disponibles: {e}")
            print("  Instala las dependencias de nuevo: .venv\\Scripts\\python -m pip install -r requirements.txt\n")
            return None

        # El modelo trabaja a 256x144 (apaisado) o 256x256: le pasamos el frame ya reducido.
        tam = (256, 144) if apaisado else (256, 256)
        chico = cv2.cvtColor(cv2.resize(frame, tam, interpolation=cv2.INTER_AREA), cv2.COLOR_BGR2RGB)
        ts = max(int(time.perf_counter() * 1000), self._ultimo_ts + 1)  # debe ir siempre en aumento
        self._ultimo_ts = ts
        imagen = self._mp.Image(image_format=self._mp.ImageFormat.SRGB, data=np.ascontiguousarray(chico))
        resultado = segmentador.segment_for_video(imagen, ts)
        m = resultado.confidence_masks[0].numpy_view().reshape(tam[1], tam[0]).astype(np.float32)

        # Suavizado en el tiempo para que el borde no tiemble entre cuadros.
        if self._previa is not None and self._previa.shape == m.shape:
            m = 0.65 * m + 0.35 * self._previa
        self._previa = m
        return m


    def cerrar(self) -> None:
        for segmentador in self._segmentadores.values():
            try:
                segmentador.close()
            except Exception:
                pass
        self._segmentadores.clear()


_segmentador = Segmentador()


def precargar() -> None:
    """Carga el modelo de segmentación en segundo plano."""
    threading.Thread(target=_segmentador.precargar, daemon=True).start()


def cerrar() -> None:
    """Libera el modelo de segmentación (llamar al salir)."""
    _segmentador.cerrar()


def _componer(persona: np.ndarray, fondo: np.ndarray, mascara: np.ndarray, suavidad: float) -> np.ndarray:
    """Pone a la persona sobre el fondo usando la máscara con bordes suavizados."""
    h, w = persona.shape[:2]
    # La máscara se prepara a media resolución (mucho más rápido) y luego se agranda.
    m = cv2.resize(mascara, (w // 2, h // 2), interpolation=cv2.INTER_LINEAR)
    # Contraste: borde más duro con suavidad baja, más difuminado con alta.
    pendiente = 12.0 - 9.0 * suavidad
    m = np.clip((m - 0.5) * pendiente + 0.5, 0.0, 1.0)
    m = cv2.GaussianBlur(m, (0, 0), max(0.5, h / 720 * (0.5 + 2.0 * suavidad)))
    m = cv2.resize(m, (w, h), interpolation=cv2.INTER_LINEAR)
    return cv2.blendLinear(persona, fondo, m, 1.0 - m)


# --------------------------------------------------------------------------
# Fondo borroso
# --------------------------------------------------------------------------

def fondo_borroso(frame, s):
    mascara = _segmentador.mascara(frame)
    if mascara is None:
        return frame
    h, w = frame.shape[:2]
    chico = cv2.resize(frame, (w // 4, h // 4), interpolation=cv2.INTER_AREA)
    k = 2 * int(2 + s * 12) + 1
    chico = cv2.GaussianBlur(chico, (k, k), 0)
    borroso = cv2.resize(chico, (w, h), interpolation=cv2.INTER_LINEAR)
    return _componer(frame, borroso, mascara, 0.4)


# --------------------------------------------------------------------------
# Fondo virtual
# --------------------------------------------------------------------------

def _degradado(arriba: tuple[int, int, int], abajo: tuple[int, int, int]):
    def generar(w: int, h: int) -> np.ndarray:
        t = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None, None]
        fila = np.array(arriba, np.float32) * (1 - t) + np.array(abajo, np.float32) * t
        return np.repeat(fila, w, axis=1).astype(np.uint8)
    return generar


def _solido(color: tuple[int, int, int]):
    def generar(w: int, h: int) -> np.ndarray:
        return np.full((h, w, 3), color, np.uint8)
    return generar


def _imagen(ruta: Path):
    def generar(w: int, h: int) -> np.ndarray | None:
        datos = np.fromfile(str(ruta), dtype=np.uint8)  # soporta rutas con acentos
        img = cv2.imdecode(datos, cv2.IMREAD_COLOR)
        if img is None:
            return None
        # Recorta para llenar la pantalla sin deformar ("cover").
        ih, iw = img.shape[:2]
        escala = max(w / iw, h / ih)
        img = cv2.resize(img, (max(w, round(iw * escala)), max(h, round(ih * escala))), interpolation=cv2.INTER_AREA)
        y = (img.shape[0] - h) // 2
        x = (img.shape[1] - w) // 2
        return img[y:y + h, x:x + w].copy()
    return generar


# Colores en BGR.
_FONDOS_INCLUIDOS = [
    ("Verde chroma", _solido((0, 177, 64))),
    ("Azul chroma", _solido((187, 71, 0))),
    ("Atardecer", _degradado((140, 60, 255), (60, 170, 255))),
    ("Noche", _degradado((60, 10, 20), (140, 40, 90))),
    ("Estudio", _degradado((70, 70, 70), (25, 25, 25))),
]

_lista_fondos: list[tuple[str, object]] = []
_indice_fondo = 0
_cache_fondo: dict[tuple[int, int, int], np.ndarray] = {}


def recargar_fondos() -> None:
    """Vuelve a leer la carpeta fondos/ (las imágenes del usuario van primero)."""
    global _lista_fondos, _indice_fondo
    CARPETA_FONDOS.mkdir(exist_ok=True)
    imagenes = sorted(p for p in CARPETA_FONDOS.iterdir() if p.suffix.lower() in EXTENSIONES)
    _lista_fondos = [(p.stem, _imagen(p)) for p in imagenes] + _FONDOS_INCLUIDOS
    _indice_fondo %= len(_lista_fondos)
    _cache_fondo.clear()


def siguiente_fondo() -> str:
    global _indice_fondo
    recargar_fondos()
    _indice_fondo = (_indice_fondo + 1) % len(_lista_fondos)
    return nombre_fondo()


def nombre_fondo() -> str:
    if not _lista_fondos:
        recargar_fondos()
    return _lista_fondos[_indice_fondo][0]


def _fondo_actual(w: int, h: int) -> np.ndarray:
    global _indice_fondo
    if not _lista_fondos:
        recargar_fondos()
    clave = (_indice_fondo, w, h)
    if clave not in _cache_fondo:
        img = _lista_fondos[_indice_fondo][1](w, h)
        if img is None:  # imagen dañada: la saltamos
            print(f"No pude abrir el fondo '{_lista_fondos[_indice_fondo][0]}', lo salto.")
            _indice_fondo = (_indice_fondo + 1) % len(_lista_fondos)
            return _fondo_actual(w, h)
        _cache_fondo.clear()
        _cache_fondo[clave] = img
    return _cache_fondo[clave]


def fondo_virtual(frame, s):
    mascara = _segmentador.mascara(frame)
    if mascara is None:
        return frame
    h, w = frame.shape[:2]
    return _componer(frame, _fondo_actual(w, h), mascara, s)


# --------------------------------------------------------------------------
# Funciones para la interfaz
# --------------------------------------------------------------------------

def lista_fondos() -> list[str]:
    recargar_fondos()
    return [nombre for nombre, _ in _lista_fondos]


def indice_fondo() -> int:
    return _indice_fondo


def seleccionar_fondo(indice: int) -> None:
    global _indice_fondo
    if not _lista_fondos:
        recargar_fondos()
    _indice_fondo = max(0, min(indice, len(_lista_fondos) - 1))


def miniatura(indice: int, ancho: int, alto: int) -> np.ndarray | None:
    if not _lista_fondos:
        recargar_fondos()
    if not 0 <= indice < len(_lista_fondos):
        return None
    return _lista_fondos[indice][1](ancho, alto)


def agregar_imagenes(rutas: list[str]) -> int:
    """Copia imágenes a la carpeta fondos/. Devuelve cuántas se agregaron."""
    import shutil

    CARPETA_FONDOS.mkdir(exist_ok=True)
    agregadas = 0
    for ruta in map(Path, rutas):
        if ruta.suffix.lower() not in EXTENSIONES or not ruta.is_file():
            continue
        destino = CARPETA_FONDOS / ruta.name
        if destino.resolve() != ruta.resolve():
            shutil.copy2(ruta, destino)
        agregadas += 1
    recargar_fondos()
    return agregadas
