package com.virdcam.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Timer10
import androidx.compose.material.icons.filled.Timer3
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virdcam.app.VirdViewModel
import com.virdcam.app.datos.Efectos
import com.virdcam.app.datos.Flash
import com.virdcam.app.datos.Modo
import java.util.Locale

/** Acciones que necesitan a la Activity (permisos, abrir otras apps). */
class Acciones(
    val pedirPermisos: () -> Unit,
    val abrirCaptura: () -> Unit,
    val abrirAjustesSistema: () -> Unit,
    val elegirFondos: () -> Unit,
    val importarPresets: () -> Unit,
)

val LocalAcciones = staticCompositionLocalOf<Acciones> { error("Sin acciones") }

@Composable
fun BotonRedondo(
    icono: ImageVector,
    descripcion: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activo: Boolean = false,
    habilitado: Boolean = true,
    tamano: Int = 44,
) {
    IconButton(
        onClick = onClick,
        enabled = habilitado,
        modifier = modifier.size(tamano.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (activo) C.acento else C.velo,
            contentColor = Color.White,
            disabledContainerColor = C.velo,
            disabledContentColor = C.texto3,
        ),
    ) {
        Icon(icono, contentDescription = descripcion, modifier = Modifier.size((tamano * 0.5f).dp))
    }
}

/** Botón principal: círculo blanco (foto), rojo (video) o cuadrado rojo (detener). */
@Composable
fun BotonDisparo(modo: Modo, grabando: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color by animateColorAsState(if (modo == Modo.VIDEO) C.grabar else Color.White, label = "color")
    val radio by animateDpAsState(if (grabando) 10.dp else 32.dp, label = "radio")
    val interior by animateDpAsState(if (grabando) 30.dp else 60.dp, label = "interior")
    Box(
        modifier
            .size(78.dp)
            .border(BorderStroke(4.dp, Color.White), CircleShape)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (grabando) "Detener" else if (modo == Modo.FOTO) "Tomar foto" else "Grabar", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(interior).clip(RoundedCornerShape(radio)).background(color))
    }
}

@Composable
fun SelectorModo(modo: Modo, habilitado: Boolean, alCambiar: (Modo) -> Unit, vertical: Boolean = false) {
    val contenido: @Composable () -> Unit = {
        for (m in Modo.entries) {
            val sel = m == modo
            Text(
                if (m == Modo.FOTO) "FOTO" else "VIDEO",
                color = if (sel) C.aviso else Color.White.copy(alpha = if (habilitado) 0.85f else 0.4f),
                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) C.velo else Color.Transparent)
                    .clickable(enabled = habilitado) { alCambiar(m) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
    if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) { contenido() }
    else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { contenido() }
}

@Composable
fun MiniaturaGaleria(vm: VirdViewModel, modifier: Modifier = Modifier) {
    val acciones = LocalAcciones.current
    val mini = vm.miniaturaCaptura
    Box(
        modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(C.velo)
            .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape)
            .clickable(enabled = vm.ultimaCaptura != null, onClickLabel = "Ver la última captura") { acciones.abrirCaptura() },
        contentAlignment = Alignment.Center,
    ) {
        if (mini != null) {
            Image(mini.asImageBitmap(), contentDescription = "Última captura", contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
        }
    }
}

/** Flash, temporizador y cuadrícula. */
@Composable
fun Herramientas(vm: VirdViewModel, vertical: Boolean) {
    val estado by vm.camara.estado.collectAsState()
    val a = vm.ajustes
    val botones: @Composable () -> Unit = {
        val (iconoFlash, textoFlash) = when (a.flash) {
            Flash.APAGADO -> Icons.Filled.FlashOff to "Flash apagado"
            Flash.ENCENDIDO -> Icons.Filled.FlashOn to if (estado.frontal) "Flash de pantalla" else "Flash encendido"
            Flash.LINTERNA -> Icons.Filled.FlashlightOn to "Linterna"
        }
        BotonRedondo(iconoFlash, textoFlash, { vm.alternarFlash() }, activo = a.flash != Flash.APAGADO)
        val iconoTimer = when (a.temporizador) { 3 -> Icons.Filled.Timer3; 10 -> Icons.Filled.Timer10; else -> Icons.Filled.Timer }
        BotonRedondo(iconoTimer, "Temporizador: ${a.temporizador} s", { vm.alternarTemporizador() }, activo = a.temporizador > 0)
        BotonRedondo(
            if (a.cuadricula) Icons.Filled.GridOn else Icons.Filled.GridOff, "Cuadrícula",
            { vm.cambiarAjustes { it.copy(cuadricula = !it.cuadricula) } }, activo = a.cuadricula,
        )
    }
    if (vertical) Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) { botones() }
    else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { botones() }
}

