package com.virdcam.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virdcam.app.VirdViewModel
import com.virdcam.app.datos.Efecto
import com.virdcam.app.datos.Efectos
import com.virdcam.app.datos.Fondo
import java.util.Locale

data class Seccion(val titulo: String, val subtitulo: String, val icono: ImageVector)

val SECCIONES = listOf(
    Seccion("Efectos", "Combina filtros y ajusta su intensidad", Icons.Filled.AutoAwesome),
    Seccion("Fondo", "Desenfoca o reemplaza lo que está detrás de ti", Icons.Filled.Wallpaper),
    Seccion("Cámara", "Lente, calidad y exposición", Icons.Filled.PhotoCamera),
    Seccion("Ajustes", "Captura, sonido y vista previa", Icons.Filled.Tune),
)

/** Contenido de una sección del panel. [columna] es el ancho mínimo de cada columna de tarjetas. */
@Composable
fun ContenidoPanel(vm: VirdViewModel, seccion: Int, modifier: Modifier = Modifier, columna: Dp = 300.dp) {
    when (seccion) {
        0 -> PanelEfectos(vm, modifier, columna)
        1 -> PanelFondo(vm, modifier)
        2 -> PanelCamara(vm, modifier)
        else -> PanelAjustes(vm, modifier)
    }
}

@Composable
fun CabeceraPanel(seccion: Int, alCerrar: (() -> Unit)?) {
    val s = SECCIONES[seccion]
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.titulo, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = C.texto)
            Text(s.subtitulo, fontSize = 13.sp, color = C.texto2)
        }
        if (alCerrar != null) {
            IconButton(onClick = alCerrar) { Icon(Icons.Filled.Close, contentDescription = "Cerrar panel", tint = C.texto2) }
        }
    }
}

// ============================================================================
// Componentes comunes
// ============================================================================

@Composable
fun Tarjeta(modifier: Modifier = Modifier, titulo: String? = null, contenido: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), color = C.tarjeta, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, C.borde)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (titulo != null) Text(titulo.uppercase(), color = C.texto2, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            contenido()
        }
    }
}

@Composable
fun FilaInterruptor(titulo: String, descripcion: String?, valor: Boolean, habilitado: Boolean = true, alCambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = habilitado) { alCambiar(!valor) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, color = if (habilitado) C.texto else C.texto3, fontSize = 15.sp)
            if (descripcion != null) Text(descripcion, color = C.texto2, fontSize = 12.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(valor, onCheckedChange = alCambiar, enabled = habilitado, colors = colorInterruptor())
    }
}

@Composable
fun colorInterruptor() = SwitchDefaults.colors(
    checkedThumbColor = Color.White, checkedTrackColor = C.acento,
    uncheckedThumbColor = C.texto2, uncheckedTrackColor = C.fondo, uncheckedBorderColor = C.bordeFuerte,
)

@Composable
fun colorDeslizador() = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = C.acento, inactiveTrackColor = C.bordeFuerte)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Segmentos(opciones: List<String>, seleccion: Int, alElegir: (Int) -> Unit, habilitadas: List<Boolean>? = null) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        opciones.forEachIndexed { i, texto ->
            SegmentedButton(
                selected = i == seleccion,
                onClick = { alElegir(i) },
                enabled = habilitadas?.getOrNull(i) ?: true,
                shape = SegmentedButtonDefaults.itemShape(i, opciones.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = C.acentoSuave, activeContentColor = C.texto, activeBorderColor = C.acento,
                    inactiveContainerColor = C.fondo, inactiveContentColor = C.texto2, inactiveBorderColor = C.bordeFuerte,
                ),
            ) { Text(texto, maxLines = 1, fontSize = 13.sp) }
        }
    }
}

