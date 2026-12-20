package com.virdcam.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Los mismos colores de la versión de escritorio (estilo.py). */
object C {
    val fondo = Color(0xFF0E1014)
    val superficie = Color(0xFF15181E)
    val tarjeta = Color(0xFF1B1F27)
    val tarjetaHover = Color(0xFF222733)
    val tarjetaActiva = Color(0xFF1F1D33)
    val borde = Color(0xFF272C37)
    val bordeFuerte = Color(0xFF343A47)
    val texto = Color(0xFFE8EAF0)
    val texto2 = Color(0xFFA3AABB)
    val texto3 = Color(0xFF6F7789)
    val acento = Color(0xFF7C5CFF)
    val acentoHover = Color(0xFF8F74FF)
    val acentoSuave = Color(0xFF2A2350)
    val cian = Color(0xFF22C3E6)
    val ok = Color(0xFF2BD47D)
    val error = Color(0xFFFF5C7A)
    val aviso = Color(0xFFFFB547)
    val grabar = Color(0xFFFF3B4E)
    val velo = Color(0x99000000)
}

private val esquema = darkColorScheme(
    primary = C.acento,
    onPrimary = Color.White,
    primaryContainer = C.acentoSuave,
    onPrimaryContainer = C.texto,
    secondary = C.cian,
    onSecondary = Color.Black,
    secondaryContainer = C.acentoSuave,
    onSecondaryContainer = C.texto,
    background = C.fondo,
    onBackground = C.texto,
    surface = C.superficie,
    onSurface = C.texto,
    surfaceVariant = C.tarjeta,
    onSurfaceVariant = C.texto2,
    surfaceContainer = C.superficie,
    surfaceContainerHigh = C.tarjeta,
    surfaceContainerHighest = C.tarjetaHover,
    surfaceContainerLow = C.superficie,
    outline = C.bordeFuerte,
    outlineVariant = C.borde,
    error = C.error,
)

@Composable
fun TemaVirdCam(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquema, content = contenido)
}
