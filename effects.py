"""Efectos de video para VirdCam.

Cada efecto recibe un frame BGR (uint8) y una intensidad entre 0.0 y 1.0,
y devuelve un frame BGR nuevo del mismo tamaño (nunca modifica el original).

Para agregar un efecto nuevo: escribe una función `mi_efecto(frame, s)` y
añádela a la lista EFECTOS al final del archivo con una tecla libre.
"""
from __future__ import annotations

import time
from dataclasses import dataclass
from typing import Callable

import cv2
import numpy as np

from fondos import fondo_borroso, fondo_virtual

_rng = np.random.default_rng()


def _mezclar(original: np.ndarray, procesado: np.ndarray, s: float) -> np.ndarray:
    """Mezcla el frame procesado con el original según la intensidad."""
    if s >= 0.99:
        return procesado
    return cv2.addWeighted(procesado, s, original, 1.0 - s, 0)


def _lut_niveles(niveles: int) -> np.ndarray:
    paso = 256 // niveles
    valores = (np.arange(256) // paso) * paso + paso // 2
    return np.clip(valores, 0, 255).astype(np.uint8)


# --------------------------------------------------------------------------
# Efectos
# --------------------------------------------------------------------------

def espejo(frame, s):
    return cv2.flip(frame, 1)


def belleza(frame, s):
    """Suaviza la piel con un filtro bilateral (calculado a media resolución)."""
    h, w = frame.shape[:2]
    chico = cv2.resize(frame, (w // 2, h // 2), interpolation=cv2.INTER_AREA)
    suave = cv2.bilateralFilter(chico, 9, 40, 9)
    suave = cv2.resize(suave, (w, h), interpolation=cv2.INTER_LINEAR)
    return _mezclar(frame, suave, 0.25 + 0.75 * s)


def calido(frame, s):
    b, g, r = cv2.split(frame)
    r = cv2.add(r, int(45 * s))
    g = cv2.add(g, int(10 * s))
    b = cv2.subtract(b, int(35 * s))
    return cv2.merge([b, g, r])


def frio(frame, s):
    b, g, r = cv2.split(frame)
    b = cv2.add(b, int(45 * s))
    r = cv2.subtract(r, int(35 * s))
    return cv2.merge([b, g, r])


def gris(frame, s):
    g = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
    return _mezclar(frame, cv2.cvtColor(g, cv2.COLOR_GRAY2BGR), s)


# Matriz sepia clásica, reordenada para BGR.
_SEPIA = np.array(
    [[0.131, 0.534, 0.272],
     [0.168, 0.686, 0.349],
     [0.189, 0.769, 0.393]],
    dtype=np.float32,
)


def sepia(frame, s):
    return _mezclar(frame, cv2.transform(frame, _SEPIA), s)


def termica(frame, s):
    g = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
    return _mezclar(frame, cv2.applyColorMap(g, cv2.COLORMAP_JET), s)


def negativo(frame, s):
    return _mezclar(frame, cv2.bitwise_not(frame), s)


def solarizar(frame, s):
    """Invierte los tonos más claros que un umbral (efecto Sabattier).

    Curva en forma de tienda: sube de 0 a 255 hasta el umbral y luego baja,
    así no hay saltos bruscos. s alto = umbral bajo = más zonas invertidas.
    """
    umbral = 230.0 - s * 170.0
    v = np.arange(256, dtype=np.float32)
    lut = np.where(v <= umbral, v * 255.0 / umbral, (255.0 - v) * 255.0 / (255.0 - umbral))
    return cv2.LUT(frame, np.clip(lut, 0, 255).astype(np.uint8))


def posterizar(frame, s):
    niveles = int(round(2 + (1.0 - s) * 6))  # s alto = menos colores
    return cv2.LUT(frame, _lut_niveles(niveles))


def caricatura(frame, s):
    h, w = frame.shape[:2]
    chico = cv2.resize(frame, (w // 3, h // 3), interpolation=cv2.INTER_AREA)
    for _ in range(2):
        chico = cv2.bilateralFilter(chico, 5, 60, 60)
    niveles = int(round(4 + (1.0 - s) * 8))
    chico = cv2.LUT(chico, _lut_niveles(niveles))
    color = cv2.resize(chico, (w, h), interpolation=cv2.INTER_LINEAR)

    gris_ = cv2.medianBlur(cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY), 5)
    bordes = cv2.adaptiveThreshold(
        gris_, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY, 9, 2 + int((1.0 - s) * 6)
    )
    return cv2.bitwise_and(color, color, mask=bordes)


def boceto(frame, s):
    gris_ = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
    k = 2 * int(5 + s * 20) + 1
    desenf = cv2.GaussianBlur(255 - gris_, (k, k), 0)
    dibujo = cv2.divide(gris_, 255 - desenf, scale=256)
    return cv2.cvtColor(dibujo, cv2.COLOR_GRAY2BGR)


def neon(frame, s):
    gris_ = cv2.GaussianBlur(cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY), (5, 5), 0)
    bordes = cv2.Canny(gris_, 40, 120)
    bordes = cv2.dilate(bordes, np.ones((2, 2), np.uint8))
    h, w = bordes.shape
    brillo = cv2.resize(bordes, (w // 4, h // 4), interpolation=cv2.INTER_AREA)
    brillo = cv2.resize(cv2.GaussianBlur(brillo, (0, 0), 1.5), (w, h), interpolation=cv2.INTER_LINEAR)
    mascara = cv2.addWeighted(bordes, 1.0, brillo, 2.5, 0)

    tono = int(time.time() * 40) % 180  # el color va cambiando con el tiempo
    color = cv2.cvtColor(np.uint8([[[tono, 255, 255]]]), cv2.COLOR_HSV2BGR)[0, 0]
    coloreado = cv2.merge([cv2.convertScaleAbs(mascara, alpha=float(c) / 255.0) for c in color])
    fondo = cv2.convertScaleAbs(frame, alpha=0.7 * (1.0 - s))
    return cv2.add(fondo, coloreado)


def pixelado(frame, s):
    h, w = frame.shape[:2]
    bloque = max(2, int(4 + s * 36))
    chico = cv2.resize(frame, (max(1, w // bloque), max(1, h // bloque)), interpolation=cv2.INTER_LINEAR)
    return cv2.resize(chico, (w, h), interpolation=cv2.INTER_NEAREST)


def desenfoque(frame, s):
    h, w = frame.shape[:2]
    chico = cv2.resize(frame, (w // 2, h // 2), interpolation=cv2.INTER_AREA)
    k = 2 * int(1 + s * 15) + 1
    chico = cv2.GaussianBlur(chico, (k, k), 0)
    return cv2.resize(chico, (w, h), interpolation=cv2.INTER_LINEAR)


def glitch(frame, s):
    h, w = frame.shape[:2]
    desp = int(2 + s * 18)
    b, g, r = cv2.split(frame)
    salida = cv2.merge([np.roll(b, -desp, axis=1), g, np.roll(r, desp, axis=1)])
    if _rng.random() < 0.2 + 0.5 * s:
        for _ in range(int(_rng.integers(1, 4 + int(s * 6)))):
            y = int(_rng.integers(0, h - 1))
            alto = int(_rng.integers(4, max(5, h // 12)))
            dx = int(_rng.integers(-w // 10, w // 10 + 1))
            salida[y:y + alto] = np.roll(salida[y:y + alto], dx, axis=1)
    return salida


_cache_ruido: dict[tuple[int, int], list[np.ndarray]] = {}


def _ruido(h, w):
    cuadros = _cache_ruido.get((h, w))
    if cuadros is None:
        cuadros = [
            cv2.cvtColor(_rng.integers(0, 50, (h, w), dtype=np.uint8), cv2.COLOR_GRAY2BGR)
            for _ in range(8)
        ]
        _cache_ruido.clear()
        _cache_ruido[(h, w)] = cuadros
    return cuadros[int(_rng.integers(0, len(cuadros)))]


def vhs(frame, s):
    h, w = frame.shape[:2]
    salida = cv2.GaussianBlur(frame, (3, 3), 0)
    b, g, r = cv2.split(salida)
    salida = cv2.merge([b, g, np.roll(r, int(1 + s * 4), axis=1)])
    # líneas de escaneo
    salida[::2] = (salida[::2] * (1.0 - 0.35 * s)).astype(np.uint8)
    # ruido (se precalculan unos cuantos cuadros y se van alternando)
    salida = cv2.add(salida, cv2.convertScaleAbs(_ruido(h, w), alpha=0.2 + s * 0.8))
    # banda de tracking que baja por la imagen
    banda = max(4, h // 25)
    y = int((time.time() * 90) % (h + banda)) - banda
    y0, y1 = max(0, y), min(h, y + banda)
    if y1 > y0:
        salida[y0:y1] = cv2.add(salida[y0:y1], (35, 35, 35, 0))
    return salida


_cache_vineta: dict[tuple[int, int, int], np.ndarray] = {}


def vineta(frame, s):
    h, w = frame.shape[:2]
    clave = (h, w, int(s * 20))
    mascara = _cache_vineta.get(clave)
    if mascara is None:
        kx = cv2.getGaussianKernel(w, w * 0.5)
        ky = cv2.getGaussianKernel(h, h * 0.5)
        m = ky @ kx.T
        m = (m / m.max()) ** (0.5 + 2.5 * s)
        mascara = cv2.merge([(m * 255).astype(np.uint8)] * 3)
        if len(_cache_vineta) > 64:
            _cache_vineta.clear()
        _cache_vineta[clave] = mascara
    return cv2.multiply(frame, mascara, scale=1.0 / 255.0)


# --------------------------------------------------------------------------
# Registro de efectos (el orden de esta lista es el orden en que se aplican)
# --------------------------------------------------------------------------

@dataclass(frozen=True)
class Efecto:
    tecla: str
    nombre: str
    funcion: Callable[[np.ndarray, float], np.ndarray]
    categoria: str
    descripcion: str = ""
    ajustable: bool = True
    grupo: str | None = None  # al activar un efecto se apagan los demás de su grupo


# Categorías en el orden en que se muestran en la interfaz: (clave, título, subtítulo)
CATEGORIAS = [
    ("ajustes", "Ajustes", "Correcciones suaves para verte mejor"),
    ("color", "Color", "Filtros de color para toda la imagen"),
    ("estilo", "Estilo", "Transforman la imagen en otra cosa"),
    ("retro", "Retro y glitch", "Texturas de video antiguo y fallas"),
]

EFECTOS: list[Efecto] = [
    Efecto("e", "Espejo", espejo, "ajustes", "Voltea la imagen horizontalmente", ajustable=False),
    Efecto("d", "Fondo borroso", fondo_borroso, "fondo", "Desenfoca lo que está detrás de ti", grupo="fondo"),
    Efecto("x", "Fondo virtual", fondo_virtual, "fondo", "Reemplaza tu fondo por una imagen", grupo="fondo"),
    Efecto("b", "Belleza", belleza, "ajustes", "Suaviza la piel"),
    Efecto("c", "Cálido", calido, "ajustes", "Tonos más naranjas"),
    Efecto("f", "Frío", frio, "ajustes", "Tonos más azules"),
    Efecto("1", "Gris", gris, "color", "Blanco y negro"),
    Efecto("2", "Sepia", sepia, "color", "Foto antigua"),
    Efecto("3", "Térmica", termica, "color", "Cámara de calor"),
    Efecto("4", "Invertido", negativo, "color", "Negativo: invierte todos los colores"),
    Efecto("s", "Solarizado", solarizar, "color", "Invierte solo los tonos claros"),
    Efecto("t", "Posterizado", posterizar, "color", "Pocos colores, estilo póster"),
    Efecto("5", "Caricatura", caricatura, "estilo", "Colores planos y contornos"),
    Efecto("6", "Boceto", boceto, "estilo", "Dibujo a lápiz"),
    Efecto("7", "Neón", neon, "estilo", "Bordes brillantes que cambian de color"),
    Efecto("8", "Pixelado", pixelado, "estilo", "Bloques de píxeles"),
    Efecto("9", "Desenfoque", desenfoque, "estilo", "Desenfoca toda la imagen"),
    Efecto("0", "Glitch", glitch, "retro", "Canales separados y cortes"),
    Efecto("v", "VHS", vhs, "retro", "Cinta de video de los 90"),
    Efecto("i", "Viñeta", vineta, "retro", "Oscurece las esquinas"),
]
