"""Componentes de interfaz reutilizables de VirdCam."""
from __future__ import annotations

from PySide6.QtCore import (
    Property, QEasingCurve, QPropertyAnimation, QRectF, QSize, Qt, Signal,
)
from PySide6.QtGui import QColor, QImage, QPainter, QPainterPath, QPixmap
from PySide6.QtWidgets import (
    QAbstractButton, QButtonGroup, QFrame, QHBoxLayout, QLabel, QPushButton,
    QSizePolicy, QSlider, QStackedLayout, QToolButton, QVBoxLayout, QWidget,
)

from estilo import C, icono, pixmap, repulir


def etiqueta(texto: str, nombre: str | None = None, ajustar: bool = False) -> QLabel:
    lbl = QLabel(texto)
    if nombre:
        lbl.setObjectName(nombre)
    lbl.setWordWrap(ajustar)
    return lbl


def boton(texto: str, icono_nombre: str | None = None, variante: str | None = None,
          color_icono: str | None = None) -> QPushButton:
    b = QPushButton(texto)
    b.setCursor(Qt.CursorShape.PointingHandCursor)
    if variante:
        b.setProperty("variante", variante)
    if icono_nombre:
        b.setIcon(icono(icono_nombre, color_icono or ("#FFFFFF" if variante == "primario" else C["texto_2"]), 18))
        b.setIconSize(QSize(18, 18))
    return b


# --------------------------------------------------------------------------
# Interruptor (toggle switch) animado
# --------------------------------------------------------------------------

class Interruptor(QAbstractButton):
    def __init__(self, parent: QWidget | None = None):
        super().__init__(parent)
        self.setCheckable(True)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setFixedSize(40, 22)
        self._desliz = 0.0
        self._anim = QPropertyAnimation(self, b"desliz", self)
        self._anim.setDuration(140)
        self._anim.setEasingCurve(QEasingCurve.Type.OutCubic)
        self.toggled.connect(self._animar)

    def _get(self) -> float:
        return self._desliz

    def _set(self, valor: float) -> None:
        self._desliz = valor
        self.update()

    desliz = Property(float, _get, _set)

    def _animar(self, activo: bool) -> None:
        self._anim.stop()
        self._anim.setStartValue(self._desliz)
        self._anim.setEndValue(1.0 if activo else 0.0)
        self._anim.start()

    def fijar(self, activo: bool) -> None:
        """Cambia el estado sin emitir señales ni animar."""
        if self.isChecked() == activo:
            return  # ya está así (y quizá animándose): no cortar la animación
        self.blockSignals(True)
        self.setChecked(activo)
        self.blockSignals(False)
        self._anim.stop()
        self._set(1.0 if activo else 0.0)

    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        apagado, encendido = QColor(C["borde_fuerte"]), QColor(C["acento"])
        t = self._desliz
        pista = QColor(
            int(apagado.red() + (encendido.red() - apagado.red()) * t),
            int(apagado.green() + (encendido.green() - apagado.green()) * t),
            int(apagado.blue() + (encendido.blue() - apagado.blue()) * t),
        )
        if not self.isEnabled():
            pista.setAlpha(110)
        r = self.rect().adjusted(1, 1, -1, -1)
        p.setPen(Qt.PenStyle.NoPen)
        p.setBrush(pista)
        p.drawRoundedRect(r, r.height() / 2, r.height() / 2)
        d = r.height() - 6
        x = r.left() + 3 + (r.width() - d - 6) * t
        p.setBrush(QColor("#FFFFFF"))
        p.drawEllipse(QRectF(x, r.top() + 3, d, d))


# --------------------------------------------------------------------------
# Tarjeta de un efecto
# --------------------------------------------------------------------------

