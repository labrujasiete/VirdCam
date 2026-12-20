package com.virdcam.app.datos

/**
 * Registro de efectos. Es el mismo que el de la versión de escritorio (effects.py):
 * mismas teclas, nombres y orden, así que los presets son compatibles entre las dos.
 * El orden de la lista es el orden en que se aplican.
 */
data class Efecto(
    val tecla: String,
    val nombre: String,
    val categoria: String,
    val descripcion: String,
    val ajustable: Boolean = true,
    /** Al activar un efecto se apagan los demás de su grupo. */
    val grupo: String? = null,
)

data class Categoria(val clave: String, val titulo: String, val subtitulo: String)

object Efectos {
    val CATEGORIAS = listOf(
        Categoria("ajustes", "Ajustes", "Correcciones suaves para verte mejor"),
        Categoria("color", "Color", "Filtros de color para toda la imagen"),
        Categoria("estilo", "Estilo", "Transforman la imagen en otra cosa"),
        Categoria("retro", "Retro y glitch", "Texturas de video antiguo y fallas"),
    )

    const val ESPEJO = "e"
    const val FONDO_BORROSO = "d"
    const val FONDO_VIRTUAL = "x"

    val LISTA = listOf(
        Efecto("e", "Espejo", "ajustes", "Voltea la imagen horizontalmente", ajustable = false),
        Efecto("d", "Fondo borroso", "fondo", "Desenfoca lo que está detrás de ti", grupo = "fondo"),
        Efecto("x", "Fondo virtual", "fondo", "Reemplaza tu fondo por una imagen", grupo = "fondo"),
        Efecto("b", "Belleza", "ajustes", "Suaviza la piel"),
        Efecto("c", "Cálido", "ajustes", "Tonos más naranjas"),
        Efecto("f", "Frío", "ajustes", "Tonos más azules"),
        Efecto("1", "Gris", "color", "Blanco y negro"),
        Efecto("2", "Sepia", "color", "Foto antigua"),
        Efecto("3", "Térmica", "color", "Cámara de calor"),
        Efecto("4", "Invertido", "color", "Negativo: invierte todos los colores"),
        Efecto("s", "Solarizado", "color", "Invierte solo los tonos claros"),
        Efecto("t", "Posterizado", "color", "Pocos colores, estilo póster"),
        Efecto("5", "Caricatura", "estilo", "Colores planos y contornos"),
        Efecto("6", "Boceto", "estilo", "Dibujo a lápiz"),
        Efecto("7", "Neón", "estilo", "Bordes brillantes que cambian de color"),
        Efecto("8", "Pixelado", "estilo", "Bloques de píxeles"),
        Efecto("9", "Desenfoque", "estilo", "Desenfoca toda la imagen"),
        Efecto("0", "Glitch", "retro", "Canales separados y cortes"),
        Efecto("v", "VHS", "retro", "Cinta de video de los 90"),
        Efecto("i", "Viñeta", "retro", "Oscurece las esquinas"),
    )

    val POR_TECLA = LISTA.associateBy { it.tecla }
}

data class EstadoEfecto(val activo: Boolean = false, val intensidad: Float = 0.5f)

/** Lo que el motor necesita saber de un efecto activo, en el orden en que se aplica. */
data class EfectoActivo(val tecla: String, val intensidad: Float)