@Composable
fun Tecla(texto: String) {
    Text(
        texto.uppercase(), color = C.texto2, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .border(1.dp, C.bordeFuerte, RoundedCornerShape(5.dp))
            .background(C.fondo, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

private fun LazyGridScope.ancho(contenido: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { contenido() }

// ============================================================================
// Efectos
// ============================================================================

@Composable
fun PanelEfectos(vm: VirdViewModel, modifier: Modifier, columna: Dp) {
    var busqueda by remember { mutableStateOf("") }
    val plegadas = remember { mutableStateListOf<String>() }
    var dialogoGuardar by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        GridCells.Adaptive(columna),
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ancho { FilaPresets(vm) { dialogoGuardar = true } }
        ancho {
            OutlinedTextField(
                busqueda, { busqueda = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar efecto") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (busqueda.isNotEmpty()) IconButton(onClick = { busqueda = "" }) { Icon(Icons.Filled.Close, contentDescription = "Borrar búsqueda") }
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(),
            )
        }
        val n = vm.cantidadActivos
        if (n > 0) {
            ancho {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (n == 1) "1 efecto activo" else "$n efectos activos", color = C.texto2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.quitarTodos() }) { Text("Quitar todos") }
                }
            }
        }

        val texto = busqueda.trim().lowercase()
        for (cat in Efectos.CATEGORIAS) {
            val lista = Efectos.LISTA.filter { it.categoria == cat.clave }
                .filter { texto.isEmpty() || texto in it.nombre.lowercase() || texto in it.descripcion.lowercase() }
            if (lista.isEmpty()) continue
            val plegada = cat.clave in plegadas && texto.isEmpty()
            ancho {
                val activos = lista.count { vm.efectos[it.tecla]?.activo == true }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { if (cat.clave in plegadas) plegadas.remove(cat.clave) else plegadas.add(cat.clave) }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(cat.titulo.uppercase(), color = C.texto2, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                        Text(cat.subtitulo, color = C.texto3, fontSize = 11.sp)
                    }
                    if (activos > 0) {
                        Text(
                            "$activos", color = C.acentoHover, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.background(C.acentoSuave, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Icon(if (plegada) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, contentDescription = null, tint = C.texto3)
                }
            }
            if (!plegada) items(lista, key = { it.tecla }) { ef -> TarjetaEfecto(vm, ef) }
        }
    }

    if (dialogoGuardar) DialogoGuardarPreset(vm) { dialogoGuardar = false }
}

@Composable
private fun FilaPresets(vm: VirdViewModel, alGuardar: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val actual = vm.presetActual()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth(), enabled = vm.presets.isNotEmpty(), shape = RoundedCornerShape(10.dp)) {
                Text(
                    when {
                        vm.presets.isEmpty() -> "Sin presets guardados"
                        actual >= 0 -> vm.presets[actual].nombre
                        else -> "Elegir preset"
                    },
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = C.texto,
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                vm.presets.forEachIndexed { i, p ->
                    DropdownMenuItem(
                        text = { Text(p.nombre + if (i < 9) "   Alt+${i + 1}" else "") },
                        onClick = { vm.cargarPreset(i); menu = false },
                        trailingIcon = {
                            IconButton(onClick = { vm.eliminarPreset(i); if (vm.presets.isEmpty()) menu = false }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Eliminar ${p.nombre}", tint = C.texto3)
                            }
                        },
                    )
                }
            }
        }
        FilledTonalButton(onClick = alGuardar, enabled = vm.cantidadActivos > 0, shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Guardar")
        }
    }
}

@Composable
fun DialogoGuardarPreset(vm: VirdViewModel, alCerrar: () -> Unit) {
    val actual = vm.presetActual()
    var nombre by remember { mutableStateOf(if (actual >= 0) vm.presets[actual].nombre else "Preset ${vm.presets.size + 1}") }
    val existe = vm.presets.any { it.nombre.equals(nombre.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = alCerrar,
        containerColor = C.superficie,
        title = { Text("Guardar preset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se guardan los ${vm.cantidadActivos} efectos activos con su intensidad (y el fondo, si usas fondo virtual).", color = C.texto2, fontSize = 13.sp)
                OutlinedTextField(nombre, { nombre = it }, singleLine = true, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
                if (existe) Text("Ya existe un preset con ese nombre: se va a reemplazar.", color = C.aviso, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (vm.guardarPreset(nombre)) alCerrar() }, enabled = nombre.isNotBlank()) { Text(if (existe) "Reemplazar" else "Guardar") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@Composable
fun TarjetaEfecto(vm: VirdViewModel, ef: Efecto) {
    val estado = vm.efectos[ef.tecla] ?: return
    Surface(
        onClick = { vm.fijarEfecto(ef.tecla, !estado.activo) },
        color = if (estado.activo) C.tarjetaActiva else C.tarjeta,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (estado.activo) C.acento else C.borde),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ef.nombre, color = C.texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(ef.descripcion, color = C.texto2, fontSize = 12.sp, maxLines = 2)
                }
                Tecla(ef.tecla)
                Spacer(Modifier.width(8.dp))
                Switch(estado.activo, onCheckedChange = { vm.fijarEfecto(ef.tecla, it) }, colors = colorInterruptor())
            }
            if (estado.activo && ef.ajustable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Intensidad", color = C.texto2, fontSize = 12.sp)
                    Slider(
                        estado.intensidad, { vm.fijarIntensidad(ef.tecla, it) },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = colorDeslizador(),
                    )
                    Text("${(estado.intensidad * 100).toInt()}%", color = C.texto2, fontSize = 12.sp, modifier = Modifier.width(38.dp))
                }
            }
        }
    }
}

// ============================================================================
// Fondo
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PanelFondo(vm: VirdViewModel, modifier: Modifier) {
    val acciones = LocalAcciones.current
    var borrar by remember { mutableStateOf<Fondo?>(null) }
    val modo = vm.modoFondo

    LazyVerticalGrid(
        GridCells.Adaptive(120.dp),
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ancho {
            Tarjeta(titulo = "Modo") {
                Segmentos(listOf("Ninguno", "Borroso", "Virtual"), modo, { vm.fijarModoFondo(it) })
                if (modo != 0) {
                    val tecla = if (modo == 1) Efectos.FONDO_BORROSO else Efectos.FONDO_VIRTUAL
                    val valor = vm.efectos[tecla]?.intensidad ?: 0.5f
                    Text(if (modo == 1) "Intensidad del desenfoque" else "Suavidad del borde", color = C.texto2, fontSize = 13.sp)
                    Slider(valor, { vm.fijarIntensidad(tecla, it) }, colors = colorDeslizador())
                }
                val fallo = vm.motor.segmentador.fallo
                Text(
                    if (fallo != null) "Los efectos de fondo no están disponibles en este dispositivo: $fallo"
                    else "La silueta se detecta en el teléfono, sin internet. Funciona mejor con buena luz.",
                    color = if (fallo != null) C.error else C.texto3, fontSize = 12.sp,
                )
            }
        }
        ancho {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("GALERÍA", color = C.texto2, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    Text("Mantén presionada una imagen tuya para quitarla", color = C.texto3, fontSize = 11.sp)
                }
                FilledTonalButton(onClick = acciones.elegirFondos, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Agregar")
                }
            }
        }
        items(vm.fondos, key = { it.nombre + (it as? Fondo.Imagen)?.archivo?.name }) { f ->
            val elegido = modo == 2 && vm.nombreFondoActual() == f.nombre
            val mini = vm.miniaturasFondos[f.nombre]
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(C.fondo)
                        .border(if (elegido) 2.dp else 1.dp, if (elegido) C.acento else C.borde, RoundedCornerShape(10.dp))
                        .combinedClickable(
                            onClick = { vm.elegirFondo(f) },
                            onLongClick = { if (f is Fondo.Imagen) borrar = f },
                        ),
                ) {
                    if (mini != null) Image(mini.asImageBitmap(), contentDescription = f.nombre, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Text(f.nombre, color = if (elegido) C.texto else C.texto2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp, start = 2.dp))
            }
        }
    }

    borrar?.let { f ->
        AlertDialog(
            onDismissRequest = { borrar = null },
            containerColor = C.superficie,
            title = { Text("Quitar fondo") },
            text = { Text("¿Quitar «${f.nombre}» de la galería de fondos? La foto original de tu galería no se borra.") },
            confirmButton = { TextButton(onClick = { vm.eliminarFondo(f); borrar = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar") } },
        )
    }
}

// ============================================================================
// Cámara
// ============================================================================

@Composable
fun PanelCamara(vm: VirdViewModel, modifier: Modifier) {
    val e by vm.camara.estado.collectAsState()
    val a = vm.ajustes
    val libre = !vm.grabando
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Tarjeta(titulo = "Lente") {
            Segmentos(
                listOf("Trasera", "Frontal"), if (e.frontal) 1 else 0,
                { i -> if ((i == 1) != e.frontal) vm.cambiarCamara() },
                listOf(e.hayTrasera, e.hayFrontal),
            )
            Text("También puedes tocar dos veces la vista previa para cambiar de cámara.", color = C.texto3, fontSize = 12.sp)
        }
        Tarjeta(titulo = "Calidad") {
            Segmentos(listOf("HD 720p", "Full HD 1080p"), if (a.resolucion == 720) 0 else 1,
                { i -> vm.cambiarAjustes { it.copy(resolucion = if (i == 0) 720 else 1080) } }, listOf(libre, libre))
            Segmentos(listOf("16:9", "4:3"), if (a.aspecto43) 1 else 0,
                { i -> vm.cambiarAjustes { it.copy(aspecto43 = i == 1) } }, listOf(libre, libre))
            Segmentos(listOf("30 fps", "60 fps"), if (a.fps == 60 && e.soporta60) 1 else 0,
                { i -> vm.cambiarAjustes { it.copy(fps = if (i == 1) 60 else 30) } }, listOf(libre, libre && e.soporta60))
            if (!e.soporta60) Text("Esta cámara no ofrece 60 fps.", color = C.texto3, fontSize = 12.sp)
            if (!libre) Text("No se puede cambiar mientras grabas.", color = C.aviso, fontSize = 12.sp)
        }
        if (e.soportaEstabilizacion) {
            Tarjeta {
                FilaInterruptor("Estabilización", "Reduce el temblor de la imagen (recorta un poco los bordes)", a.estabilizacion, libre) { v ->
                    vm.cambiarAjustes { it.copy(estabilizacion = v) }
                }
            }
        }
        if (e.expMax > e.expMin) {
            Tarjeta(titulo = "Exposición") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        e.expIndice.toFloat(), { vm.camara.exposicion(Math.round(it)) },
                        valueRange = e.expMin.toFloat()..e.expMax.toFloat(),
                        steps = (e.expMax - e.expMin - 1).coerceAtLeast(0),
                        modifier = Modifier.weight(1f), colors = colorDeslizador(),
                    )
                    Text(String.format(Locale.US, "%+.1f EV", e.expIndice * e.expPaso), color = C.texto2, fontSize = 12.sp, modifier = Modifier.width(64.dp).padding(start = 8.dp))
                }
                TextButton(onClick = { vm.camara.exposicion(0) }, enabled = e.expIndice != 0) { Text("Restablecer") }
            }
        }
        if (e.zoomMax > e.zoomMin + 0.01f) {
            Tarjeta(titulo = "Zoom") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(e.zoom, { vm.camara.zoom(it) }, valueRange = e.zoomMin..e.zoomMax, modifier = Modifier.weight(1f), colors = colorDeslizador())
                    Text(String.format(Locale.US, "%.1f×", e.zoom), color = C.texto2, fontSize = 12.sp, modifier = Modifier.width(48.dp).padding(start = 8.dp))
                }
                Text("También puedes pellizcar la vista previa.", color = C.texto3, fontSize = 12.sp)
            }
        }
        Tarjeta(titulo = "Estado") {
            val t = vm.tamanoSalida
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (e.abierta) C.ok else C.error))
                Spacer(Modifier.width(8.dp))
                Text(if (e.abierta) "Cámara funcionando" else "Cámara cerrada", color = C.texto)
            }
            Text(
                String.format(Locale.US, "%d×%d · %.1f fps · %.1f ms por cuadro", t.width, t.height, vm.fps, vm.msPorCuadro),
                color = C.texto2, fontSize = 13.sp,
            )
            Text("Los efectos corren en la GPU. Si los fps bajan, prueba 720p o quita algún efecto pesado (Caricatura, Belleza, fondos).", color = C.texto3, fontSize = 12.sp)
        }
    }
}

