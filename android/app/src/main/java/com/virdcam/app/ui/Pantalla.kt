package com.virdcam.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virdcam.app.VirdViewModel
import com.virdcam.app.datos.Modo

/**
 * Pantalla principal. Se adapta al espacio disponible:
 *  - Vertical (teléfono o tablet): vista previa a pantalla completa con los controles
 *    abajo; el panel se abre debajo de la vista previa, que se achica para seguir
 *    viéndose completa.
 *  - Horizontal: riel de secciones a la izquierda, vista previa al centro y columna de
 *    controles a la derecha. En pantallas anchas (tablets) el panel queda fijo junto a la
 *    vista previa, como en la versión de escritorio; en teléfonos se abre encima.
 */
@Composable
fun PantallaPrincipal(vm: VirdViewModel) {
    val estado by vm.camara.estado.collectAsState()
    LaunchedEffect(estado.abierta, estado.frontal, estado.tieneFlash) {
        if (estado.abierta) vm.alAbrirCamara()
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val horizontal = maxWidth > maxHeight
        val tablet = minOf(maxWidth, maxHeight) >= 600.dp
        if (horizontal) DisenoHorizontal(vm, panelFijo = maxWidth >= 900.dp)
        else DisenoVertical(vm, tablet)

        Aviso(vm.aviso, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 64.dp))

        // Flash de pantalla para la cámara frontal.
        AnimatedVisibility(vm.flashPantalla, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0xFFFFF8F0)))
        }
    }

    if (vm.dialogoPreset) DialogoGuardarPreset(vm) { vm.dialogoPreset = false }
}

// ============================================================================
// Vertical
// ============================================================================

@Composable
private fun DisenoVertical(vm: VirdViewModel, tablet: Boolean) {
    val panel = vm.panelAbierto
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            VisorCamara(vm, Modifier.fillMaxSize())

            // Barra de arriba
            Row(
                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Herramientas(vm, vertical = false)
                Spacer(Modifier.weight(1f))
                PildoraFps(vm)
                Spacer(Modifier.width(10.dp))
                BotonRedondo(Icons.Filled.Settings, "Ajustes", { vm.alternarSeccion(3) }, activo = panel && vm.ajustes.seccion == 3)
            }
            Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 68.dp)) {
                InsigniaGrabacion(vm)
            }

            // Controles de abajo (se ocultan con el panel abierto; queda un disparador chico).
            if (!panel) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(top = 24.dp, bottom = if (tablet) 28.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ChipsActivos(vm, Modifier.padding(horizontal = 16.dp))
                    SelectorZoom(vm)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonSeccion(vm, 0)
                        SelectorModo(vm.ajustes.modo, !vm.grabando, { m -> vm.cambiarAjustes { it.copy(modo = m) } })
                        BotonSeccion(vm, 1)
                    }
                    FilaDisparo(vm, Modifier.fillMaxWidth().padding(horizontal = if (tablet) 96.dp else 28.dp))
                }
            } else {
                BotonDisparo(
                    vm.ajustes.modo, vm.grabando, { vm.disparar() },
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).size(64.dp),
                )
            }
        }

        AnimatedVisibility(panel, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(if (tablet) 0.45f else 0.5f).background(C.superficie)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            ) {
                PestanasSecciones(vm)
                ContenidoPanel(vm, vm.ajustes.seccion, Modifier.weight(1f), columna = if (tablet) 300.dp else 560.dp)
            }
        }
    }
}

@Composable
private fun PestanasSecciones(vm: VirdViewModel) {
    val s = vm.ajustes.seccion
    Row(verticalAlignment = Alignment.CenterVertically) {
        TabRow(
            selectedTabIndex = s,
            modifier = Modifier.weight(1f),
            containerColor = C.superficie,
            contentColor = C.texto,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[s]), color = C.acento) },
        ) {
            SECCIONES.forEachIndexed { i, sec ->
                Tab(
                    selected = i == s,
                    onClick = { vm.irASeccion(i) },
                    text = { Text(sec.titulo, fontSize = 12.sp, maxLines = 1) },
                    icon = { Icon(sec.icono, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    selectedContentColor = C.texto,
                    unselectedContentColor = C.texto3,
                )
            }
        }
        IconButton(onClick = { vm.panelAbierto = false }) { Icon(Icons.Filled.Close, contentDescription = "Cerrar panel", tint = C.texto2) }
    }
}

