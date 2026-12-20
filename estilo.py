"""Sistema visual de VirdCam: colores, hoja de estilos (QSS) e Ã­conos SVG."""
from __future__ import annotations

from PySide6.QtCore import QByteArray, QRectF, Qt
from PySide6.QtGui import QColor, QIcon, QPainter, QPixmap
from PySide6.QtSvg import QSvgRenderer

# --------------------------------------------------------------------------
# Colores
# --------------------------------------------------------------------------

C = {
    "fondo": "#0E1014",        # fondo de la app
    "superficie": "#15181E",   # paneles
    "tarjeta": "#1B1F27",      # tarjetas dentro de los paneles
    "tarjeta_hover": "#222733",
    "borde": "#272C37",
    "borde_fuerte": "#343A47",
    "texto": "#E8EAF0",
    "texto_2": "#A3AABB",      # texto secundario
    "texto_3": "#6F7789",      # pistas, deshabilitado
    "acento": "#7C5CFF",
    "acento_hover": "#8F74FF",
    "acento_suave": "#2A2350",
    "cian": "#22C3E6",
    "ok": "#2BD47D",
    "error": "#FF5C7A",
    "aviso": "#FFB547",
    "video": "#08090B",
}

FUENTE = "Segoe UI"


QSS = f"""
* {{
    font-family: "{FUENTE}";
    font-size: 10pt;
    color: {C['texto']};
    outline: none;
}}
QMainWindow, #raiz {{ background: {C['fondo']}; }}
QToolTip {{
    background: {C['tarjeta']}; color: {C['texto']};
    border: 1px solid {C['borde_fuerte']}; border-radius: 6px; padding: 6px 8px;
}}

/* ---------- MenÃº superior ---------- */
QMenuBar {{ background: {C['superficie']}; border-bottom: 1px solid {C['borde']}; padding: 2px 6px; }}
QMenuBar::item {{ background: transparent; padding: 6px 10px; border-radius: 6px; color: {C['texto_2']}; }}
QMenuBar::item:selected {{ background: {C['tarjeta']}; color: {C['texto']}; }}
QMenu {{ background: {C['tarjeta']}; border: 1px solid {C['borde_fuerte']}; border-radius: 8px; padding: 6px; }}
QMenu::item {{ padding: 7px 28px 7px 12px; border-radius: 5px; }}
QMenu::item:selected {{ background: {C['acento_suave']}; }}
QMenu::item:disabled {{ color: {C['texto_3']}; }}
QMenu::separator {{ height: 1px; background: {C['borde']}; margin: 5px 6px; }}
QMenu::indicator {{ width: 14px; height: 14px; left: 6px; }}

/* ---------- Riel de navegaciÃ³n ---------- */
#nav {{ background: {C['superficie']}; border-right: 1px solid {C['borde']}; }}
#navBtn {{
    background: transparent; border: none; border-radius: 10px;
    color: {C['texto_3']}; font-size: 8.5pt; padding: 8px 2px 6px 2px;
}}
#navBtn:hover {{ background: {C['tarjeta']}; color: {C['texto_2']}; }}
#navBtn:checked {{ background: {C['acento_suave']}; color: {C['texto']}; }}

/* ---------- Panel lateral ---------- */
#panel {{ background: {C['superficie']}; border-right: 1px solid {C['borde']}; }}
#tituloPanel {{ font-size: 15pt; font-weight: 600; }}
#subtitulo {{ color: {C['texto_2']}; font-size: 9pt; }}
#pista {{ color: {C['texto_3']}; font-size: 8.5pt; }}
#etiqueta {{ color: {C['texto_2']}; font-size: 9pt; font-weight: 600; }}
#valor {{ color: {C['texto_2']}; font-size: 9pt; }}

QScrollArea, QScrollArea > QWidget > QWidget {{ background: transparent; border: none; }}
QScrollBar:vertical {{ background: transparent; width: 10px; margin: 2px; }}
QScrollBar::handle:vertical {{ background: {C['borde_fuerte']}; border-radius: 3px; min-height: 30px; margin: 0 2px; }}
QScrollBar::handle:vertical:hover {{ background: {C['texto_3']}; }}
QScrollBar::add-line, QScrollBar::sub-line, QScrollBar::add-page, QScrollBar::sub-page {{ height: 0; background: none; }}

/* Tarjetas */
#tarjeta {{ background: {C['tarjeta']}; border: 1px solid {C['borde']}; border-radius: 12px; }}

/* Secciones plegables */
#seccionCabecera {{
    background: transparent; border: none; text-align: left;
    padding: 6px 4px; font-size: 9pt; font-weight: 700; color: {C['texto_2']};
    letter-spacing: 0.6px;
}}
#seccionCabecera:hover {{ color: {C['texto']}; }}
#contador {{
    background: {C['acento_suave']}; color: {C['acento_hover']}; border-radius: 9px;
    padding: 1px 8px; font-size: 8pt; font-weight: 600;
}}

/* Fila de efecto */
#efecto {{ background: {C['tarjeta']}; border: 1px solid {C['borde']}; border-radius: 12px; }}
#efecto:hover {{ background: {C['tarjeta_hover']}; }}
#efecto[activo="true"] {{ border: 1px solid {C['acento']}; background: #1F1D33; }}
#efectoNombre {{ font-size: 10.5pt; font-weight: 600; background: transparent; }}
#efectoDesc {{ color: {C['texto_2']}; font-size: 8.5pt; background: transparent; }}
#kbd {{
    background: {C['fondo']}; color: {C['texto_2']}; border: 1px solid {C['borde_fuerte']};
    border-bottom-width: 2px; border-radius: 5px; font-size: 8.5pt; font-weight: 700;
    padding: 0 6px; min-width: 10px;
}}

/* Controles */
QLineEdit {{
    background: {C['tarjeta']}; border: 1px solid {C['borde']}; border-radius: 10px;
    padding: 8px 10px; selection-background-color: {C['acento']};
}}
QLineEdit:focus {{ border: 1px solid {C['acento']}; }}
QComboBox {{
    background: {C['tarjeta']}; border: 1px solid {C['borde']}; border-radius: 10px; padding: 8px 12px;
}}
QComboBox:hover {{ border-color: {C['borde_fuerte']}; }}
QComboBox:focus {{ border-color: {C['acento']}; }}
QComboBox::drop-down {{ border: none; width: 28px; }}
QComboBox::down-arrow {{ image: none; width: 0; }}
QComboBox QAbstractItemView {{
    background: {C['tarjeta']}; border: 1px solid {C['borde_fuerte']}; border-radius: 8px;
    padding: 4px; selection-background-color: {C['acento_suave']};
}}

QSlider::groove:horizontal {{ height: 4px; background: {C['borde_fuerte']}; border-radius: 2px; }}
QSlider::sub-page:horizontal {{ background: {C['acento']}; border-radius: 2px; }}
QSlider::handle:horizontal {{
    background: {C['texto']}; width: 16px; height: 16px; margin: -6px 0; border-radius: 8px;
    border: 3px solid {C['acento']};
}}
QSlider::handle:horizontal:hover {{ border-color: {C['acento_hover']}; }}
QSlider::sub-page:horizontal:disabled {{ background: {C['texto_3']}; }}
QSlider::handle:horizontal:disabled {{ border-color: {C['texto_3']}; }}

QPushButton {{
    background: {C['tarjeta']}; border: 1px solid {C['borde_fuerte']}; border-radius: 10px;
    padding: 8px 14px; font-weight: 600;
}}
QPushButton:hover {{ background: {C['tarjeta_hover']}; }}
QPushButton:pressed {{ background: {C['borde']}; }}
QPushButton:disabled {{ color: {C['texto_3']}; border-color: {C['borde']}; }}
QPushButton[variante="primario"] {{ background: {C['acento']}; border: 1px solid {C['acento']}; color: white; }}
QPushButton[variante="primario"]:hover {{ background: {C['acento_hover']}; }}
QPushButton[variante="fantasma"] {{ background: transparent; border: 1px solid transparent; color: {C['texto_2']}; }}
QPushButton[variante="fantasma"]:hover {{ background: {C['tarjeta']}; color: {C['texto']}; }}
QPushButton[variante="enlace"] {{
    background: transparent; border: none; color: {C['acento_hover']}; padding: 2px 4px; font-weight: 600;
}}
QPushButton[variante="enlace"]:hover {{ color: {C['texto']}; }}

/* Control segmentado */
#segmentado {{ background: {C['fondo']}; border: 1px solid {C['borde']}; border-radius: 11px; }}
#segmento {{
    background: transparent; border: none; border-radius: 8px; padding: 8px 6px;
    color: {C['texto_2']}; font-weight: 600;
}}
#segmento:hover {{ color: {C['texto']}; }}
#segmento:checked {{ background: {C['acento']}; color: white; }}

/* Miniaturas de fondos */
#miniatura {{ background: transparent; border: 2px solid transparent; border-radius: 10px; padding: 0; }}
#miniatura:hover {{ border-color: {C['borde_fuerte']}; }}
#miniatura:checked {{ border-color: {C['acento']}; }}

/* ---------- Zona central ---------- */
#centro {{ background: {C['fondo']}; }}
#tituloVideo {{ font-size: 12pt; font-weight: 600; }}
#marcoVideo {{ background: {C['video']}; border: 1px solid {C['borde']}; border-radius: 14px; }}
#barraControl {{ background: {C['superficie']}; border: 1px solid {C['borde']}; border-radius: 14px; }}
#chip {{
    background: {C['tarjeta']}; border: 1px solid {C['borde']}; border-radius: 13px;
    padding: 4px 10px; color: {C['texto_2']}; font-size: 9pt;
}}
#chipEfecto {{
    background: {C['acento_suave']}; border: 1px solid #3B3270; border-radius: 13px;
    padding: 4px 6px 4px 10px; color: {C['texto']}; font-size: 9pt; text-align: left;
}}
#chipEfecto:hover {{ background: #352C66; }}
#estadoTitulo {{ font-size: 13pt; font-weight: 600; background: transparent; }}
#estadoTexto {{ color: {C['texto_2']}; background: transparent; }}
#aviso {{
    background: {C['tarjeta']}; border: 1px solid {C['borde_fuerte']}; border-radius: 10px;
    padding: 8px 12px; color: {C['texto']};
}}
"""


