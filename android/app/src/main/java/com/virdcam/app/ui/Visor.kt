package com.virdcam.app.ui

import android.content.Context
import android.os.Build
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.virdcam.app.VirdViewModel
import com.virdcam.app.datos.Efectos

fun pantallaDe(context: Context): Display =
    if (Build.VERSION.SDK_INT >= 30) context.display!!
    else @Suppress("DEPRECATION") (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay

/** Rectángulo donde se dibuja la imagen dentro de la vista (letterbox, igual que el motor). */
fun rectImagen(caja: IntSize, ancho: Int, alto: Int): Rect {
    if (ancho <= 0 || alto <= 0 || caja.width <= 0) return Rect(0f, 0f, caja.width.toFloat(), caja.height.toFloat())
    val escala = minOf(caja.width.toFloat() / ancho, caja.height.toFloat() / alto)
    val w = ancho * escala
    val h = alto * escala
    val x = (caja.width - w) / 2f
    val y = (caja.height - h) / 2f
    return Rect(x, y, x + w, y + h)
}

/**
 * La vista previa: una SurfaceView donde dibuja el motor, más los gestos (tocar para
 * enfocar, doble toque para cambiar de cámara, pellizcar para hacer zoom) y lo que se
 * dibuja encima solo para ti (cuadrícula y anillo de enfoque; nunca sale en la foto).
 */
@Composable
fun VisorCamara(vm: VirdViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val estado by vm.camara.estado.collectAsState()
    val estadoActual by rememberUpdatedState(estado)
    var caja by remember { mutableStateOf(IntSize.Zero) }
    var foco by remember { mutableStateOf(Offset.Zero) }
    var toques by remember { mutableIntStateOf(0) }
    val salida = vm.tamanoSalida
    val rect = rectImagen(caja, salida.width, salida.height)
    val rectActual by rememberUpdatedState(rect)

    Box(modifier.onSizeChanged { caja = it }) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        private var creada = false
                        override fun surfaceCreated(h: SurfaceHolder) {}
                        override fun surfaceChanged(h: SurfaceHolder, formato: Int, w: Int, alto: Int) {
                            if (!creada) {
                                vm.motor.fijarVista(h.surface, w, alto)
                                creada = true
                            } else {
                                vm.motor.cambiarTamanoVista(w, alto)
                            }
                        }
                        override fun surfaceDestroyed(h: SurfaceHolder) {
                            creada = false
                            vm.motor.fijarVista(null, 0, 0)
                        }
                    })
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Gestos
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { p ->
                            val r = rectActual
                            if (!r.contains(p) || !estadoActual.abierta) return@detectTapGestures
                            val volteada = (vm.efectos[Efectos.ESPEJO]?.activo == true) xor vm.motor.espejoVista
                            vm.camara.enfocar(pantallaDe(context), p.x - r.left, p.y - r.top, r.width, r.height, volteada)
                            foco = p
                            toques++
                        },
                        onDoubleTap = { vm.cambiarCamara() },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) vm.camara.zoom(estadoActual.zoom * zoom)
                    }
                },
        )

        // Cuadrícula (regla de tercios) sobre la imagen.
        if (vm.ajustes.cuadricula && salida.width > 0) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Color.White.copy(alpha = 0.35f)
                val g = 1.dp.toPx()
                for (i in 1..2) {
                    val x = rect.left + rect.width * i / 3f
                    val y = rect.top + rect.height * i / 3f
                    drawLine(c, Offset(x, rect.top), Offset(x, rect.bottom), g)
                    drawLine(c, Offset(rect.left, y), Offset(rect.right, y), g)
                }
            }
        }

        // Anillo de enfoque.
        if (toques > 0) {
            val alfa = remember { Animatable(0f) }
            val escala = remember { Animatable(1f) }
            LaunchedEffect(toques) {
                alfa.snapTo(1f)
                escala.snapTo(1.4f)
                escala.animateTo(1f, tween(220))
                alfa.animateTo(0f, tween(900, delayMillis = 600))
            }
            val radio = with(LocalDensity.current) { 34.dp.toPx() }
            Canvas(Modifier.fillMaxSize().alpha(alfa.value)) {
                drawCircle(C.aviso, radius = radio * escala.value, center = foco, style = Stroke(2.dp.toPx()))
                drawCircle(C.aviso, radius = 3.dp.toPx(), center = foco)
            }
        }

        // Parpadeo al tomar una foto.
        if (vm.destello > 0) {
            val alfa = remember { Animatable(0f) }
            LaunchedEffect(vm.destello) {
                alfa.snapTo(0.85f)
                alfa.animateTo(0f, tween(260))
            }
            Box(Modifier.fillMaxSize().alpha(alfa.value).background(Color.Black))
        }

        // Cuenta regresiva del temporizador.
        if (vm.cuentaRegresiva > 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CuentaRegresiva(vm.cuentaRegresiva)
            }
        }

        EstadoVisor(vm, estado.abierta, estado.error, Modifier.align(Alignment.Center))
    }
}