@Composable
private fun BotonSeccion(vm: VirdViewModel, seccion: Int) {
    val s = SECCIONES[seccion]
    val n = if (seccion == 0) vm.cantidadActivos - (if (vm.modoFondo != 0) 1 else 0) else if (vm.modoFondo != 0) 1 else 0
    Surface(
        onClick = { vm.alternarSeccion(seccion) },
        color = C.velo,
        shape = RoundedCornerShape(50),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(s.icono, contentDescription = null, tint = if (n > 0) C.acentoHover else Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(s.titulo, color = Color.White, fontSize = 13.sp)
            if (n > 0) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(C.acento, RoundedCornerShape(50)).padding(horizontal = 6.dp),
                )
            }
        }
    }
}

/** Galería · disparador · cambiar cámara (o pausa · disparador · foto mientras se graba). */
@Composable
private fun FilaDisparo(vm: VirdViewModel, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { BotonIzquierdo(vm) }
        BotonDisparo(vm.ajustes.modo, vm.grabando, { vm.disparar() })
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { BotonDerecho(vm) }
    }
}

@Composable
private fun BotonIzquierdo(vm: VirdViewModel) {
    if (vm.grabando) {
        BotonRedondo(if (vm.pausado) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (vm.pausado) "Reanudar" else "Pausar", { vm.alternarPausa() }, tamano = 52)
    } else {
        MiniaturaGaleria(vm)
    }
}

@Composable
private fun BotonDerecho(vm: VirdViewModel) {
    val estado by vm.camara.estado.collectAsState()
    if (vm.grabando) {
        BotonRedondo(Icons.Filled.CameraAlt, "Tomar foto mientras grabas", { vm.capturarFoto() }, tamano = 52)
    } else {
        BotonRedondo(Icons.Filled.Cameraswitch, "Cambiar de cámara", { vm.cambiarCamara() },
            habilitado = estado.hayFrontal && estado.hayTrasera, tamano = 52)
    }
}

// ============================================================================
// Horizontal
// ============================================================================

@Composable
private fun DisenoHorizontal(vm: VirdViewModel, panelFijo: Boolean) {
    val panel = vm.panelAbierto
    val seccion = vm.ajustes.seccion
    Row(Modifier.fillMaxSize()) {
        Riel(vm)

        if (panelFijo) {
            AnimatedVisibility(panel, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                Column(Modifier.width(380.dp).fillMaxHeight().background(C.superficie)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
                    CabeceraPanel(seccion) { vm.panelAbierto = false }
                    ContenidoPanel(vm, seccion, Modifier.weight(1f), columna = 300.dp)
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxHeight()) {
            VisorCamara(vm, Modifier.fillMaxSize())

            Row(
                Modifier.align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Herramientas(vm, vertical = false)
                PildoraFps(vm)
            }
            Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 14.dp)) {
                InsigniaGrabacion(vm)
            }
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 14.dp, start = 12.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectorZoom(vm)
                ChipsActivos(vm)
            }

            // En teléfonos el panel se abre encima de la vista previa.
            if (!panelFijo) {
                androidx.compose.animation.AnimatedVisibility(
                    panel, modifier = Modifier.align(Alignment.CenterStart),
                    enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it },
                ) {
                    Column(Modifier.width(340.dp).fillMaxHeight().background(C.superficie.copy(alpha = 0.97f))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
                        CabeceraPanel(seccion) { vm.panelAbierto = false }
                        ContenidoPanel(vm, seccion, Modifier.weight(1f), columna = 300.dp)
                    }
                }
            }
        }

        ColumnaControles(vm)
    }
}

@Composable
private fun Riel(vm: VirdViewModel) {
    Column(
        Modifier.fillMaxHeight().width(84.dp).background(C.superficie)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("V", color = C.acento, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
        SECCIONES.forEachIndexed { i, s ->
            val sel = vm.panelAbierto && vm.ajustes.seccion == i
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (sel) C.acentoSuave else Color.Transparent)
                    .clickable { vm.alternarSeccion(i) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(s.icono, contentDescription = null, tint = if (sel) C.texto else C.texto3)
                Spacer(Modifier.height(4.dp))
                Text(s.titulo, color = if (sel) C.texto else C.texto3, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ColumnaControles(vm: VirdViewModel) {
    Column(
        Modifier.fillMaxHeight().width(112.dp).background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        BotonDerecho(vm)
        SelectorModo(vm.ajustes.modo, !vm.grabando, { m -> vm.cambiarAjustes { it.copy(modo = m) } }, vertical = true)
        BotonDisparo(vm.ajustes.modo, vm.grabando, { vm.disparar() })
        BotonIzquierdo(vm)
    }
}
