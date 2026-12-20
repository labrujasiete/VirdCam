package com.virdcam.app.gl

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Detecta la silueta de la persona con MediaPipe (los mismos modelos que en escritorio).
 * Trabaja en su propio hilo: el motor le pasa un cuadro chico y sigue dibujando sin
 * esperar; la máscara nueva se usa en cuanto está lista.
 */
class Segmentador(private val context: Context) {
    private val hilo = Executors.newSingleThreadExecutor { Thread(it, "VirdSegmentador") }
    private val ocupado = AtomicBoolean(false)
    private val modelos = HashMap<Boolean, ImageSegmenter>()
    private var bitmap: Bitmap? = null
    private var previa: FloatArray? = null
    private var ultimoTs = 0L
    @Volatile var fallo: String? = null
        private set

    /** Máscara lista para subir a la GPU (bytes 0..255, filas de arriba hacia abajo). */
    class Mascara(val datos: ByteBuffer, val ancho: Int, val alto: Int)

    @Volatile var mascaraNueva: Mascara? = null

    val libre: Boolean get() = !ocupado.get() && fallo == null

    /** Precarga los modelos para que activar el fondo no dé un tirón. */
    fun precargar() {
        hilo.execute {
            runCatching { modelo(false); modelo(true) }.onFailure { marcarFallo(it) }
        }
    }

    /** [rgba] tiene el cuadro chico con las filas de arriba hacia abajo. Se copia. */
    fun enviar(rgba: ByteBuffer, ancho: Int, alto: Int) {
        if (!ocupado.compareAndSet(false, true)) return
        val copia = ByteBuffer.allocateDirect(ancho * alto * 4)
        rgba.position(0)
        copia.put(rgba).position(0)
        hilo.execute {
            try {
                procesar(copia, ancho, alto)
            } catch (t: Throwable) {
                marcarFallo(t)
            } finally {
                ocupado.set(false)
            }
        }
    }

    private fun marcarFallo(t: Throwable) {
        Log.e("VirdCam", "Los efectos de fondo no están disponibles", t)
        fallo = t.message ?: t.javaClass.simpleName
    }

    private fun modelo(apaisado: Boolean): ImageSegmenter = modelos.getOrPut(apaisado) {
        val archivo = if (apaisado) "selfie_segmenter_landscape.tflite" else "selfie_segmenter.tflite"
        val opciones = ImageSegmenter.ImageSegmenterOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(archivo).build())
            .setRunningMode(RunningMode.VIDEO)
            .setOutputConfidenceMasks(true)
            .setOutputCategoryMask(false)
            .build()
        ImageSegmenter.createFromOptions(context, opciones)
    }

    private fun procesar(rgba: ByteBuffer, ancho: Int, alto: Int) {
        val apaisado = ancho > alto
        val bmp = bitmap?.takeIf { it.width == ancho && it.height == alto }
            ?: Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888).also { bitmap = it }
        bmp.copyPixelsFromBuffer(rgba)
        val ts = maxOf(SystemClock.uptimeMillis(), ultimoTs + 1)  // debe ir siempre en aumento
        ultimoTs = ts
        val resultado = modelo(apaisado).segmentForVideo(BitmapImageBuilder(bmp).build(), ts)
        val mascaras = resultado.confidenceMasks().orElse(null) ?: return
        val imagen = mascaras[0]
        val w = imagen.width
        val h = imagen.height
        val flotantes = ByteBufferExtractor.extract(imagen).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val n = w * h
        val m = previa?.takeIf { it.size == n }
        val nueva = FloatArray(n)
        flotantes.get(nueva, 0, minOf(n, flotantes.remaining()))
        // Suavizado en el tiempo para que el borde no tiemble entre cuadros.
        if (m != null) {
            for (i in 0 until n) nueva[i] = 0.65f * nueva[i] + 0.35f * m[i]
        }
        previa = nueva
        val bytes = ByteBuffer.allocateDirect(n)
        for (i in 0 until n) bytes.put(i, (nueva[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
        mascaraNueva = Mascara(bytes, w, h)
        resultado.confidenceMasks().ifPresent { lista -> lista.forEach { it.close() } }
    }

    /** Olvida la máscara anterior (al cambiar de cámara, para que no se mezclen). */
    fun reiniciar() {
        hilo.execute { previa = null }
        mascaraNueva = null
    }

    fun cerrar() {
        hilo.execute {
            modelos.values.forEach { runCatching { it.close() } }
            modelos.clear()
        }
        hilo.shutdown()
    }
}