class FilaEfecto(QFrame):
    cambiado = Signal(str, bool)
    intensidad = Signal(str, float)

    def __init__(self, tecla: str, nombre: str, descripcion: str, ajustable: bool, etiqueta_slider="Intensidad"):
        super().__init__()
        self.setObjectName("efecto")
        self.tecla = tecla
        self.nombre = nombre
        self.descripcion = descripcion
        self.ajustable = ajustable
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setAttribute(Qt.WidgetAttribute.WA_StyledBackground, True)

        raiz = QVBoxLayout(self)
        raiz.setContentsMargins(14, 11, 12, 11)
        raiz.setSpacing(8)

        cab = QHBoxLayout()
        cab.setSpacing(10)
        textos = QVBoxLayout()
        textos.setSpacing(1)
        textos.addWidget(etiqueta(nombre, "efectoNombre"))
        if descripcion:
            textos.addWidget(etiqueta(descripcion, "efectoDesc"))
        cab.addLayout(textos, 1)
        kbd = etiqueta(tecla.upper(), "kbd")
        kbd.setAlignment(Qt.AlignmentFlag.AlignCenter)
        kbd.setFixedHeight(22)
        kbd.setToolTip(f"Atajo de teclado: {tecla.upper()}")
        cab.addWidget(kbd, 0, Qt.AlignmentFlag.AlignVCenter)
        self.interruptor = Interruptor()
        self.interruptor.setToolTip(f"Activar {nombre}")
        self.interruptor.toggled.connect(self._al_cambiar)
        cab.addWidget(self.interruptor, 0, Qt.AlignmentFlag.AlignVCenter)
        raiz.addLayout(cab)

        self.zona_slider = QWidget()
        self.zona_slider.setStyleSheet("background: transparent;")
        fila = QHBoxLayout(self.zona_slider)
        fila.setContentsMargins(0, 0, 0, 0)
        fila.setSpacing(10)
        fila.addWidget(etiqueta(etiqueta_slider, "valor"))
        self.slider = QSlider(Qt.Orientation.Horizontal)
        self.slider.setRange(0, 100)
        self.slider.setCursor(Qt.CursorShape.PointingHandCursor)
        self.slider.valueChanged.connect(self._al_mover)
        fila.addWidget(self.slider, 1)
        self.lbl_valor = etiqueta("50%", "valor")
        self.lbl_valor.setFixedWidth(36)
        self.lbl_valor.setAlignment(Qt.AlignmentFlag.AlignRight | Qt.AlignmentFlag.AlignVCenter)
        fila.addWidget(self.lbl_valor)
        raiz.addWidget(self.zona_slider)
        self.zona_slider.setVisible(False)

    def fijar(self, activo: bool, valor: float) -> None:
        self.interruptor.fijar(activo)
        self.slider.blockSignals(True)
        self.slider.setValue(int(round(valor * 100)))
        self.slider.blockSignals(False)
        self.lbl_valor.setText(f"{int(round(valor * 100))}%")
        self._refrescar(activo)

    def _refrescar(self, activo: bool) -> None:
        self.setProperty("activo", "true" if activo else "false")
        repulir(self)
        self.zona_slider.setVisible(activo and self.ajustable)

    def _al_cambiar(self, activo: bool) -> None:
        self._refrescar(activo)
        self.cambiado.emit(self.tecla, activo)

    def _al_mover(self, valor: int) -> None:
        self.lbl_valor.setText(f"{valor}%")
        self.intensidad.emit(self.tecla, valor / 100)

    def mousePressEvent(self, evento):
        # Clic en cualquier parte de la tarjeta (menos el slider) = encender/apagar.
        if evento.button() == Qt.MouseButton.LeftButton and not self.zona_slider.geometry().contains(evento.position().toPoint()):
            self.interruptor.toggle()
        super().mousePressEvent(evento)

    def coincide(self, texto: str) -> bool:
        texto = texto.strip().lower()
        return not texto or texto in self.nombre.lower() or texto in self.descripcion.lower()


# --------------------------------------------------------------------------
# Sección plegable
# --------------------------------------------------------------------------

class Seccion(QWidget):
    def __init__(self, titulo: str, subtitulo: str = ""):
        super().__init__()
        raiz = QVBoxLayout(self)
        raiz.setContentsMargins(0, 0, 0, 0)
        raiz.setSpacing(8)

        cab = QHBoxLayout()
        cab.setSpacing(6)
        self.boton = QPushButton(titulo.upper())
        self.boton.setObjectName("seccionCabecera")
        self.boton.setCursor(Qt.CursorShape.PointingHandCursor)
        self.boton.setIconSize(QSize(14, 14))
        self.boton.clicked.connect(self.alternar)
        if subtitulo:
            self.boton.setToolTip(subtitulo)
        cab.addWidget(self.boton)
        cab.addStretch(1)
        self.contador = etiqueta("", "contador")
        self.contador.setVisible(False)
        cab.addWidget(self.contador)
        raiz.addLayout(cab)

        self.contenido = QWidget()
        self.lista = QVBoxLayout(self.contenido)
        self.lista.setContentsMargins(0, 0, 0, 0)
        self.lista.setSpacing(8)
        raiz.addWidget(self.contenido)
        self._abierta = True
        self._icono()

    def _icono(self) -> None:
        self.boton.setIcon(icono("chev_abajo" if self._abierta else "chev_der", C["texto_2"], 14))

    def alternar(self) -> None:
        self._abierta = not self._abierta
        self.contenido.setVisible(self._abierta)
        self._icono()

    def abrir(self) -> None:
        if not self._abierta:
            self.alternar()

    def agregar(self, widget: QWidget) -> None:
        self.lista.addWidget(widget)

    def fijar_contador(self, n: int) -> None:
        self.contador.setText(f"{n} activo{'s' if n != 1 else ''}")
        self.contador.setVisible(n > 0)


# --------------------------------------------------------------------------
# Control segmentado
# --------------------------------------------------------------------------

class Segmentado(QFrame):
    cambiado = Signal(int)

    def __init__(self, opciones: list[str]):
        super().__init__()
        self.setObjectName("segmentado")
        fila = QHBoxLayout(self)
        fila.setContentsMargins(3, 3, 3, 3)
        fila.setSpacing(3)
        self.grupo = QButtonGroup(self)
        self.grupo.setExclusive(True)
        for i, texto in enumerate(opciones):
            b = QPushButton(texto)
            b.setObjectName("segmento")
            b.setCheckable(True)
            b.setCursor(Qt.CursorShape.PointingHandCursor)
            self.grupo.addButton(b, i)
            fila.addWidget(b, 1)
        self.grupo.idClicked.connect(self.cambiado.emit)

    def fijar(self, indice: int) -> None:
        self.grupo.button(indice).setChecked(True)