// ============================================================================
// Ajustes
// ============================================================================

@Composable
fun PanelAjustes(vm: VirdViewModel, modifier: Modifier) {
    val acciones = LocalAcciones.current
    val a = vm.ajustes
    var atajos by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Tarjeta(titulo = "Captura") {
            Text("Temporizador", color = C.texto, fontSize = 15.sp)
            Segmentos(listOf("Sin", "3 s", "10 s"), when (a.temporizador) { 3 -> 1; 10 -> 2; else -> 0 },
                { i -> vm.cambiarAjustes { it.copy(temporizador = listOf(0, 3, 10)[i]) } })
            FilaInterruptor("Botones de volumen para disparar", "Toman la foto o empiezan/detienen la grabación", a.volumenDispara) { v ->
                vm.cambiarAjustes { it.copy(volumenDispara = v) }
            }
            FilaInterruptor("Sonido del obturador", null, a.sonido) { v -> vm.cambiarAjustes { it.copy(sonido = v) } }
        }
        Tarjeta(titulo = "Video") {
            FilaInterruptor(
                "Grabar sonido",
                if (vm.permisoAudio) "Usa el micrófono del dispositivo" else "Falta el permiso del micrófono",
                a.grabarAudio && vm.permisoAudio,
            ) { v ->
                if (v && !vm.permisoAudio) acciones.pedirPermisos()
                vm.cambiarAjustes { it.copy(grabarAudio = v) }
            }
            FilaInterruptor("Alta calidad", "Más nitidez a cambio de archivos más grandes", a.videoAlta) { v ->
                vm.cambiarAjustes { it.copy(videoAlta = v) }
            }
        }
        Tarjeta(titulo = "Vista previa") {
            FilaInterruptor(
                "Ver en espejo con la cámara frontal",
                "Solo cambia lo que ves tú: la foto y el video salen como te ven los demás. Para voltear también lo grabado, usa el efecto Espejo.",
                a.espejoFrontal,
            ) { v -> vm.cambiarAjustes { it.copy(espejoFrontal = v) } }
            FilaInterruptor("Cuadrícula", "Líneas de tercios para encuadrar (no salen en la foto)", a.cuadricula) { v ->
                vm.cambiarAjustes { it.copy(cuadricula = v) }
            }
            FilaInterruptor("Mostrar fps", "Cuadros por segundo y tiempo de los efectos", a.mostrarFps) { v ->
                vm.cambiarAjustes { it.copy(mostrarFps = v) }
            }
        }
        Tarjeta(titulo = "Archivos") {
            Text("Las fotos se guardan en Imágenes/VirdCam y los videos en Películas/VirdCam. Toca la miniatura junto al botón de disparo para ver la última.", color = C.texto2, fontSize = 13.sp)
        }
        Tarjeta(titulo = "Presets") {
            Text("Puedes traer los presets de la versión de escritorio: copia su presets.json al dispositivo e impórtalo.", color = C.texto2, fontSize = 13.sp)
            OutlinedButton(onClick = acciones.importarPresets, shape = RoundedCornerShape(10.dp)) { Text("Importar presets.json") }
        }
        Tarjeta(titulo = "Teclado") {
            Text("Con un teclado conectado (tablets) funcionan los mismos atajos que en la versión de escritorio.", color = C.texto2, fontSize = 13.sp)
            OutlinedButton(onClick = { atajos = true }, shape = RoundedCornerShape(10.dp)) { Text("Ver atajos de teclado") }
        }
        Text("VirdCam para Android 1.0", color = C.texto3, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        Spacer(Modifier.height(8.dp))
    }
    if (atajos) DialogoAtajos { atajos = false }
}

@Composable
fun DialogoAtajos(alCerrar: () -> Unit) {
    val filas = buildList {
        add("Espacio / Volumen" to "Tomar foto o grabar")
        add("P" to "Tomar foto")
        Efectos.LISTA.forEach { add(it.tecla.uppercase() to it.nombre) }
        add("N" to "Siguiente fondo")
        add("R" to "Quitar todos los efectos")
        add("Ctrl+1…4" to "Cambiar de sección")
        add("Ctrl+B" to "Mostrar/ocultar panel")
        add("Ctrl+S" to "Guardar preset")
        add("Alt+1…9" to "Cargar preset")
        add("Tab" to "Cambiar de cámara")
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        containerColor = C.superficie,
        title = { Text("Atajos de teclado") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((tecla, accion) in filas) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(130.dp)) { Tecla(tecla) }
                        Text(accion, color = C.texto2, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
