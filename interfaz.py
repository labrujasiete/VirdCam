"""Ventana principal de VirdCam."""
from __future__ import annotations

import base64
import os
from pathlib import Path

from PySide6.QtCore import QByteArray, QSize, Qt, QTimer
from PySide6.QtGui import QAction, QActionGroup, QIcon, QImage, QKeySequence, QPixmap, QShortcut
from PySide6.QtWidgets import (
    QButtonGroup, QComboBox, QDialog, QFileDialog, QFrame, QGridLayout, QHBoxLayout, QInputDialog,
    QLabel, QLineEdit, QMainWindow, QMessageBox, QPushButton, QScrollArea, QSizePolicy, QSlider,
    QStackedWidget, QToolButton, QVBoxLayout, QWidget,
)

import fondos
import presets
from camara import elegir_camara_por_defecto, es_virtual, nombres_camaras
from componentes import (
    FilaEfecto, Interruptor, MarcoVideo, Miniatura, Seccion, Segmentado, boton, etiqueta,
)
from effects import CATEGORIAS, EFECTOS
from estilo import C, icono, pixmap, repulir
from motor import CARPETA, CARPETA_CAPTURAS, Motor, cargar_config, guardar_config

RESOLUCIONES = [(640, 480, "640 × 480"), (1280, 720, "1280 × 720  ·  HD"), (1920, 1080, "1920 × 1080  ·  Full HD")]
LISTA_FPS = [15, 24, 30, 60]
SECCIONES = [("efectos", "Efectos"), ("fondo", "Fondo"), ("camara", "Cámara"), ("salida", "Salida")]
POR_TECLA = {ef.tecla: ef for ef in EFECTOS}


def tarjeta() -> tuple[QFrame, QVBoxLayout]:
    marco = QFrame()
    marco.setObjectName("tarjeta")
    capa = QVBoxLayout(marco)
    capa.setContentsMargins(16, 14, 16, 16)
    capa.setSpacing(10)
    return marco, capa


def punto(color_hex: str) -> QLabel:
    p = QLabel()
    p.setFixedSize(9, 9)
    p.setStyleSheet(f"background: {color_hex}; border-radius: 4px;")
    return p


def abrir_carpeta(ruta: Path) -> None:
    ruta.mkdir(exist_ok=True)
    os.startfile(str(ruta))  # noqa: S606  (Windows)