# --------------------------------------------------------------------------
# Ãconos (trazos de 24x24; se pintan del color que se pida)
# --------------------------------------------------------------------------

_ICONOS = {
    "efectos": '<path d="M12 3l1.8 4.7 4.7 1.8-4.7 1.8L12 16l-1.8-4.7L5.5 9.5l4.7-1.8z"/>'
               '<path d="M19 14.5l.8 2.2 2.2.8-2.2.8-.8 2.2-.8-2.2-2.2-.8 2.2-.8z"/>',
    "fondo": '<rect x="3" y="4" width="18" height="16" rx="2.5"/><circle cx="12" cy="10" r="3"/>'
             '<path d="M6.5 20c.9-2.9 3-4.3 5.5-4.3s4.6 1.4 5.5 4.3"/>',
    "camara": '<rect x="2" y="6" width="14" height="12" rx="2.5"/><path d="M16 10.5l6-3.5v10l-6-3.5z"/>',
    "camara_off": '<path d="M10.5 6H13.5a2.5 2.5 0 0 1 2.5 2.5V11l6-4v10"/><path d="M16 16v-.5"/>'
                  '<path d="M7 6H4.5A2.5 2.5 0 0 0 2 8.5v7A2.5 2.5 0 0 0 4.5 18h9a2.5 2.5 0 0 0 2.3-1.5"/>'
                  '<path d="M3 3l18 18"/>',
    "salida": '<circle cx="12" cy="12" r="2"/><path d="M8.5 8.5a5 5 0 0 0 0 7"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/>'
              '<path d="M5.6 5.6a9 9 0 0 0 0 12.8"/><path d="M18.4 5.6a9 9 0 0 1 0 12.8"/>',
    "capturar": '<path d="M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z"/>'
                '<circle cx="12" cy="13.5" r="3.5"/>',
    "quitar": '<path d="M3 12a9 9 0 1 0 2.8-6.5"/><path d="M3 4v5h5"/>',
    "refrescar": '<path d="M21 12a9 9 0 1 1-2.8-6.5"/><path d="M21 4v5h-5"/>',
    "buscar": '<circle cx="11" cy="11" r="6.5"/><path d="M20 20l-4.2-4.2"/>',
    "carpeta": '<path d="M3 7.5A2.5 2.5 0 0 1 5.5 5H9l2 2h7.5A2.5 2.5 0 0 1 21 9.5v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 16.5z"/>',
    "mas": '<path d="M12 5v14M5 12h14"/>',
    "chev_abajo": '<path d="M6 9l6 6 6-6"/>',
    "chev_der": '<path d="M9 6l6 6-6 6"/>',
    "x": '<path d="M7 7l10 10M17 7L7 17"/>',
    "alerta": '<path d="M12 3l9.5 17h-19z"/><path d="M12 10v4.5"/><path d="M12 17.5v.2"/>',
    "teclado": '<rect x="2.5" y="6" width="19" height="12" rx="2"/><path d="M6.5 10h.1M10 10h.1M13.5 10h.1M17 10h.1M7.5 14h9"/>',
    "panel": '<rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M9 4v16"/>',
    "guardar": '<path d="M5 3h11l4 4v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 1-2z"/>'
               '<path d="M8 3v5h7V3"/><rect x="7.5" y="13" width="9" height="8" rx="1"/>',
    "borrar": '<path d="M4 7h16"/><path d="M10 11v6M14 11v6"/>'
              '<path d="M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12"/><path d="M9 7V4h6v3"/>',
}


def icono(nombre: str, color: str | None = None, tam: int = 20) -> QIcon:
    return QIcon(pixmap(nombre, color, tam))


def pixmap(nombre: str, color: str | None = None, tam: int = 20, escala: float = 2.0) -> QPixmap:
    color = color or C["texto"]
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="{color}" '
        f'stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">{_ICONOS[nombre]}</svg>'
    )
    lado = int(tam * escala)
    px = QPixmap(lado, lado)
    px.fill(Qt.GlobalColor.transparent)
    p = QPainter(px)
    p.setRenderHint(QPainter.RenderHint.Antialiasing)
    QSvgRenderer(QByteArray(svg.encode())).render(p, QRectF(0, 0, lado, lado))
    p.end()
    px.setDevicePixelRatio(escala)
    return px


def color(nombre: str) -> QColor:
    return QColor(C[nombre])


def repulir(widget) -> None:
    """Vuelve a aplicar el estilo tras cambiar una propiedad dinÃ¡mica."""
    widget.style().unpolish(widget)
    widget.style().polish(widget)
    widget.update()