# --------------------------------------------------------------------------
# Miniatura de fondo
# --------------------------------------------------------------------------

def redondear(px: QPixmap, radio: float) -> QPixmap:
    salida = QPixmap(px.size())
    salida.fill(Qt.GlobalColor.transparent)
    p = QPainter(salida)
    p.setRenderHint(QPainter.RenderHint.Antialiasing)
    camino = QPainterPath()
    camino.addRoundedRect(QRectF(salida.rect()), radio, radio)
    p.setClipPath(camino)
    p.drawPixmap(0, 0, px)
    p.end()
    return salida


class Miniatura(QToolButton):
    ANCHO, ALTO = 84, 47

    def __init__(self, nombre: str, imagen_bgr):
        super().__init__()
        self.setObjectName("miniatura")
        self.setCheckable(True)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setToolTip(nombre)
        if imagen_bgr is not None:
            h, w = imagen_bgr.shape[:2]
            qimg = QImage(imagen_bgr.data, w, h, 3 * w, QImage.Format.Format_BGR888).copy()
            self.setIcon(redondear(QPixmap.fromImage(qimg), 7))
        self.setIconSize(QSize(self.ANCHO, self.ALTO))
        self.setFixedSize(self.ANCHO + 8, self.ALTO + 8)


# --------------------------------------------------------------------------
# Visor de video con estados (cargando / error)
# --------------------------------------------------------------------------

class Lienzo(QWidget):
    """Dibuja el último cuadro manteniendo la proporción, con esquinas redondeadas."""

    def __init__(self):
        super().__init__()
        self.imagen: QImage | None = None
        self.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Expanding)
        self.setMinimumSize(320, 180)

    def mostrar(self, imagen: QImage) -> None:
        self.imagen = imagen
        self.update()

    def rect_imagen(self) -> QRectF:
        if self.imagen is None:
            return QRectF()
        area = QRectF(self.rect()).adjusted(1, 1, -1, -1)
        iw, ih = self.imagen.width(), self.imagen.height()
        escala = min(area.width() / iw, area.height() / ih)
        w, h = iw * escala, ih * escala
        return QRectF(area.center().x() - w / 2, area.center().y() - h / 2, w, h)

    def paintEvent(self, _):
        if self.imagen is None:
            return
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setRenderHint(QPainter.RenderHint.SmoothPixmapTransform)
        destino = self.rect_imagen()
        camino = QPainterPath()
        camino.addRoundedRect(destino, 13, 13)
        p.setClipPath(camino)
        p.drawImage(destino, self.imagen)


class MarcoVideo(QFrame):
    reintentar = Signal()

    def __init__(self):
        super().__init__()
        self.setObjectName("marcoVideo")
        self.pila = QStackedLayout(self)
        self.pila.setContentsMargins(0, 0, 0, 0)

        self.lienzo = Lienzo()
        self.pila.addWidget(self.lienzo)

        self.estado = QWidget()
        self.estado.setStyleSheet("background: transparent;")
        col = QVBoxLayout(self.estado)
        col.setAlignment(Qt.AlignmentFlag.AlignCenter)
        col.setSpacing(10)
        self.icono_estado = QLabel()
        self.icono_estado.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.titulo_estado = etiqueta("", "estadoTitulo")
        self.titulo_estado.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.texto_estado = etiqueta("", "estadoTexto", ajustar=True)
        self.texto_estado.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.texto_estado.setMaximumWidth(460)
        self.boton_estado = boton("Reintentar", "refrescar", "primario")
        self.boton_estado.clicked.connect(self.reintentar.emit)
        col.addWidget(self.icono_estado)
        col.addWidget(self.titulo_estado)
        col.addWidget(self.texto_estado, 0, Qt.AlignmentFlag.AlignHCenter)
        col.addSpacing(6)
        col.addWidget(self.boton_estado, 0, Qt.AlignmentFlag.AlignHCenter)
        self.pila.addWidget(self.estado)
        self.mostrar_estado("camara", "Abriendo cámara…", "", con_boton=False)

    def mostrar_cuadro(self, imagen: QImage) -> None:
        if self.pila.currentWidget() is not self.lienzo:
            self.pila.setCurrentWidget(self.lienzo)
        self.lienzo.mostrar(imagen)

    def mostrar_estado(self, nombre_icono: str, titulo: str, texto: str, con_boton: bool = True,
                       color_icono: str | None = None) -> None:
        self.icono_estado.setPixmap(pixmap(nombre_icono, color_icono or C["texto_3"], 44))
        self.titulo_estado.setText(titulo)
        self.texto_estado.setText(texto)
        self.texto_estado.setVisible(bool(texto))
        self.boton_estado.setVisible(con_boton)
        self.lienzo.imagen = None
        self.pila.setCurrentWidget(self.estado)