@Composable
fun PildoraFps(vm: VirdViewModel) {
    if (!vm.ajustes.mostrarFps) return
    val color = when {
        vm.fps >= 27f -> C.ok
        vm.fps >= 20f -> C.aviso
        else -> C.error
    }
    Surface(color = C.velo, shape = RoundedCornerShape(50)) {
        Text(
            String.format(Locale.US, "%.0f fps · %.1f ms", vm.fps, vm.msPorCuadro),
            color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

fun formatoDuracion(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

@Composable
fun InsigniaGrabacion(vm: VirdViewModel) {
    AnimatedVisibility(vm.grabando, enter = fadeIn(), exit = fadeOut()) {
        Surface(color = if (vm.pausado) C.velo else C.grabar.copy(alpha = 0.9f), shape = RoundedCornerShape(50)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (vm.pausado) C.aviso else Color.White))
                Spacer(Modifier.width(8.dp))
                Text(
                    formatoDuracion(vm.duracionMs) + if (vm.pausado) "  en pausa" else "",
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                )
            }
        }
    }
}

/** Efectos activos, con una × para quitarlos (como la barra de abajo en escritorio). */
@Composable
fun ChipsActivos(vm: VirdViewModel, modifier: Modifier = Modifier) {
    val activos = Efectos.LISTA.filter { vm.efectos[it.tecla]?.activo == true }
    if (activos.isEmpty()) return
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(activos, key = { it.tecla }) { ef ->
            Surface(color = C.velo, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, C.acento.copy(alpha = 0.6f))) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ef.nombre, color = Color.White, fontSize = 12.sp)
                    IconButton(onClick = { vm.fijarEfecto(ef.tecla, false) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Quitar ${ef.nombre}", tint = C.texto2, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

/** Atajos de zoom (0.5×, 1×, 2×…) según lo que permita la cámara. */
@Composable
fun SelectorZoom(vm: VirdViewModel, vertical: Boolean = false) {
    val e by vm.camara.estado.collectAsState()
    if (!e.abierta || e.zoomMax <= 1.01f) return
    val opciones = buildList {
        if (e.zoomMin < 0.95f) add(maxOf(e.zoomMin, 0.5f))
        add(1f)
        if (e.zoomMax >= 2f) add(2f)
        if (e.zoomMax >= 5f) add(5f)
    }
    val contenido: @Composable () -> Unit = {
        for (z in opciones) {
            val cerca = kotlin.math.abs(e.zoom - z) < 0.05f
            val siguiente = opciones.firstOrNull { it > z } ?: Float.MAX_VALUE
            val enRango = e.zoom >= z - 0.05f && e.zoom < siguiente - 0.05f
            val texto = if (enRango && !cerca) String.format(Locale.US, "%.1f×", e.zoom)
            else if (z < 1f) String.format(Locale.US, "%.1f", z) else "${z.toInt()}×"
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(C.velo)
                    .clickable { vm.camara.zoom(z) },
                contentAlignment = Alignment.Center,
            ) {
                Text(texto, color = if (enRango) C.aviso else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    Surface(color = Color.Black.copy(alpha = 0.25f), shape = RoundedCornerShape(50)) {
        if (vertical) Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { contenido() }
        else Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { contenido() }
    }
}

@Composable
fun CuentaRegresiva(n: Int) {
    val escala = remember { Animatable(1.6f) }
    LaunchedEffect(n) {
        escala.snapTo(1.6f)
        escala.animateTo(1f, tween(350))
    }
    Text(
        "$n", color = Color.White, fontSize = 120.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.scale(escala.value),
    )
}

@Composable
fun Aviso(texto: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(texto != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Surface(color = C.tarjeta.copy(alpha = 0.95f), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, C.bordeFuerte)) {
            Text(texto ?: "", color = C.texto, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

/** Mensajes en el centro del visor: permisos, cámara abriéndose o con error. */
@Composable
fun EstadoVisor(vm: VirdViewModel, abierta: Boolean, error: String?, modifier: Modifier = Modifier) {
    val acciones = LocalAcciones.current
    val (titulo, texto, boton) = when {
        !vm.permisoCamara -> Triple(
            "VirdCam necesita la cámara",
            "Para ver la vista previa, tomar fotos y grabar video con efectos.",
            "Dar permiso" to acciones.pedirPermisos,
        )
        vm.errorMotor != null -> Triple("No se pudieron iniciar los efectos", vm.errorMotor!!, null)
        error != null -> Triple("No se pudo abrir la cámara", error + "\n¿La está usando otra app?", null)
        !abierta -> Triple("", "", null)
        else -> return
    }
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (titulo.isEmpty()) {
            CircularProgressIndicator(color = C.acento)
            Text("Abriendo cámara…", color = C.texto2)
            return@Column
        }
        Text(titulo, color = C.texto, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(texto, color = C.texto2, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (boton != null) {
            Button(onClick = boton.second) { Text(boton.first) }
            Text(
                "Abrir ajustes del sistema", color = C.acentoHover, fontSize = 13.sp,
                modifier = Modifier.clickable { acciones.abrirAjustesSistema() }.padding(6.dp),
            )
        }
    }
}
