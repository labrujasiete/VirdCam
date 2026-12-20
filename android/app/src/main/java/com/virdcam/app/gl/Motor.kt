package com.virdcam.app.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import com.virdcam.app.datos.EfectoActivo
import com.virdcam.app.grabacion.Grabador
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Motor de VirdCam: cámara → efectos en la GPU → vista previa + grabación + fotos.
 *
 * Todo el trabajo de OpenGL ocurre en un hilo propio. La cámara entrega cada cuadro en
 * una SurfaceTexture; el motor lo pone derecho según la orientación de la pantalla, le
 * aplica los efectos activos (cada uno es un shader) y dibuja el resultado en la vista
 * previa y, si se está grabando, en la superficie del codificador. Lo que ves es
 * exactamente lo que se graba.
 */
class Motor(context: Context) {

    // ---- Estado que la interfaz cambia (se lee en el hilo de GL) --------------

    @Volatile var efectos: List<EfectoActivo> = emptyList()
    @Volatile var espejoVista = false

    /** fps, ms de proceso por cuadro, ancho, alto. Se llama desde el hilo de GL. */
    @Volatile var alEstadisticas: ((Float, Float, Int, Int) -> Unit)? = null
    /** Tamaño de la imagen procesada (cambia al girar la pantalla o cambiar de cámara). */
    @Volatile var alCambiarTamano: ((Size) -> Unit)? = null
    /** Se llama si el motor no puede arrancar (sin OpenGL ES 3, por ejemplo). */
    @Volatile var alError: ((String) -> Unit)? = null

    @Volatile private var frontal = false
    @Volatile private var rotacionSensor = 90
    @Volatile private var rotacionPantalla = 0

    val segmentador = Segmentador(context.applicationContext)

    // ---- Hilo de GL ------------------------------------------------------------

    private val hilo = HandlerThread("VirdGL").apply { start() }
    private val handler = Handler(hilo.looper)
    private val ejecutor = Executor { handler.post(it) }

    private lateinit var egl: EglCore
    private lateinit var cuadro: Cuadro
    private val programas = HashMap<String, Programa>()
    private val fbos = HashMap<String, Fbo>()
    private var listo = false

    private class Entrada(val textura: Int, val st: SurfaceTexture, val tamano: Size)
    private var entrada: Entrada? = null
    private val matrizTextura = FloatArray(16)

    private var vista: EGLSurface? = null
    private var vistaAncho = 0
    private var vistaAlto = 0

    private var grabador: Grabador? = null
    private var superficieGrabador: EGLSurface? = null
    private var grabadorVertical = false

    private var ancho = 0
    private var alto = 0

    // Fondo virtual
    private var texturaFondo = 0
    private var fondoAncho = 1
    private var fondoAlto = 1
    private var fondoEstirar = true

    // Máscara de silueta
    private var texturaMascara = 0
    private var mascaraAncho = 1
    private var mascaraAlto = 1
    private var hayMascara = false
    private val pbos = IntArray(2)
    private var pboTam = Size(0, 0)
    private var pboIndice = 0
    private var pboPendiente = BooleanArray(2)

    @Volatile private var pedidoFoto: ((Bitmap) -> Unit)? = null

    private val azar = Random()
    private val t0 = System.nanoTime()
    private var cuadros = 0
    private var tiempoProceso = 0L
    private var inicioVentana = System.nanoTime()

    init {
        handler.post {
            try {
                egl = EglCore()
                cuadro = Cuadro()
                compilarProgramas()
                texturaMascara = crearTextura2D()
                texturaFondo = crearTextura2D()
                GLES30.glGenBuffers(2, pbos, 0)
                listo = true
            } catch (t: Throwable) {
                Log.e("VirdCam", "No se pudo iniciar OpenGL", t)
                alError?.invoke("Tu dispositivo no pudo iniciar los efectos (OpenGL ES 3): ${t.message}")
            }
        }
        segmentador.precargar()
    }