class VentanaPrincipal(QMainWindow):
    def __init__(self, opciones):
        super().__init__()
        self.efectos, self.ajustes = cargar_config()
        if opciones.ancho:
            self.ajustes["ancho"], self.ajustes["alto"] = opciones.ancho, opciones.alto or self.ajustes["alto"]
        if opciones.fps:
            self.ajustes["fps"] = opciones.fps
        if opciones.sin_virtual:
            self.ajustes["salida_virtual"] = False
        self._indice_cli = opciones.camara

        self.motor = Motor(self.efectos)
        self.motor.salida_virtual = bool(self.ajustes["salida_virtual"])
        self.motor.espejo_vista = bool(self.ajustes["espejo_vista"])
        fondos.seleccionar_fondo(int(self.ajustes.get("fondo") or 0))

        self.setWindowTitle("VirdCam")
        self.setWindowIcon(QIcon(str(CARPETA / "virdcam.ico")))
        self.resize(1440, 880)
        self.setMinimumSize(1100, 680)

        self.filas: dict[str, FilaEfecto] = {}
        self.secciones: dict[str, Seccion] = {}
        self.camaras: list[str] = []
        self.presets: list[dict] = presets.cargar()

        self._construir_menu()
        self._construir()
        self._conectar_motor()
        self._atajos()

        geometria = self.ajustes.get("geometria")
        if geometria:
            self.restoreGeometry(QByteArray(base64.b64decode(geometria)))
        self.ir_a(int(self.ajustes.get("seccion") or 0))
        self.refrescar_efectos()
        QTimer.singleShot(0, self.iniciar_camara)
        QTimer.singleShot(2000, fondos.precargar)

    # ======================================================================
    # Construcción
    # ======================================================================

    def _construir_menu(self) -> None:
        barra = self.menuBar()

        m = barra.addMenu("&Archivo")
        self.acc_capturar = m.addAction(icono("capturar", C["texto_2"]), "Capturar imagen", self.capturar)
        self.acc_capturar.setShortcut(QKeySequence("P"))
        m.addAction(icono("carpeta", C["texto_2"]), "Abrir carpeta de capturas", lambda: abrir_carpeta(CARPETA_CAPTURAS))
        m.addSeparator()
        acc = m.addAction("Salir", self.close)
        acc.setShortcut(QKeySequence("Ctrl+Q"))

        m = barra.addMenu("&Efectos")
        acc = m.addAction(icono("quitar", C["texto_2"]), "Quitar todos los efectos", self.quitar_todos)
        acc.setShortcut(QKeySequence("R"))
        acc = m.addAction("Siguiente fondo virtual", self.siguiente_fondo)
        acc.setShortcut(QKeySequence("N"))
        m.addSeparator()
        acc = m.addAction(icono("guardar", C["texto_2"]), "Guardar preset…", self.guardar_preset)
        acc.setShortcut(QKeySequence("Ctrl+S"))
        self.menu_cargar_preset = m.addMenu("Cargar preset")
        self.menu_cargar_preset.aboutToShow.connect(self._llenar_menu_presets)
        self.menu_eliminar_preset = m.addMenu(icono("borrar", C["texto_2"]), "Eliminar preset")
        self.menu_eliminar_preset.aboutToShow.connect(self._llenar_menu_presets)

        m = barra.addMenu("&Ver")
        grupo = QActionGroup(self)
        self.acc_secciones = []
        for i, (_, titulo) in enumerate(SECCIONES):
            acc = m.addAction(titulo, lambda i=i: self.ir_a(i))
            acc.setCheckable(True)
            acc.setShortcut(QKeySequence(f"Ctrl+{i + 1}"))
            grupo.addAction(acc)
            self.acc_secciones.append(acc)
        m.addSeparator()
        self.acc_panel = m.addAction(icono("panel", C["texto_2"]), "Mostrar panel lateral")
        self.acc_panel.setCheckable(True)
        self.acc_panel.setChecked(True)
        self.acc_panel.setShortcut(QKeySequence("Ctrl+B"))
        self.acc_panel.toggled.connect(lambda v: self.panel.setVisible(v))
        self.acc_espejo = m.addAction("Vista previa en espejo")
        self.acc_espejo.setCheckable(True)
        self.acc_espejo.setChecked(bool(self.ajustes["espejo_vista"]))
        self.acc_espejo.toggled.connect(self.fijar_espejo_vista)

        m = barra.addMenu("&Salida")
        self.acc_virtual = m.addAction("Enviar a OBS Virtual Camera")
        self.acc_virtual.setCheckable(True)
        self.acc_virtual.setChecked(bool(self.ajustes["salida_virtual"]))
        self.acc_virtual.toggled.connect(self.fijar_salida_virtual)

        m = barra.addMenu("A&yuda")
        acc = m.addAction(icono("teclado", C["texto_2"]), "Atajos de teclado", self.mostrar_atajos)
        acc.setShortcut(QKeySequence("F1"))
        m.addAction("Acerca de VirdCam", self.acerca_de)

    def _construir(self) -> None:
        raiz = QWidget()
        raiz.setObjectName("raiz")
        fila = QHBoxLayout(raiz)
        fila.setContentsMargins(0, 0, 0, 0)
        fila.setSpacing(0)
        fila.addWidget(self._construir_nav())

        self.panel = QFrame()
        self.panel.setObjectName("panel")
        self.panel.setFixedWidth(372)
        capa = QVBoxLayout(self.panel)
        capa.setContentsMargins(0, 0, 0, 0)
        self.paginas = QStackedWidget()
        self.paginas.addWidget(self._pagina_efectos())
        self.paginas.addWidget(self._pagina_fondo())
        self.paginas.addWidget(self._pagina_camara())
        self.paginas.addWidget(self._pagina_salida())
        capa.addWidget(self.paginas)
        fila.addWidget(self.panel)

        fila.addWidget(self._construir_centro(), 1)
        self.setCentralWidget(raiz)

    # -- riel de navegación ----------------------------------------------------

    def _construir_nav(self) -> QWidget:
        nav = QFrame()
        nav.setObjectName("nav")
        nav.setFixedWidth(84)
        col = QVBoxLayout(nav)
        col.setContentsMargins(10, 16, 10, 14)
        col.setSpacing(6)

        logo = QLabel()
        logo.setPixmap(QIcon(str(CARPETA / "virdcam.ico")).pixmap(QSize(36, 36)))
        logo.setAlignment(Qt.AlignmentFlag.AlignCenter)
        logo.setToolTip("VirdCam")
        col.addWidget(logo)
        col.addSpacing(14)

        self.grupo_nav = QButtonGroup(self)
        self.grupo_nav.setExclusive(True)
        self.botones_nav: list[QToolButton] = []
        for i, (clave, titulo) in enumerate(SECCIONES):
            b = QToolButton()
            b.setObjectName("navBtn")
            b.setText(titulo)
            b.setCheckable(True)
            b.setCursor(Qt.CursorShape.PointingHandCursor)
            b.setToolButtonStyle(Qt.ToolButtonStyle.ToolButtonTextUnderIcon)
            b.setIconSize(QSize(22, 22))
            b.setFixedSize(64, 62)
            b.setToolTip(f"{titulo}  (Ctrl+{i + 1})")
            self.grupo_nav.addButton(b, i)
            self.botones_nav.append(b)
            col.addWidget(b, 0, Qt.AlignmentFlag.AlignHCenter)
        self.grupo_nav.idClicked.connect(self.ir_a)

        col.addStretch(1)
        ayuda = QToolButton()
        ayuda.setObjectName("navBtn")
        ayuda.setIcon(icono("teclado", C["texto_3"], 22))
        ayuda.setIconSize(QSize(22, 22))
        ayuda.setFixedSize(64, 44)
        ayuda.setCursor(Qt.CursorShape.PointingHandCursor)
        ayuda.setToolTip("Atajos de teclado  (F1)")
        ayuda.clicked.connect(self.mostrar_atajos)
        col.addWidget(ayuda, 0, Qt.AlignmentFlag.AlignHCenter)
        return nav

    def _iconos_nav(self) -> None:
        actual = self.paginas.currentIndex()
        for i, (clave, _) in enumerate(SECCIONES):
            self.botones_nav[i].setIcon(icono(clave, C["texto"] if i == actual else C["texto_3"], 22))

    def ir_a(self, indice: int) -> None:
        indice = max(0, min(indice, len(SECCIONES) - 1))
        self.paginas.setCurrentIndex(indice)
        self.botones_nav[indice].setChecked(True)
        self.acc_secciones[indice].setChecked(True)
        if not self.panel.isVisible():
            self.acc_panel.setChecked(True)
        self.ajustes["seccion"] = indice
        self._iconos_nav()

    # -- páginas del panel -------------------------------------------------------

    def _pagina(self, titulo: str, subtitulo: str) -> tuple[QWidget, QVBoxLayout, QVBoxLayout]:
        """Devuelve (página, cabecera, contenido desplazable)."""
        pagina = QWidget()
        col = QVBoxLayout(pagina)
        col.setContentsMargins(0, 0, 0, 0)
        col.setSpacing(0)

        cab = QVBoxLayout()
        cab.setContentsMargins(22, 22, 22, 12)
        cab.setSpacing(4)
        cab.addWidget(etiqueta(titulo, "tituloPanel"))
        cab.addWidget(etiqueta(subtitulo, "subtitulo", ajustar=True))
        col.addLayout(cab)

        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff)
        interior = QWidget()
        contenido = QVBoxLayout(interior)
        contenido.setContentsMargins(22, 6, 16, 22)
        contenido.setSpacing(14)
        scroll.setWidget(interior)
        col.addWidget(scroll, 1)
        return pagina, cab, contenido

    def _pagina_efectos(self) -> QWidget:
        pagina, cab, contenido = self._pagina("Efectos", "Combina los que quieras. Se aplican de arriba hacia abajo.")

        fila_presets = QHBoxLayout()
        fila_presets.setSpacing(6)
        self.combo_presets = QComboBox()
        self.combo_presets.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Fixed)
        self.combo_presets.setToolTip("Carga una combinación de efectos guardada  (Alt+1…9)")
        self.combo_presets.activated.connect(
            lambda i: self.cargar_preset(i - 1) if i > 0 else self._marcar_preset_actual())
        fila_presets.addWidget(self.combo_presets, 1)
        b = boton("", "guardar")
        b.setToolTip("Guardar los efectos activos como preset  (Ctrl+S)")
        b.clicked.connect(self.guardar_preset)
        fila_presets.addWidget(b)
        self.btn_borrar_preset = boton("", "borrar")
        self.btn_borrar_preset.setToolTip("Eliminar el preset elegido")
        self.btn_borrar_preset.clicked.connect(lambda: self.eliminar_preset(self.combo_presets.currentIndex() - 1))
        fila_presets.addWidget(self.btn_borrar_preset)
        cab.addSpacing(8)
        cab.addLayout(fila_presets)
        self._llenar_combo_presets()

        self.buscador = QLineEdit()
        self.buscador.setPlaceholderText("Buscar efecto…")
        self.buscador.addAction(icono("buscar", C["texto_3"], 18), QLineEdit.ActionPosition.LeadingPosition)
        self.buscador.setClearButtonEnabled(True)
        self.buscador.textChanged.connect(self.filtrar)
        cab.addSpacing(8)
        cab.addWidget(self.buscador)

        resumen = QHBoxLayout()
        self.lbl_resumen = etiqueta("", "pista")
        resumen.addWidget(self.lbl_resumen)
        resumen.addStretch(1)
        self.btn_quitar_panel = boton("Quitar todos", variante="enlace")
        self.btn_quitar_panel.clicked.connect(self.quitar_todos)
        resumen.addWidget(self.btn_quitar_panel)
        cab.addLayout(resumen)

        for clave, titulo, subtitulo in CATEGORIAS:
            seccion = Seccion(titulo, subtitulo)
            for ef in EFECTOS:
                if ef.categoria == clave:
                    fila = FilaEfecto(ef.tecla, ef.nombre, ef.descripcion, ef.ajustable)
                    fila.cambiado.connect(self.cambiar_efecto)
                    fila.intensidad.connect(self.cambiar_intensidad)
                    self.filas[ef.tecla] = fila
                    seccion.agregar(fila)
            self.secciones[clave] = seccion
            contenido.addWidget(seccion)

        self.lbl_sin_resultados = etiqueta("", "pista", ajustar=True)
        self.lbl_sin_resultados.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.lbl_sin_resultados.setVisible(False)
        contenido.addWidget(self.lbl_sin_resultados)
        contenido.addStretch(1)
        return pagina

    def _pagina_fondo(self) -> QWidget:
        pagina, cab, contenido = self._pagina("Fondo", "VirdCam detecta tu silueta y cambia lo que hay detrás de ti.")

        self.seg_fondo = Segmentado(["Ninguno", "Borroso", "Virtual"])
        self.seg_fondo.cambiado.connect(self.cambiar_modo_fondo)
        contenido.addWidget(self.seg_fondo)

        marco, capa = tarjeta()
        fila = QHBoxLayout()
        self.lbl_intensidad_fondo = etiqueta("Desenfoque", "etiqueta")
        fila.addWidget(self.lbl_intensidad_fondo)
        fila.addStretch(1)
        self.lbl_valor_fondo = etiqueta("50%", "valor")
        fila.addWidget(self.lbl_valor_fondo)
        capa.addLayout(fila)
        self.slider_fondo = QSlider(Qt.Orientation.Horizontal)
        self.slider_fondo.setRange(0, 100)
        self.slider_fondo.setCursor(Qt.CursorShape.PointingHandCursor)
        self.slider_fondo.valueChanged.connect(self.cambiar_intensidad_fondo)
        capa.addWidget(self.slider_fondo)
        self.lbl_pista_fondo = etiqueta("", "pista", ajustar=True)
        capa.addWidget(self.lbl_pista_fondo)
        self.tarjeta_intensidad = marco
        contenido.addWidget(marco)

        marco, capa = tarjeta()
        fila = QHBoxLayout()
        fila.addWidget(etiqueta("Imagen de fondo", "etiqueta"))
        fila.addStretch(1)
        self.lbl_nombre_fondo = etiqueta("", "valor")
        fila.addWidget(self.lbl_nombre_fondo)
        capa.addLayout(fila)
        self.rejilla_fondos = QGridLayout()
        self.rejilla_fondos.setSpacing(6)
        self.rejilla_fondos.setContentsMargins(0, 0, 0, 0)
        capa.addLayout(self.rejilla_fondos)
        self.grupo_fondos = QButtonGroup(self)
        self.grupo_fondos.setExclusive(True)
        self.grupo_fondos.idClicked.connect(self.elegir_fondo)
        botones = QHBoxLayout()
        b = boton("Agregar imágenes", "mas")
        b.clicked.connect(self.agregar_fondos)
        botones.addWidget(b, 1)
        b = boton("", "carpeta")
        b.setToolTip("Abrir la carpeta de fondos")
        b.clicked.connect(lambda: abrir_carpeta(fondos.CARPETA_FONDOS))
        botones.addWidget(b)
        capa.addLayout(botones)
        capa.addWidget(etiqueta("Los fondos verde y azul sirven para el filtro «Clave de croma» de OBS.", "pista", ajustar=True))
        self.tarjeta_imagenes = marco
        contenido.addWidget(marco)

        contenido.addWidget(etiqueta(
            "Consejo: funciona mejor con buena luz y con un fondo que no se parezca a tu ropa o a tu pelo.",
            "pista", ajustar=True))
        contenido.addStretch(1)
        self.construir_miniaturas()
        return pagina

    def _pagina_camara(self) -> QWidget:
        pagina, _, contenido = self._pagina("Cámara", "Elige qué webcam usar y con qué calidad.")

        marco, capa = tarjeta()
        capa.addWidget(etiqueta("Dispositivo", "etiqueta"))
        fila = QHBoxLayout()
        self.combo_camara = QComboBox()
        self.combo_camara.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Fixed)
        fila.addWidget(self.combo_camara, 1)
        b = QPushButton()
        b.setIcon(icono("refrescar", C["texto_2"], 18))
        b.setToolTip("Volver a buscar cámaras")
        b.setCursor(Qt.CursorShape.PointingHandCursor)
        b.clicked.connect(self.actualizar_lista_camaras)
        fila.addWidget(b)
        capa.addLayout(fila)

        capa.addSpacing(4)
        capa.addWidget(etiqueta("Resolución", "etiqueta"))
        self.combo_resolucion = QComboBox()
        for w, h, texto in RESOLUCIONES:
            self.combo_resolucion.addItem(texto, (w, h))
        capa.addWidget(self.combo_resolucion)

        capa.addSpacing(4)
        capa.addWidget(etiqueta("Cuadros por segundo", "etiqueta"))
        self.combo_fps = QComboBox()
        for f in LISTA_FPS:
            self.combo_fps.addItem(f"{f} fps", f)
        capa.addWidget(self.combo_fps)
        contenido.addWidget(marco)

        marco, capa = tarjeta()
        fila = QHBoxLayout()
        fila.setSpacing(8)
        self.punto_camara = punto(C["texto_3"])
        fila.addWidget(self.punto_camara)
        self.lbl_estado_camara = etiqueta("Sin iniciar", "etiqueta")
        fila.addWidget(self.lbl_estado_camara, 1)
        capa.addLayout(fila)
        self.lbl_detalle_camara = etiqueta("", "pista", ajustar=True)
        capa.addWidget(self.lbl_detalle_camara)
        contenido.addWidget(marco)

        contenido.addWidget(etiqueta(
            "Una webcam solo la puede usar un programa a la vez. Si aquí no abre, quítala de OBS o de "
            "TikTok LIVE Studio y en ellos usa «OBS Virtual Camera».", "pista", ajustar=True))
        contenido.addStretch(1)

        self.actualizar_lista_camaras(reiniciar=False)
        self._seleccionar_combo(self.combo_resolucion, (self.ajustes["ancho"], self.ajustes["alto"]))
        self._seleccionar_combo(self.combo_fps, self.ajustes["fps"])
        self.combo_camara.activated.connect(lambda _: self.iniciar_camara())
        self.combo_resolucion.activated.connect(lambda _: self.iniciar_camara())
        self.combo_fps.activated.connect(lambda _: self.iniciar_camara())
        return pagina

    def _pagina_salida(self) -> QWidget:
        pagina, _, contenido = self._pagina("Salida", "Cómo llega tu imagen a OBS, TikTok LIVE Studio y otras apps.")

        marco, capa = tarjeta()
        fila = QHBoxLayout()
        col = QVBoxLayout()
        col.setSpacing(2)
        col.addWidget(etiqueta("Enviar a OBS Virtual Camera", "efectoNombre"))
        col.addWidget(etiqueta("Otras apps verán tu imagen con efectos como una webcam.", "efectoDesc", ajustar=True))
        fila.addLayout(col, 1)
        self.int_virtual = Interruptor()
        self.int_virtual.fijar(bool(self.ajustes["salida_virtual"]))
        self.int_virtual.toggled.connect(self.acc_virtual.setChecked)
        fila.addWidget(self.int_virtual, 0, Qt.AlignmentFlag.AlignTop)
        capa.addLayout(fila)
        estado = QHBoxLayout()
        estado.setSpacing(8)
        self.punto_salida_panel = punto(C["texto_3"])
        estado.addWidget(self.punto_salida_panel)
        self.lbl_salida_panel = etiqueta("—", "valor", ajustar=True)
        estado.addWidget(self.lbl_salida_panel, 1)
        capa.addLayout(estado)
        contenido.addWidget(marco)

        marco, capa = tarjeta()
        fila = QHBoxLayout()
        col = QVBoxLayout()
        col.setSpacing(2)
        col.addWidget(etiqueta("Vista previa en espejo", "efectoNombre"))
        col.addWidget(etiqueta("Solo cambia lo que ves tú: la transmisión no se voltea.", "efectoDesc", ajustar=True))
        fila.addLayout(col, 1)
        self.int_espejo = Interruptor()
        self.int_espejo.fijar(bool(self.ajustes["espejo_vista"]))
        self.int_espejo.toggled.connect(self.acc_espejo.setChecked)
        fila.addWidget(self.int_espejo, 0, Qt.AlignmentFlag.AlignTop)
        capa.addLayout(fila)
        contenido.addWidget(marco)

        marco, capa = tarjeta()
        capa.addWidget(etiqueta("Cómo usarla", "etiqueta"))
        pasos = [
            ("OBS Studio", "Fuentes → + → Dispositivo de captura de video → OBS Virtual Camera. "
                           "No pulses «Iniciar cámara virtual» en OBS mientras VirdCam esté abierto."),
            ("TikTok LIVE Studio", "Agregar fuente → Cámara → OBS Virtual Camera. Si sale en negro, "
                                   "vuelve a elegirla con VirdCam ya abierto."),
        ]
        for titulo, texto in pasos:
            capa.addWidget(etiqueta(titulo, "efectoNombre"))
            capa.addWidget(etiqueta(texto, "efectoDesc", ajustar=True))
        contenido.addWidget(marco)

        b = boton("Abrir carpeta de capturas", "carpeta", "fantasma")
        b.clicked.connect(lambda: abrir_carpeta(CARPETA_CAPTURAS))
        contenido.addWidget(b, 0, Qt.AlignmentFlag.AlignLeft)
        contenido.addStretch(1)
        return pagina

    # -- zona central ----------------------------------------------------------

    def _construir_centro(self) -> QWidget:
        centro = QWidget()
        centro.setObjectName("centro")
        col = QVBoxLayout(centro)
        col.setContentsMargins(24, 18, 24, 20)
        col.setSpacing(14)

        cab = QHBoxLayout()
        cab.setSpacing(8)
        cab.addWidget(etiqueta("Vista previa", "tituloVideo"))
        cab.addStretch(1)
        self.aviso = etiqueta("", "aviso")
        self.aviso.setVisible(False)
        cab.addWidget(self.aviso)
        self.btn_aviso = boton("Abrir carpeta", variante="enlace")
        self.btn_aviso.setVisible(False)
        self.btn_aviso.clicked.connect(lambda: abrir_carpeta(CARPETA_CAPTURAS))
        cab.addWidget(self.btn_aviso)
        self.chip_resolucion = etiqueta("—", "chip")
        self.chip_resolucion.setToolTip("Resolución de la cámara")
        cab.addWidget(self.chip_resolucion)
        self.chip_fps = etiqueta("— fps", "chip")
        self.chip_fps.setToolTip("Cuadros por segundo procesados")
        cab.addWidget(self.chip_fps)
        col.addLayout(cab)

        self.video = MarcoVideo()
        self.video.reintentar.connect(self.iniciar_camara)
        col.addWidget(self.video, 1)

        barra = QFrame()
        barra.setObjectName("barraControl")
        fila = QHBoxLayout(barra)
        fila.setContentsMargins(16, 10, 10, 10)
        fila.setSpacing(10)
        self.punto_salida = punto(C["texto_3"])
        fila.addWidget(self.punto_salida)
        self.lbl_salida = etiqueta("Salida apagada", "etiqueta")
        fila.addWidget(self.lbl_salida)
        separador = QFrame()
        separador.setFixedSize(1, 22)
        separador.setStyleSheet(f"background: {C['borde_fuerte']};")
        fila.addSpacing(6)
        fila.addWidget(separador)
        fila.addSpacing(6)
        self.zona_chips = QHBoxLayout()
        self.zona_chips.setSpacing(6)
        fila.addLayout(self.zona_chips)
        fila.addStretch(1)
        self.btn_quitar = boton("Quitar efectos", "quitar", "fantasma")
        self.btn_quitar.setToolTip("Quitar todos los efectos  (R)")
        self.btn_quitar.clicked.connect(self.quitar_todos)
        fila.addWidget(self.btn_quitar)
        self.btn_capturar = boton("Capturar", "capturar", "primario")
        self.btn_capturar.setToolTip("Guardar una imagen de lo que se transmite  (P)")
        self.btn_capturar.clicked.connect(self.capturar)
        fila.addWidget(self.btn_capturar)
        col.addWidget(barra)
        return centro

    def _atajos(self) -> None:
        for ef in EFECTOS:
            atajo = QShortcut(QKeySequence(ef.tecla.upper()), self)
            atajo.activated.connect(lambda t=ef.tecla: self.cambiar_efecto(t, not self.efectos[t]["activo"]))
        for i in range(9):
            atajo = QShortcut(QKeySequence(f"Alt+{i + 1}"), self)
            atajo.activated.connect(lambda i=i: self.cargar_preset(i))

    # ======================================================================
    # Efectos
    # ======================================================================

    def cambiar_efecto(self, tecla: str, activo: bool) -> None:
        self.efectos[tecla]["activo"] = activo
        grupo = POR_TECLA[tecla].grupo
        if activo and grupo:
            for ef in EFECTOS:
                if ef.grupo == grupo and ef.tecla != tecla:
                    self.efectos[ef.tecla]["activo"] = False
        self.refrescar_efectos()

    def cambiar_intensidad(self, tecla: str, valor: float) -> None:
        self.efectos[tecla]["intensidad"] = round(valor, 2)
        self._marcar_preset_actual()

    def quitar_todos(self) -> None:
        for datos in self.efectos.values():
            datos["activo"] = False
        self.refrescar_efectos()

    def refrescar_efectos(self) -> None:
        """Sincroniza todos los controles con el estado actual de los efectos."""
        for tecla, fila in self.filas.items():
            datos = self.efectos[tecla]
            fila.fijar(datos["activo"], datos["intensidad"])
        for clave, seccion in self.secciones.items():
            seccion.fijar_contador(sum(
                1 for ef in EFECTOS if ef.categoria == clave and self.efectos[ef.tecla]["activo"]))

        activos = [ef for ef in EFECTOS if self.efectos[ef.tecla]["activo"]]
        n = len(activos)
        self.lbl_resumen.setText("Ningún efecto activo" if n == 0 else f"{n} efecto{'s' if n != 1 else ''} activo{'s' if n != 1 else ''}")
        self.btn_quitar_panel.setVisible(n > 0)
        self.btn_quitar.setEnabled(n > 0)

        # Chips de efectos activos en la barra inferior.
        while self.zona_chips.count():
            w = self.zona_chips.takeAt(0).widget()
            if w:
                w.deleteLater()
        if not activos:
            self.zona_chips.addWidget(etiqueta("Sin efectos", "pista"))
        visibles = 4
        for ef in activos[:visibles]:
            chip = QPushButton(ef.nombre)
            chip.setObjectName("chipEfecto")
            chip.setIcon(icono("x", C["texto_2"], 14))
            chip.setIconSize(QSize(14, 14))
            chip.setLayoutDirection(Qt.LayoutDirection.RightToLeft)
            chip.setCursor(Qt.CursorShape.PointingHandCursor)
            chip.setToolTip(f"Quitar {ef.nombre}")
            chip.clicked.connect(lambda _=False, t=ef.tecla: self.cambiar_efecto(t, False))
            self.zona_chips.addWidget(chip)
        if n > visibles:
            mas = etiqueta(f"+{n - visibles}", "chip")
            mas.setToolTip(", ".join(ef.nombre for ef in activos[visibles:]))
            self.zona_chips.addWidget(mas)

        self.refrescar_fondo()
        self._marcar_preset_actual()

    def filtrar(self, texto: str) -> None:
        hay = False
        for clave, seccion in self.secciones.items():
            visibles = 0
            for ef in EFECTOS:
                if ef.categoria == clave:
                    ok = self.filas[ef.tecla].coincide(texto)
                    self.filas[ef.tecla].setVisible(ok)
                    visibles += ok
            seccion.setVisible(visibles > 0)
            if visibles and texto:
                seccion.abrir()
            hay = hay or visibles > 0
        self.lbl_sin_resultados.setText(f"Ningún efecto coincide con «{texto.strip()}».")
        self.lbl_sin_resultados.setVisible(not hay)

    # ======================================================================
    # Presets
    # ======================================================================

    def _llenar_combo_presets(self) -> None:
        self.combo_presets.clear()
        self.combo_presets.addItem(icono("efectos", C["texto_3"], 16),
                                   "Presets guardados…" if self.presets else "Sin presets guardados")
        for i, p in enumerate(self.presets):
            n = len(p["efectos"])
            self.combo_presets.addItem(p["nombre"])
            detalle = ", ".join(POR_TECLA[t].nombre for t in p["efectos"]) or "Sin efectos"
            self.combo_presets.setItemData(i + 1, f"{detalle}{f'  (Alt+{i + 1})' if i < 9 else ''}",
                                           Qt.ItemDataRole.ToolTipRole)
        self._marcar_preset_actual()

    def _marcar_preset_actual(self) -> None:
        """Muestra en el selector el preset que coincide con lo que está activo ahora."""
        if not hasattr(self, "combo_presets"):
            return
        fondo = fondos.nombre_fondo()
        indice = next((i + 1 for i, p in enumerate(self.presets) if presets.coincide(p, self.efectos, fondo)), 0)
        self.combo_presets.setCurrentIndex(indice)
        self.btn_borrar_preset.setEnabled(indice > 0)

    def _llenar_menu_presets(self) -> None:
        for menu, accion in ((self.menu_cargar_preset, self.cargar_preset),
                             (self.menu_eliminar_preset, self.eliminar_preset)):
            menu.clear()
            if not self.presets:
                menu.addAction("Sin presets guardados").setEnabled(False)
            for i, p in enumerate(self.presets):
                acc = menu.addAction(p["nombre"], lambda i=i, f=accion: f(i))
                if menu is self.menu_cargar_preset and i < 9:
                    acc.setShortcut(QKeySequence(f"Alt+{i + 1}"))
                    acc.setShortcutContext(Qt.ShortcutContext.WidgetShortcut)  # el atajo real es global

    def _estilar(self, dialogo) -> None:
        dialogo.setStyleSheet(f"QDialog, QMessageBox, QInputDialog {{ background: {C['superficie']}; }}")

    def guardar_preset(self) -> None:
        activos = [ef for ef in EFECTOS if self.efectos[ef.tecla]["activo"]]
        if not activos:
            self.mostrar_aviso("Activa al menos un efecto para guardar un preset")
            return
        actual = self.combo_presets.currentIndex()
        sugerido = self.presets[actual - 1]["nombre"] if actual > 0 else " + ".join(ef.nombre for ef in activos[:3])

        dialogo = QInputDialog(self)
        self._estilar(dialogo)
        dialogo.setWindowTitle("Guardar preset")
        dialogo.setLabelText("Nombre del preset:\n" + ", ".join(ef.nombre for ef in activos))
        dialogo.setTextValue(sugerido)
        dialogo.setOkButtonText("Guardar")
        dialogo.setCancelButtonText("Cancelar")
        if not dialogo.exec():
            return
        nombre = dialogo.textValue().strip()
        if not nombre:
            return

        nuevo = presets.desde_estado(nombre, self.efectos, fondos.nombre_fondo())
        existente = next((i for i, p in enumerate(self.presets) if p["nombre"].lower() == nombre.lower()), None)
        if existente is not None:
            caja = QMessageBox(QMessageBox.Icon.Question, "Guardar preset",
                               f"Ya existe un preset llamado «{self.presets[existente]['nombre']}». ¿Reemplazarlo?",
                               QMessageBox.StandardButton.Yes | QMessageBox.StandardButton.No, self)
            self._estilar(caja)
            if caja.exec() != QMessageBox.StandardButton.Yes:
                return
            self.presets[existente] = nuevo
        else:
            self.presets.append(nuevo)
        presets.guardar(self.presets)
        self._llenar_combo_presets()
        self.mostrar_aviso(f"Preset «{nombre}» guardado")

    def cargar_preset(self, indice: int) -> None:
        if not 0 <= indice < len(self.presets):
            return
        p = self.presets[indice]
        for tecla, datos in self.efectos.items():
            datos["activo"] = tecla in p["efectos"]
            if datos["activo"]:
                datos["intensidad"] = p["efectos"][tecla]
        if p.get("fondo"):
            nombres = fondos.lista_fondos()
            if p["fondo"] in nombres:
                fondos.seleccionar_fondo(nombres.index(p["fondo"]))
                self.ajustes["fondo"] = fondos.indice_fondo()
        self.refrescar_efectos()
        self.mostrar_aviso(f"Preset «{p['nombre']}» cargado")

    def eliminar_preset(self, indice: int) -> None:
        if not 0 <= indice < len(self.presets):
            return
        nombre = self.presets[indice]["nombre"]
        caja = QMessageBox(QMessageBox.Icon.Question, "Eliminar preset", f"¿Eliminar el preset «{nombre}»?",
                           QMessageBox.StandardButton.Yes | QMessageBox.StandardButton.No, self)
        self._estilar(caja)
        if caja.exec() != QMessageBox.StandardButton.Yes:
            return
        del self.presets[indice]
        presets.guardar(self.presets)
        self._llenar_combo_presets()
        self.mostrar_aviso(f"Preset «{nombre}» eliminado")

    # ======================================================================
    # Fondo
    # ======================================================================

    def _modo_fondo(self) -> int:
        if self.efectos["d"]["activo"]:
            return 1
        if self.efectos["x"]["activo"]:
            return 2
        return 0

    def refrescar_fondo(self) -> None:
        modo = self._modo_fondo()
        self.seg_fondo.fijar(modo)
        tecla = "x" if modo == 2 else "d"
        valor = self.efectos[tecla]["intensidad"]
        self.slider_fondo.blockSignals(True)
        self.slider_fondo.setValue(int(round(valor * 100)))
        self.slider_fondo.blockSignals(False)
        self.lbl_valor_fondo.setText(f"{int(round(valor * 100))}%")
        self.lbl_intensidad_fondo.setText("Suavidad del borde" if modo == 2 else "Desenfoque")
        self.lbl_pista_fondo.setText({
            0: "Elige «Borroso» o «Virtual» para empezar.",
            1: "Cuánto se desenfoca lo que está detrás de ti.",
            2: "Bajo = recorte nítido. Alto = borde más difuminado.",
        }[modo])
        self.slider_fondo.setEnabled(modo != 0)
        self.tarjeta_imagenes.setEnabled(modo == 2)
        self.tarjeta_imagenes.setToolTip("" if modo == 2 else "Elige «Virtual» para usar una imagen de fondo")
        self.lbl_nombre_fondo.setText(fondos.nombre_fondo())
        boton_fondo = self.grupo_fondos.button(fondos.indice_fondo())
        if boton_fondo:
            boton_fondo.setChecked(True)

    def cambiar_modo_fondo(self, modo: int) -> None:
        self.efectos["d"]["activo"] = modo == 1
        self.efectos["x"]["activo"] = modo == 2
        self.refrescar_efectos()

    def cambiar_intensidad_fondo(self, valor: int) -> None:
        tecla = "x" if self._modo_fondo() == 2 else "d"
        self.efectos[tecla]["intensidad"] = valor / 100
        self.lbl_valor_fondo.setText(f"{valor}%")
        self._marcar_preset_actual()

    def construir_miniaturas(self) -> None:
        for b in self.grupo_fondos.buttons():
            self.grupo_fondos.removeButton(b)
            b.deleteLater()
        for i, nombre in enumerate(fondos.lista_fondos()):
            mini = Miniatura(nombre, fondos.miniatura(i, Miniatura.ANCHO, Miniatura.ALTO))
            self.grupo_fondos.addButton(mini, i)
            self.rejilla_fondos.addWidget(mini, i // 3, i % 3)

    def elegir_fondo(self, indice: int) -> None:
        fondos.seleccionar_fondo(indice)
        self.ajustes["fondo"] = indice
        self.refrescar_fondo()
        self._marcar_preset_actual()

    def siguiente_fondo(self) -> None:
        fondos.siguiente_fondo()
        self.ajustes["fondo"] = fondos.indice_fondo()
        self.construir_miniaturas()
        self.refrescar_fondo()
        self.mostrar_aviso(f"Fondo: {fondos.nombre_fondo()}")

    def agregar_fondos(self) -> None:
        rutas, _ = QFileDialog.getOpenFileNames(
            self, "Agregar imágenes de fondo", str(Path.home() / "Pictures"),
            "Imágenes (*.jpg *.jpeg *.png *.webp *.bmp)")
        if not rutas:
            return
        n = fondos.agregar_imagenes(rutas)
        self.construir_miniaturas()
        fondos.seleccionar_fondo(0)
        self.ajustes["fondo"] = 0
        if self._modo_fondo() != 2:
            self.cambiar_modo_fondo(2)
        self.refrescar_fondo()
        self.mostrar_aviso(f"{n} imagen{'es' if n != 1 else ''} agregada{'s' if n != 1 else ''}")

    # ======================================================================
    # Cámara y salida
    # ======================================================================

    @staticmethod
    def _seleccionar_combo(combo: QComboBox, dato) -> None:
        normalizar = lambda v: list(v) if isinstance(v, (list, tuple)) else v  # noqa: E731
        for i in range(combo.count()):
            if normalizar(combo.itemData(i)) == normalizar(dato):
                combo.setCurrentIndex(i)
                return

    def actualizar_lista_camaras(self, reiniciar: bool = True) -> None:
        # Recordar la cámara elegida por su nombre (los números pueden cambiar).
        actual = self.ajustes.get("camara")
        if self.combo_camara.count() and self.camaras:
            i = self.combo_camara.currentData() or 0
            actual = self.camaras[i] if i < len(self.camaras) else actual
        self.camaras = nombres_camaras()
        self.combo_camara.clear()
        if not self.camaras:
            self.combo_camara.addItem("Cámara 0", 0)
            self.combo_camara.addItem("Cámara 1", 1)
        for i, nombre in enumerate(self.camaras):
            texto = f"{nombre}  (virtual)" if es_virtual(nombre) else nombre
            self.combo_camara.addItem(texto, i)
            if es_virtual(nombre):
                self.combo_camara.setItemData(i, "Es una cámara virtual: usarla como entrada puede crear un bucle.",
                                              Qt.ItemDataRole.ToolTipRole)
        # Elegir: índice de la línea de comandos > nombre guardado > primera webcam real.
        if self._indice_cli is not None:
            indice = self._indice_cli
            self._indice_cli = None
        elif actual in self.camaras:
            indice = self.camaras.index(actual)
        else:
            indice = elegir_camara_por_defecto(self.camaras)
        self.combo_camara.setCurrentIndex(max(0, min(indice, self.combo_camara.count() - 1)))
        if reiniciar:
            self.iniciar_camara()

    def iniciar_camara(self) -> None:
        indice = self.combo_camara.currentData() or 0
        ancho, alto = self.combo_resolucion.currentData()
        fps = self.combo_fps.currentData()
        self.ajustes.update(
            camara=self.camaras[indice] if indice < len(self.camaras) else None,
            ancho=ancho, alto=alto, fps=fps,
        )
        self.video.mostrar_estado("camara", "Abriendo cámara…", self.combo_camara.currentText(), con_boton=False)
        self.chip_fps.setText("— fps")
        self.motor.iniciar(indice, ancho, alto, fps, self.ajustes["camara"])

    def _conectar_motor(self) -> None:
        self.motor.cuadro.connect(self._al_cuadro)
        self.motor.estadisticas.connect(self._al_estadisticas)
        self.motor.estado_camara.connect(self._al_estado_camara)
        self.motor.estado_salida.connect(self._al_estado_salida)
        self.motor.captura_guardada.connect(self._al_captura)

    def _al_cuadro(self, imagen: QImage) -> None:
        self.video.mostrar_cuadro(imagen)
        self.motor.cuadro_mostrado()

    def _al_estadisticas(self, fps: float, ancho: int, alto: int, ms: float) -> None:
        self.chip_fps.setText(f"{fps:.0f} fps")
        self.chip_fps.setToolTip(f"Cuadros por segundo que entrega la cámara.\nLos efectos tardan {ms:.0f} ms por cuadro.")
        self.chip_resolucion.setText(f"{ancho} × {alto}")

    def _al_estado_camara(self, tipo: str, mensaje: str) -> None:
        nombre = self.combo_camara.currentText()
        if tipo == "error":
            self.video.mostrar_estado("camara_off", "No se pudo abrir la cámara", mensaje, color_icono=C["error"])
            self.punto_camara.setStyleSheet(f"background: {C['error']}; border-radius: 4px;")
            self.lbl_estado_camara.setText("No se pudo abrir")
            self.lbl_detalle_camara.setText(mensaje)
            self.chip_resolucion.setText("—")
            self.chip_fps.setText("— fps")
        elif tipo == "ok":
            pedido = self.combo_resolucion.currentData()
            resolucion, _, sistema = mensaje.partition(" · ")
            detalle = f"Recibiendo {resolucion} de «{nombre}» (vía {sistema})."
            if resolucion != f"{pedido[0]}×{pedido[1]}":
                detalle += f" La cámara no admite {pedido[0]}×{pedido[1]}; se usa la más cercana."
            self.punto_camara.setStyleSheet(f"background: {C['ok']}; border-radius: 4px;")
            self.lbl_estado_camara.setText("Funcionando")
            self.lbl_detalle_camara.setText(detalle)
        else:
            self.punto_camara.setStyleSheet(f"background: {C['aviso']}; border-radius: 4px;")
            self.lbl_estado_camara.setText("Abriendo…")
            self.lbl_detalle_camara.setText(nombre)

    def _al_estado_salida(self, tipo: str, mensaje: str) -> None:
        colores = {"activa": C["ok"], "inactiva": C["texto_3"], "error": C["error"]}
        textos = {
            "activa": "En vivo en OBS Virtual Camera",
            "inactiva": "Salida apagada",
            "error": "Error en la cámara virtual",
        }
        estilo_punto = f"background: {colores[tipo]}; border-radius: 4px;"
        self.punto_salida.setStyleSheet(estilo_punto)
        self.punto_salida_panel.setStyleSheet(estilo_punto)
        self.lbl_salida.setText(textos[tipo])
        self.lbl_salida.setToolTip(mensaje if tipo == "error" else "")
        self.lbl_salida_panel.setText({
            "activa": f"Transmitiendo a «{mensaje}».",
            "inactiva": "No se está enviando nada a otras apps." if mensaje != "Sin cámara" else "Esperando a la cámara.",
            "error": mensaje,
        }[tipo])

    def fijar_salida_virtual(self, activa: bool) -> None:
        self.ajustes["salida_virtual"] = activa
        self.motor.salida_virtual = activa
        self.int_virtual.fijar(activa)

    def fijar_espejo_vista(self, activo: bool) -> None:
        self.ajustes["espejo_vista"] = activo
        self.motor.espejo_vista = activo
        self.int_espejo.fijar(activo)

    # ======================================================================
    # Capturas, avisos y diálogos
    # ======================================================================

    def capturar(self) -> None:
        self.motor.capturar()

    def _al_captura(self, ruta: str) -> None:
        self.mostrar_aviso(f"Captura guardada: {Path(ruta).name}", con_carpeta=True)

    def mostrar_aviso(self, texto: str, con_carpeta: bool = False) -> None:
        self.aviso.setText(texto)
        self.aviso.setVisible(True)
        self.btn_aviso.setVisible(con_carpeta)
        if not hasattr(self, "_temporizador_aviso"):
            self._temporizador_aviso = QTimer(self)
            self._temporizador_aviso.setSingleShot(True)
            self._temporizador_aviso.timeout.connect(lambda: (self.aviso.hide(), self.btn_aviso.hide()))
        self._temporizador_aviso.start(4000)

    def mostrar_atajos(self) -> None:
        dialogo = QDialog(self)
        dialogo.setWindowTitle("Atajos de teclado")
        dialogo.setStyleSheet(f"QDialog {{ background: {C['superficie']}; }}")
        col = QVBoxLayout(dialogo)
        col.setContentsMargins(24, 20, 24, 20)
        col.setSpacing(12)
        col.addWidget(etiqueta("Atajos de teclado", "tituloPanel"))
        rejilla = QGridLayout()
        rejilla.setHorizontalSpacing(14)
        rejilla.setVerticalSpacing(8)
        filas = [(ef.tecla.upper(), ef.nombre) for ef in EFECTOS] + [
            ("N", "Siguiente fondo virtual"), ("P", "Capturar imagen"), ("R", "Quitar todos los efectos"),
            ("Ctrl+S", "Guardar preset"), ("Alt+1…9", "Cargar preset"),
            ("Ctrl+1…4", "Cambiar de sección"), ("Ctrl+B", "Mostrar u ocultar el panel"), ("Ctrl+Q", "Salir"),
        ]
        mitad = (len(filas) + 1) // 2
        for i, (tecla, texto) in enumerate(filas):
            kbd = etiqueta(tecla, "kbd")
            kbd.setAlignment(Qt.AlignmentFlag.AlignCenter)
            columna = 0 if i < mitad else 2
            rejilla.addWidget(kbd, i % mitad, columna, Qt.AlignmentFlag.AlignRight)
            rejilla.addWidget(etiqueta(texto), i % mitad, columna + 1)
        rejilla.setColumnMinimumWidth(1, 190)
        col.addLayout(rejilla)
        cerrar = boton("Cerrar", variante="primario")
        cerrar.clicked.connect(dialogo.accept)
        col.addWidget(cerrar, 0, Qt.AlignmentFlag.AlignRight)
        dialogo.exec()

    def acerca_de(self) -> None:
        QMessageBox.about(
            self, "Acerca de VirdCam",
            "<b>VirdCam</b><br>Efectos en vivo para tu webcam, enviados a OBS Virtual Camera "
            "para usarlos en OBS, TikTok LIVE Studio y otras apps.")

    # ======================================================================
    # Cierre
    # ======================================================================

    def closeEvent(self, evento) -> None:
        self.motor.detener()
        fondos.cerrar()
        self.ajustes["geometria"] = base64.b64encode(bytes(self.saveGeometry())).decode()
        guardar_config(self.efectos, self.ajustes)
        super().closeEvent(evento)
