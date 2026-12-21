package com.virdcam.app

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaActionSound
import android.net.Uri
import android.util.Size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.virdcam.app.camara.Camara
import com.virdcam.app.datos.Ajustes
import com.virdcam.app.datos.Almacen
import com.virdcam.app.datos.EfectoActivo
import com.virdcam.app.datos.Efectos
import com.virdcam.app.datos.EstadoEfecto
import com.virdcam.app.datos.Flash
import com.virdcam.app.datos.Fondo
import com.virdcam.app.datos.Fondos
import com.virdcam.app.datos.Modo
import com.virdcam.app.datos.Preset
import com.virdcam.app.datos.Presets
import com.virdcam.app.gl.Motor
import com.virdcam.app.grabacion.Galeria
import com.virdcam.app.grabacion.Grabador
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VirdViewModel(app: Application) : AndroidViewModel(app) {
    private val contexto = app.applicationContext
    private val almacen = Almacen(contexto)
    private val catalogoFondos = Fondos(contexto)

    val motor = Motor(contexto)
    val camara = Camara(contexto, motor)
    /**
     * Sin sonido de obturador. Solo suena donde la ley lo exige (Japón, Corea…), que
     * Android informa desde la versión 13.
     */
    private val sonidos: MediaActionSound? =
        if (android.os.Build.VERSION.SDK_INT >= 33 && MediaActionSound.mustPlayShutterSound()) {
            MediaActionSound().apply {
                load(MediaActionSound.SHUTTER_CLICK)
                load(MediaActionSound.START_VIDEO_RECORDING)
                load(MediaActionSound.STOP_VIDEO_RECORDING)
            }
        } else null

    // ---- Estado observable por la interfaz -----------------------------------

    val efectos = mutableStateMapOf<String, EstadoEfecto>().apply { putAll(almacen.cargarEfectos()) }
    var ajustes by mutableStateOf(almacen.cargarAjustes())
        private set
    val presets = mutableStateListOf<Preset>().apply { addAll(almacen.cargarPresets()) }

    var fondos by mutableStateOf<List<Fondo>>(emptyList())
        private set
    val miniaturasFondos = mutableStateMapOf<String, Bitmap>()

    var permisoCamara by mutableStateOf(false)
    var permisoAudio by mutableStateOf(false)

    var tamanoSalida by mutableStateOf(Size(0, 0))
        private set
    var fps by mutableStateOf(0f)
        private set
    var msPorCuadro by mutableStateOf(0f)
        private set

    var grabando by mutableStateOf(false)
        private set
    var pausado by mutableStateOf(false)
        private set
    var duracionMs by mutableStateOf(0L)
        private set

    var cuentaRegresiva by mutableStateOf(0)
        private set
    var flashPantalla by mutableStateOf(false)
        private set
    /** Cambia cada vez que se toma una foto (para el parpadeo de la vista previa). */
    var destello by mutableStateOf(0)
        private set
    var ultimaCaptura by mutableStateOf<Pair<Uri, String>?>(null)
        private set
    var miniaturaCaptura by mutableStateOf<Bitmap?>(null)
        private set

    /** Mensaje corto para mostrar abajo (se borra solo). */
    var aviso by mutableStateOf<String?>(null)
        private set
    var errorMotor by mutableStateOf<String?>(null)
        private set

    /** Panel lateral/inferior (efectos, fondo, cámara, ajustes). */
    var panelAbierto by mutableStateOf(false)
    var dialogoPreset by mutableStateOf(false)

    fun irASeccion(i: Int) {
        if (ajustes.seccion != i) cambiarAjustes { it.copy(seccion = i) }
        panelAbierto = true
    }

    /** Tocar la sección que ya está abierta cierra el panel. */
    fun alternarSeccion(i: Int) {
        if (panelAbierto && ajustes.seccion == i) panelAbierto = false else irASeccion(i)
    }

    private var grabador: Grabador? = null
    private var trabajoTemporizador: Job? = null
    private var trabajoAviso: Job? = null
    private var dueno: LifecycleOwner? = null

    init {
        motor.alEstadisticas = { f, ms, _, _ ->
            viewModelScope.launch { fps = f; msPorCuadro = ms }
        }
        motor.alCambiarTamano = { t -> viewModelScope.launch { tamanoSalida = t } }
        motor.alError = { m -> viewModelScope.launch { errorMotor = m } }
        recargarFondos()
        aplicarEfectosAlMotor()
        cargarFondoActual()
        viewModelScope.launch(Dispatchers.IO) {
            val u = Galeria.ultima(contexto)
            val m = u?.let { Galeria.miniatura(contexto, it.first) }
            withContext(Dispatchers.Main) { ultimaCaptura = u; miniaturaCaptura = m }
        }
    }

    fun revisarPermisos() {
        permisoCamara = ContextCompat.checkSelfPermission(contexto, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        permisoAudio = ContextCompat.checkSelfPermission(contexto, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    // =========================================================================
    // Cámara
    // =========================================================================

    fun iniciarCamara(owner: LifecycleOwner) {
        dueno = owner
        if (permisoCamara) camara.vincular(owner, ajustes)
    }

    private fun reabrirCamara() {
        dueno?.let { if (permisoCamara) camara.vincular(it, ajustes) }
    }

    fun cambiarCamara() {
        val e = camara.estado.value
        if (!(e.hayFrontal && e.hayTrasera)) return
        cambiarAjustes(reabrir = true) { it.copy(frontal = !e.frontal) }
    }

    fun cambiarAjustes(reabrir: Boolean = false, cambio: (Ajustes) -> Ajustes) {
        val antes = ajustes
        ajustes = cambio(ajustes)
        almacen.guardarAjustes(ajustes)
        actualizarEspejoVista()
        if (antes.flash != ajustes.flash || antes.frontal != ajustes.frontal) aplicarLinterna()
        val necesitaReabrir = reabrir || antes.frontal != ajustes.frontal || antes.resolucion != ajustes.resolucion ||
            antes.aspecto43 != ajustes.aspecto43 || antes.fps != ajustes.fps || antes.estabilizacion != ajustes.estabilizacion
        if (necesitaReabrir) reabrirCamara()
    }

    fun alternarFlash() = cambiarAjustes { a ->
        a.copy(flash = when (a.flash) {
            Flash.APAGADO -> Flash.ENCENDIDO
            Flash.ENCENDIDO -> if (camara.estado.value.tieneFlash) Flash.LINTERNA else Flash.APAGADO
            Flash.LINTERNA -> Flash.APAGADO
        })
    }

    fun alternarTemporizador() = cambiarAjustes { a ->
        a.copy(temporizador = when (a.temporizador) { 0 -> 3; 3 -> 10; else -> 0 })
    }

    private fun aplicarLinterna() {
        val quiere = ajustes.flash == Flash.LINTERNA || (grabando && ajustes.flash == Flash.ENCENDIDO)
        camara.linterna(quiere && !camara.estado.value.frontal)
    }

    private fun actualizarEspejoVista() {
        motor.espejoVista = ajustes.espejoFrontal && camara.estado.value.frontal
    }

    fun alAbrirCamara() {
        actualizarEspejoVista()
        aplicarLinterna()
    }

    // =========================================================================
    // Efectos
    // =========================================================================

    private fun aplicarEfectosAlMotor() {
        motor.efectos = Efectos.LISTA.mapNotNull { ef ->
            efectos[ef.tecla]?.takeIf { it.activo }?.let { EfectoActivo(ef.tecla, it.intensidad) }
        }
    }

    private fun guardarEfectos() {
        aplicarEfectosAlMotor()
        almacen.guardarEfectos(efectos.toMap())
    }

    fun fijarEfecto(tecla: String, activo: Boolean) {
        val ef = Efectos.POR_TECLA[tecla] ?: return
        if (activo && ef.grupo != null) {
            for (otro in Efectos.LISTA) {
                if (otro.grupo == ef.grupo && otro.tecla != tecla) efectos[otro.tecla] = efectos[otro.tecla]!!.copy(activo = false)
            }
        }
        efectos[tecla] = efectos[tecla]!!.copy(activo = activo)
        if (activo && tecla == Efectos.FONDO_VIRTUAL) cargarFondoActual()
        guardarEfectos()
    }

    fun alternarEfecto(tecla: String) {
        val e = efectos[tecla] ?: return
        fijarEfecto(tecla, !e.activo)
        val nombre = Efectos.POR_TECLA[tecla]?.nombre ?: return
        mostrarAviso(if (!e.activo) "$nombre activado" else "$nombre desactivado")
    }

    fun fijarIntensidad(tecla: String, valor: Float) {
        efectos[tecla] = efectos[tecla]?.copy(intensidad = valor.coerceIn(0f, 1f)) ?: return
        guardarEfectos()
    }

    fun quitarTodos() {
        for (t in efectos.keys.toList()) efectos[t] = efectos[t]!!.copy(activo = false)
        guardarEfectos()
    }

    val cantidadActivos: Int get() = efectos.values.count { it.activo }

    // ---- Presets -------------------------------------------------------------

    fun presetActual(): Int = presets.indexOfFirst { Presets.coincide(it, efectos, nombreFondoActual()) }

    fun guardarPreset(nombre: String): Boolean {
        val limpio = nombre.trim()
        if (limpio.isEmpty() || cantidadActivos == 0) return false
        val p = Presets.desdeEstado(limpio, efectos, nombreFondoActual())
        val i = presets.indexOfFirst { it.nombre.equals(limpio, ignoreCase = true) }
        if (i >= 0) presets[i] = p else presets += p
        almacen.guardarPresets(presets)
        mostrarAviso("Preset «$limpio» guardado")
        return true
    }

    fun cargarPreset(indice: Int) {
        val p = presets.getOrNull(indice) ?: return
        for (t in efectos.keys.toList()) {
            val v = p.efectos[t]
            efectos[t] = if (v != null) EstadoEfecto(true, v) else efectos[t]!!.copy(activo = false)
        }
        if (p.fondo != null && fondos.any { it.nombre == p.fondo }) {
            cambiarAjustes { it.copy(fondo = p.fondo) }
            cargarFondoActual()
        }
        guardarEfectos()
        mostrarAviso("Preset «${p.nombre}»")
    }

    /** Agrega los presets de un presets.json (por ejemplo, el de la versión de escritorio). */
    fun importarPresets(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val nuevos = runCatching {
                val texto = contexto.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                almacen.parsearPresets(texto)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (nuevos.isNullOrEmpty()) {
                    mostrarAviso("Ese archivo no tiene presets de VirdCam")
                    return@withContext
                }
                for (p in nuevos) {
                    val i = presets.indexOfFirst { it.nombre.equals(p.nombre, ignoreCase = true) }
                    if (i >= 0) presets[i] = p else presets += p
                }
                almacen.guardarPresets(presets)
                mostrarAviso(if (nuevos.size == 1) "Se importó 1 preset" else "Se importaron ${nuevos.size} presets")
            }
        }
    }

    fun eliminarPreset(indice: Int) {
        if (indice !in presets.indices) return
        val p = presets.removeAt(indice)
        almacen.guardarPresets(presets)
        mostrarAviso("Preset «${p.nombre}» eliminado")
    }

    // ---- Fondos --------------------------------------------------------------

    /** 0 = ninguno, 1 = borroso, 2 = virtual. */
    val modoFondo: Int
        get() = when {
            efectos[Efectos.FONDO_BORROSO]?.activo == true -> 1
            efectos[Efectos.FONDO_VIRTUAL]?.activo == true -> 2
            else -> 0
        }

    fun fijarModoFondo(modo: Int) = when (modo) {
        1 -> fijarEfecto(Efectos.FONDO_BORROSO, true)
        2 -> fijarEfecto(Efectos.FONDO_VIRTUAL, true)
        else -> {
            fijarEfecto(Efectos.FONDO_BORROSO, false)
            fijarEfecto(Efectos.FONDO_VIRTUAL, false)
        }
    }

    fun recargarFondos() {
        fondos = catalogoFondos.lista()
        viewModelScope.launch(Dispatchers.IO) {
            for (f in fondos) {
                if (f.nombre in miniaturasFondos) continue
                val m = catalogoFondos.miniatura(f, 192, 108) ?: continue
                withContext(Dispatchers.Main) { miniaturasFondos[f.nombre] = m }
            }
        }
    }

    private fun fondoActual(): Fondo? = fondos.firstOrNull { it.nombre == ajustes.fondo } ?: fondos.firstOrNull()

    private fun cargarFondoActual() {
        val f = fondoActual() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val bmp = catalogoFondos.bitmap(f, 1920) ?: return@launch
            motor.fijarFondo(bmp, f is Fondo.Generado)
        }
    }

    fun elegirFondo(f: Fondo) {
        cambiarAjustes { it.copy(fondo = f.nombre) }
        cargarFondoActual()
        if (modoFondo != 2) fijarEfecto(Efectos.FONDO_VIRTUAL, true)
    }

    fun siguienteFondo() {
        if (fondos.isEmpty()) return
        val i = fondos.indexOf(fondoActual())
        val f = fondos[(i + 1) % fondos.size]
        elegirFondo(f)
        mostrarAviso("Fondo: ${f.nombre}")
    }

    fun nombreFondoActual(): String? = fondoActual()?.nombre

    fun agregarFondos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val n = catalogoFondos.agregar(uris)
            withContext(Dispatchers.Main) {
                recargarFondos()
                mostrarAviso(if (n == 1) "Se agregó 1 fondo" else "Se agregaron $n fondos")
            }
        }
    }

    fun eliminarFondo(f: Fondo) {
        if (catalogoFondos.eliminar(f)) {
            miniaturasFondos.remove(f.nombre)
            recargarFondos()
            if (ajustes.fondo == f.nombre) {
                cambiarAjustes { it.copy(fondo = null) }
                cargarFondoActual()
            }
        }
    }

    // =========================================================================
    // Fotos y video
    // =========================================================================

    /** El botón principal (también los botones de volumen y la barra espaciadora). */
    fun disparar() {
        if (!camara.estado.value.abierta) return
        if (cuentaRegresiva > 0) {           // tocar durante la cuenta la cancela
            trabajoTemporizador?.cancel()
            cuentaRegresiva = 0
            return
        }
        if (ajustes.modo == Modo.VIDEO && grabando) {
            detenerGrabacion()
            return
        }
        val accion = if (ajustes.modo == Modo.FOTO) ::capturarFoto else ::iniciarGrabacion
        if (ajustes.temporizador == 0) {
            accion()
            return
        }
        trabajoTemporizador = viewModelScope.launch {
            for (s in ajustes.temporizador downTo 1) {
                cuentaRegresiva = s
                delay(1000)
            }
            cuentaRegresiva = 0
            accion()
        }
    }

    fun capturarFoto() {
        viewModelScope.launch {
            val frontal = camara.estado.value.frontal
            val conFlash = ajustes.flash == Flash.ENCENDIDO && !grabando
            if (conFlash && frontal) {
                flashPantalla = true
                delay(450)
            } else if (conFlash && camara.estado.value.tieneFlash) {
                camara.linterna(true)
                delay(700)
            }
            sonidos?.play(MediaActionSound.SHUTTER_CLICK)
            destello++
            motor.tomarFoto { volteada -> guardarFoto(volteada) }
            if (conFlash) {
                delay(150)
                flashPantalla = false
                aplicarLinterna()
            }
        }
    }

    private fun guardarFoto(volteada: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val bmp = Bitmap.createBitmap(volteada, 0, 0, volteada.width, volteada.height,
                Matrix().apply { preScale(1f, -1f) }, false)
            volteada.recycle()
            val uri = Galeria.guardarFoto(contexto, bmp)
            val mini = Bitmap.createScaledBitmap(bmp, 256, 256 * bmp.height / bmp.width, true)
            bmp.recycle()
            withContext(Dispatchers.Main) {
                if (uri != null) {
                    ultimaCaptura = uri to "image/jpeg"
                    miniaturaCaptura = mini
                } else {
                    mostrarAviso("No se pudo guardar la foto")
                }
            }
        }
    }

    fun iniciarGrabacion() {
        if (grabando) return
        val fpsVideo = if (ajustes.fps == 60 && camara.estado.value.soporta60) 60 else 30
        val conAudio = ajustes.grabarAudio && permisoAudio
        grabando = true
        pausado = false
        duracionMs = 0
        aplicarLinterna()
        sonidos?.play(MediaActionSound.START_VIDEO_RECORDING)
        motor.iniciarGrabacion(
            crear = { w, h, vertical ->
                val factor = if (ajustes.videoAlta) 0.2f else 0.1f
                val bitrate = (w * h * fpsVideo * factor).toInt().coerceIn(2_000_000, 40_000_000)
                Grabador(contexto, w, h, fpsVideo, bitrate, conAudio, if (vertical) 90 else 0).also { grabador = it }
            },
            alFallar = { e ->
                viewModelScope.launch {
                    grabando = false
                    grabador = null
                    aplicarLinterna()
                    mostrarAviso("No se pudo grabar: ${e.message ?: "error desconocido"}")
                }
            },
        )
        viewModelScope.launch {
            while (isActive && grabando) {
                grabador?.let { duracionMs = it.duracionMs() }
                delay(200)
            }
        }
    }

    fun alternarPausa() {
        val g = grabador ?: return
        if (g.pausado) g.reanudar() else g.pausar()
        pausado = g.pausado
    }

    fun detenerGrabacion() {
        if (!grabando) return
        grabando = false
        pausado = false
        aplicarLinterna()
        sonidos?.play(MediaActionSound.STOP_VIDEO_RECORDING)
        motor.terminarGrabacion { g ->
            grabador = null
            viewModelScope.launch(Dispatchers.IO) {
                val uri = g?.detener()
                val mini = uri?.let { Galeria.miniatura(contexto, it) }
                withContext(Dispatchers.Main) {
                    if (uri != null) {
                        ultimaCaptura = uri to "video/mp4"
                        if (mini != null) miniaturaCaptura = mini
                        mostrarAviso("Video guardado en Películas/VirdCam")
                    } else {
                        mostrarAviso("El video quedó vacío y no se guardó")
                    }
                }
            }
        }
    }

    fun mostrarAviso(texto: String) {
        aviso = texto
        trabajoAviso?.cancel()
        trabajoAviso = viewModelScope.launch {
            delay(2200)
            aviso = null
        }
    }

    // =========================================================================
    // Ciclo de vida
    // =========================================================================

    /** La app pasa a segundo plano: se cierra la grabación y se guarda todo. */
    fun alDetener() {
        trabajoTemporizador?.cancel()
        cuentaRegresiva = 0
        flashPantalla = false
        if (grabando) detenerGrabacion()
        almacen.guardarEfectos(efectos.toMap())
        almacen.guardarAjustes(ajustes)
    }

    override fun onCleared() {
        motor.liberar()
        sonidos?.release()
    }
}