    private fun compilarProgramas() {
        val v = Shaders.VERTICE
        programas["entrada"] = Programa(v, Shaders.ENTRADA)
        val fuentes = mapOf(
            "copiar" to Shaders.COPIAR, "gauss" to Shaders.GAUSS, "bilateral" to Shaders.BILATERAL,
            "espejo" to Shaders.ESPEJO, "fondo" to Shaders.FONDO, "belleza" to Shaders.BELLEZA,
            "calido" to Shaders.CALIDO, "frio" to Shaders.FRIO, "gris" to Shaders.GRIS,
            "sepia" to Shaders.SEPIA, "termica" to Shaders.TERMICA, "invertido" to Shaders.INVERTIDO,
            "solarizado" to Shaders.SOLARIZADO, "posterizado" to Shaders.POSTERIZADO,
            "caricatura" to Shaders.CARICATURA, "grisInvertido" to Shaders.GRIS_INVERTIDO,
            "boceto" to Shaders.BOCETO, "bordes" to Shaders.BORDES, "neon" to Shaders.NEON,
            "pixelado" to Shaders.PIXELADO, "glitch" to Shaders.GLITCH, "vhs" to Shaders.VHS,
            "vineta" to Shaders.VINETA,
        )
        for ((nombre, fuente) in fuentes) programas[nombre] = Programa(v, fuente)
    }

    // =========================================================================
    // API para la interfaz y la cámara
    // =========================================================================

    /** Datos de la cámara activa. Llamar antes de vincularla. */
    fun configurarCamara(frontal: Boolean, rotacionSensor: Int) {
        if (frontal != this.frontal) {
            segmentador.reiniciar()
            handler.post { hayMascara = false }
        }
        this.frontal = frontal
        this.rotacionSensor = rotacionSensor
    }

    /** Rotación de la pantalla en grados (0, 90, 180, 270). */
    fun fijarRotacionPantalla(grados: Int) {
        rotacionPantalla = grados
    }

    val proveedorSuperficie = Preview.SurfaceProvider { request -> handler.post { atenderPedido(request) } }

    private fun atenderPedido(request: SurfaceRequest) {
        if (!listo) {
            request.willNotProvideSurface()
            return
        }
        val tam = request.resolution
        val tex = crearTexturaOes()
        val st = SurfaceTexture(tex)
        st.setDefaultBufferSize(tam.width, tam.height)
        val superficie = Surface(st)
        val nueva = Entrada(tex, st, tam)
        entrada = nueva
        st.setOnFrameAvailableListener({ if (entrada === nueva) dibujar() }, handler)
        request.provideSurface(superficie, ejecutor) {
            superficie.release()
            st.release()
            GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
            if (entrada === nueva) entrada = null
        }
    }

    /** La superficie de la vista previa (o null cuando se destruye). Espera a que se aplique. */
    fun fijarVista(superficie: Surface?, w: Int, h: Int) {
        val hecho = CountDownLatch(1)
        handler.post {
            try {
                if (listo) {
                    vista?.let { egl.liberarSuperficie(it) }
                    vista = null
                    if (superficie != null && superficie.isValid) {
                        vista = egl.crearSuperficie(superficie)
                        vistaAncho = w
                        vistaAlto = h
                    }
                }
            } catch (t: Throwable) {
                Log.e("VirdCam", "No se pudo usar la vista previa", t)
            } finally {
                hecho.countDown()
            }
        }
        hecho.await(2, TimeUnit.SECONDS)
    }

    fun cambiarTamanoVista(w: Int, h: Int) = handler.post {
        vistaAncho = w
        vistaAlto = h
    }

    /** Imagen para el fondo virtual. [estirar] para degradados (no se recortan). */
    fun fijarFondo(bmp: Bitmap?, estirar: Boolean) = handler.post {
        if (!listo || bmp == null) return@post
        // Se sube volteada: así las filas quedan con la orientación de OpenGL.
        val volteada = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { preScale(1f, -1f) }, true)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texturaFondo)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, volteada, 0)
        fondoAncho = bmp.width
        fondoAlto = bmp.height
        fondoEstirar = estirar
        volteada.recycle()
    }

    /** Pide una foto del próximo cuadro procesado (con efectos, sin el espejo de la vista). */
    fun tomarFoto(alTerminar: (Bitmap) -> Unit) {
        pedidoFoto = alTerminar
    }

    /** Tamaño actual de la imagen procesada. */
    fun tamano(): Size = Size(ancho, alto)

    /**
     * Empieza a grabar. [crear] recibe el tamaño del búfer (siempre horizontal) y si el
     * video es vertical, y devuelve el grabador ya configurado.
     */
    fun iniciarGrabacion(crear: (anchoBufer: Int, altoBufer: Int, vertical: Boolean) -> Grabador, alFallar: (Throwable) -> Unit) =
        handler.post {
            try {
                check(listo && ancho > 0) { "La cámara todavía no está lista" }
                val vertical = alto > ancho
                val w = par(max(ancho, alto))
                val h = par(min(ancho, alto))
                val g = crear(w, h, vertical)
                superficieGrabador = egl.crearSuperficie(g.superficie)
                grabadorVertical = vertical
                g.iniciar()
                grabador = g
            } catch (t: Throwable) {
                alFallar(t)
            }
        }

    /** Deja de dibujar en el codificador y devuelve el grabador para que lo cierre. */
    fun terminarGrabacion(alTerminar: (Grabador?) -> Unit) = handler.post {
        val g = grabador
        grabador = null
        superficieGrabador?.let { egl.liberarSuperficie(it) }
        superficieGrabador = null
        alTerminar(g)
    }

    fun liberar() {
        handler.post {
            if (listo) {
                vista?.let { egl.liberarSuperficie(it) }
                superficieGrabador?.let { egl.liberarSuperficie(it) }
                programas.values.forEach { it.liberar() }
                fbos.values.forEach { it.liberar() }
                cuadro.liberar()
                GLES30.glDeleteBuffers(2, pbos, 0)
                egl.liberar()
            }
            hilo.quitSafely()
        }
        segmentador.cerrar()
    }

    // =========================================================================
    // Dibujo de cada cuadro
    // =========================================================================

    private fun dibujar() {
        val e = entrada ?: return
        if (!listo) return
        val inicio = System.nanoTime()
        try {
            if (vista != null) egl.hacerActual(vista!!) else egl.hacerActualPbuffer()
            e.st.updateTexImage()
            e.st.getTransformMatrix(matrizTextura)
        } catch (t: Throwable) {
            return
        }

        // Tamaño de la imagen derecha (según cómo esté girada la pantalla).
        val girado = (rotacionSensor + rotacionPantalla) % 180 != 0
        val w = if (girado) e.tamano.height else e.tamano.width
        val h = if (girado) e.tamano.width else e.tamano.height
        if (w != ancho || h != alto) {
            ancho = w
            alto = h
            alCambiarTamano?.invoke(Size(w, h))
        }

        // 1) Cámara → imagen derecha. La SurfaceTexture ya compensa la orientación del
        // sensor respecto a la posición natural del dispositivo (y voltea la frontal);
        // aquí se compensa el giro de la pantalla y se quita el volteo de la frontal.
        var actual = fbo("a", w, h)
        actual.enlazar()
        val pe = programas["entrada"]!!
        pe.usar()
        pe.mat4("uTexMatrix", matrizTextura)
        pe.mat2("uRot", Rot.de(rotacionPantalla, espejo = frontal))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, e.textura)
        pe.i("uTex", 0)
        cuadro.dibujar()

        // 2) Efectos, en orden.
        subirMascaraNueva()
        for (ef in efectos) {
            val siguiente = aplicar(ef, actual)
            if (siguiente != null) actual = siguiente
        }

        // 3) Foto.
        pedidoFoto?.let { alTerminar ->
            pedidoFoto = null
            alTerminar(leerImagen(actual))
        }

        // 4) Grabación.
        val g = grabador
        val sg = superficieGrabador
        if (g != null && sg != null) {
            val pts = g.ptsNs()
            if (pts != null) {
                egl.hacerActual(sg)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, g.ancho, g.alto)
                dibujarTextura(actual.textura, if (grabadorVertical) Rot.de(90) else Rot.IDENTIDAD)
                egl.tiempoPresentacion(sg, pts)
                egl.intercambiar(sg)
            }
        }

        // 5) Vista previa (con letterbox: se ve la imagen completa).
        vista?.let { v ->
            egl.hacerActual(v)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, vistaAncho, vistaAlto)
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            val escala = min(vistaAncho.toFloat() / w, vistaAlto.toFloat() / h)
            val dw = (w * escala).roundToInt()
            val dh = (h * escala).roundToInt()
            GLES30.glViewport((vistaAncho - dw) / 2, (vistaAlto - dh) / 2, dw, dh)
            dibujarTextura(actual.textura, if (espejoVista) Rot.ESPEJO_X else Rot.IDENTIDAD)
            egl.intercambiar(v)
        }

        // Estadísticas cada medio segundo.
        cuadros++
        val fin = System.nanoTime()
        tiempoProceso += fin - inicio
        if (fin - inicioVentana >= 500_000_000L) {
            alEstadisticas?.invoke(
                cuadros * 1e9f / (fin - inicioVentana), tiempoProceso / 1e6f / cuadros, w, h,
            )
            cuadros = 0
            tiempoProceso = 0
            inicioVentana = fin
        }
    }

    private fun dibujarTextura(textura: Int, rot: FloatArray) {
        val p = programas["copiar"]!!
        p.usar()
        p.mat4("uTexMatrix", IDENTIDAD4)
        p.mat2("uRot", rot)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textura)
        p.i("uTex", 0)
        cuadro.dibujar()
    }

    private fun leerImagen(origen: Fbo): Bitmap {
        origen.enlazar()
        val buf = ByteBuffer.allocateDirect(origen.ancho * origen.alto * 4).order(ByteOrder.nativeOrder())
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(0, 0, origen.ancho, origen.alto, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val bmp = Bitmap.createBitmap(origen.ancho, origen.alto, Bitmap.Config.ARGB_8888)
        buf.position(0)
        bmp.copyPixelsFromBuffer(buf)
        return bmp  // queda de cabeza: quien la recibe la voltea (fuera del hilo de GL)
    }

    // =========================================================================
    // Efectos
    // =========================================================================

    private fun fbo(nombre: String, w: Int, h: Int): Fbo {
        val ww = max(1, w)
        val hh = max(1, h)
        val f = fbos[nombre]
        if (f != null && f.ancho == ww && f.alto == hh) return f
        f?.liberar()
        return Fbo(ww, hh).also { fbos[nombre] = it }
    }

    /** La otra textura de la pareja de trabajo. */
    private fun otro(actual: Fbo): Fbo = if (actual === fbos["a"]) fbo("b", actual.ancho, actual.alto) else fbo("a", actual.ancho, actual.alto)

    private fun textura(unidad: Int, id: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unidad)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
    }

    /** Dibuja [origen] en [destino] con el programa [nombre]. */
    private fun pasada(nombre: String, origen: Fbo, destino: Fbo, s: Float = 0f, extra: Programa.() -> Unit = {}): Fbo {
        destino.enlazar()
        val p = programas[nombre]!!
        p.usar()
        p.mat4("uTexMatrix", IDENTIDAD4)
        p.mat2("uRot", Rot.IDENTIDAD)
        textura(0, origen.textura)
        p.i("uTex", 0)
        p.f2("uTexel", 1f / origen.ancho, 1f / origen.alto)
        p.f("uS", s)
        p.f("uTiempo", ((System.nanoTime() - t0) / 1e9).toFloat())
        p.extra()
        cuadro.dibujar()
        return destino
    }

    /** Desenfoque gaussiano de [a] (usa [b] de apoyo). [sigma] en píxeles de [a]. */
    private fun desenfocar(a: Fbo, b: Fbo, sigma: Float) {
        val iteraciones = if (sigma > 3f) 2 else 1
        val paso = max(0.5f, sigma / (1.41f * sqrt(iteraciones.toFloat())))
        repeat(iteraciones) {
            pasada("gauss", a, b) { f2("uDir", paso / a.ancho, 0f) }
            pasada("gauss", b, a) { f2("uDir", 0f, paso / a.alto) }
        }
    }

    /** Copia reducida de [origen] en el FBO [nombre]. */
    private fun reducir(origen: Fbo, nombre: String, divisor: Int): Fbo =
        pasada("copiar", origen, fbo(nombre, origen.ancho / divisor, origen.alto / divisor))

    private fun aplicar(ef: EfectoActivo, actual: Fbo): Fbo? {
        val s = ef.intensidad
        val w = actual.ancho
        val h = actual.alto
        val k = min(w, h) / 720f   // los parámetros en píxeles de escritorio son para 720p
        return when (ef.tecla) {
            "e" -> pasada("espejo", actual, otro(actual))
            "d" -> {
                leerParaSegmentar(actual)
                if (!hayMascara) return null
                val chico = reducir(actual, "fb_a", 4)
                desenfocar(chico, fbo("fb_b", chico.ancho, chico.alto), 1.1f + 3.6f * s)
                componerFondo(actual, chico.textura, floatArrayOf(1f, 1f, 0f, 0f), 0.4f)
            }
            "x" -> {
                leerParaSegmentar(actual)
                if (!hayMascara) return null
                componerFondo(actual, texturaFondo, uvCubrir(w, h), s)
            }
            "b" -> {
                val chico = reducir(actual, "bel_a", 2)
                val suave = pasada("bilateral", chico, fbo("bel_b", chico.ancho, chico.alto)) {
                    f("uPaso", 2f); f("uSigmaColor", 40f / 255f); f("uSigmaEsp", 4.5f)
                }
                pasada("belleza", actual, otro(actual), s) { textura(1, suave.textura); i("uSuave", 1) }
            }
            "c" -> pasada("calido", actual, otro(actual), s)
            "f" -> pasada("frio", actual, otro(actual), s)
            "1" -> pasada("gris", actual, otro(actual), s)
            "2" -> pasada("sepia", actual, otro(actual), s)
            "3" -> pasada("termica", actual, otro(actual), s)
            "4" -> pasada("invertido", actual, otro(actual), s)
            "s" -> pasada("solarizado", actual, otro(actual), s)
            "t" -> pasada("posterizado", actual, otro(actual), s)
            "5" -> {
                val a = reducir(actual, "car_a", 3)
                val b = fbo("car_b", a.ancho, a.alto)
                val bil: Programa.() -> Unit = { f("uPaso", 1f); f("uSigmaColor", 60f / 255f); f("uSigmaEsp", 3f) }
                pasada("bilateral", a, b, extra = bil)
                pasada("bilateral", b, a, extra = bil)
                pasada("caricatura", actual, otro(actual), s) { textura(1, a.textura); i("uPeq", 1) }
            }
            "6" -> {
                val a = pasada("grisInvertido", actual, fbo("bo_a", w / 2, h / 2))
                desenfocar(a, fbo("bo_b", a.ancho, a.alto), (2f + 6.3f * s) * k / 2f)
                pasada("boceto", actual, otro(actual), s) { textura(1, a.textura); i("uBorroso", 1) }
            }
            "7" -> {
                val bordes = pasada("bordes", actual, fbo("ne_bordes", w, h))
                val brillo = reducir(bordes, "ne_a", 4)
                desenfocar(brillo, fbo("ne_b", brillo.ancho, brillo.alto), 1.5f)
                val tono = ((System.nanoTime() - t0) / 1e9 * 40.0 % 180.0 / 180.0 * 360.0).toFloat()
                val color = Color.HSVToColor(floatArrayOf(tono, 1f, 1f))
                pasada("neon", actual, otro(actual), s) {
                    textura(1, bordes.textura); i("uBordes", 1)
                    textura(2, brillo.textura); i("uBrillo", 2)
                    f3("uColor", Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
                }
            }
            "8" -> pasada("pixelado", actual, otro(actual), s) { f("uBloque", max(2f, (4f + s * 36f) * k)) }
            "9" -> {
                val chico = reducir(actual, "des_a", 2)
                desenfocar(chico, fbo("des_b", chico.ancho, chico.alto), (0.8f + 4.5f * s) * k)
                pasada("copiar", chico, otro(actual))
            }
            "0" -> pasada("glitch", actual, otro(actual), s) {
                f("uDesp", (2f + s * 18f) * k)
                val bandas = FloatArray(40)
                var n = 0
                if (azar.nextFloat() < 0.2f + 0.5f * s) {
                    n = min(10, 1 + azar.nextInt(3 + (s * 6).toInt()))
                    for (i in 0 until n) {
                        val y = azar.nextFloat()
                        val altura = (4f + azar.nextFloat() * max(1f, h / 12f - 4f)) / h
                        bandas[i * 4] = y
                        bandas[i * 4 + 1] = y + altura
                        bandas[i * 4 + 2] = (azar.nextFloat() * 2f - 1f) * 0.1f
                    }
                }
                vec4Array("uBandas", bandas, 10)
                i("uNumBandas", n)
            }
            "v" -> pasada("vhs", actual, otro(actual), s) {
                f("uDesp", (1f + s * 4f) * k)
                f("uAlto", h.toFloat())
                f("uSemilla", azar.nextInt(8) * 17.31f)
                f("uPeriodo", 2f * max(1, (h / 720f).roundToInt()))
            }
            "i" -> pasada("vineta", actual, otro(actual), s)
            else -> null
        }
    }

    private fun componerFondo(actual: Fbo, texFondo: Int, uv: FloatArray, suavidad: Float): Fbo =
        pasada("fondo", actual, otro(actual)) {
            textura(1, texturaMascara); i("uMascara", 1)
            textura(2, texFondo); i("uFondo", 2)
            f4("uFondoUv", uv[0], uv[1], uv[2], uv[3])
            f2("uMascaraTexel", 1f / mascaraAncho, 1f / mascaraAlto)
            f("uSuavidad", suavidad)
        }

    /** Escala y desplazamiento para que el fondo llene la imagen sin deformarse. */
    private fun uvCubrir(w: Int, h: Int): FloatArray {
        if (fondoEstirar) return floatArrayOf(1f, 1f, 0f, 0f)
        val ai = fondoAncho.toFloat() / fondoAlto
        val ao = w.toFloat() / h
        return if (ai > ao) {
            val sx = ao / ai
            floatArrayOf(sx, 1f, (1f - sx) / 2f, 0f)
        } else {
            val sy = ai / ao
            floatArrayOf(1f, sy, 0f, (1f - sy) / 2f)
        }
    }

    // ---- Segmentación ----------------------------------------------------------

    /**
     * Reduce la imagen al tamaño del modelo y la lee de la GPU sin detenerla: la lectura
     * se pide en este cuadro (a un búfer de píxeles) y se recoge en el siguiente.
     */
    private fun leerParaSegmentar(origen: Fbo) {
        if (segmentador.fallo != null) return
        val apaisado = origen.ancho.toFloat() / origen.alto > 1.3f
        val tw = 256
        val th = if (apaisado) 144 else 256
        val bytes = tw * th * 4
        if (pboTam.width != tw || pboTam.height != th) {
            for (i in 0..1) {
                GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbos[i])
                GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, bytes, null, GLES30.GL_STREAM_READ)
                pboPendiente[i] = false
            }
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            pboTam = Size(tw, th)
        }

        // Recoger la lectura del cuadro anterior.
        val anterior = 1 - pboIndice
        if (pboPendiente[anterior]) {
            pboPendiente[anterior] = false
            if (segmentador.libre) {
                GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbos[anterior])
                val mapa = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, bytes, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
                if (mapa != null) segmentador.enviar(mapa.order(ByteOrder.nativeOrder()), tw, th)
                GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
                GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            }
        }

        // Pedir la lectura de este cuadro (volteado: las filas quedan de arriba hacia abajo).
        if (segmentador.libre || !pboPendiente[pboIndice]) {
            val chico = fbo("seg", tw, th)
            chico.enlazar()
            val p = programas["copiar"]!!
            p.usar()
            p.mat4("uTexMatrix", IDENTIDAD4)
            p.mat2("uRot", VOLTEAR_Y)
            textura(0, origen.textura)
            p.i("uTex", 0)
            cuadro.dibujar()
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbos[pboIndice])
            GLES30.glReadPixels(0, 0, tw, th, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            pboPendiente[pboIndice] = true
            pboIndice = 1 - pboIndice
        }
    }

    private fun subirMascaraNueva() {
        val m = segmentador.mascaraNueva ?: return
        segmentador.mascaraNueva = null
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texturaMascara)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        m.datos.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, m.ancho, m.alto, 0,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, m.datos)
        mascaraAncho = m.ancho
        mascaraAlto = m.alto
        hayMascara = true
    }

    companion object {
        private val IDENTIDAD4 = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
        private val VOLTEAR_Y = floatArrayOf(1f, 0f, 0f, -1f)

        private fun par(v: Int) = v and 1.inv()
    }
}
