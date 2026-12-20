package com.virdcam.app.grabacion

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Graba en MP4 (H.264 + AAC) lo que el motor dibuja en [superficie]. El archivo va
 * directo a la galería (Películas/VirdCam). Se puede pausar y reanudar.
 *
 * El búfer del codificador siempre es horizontal; si el video es vertical se graba
 * girado y se marca la orientación en el MP4 (así lo aceptan todos los codificadores).
 */
class Grabador(
    context: Context,
    val ancho: Int,
    val alto: Int,
    fps: Int,
    bitrate: Int,
    conAudio: Boolean,
    orientacion: Int,
) {
    private val resolver = context.contentResolver
    val uri: Uri
    private val pfd: ParcelFileDescriptor
    private val muxer: MediaMuxer
    private val codecVideo: MediaCodec
    val superficie: Surface

    private val lock = Object()
    private var esperaAudio = conAudio
    private var pistaVideo = -1
    private var pistaAudio = -1
    private var muxerIniciado = false
    private var muestrasEscritas = 0
    private val pendientes = ArrayList<Pendiente>()

    @Volatile private var terminando = false
    private var hiloVideo: Thread? = null
    private var hiloAudio: Thread? = null

    private var inicioNs = 0L
    @Volatile var pausado = false
        private set
    private var pausadoDesde = 0L
    private var pausadoTotal = 0L
    private var ultimoPtsVideo = -1L

    private class Pendiente(val video: Boolean, val datos: ByteBuffer, val info: MediaCodec.BufferInfo)

    init {
        val nombre = "VirdCam_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        val valores = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, nombre)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VirdCam")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores)
            ?: error("No se pudo crear el archivo de video")
        try {
            pfd = resolver.openFileDescriptor(uri, "rw") ?: error("No se pudo abrir el archivo de video")
            muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(orientacion)

            val formato = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ancho, alto).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codecVideo = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codecVideo.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            superficie = codecVideo.createInputSurface()
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    fun iniciar() {
        inicioNs = System.nanoTime()
        codecVideo.start()
        hiloVideo = Thread({ vaciarVideo() }, "VirdVideo").apply { start() }
        if (esperaAudio) hiloAudio = Thread({ bucleAudio() }, "VirdAudio").apply { start() }
    }

    /** Tiempo de presentación del cuadro que se va a dibujar, o null si está en pausa. */
    fun ptsNs(): Long? {
        if (pausado || terminando) return null
        var pts = System.nanoTime() - inicioNs - pausadoTotal
        if (pts <= ultimoPtsVideo) pts = ultimoPtsVideo + 1000
        ultimoPtsVideo = pts
        return pts
    }

    /** Duración grabada (sin las pausas), en milisegundos. */
    fun duracionMs(): Long {
        val ahora = if (pausado) pausadoDesde else System.nanoTime()
        return (ahora - inicioNs - pausadoTotal) / 1_000_000
    }

    fun pausar() {
        if (pausado) return
        pausadoDesde = System.nanoTime()
        pausado = true
    }

    fun reanudar() {
        if (!pausado) return
        pausadoTotal += System.nanoTime() - pausadoDesde
        pausado = false
    }

    /**
     * Termina el archivo. Llamar después de que el motor dejó de dibujar en la superficie.
     * Bloquea hasta que el MP4 queda cerrado; devuelve su Uri o null si quedó vacío.
     */
    fun detener(): Uri? {
        terminando = true
        runCatching { codecVideo.signalEndOfInputStream() }
        hiloVideo?.join(5000)
        hiloAudio?.join(5000)
        var ok = synchronized(lock) { muxerIniciado && muestrasEscritas > 0 }
        runCatching { codecVideo.stop() }
        runCatching { codecVideo.release() }
        runCatching { superficie.release() }
        if (ok) ok = runCatching { muxer.stop() }.isSuccess
        runCatching { muxer.release() }
        runCatching { pfd.close() }
        return if (ok) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri
        } else {
            resolver.delete(uri, null, null)
            null
        }
    }

    // -- muxer ---------------------------------------------------------------

    private fun formatoListo(video: Boolean, formato: MediaFormat) = synchronized(lock) {
        if (video) pistaVideo = muxer.addTrack(formato) else pistaAudio = muxer.addTrack(formato)
        intentarIniciarMuxer()
    }

    private fun intentarIniciarMuxer() {
        if (muxerIniciado || pistaVideo < 0 || (esperaAudio && pistaAudio < 0)) return
        muxer.start()
        muxerIniciado = true
        for (p in pendientes) muxer.writeSampleData(if (p.video) pistaVideo else pistaAudio, p.datos, p.info)
        muestrasEscritas += pendientes.count { it.video }
        pendientes.clear()
    }

    private fun audioNoDisponible() = synchronized(lock) {
        esperaAudio = false
        pendientes.removeAll { !it.video }
        intentarIniciarMuxer()
    }

    private fun escribir(video: Boolean, datos: ByteBuffer, info: MediaCodec.BufferInfo) = synchronized(lock) {
        if (!video && pistaAudio < 0 && muxerIniciado) return@synchronized
        if (muxerIniciado) {
            muxer.writeSampleData(if (video) pistaVideo else pistaAudio, datos, info)
            if (video) muestrasEscritas++
        } else {
            val copia = ByteBuffer.allocateDirect(info.size)
            copia.put(datos).flip()
            val i = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
            pendientes += Pendiente(video, copia, i)
        }
    }

    /** Saca una salida del codificador. 0 = no había nada, 1 = sacó algo, 2 = fin del flujo. */
    private fun vaciar(codec: MediaCodec, video: Boolean, info: MediaCodec.BufferInfo, espera: Long): Int {
        val idx = codec.dequeueOutputBuffer(info, espera)
        when {
            idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> formatoListo(video, codec.outputFormat)
            idx >= 0 -> {
                val buf = codec.getOutputBuffer(idx)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (buf != null && info.size > 0) {
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    escribir(video, buf, info)
                }
                codec.releaseOutputBuffer(idx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return 2
            }
            else -> return 0
        }
        return 1
    }

    private fun vaciarVideo() {
        val info = MediaCodec.BufferInfo()
        var limite = Long.MAX_VALUE
        try {
            while (true) {
                if (vaciar(codecVideo, true, info, 10_000) == 2) break
                if (terminando) {
                    if (limite == Long.MAX_VALUE) limite = System.nanoTime() + 3_000_000_000L
                    if (System.nanoTime() > limite) break
                }
            }
        } catch (t: Throwable) {
            Log.e("VirdCam", "Error en el codificador de video", t)
        }
    }

    @SuppressLint("MissingPermission")
    private fun bucleAudio() {
        val tasa = 48000
        val grabadora: AudioRecord
        val codec: MediaCodec
        try {
            val minimo = AudioRecord.getMinBufferSize(tasa, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            grabadora = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, tasa, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimo * 2, 16384))
            if (grabadora.state != AudioRecord.STATE_INITIALIZED) {
                grabadora.release()
                error("Micrófono no disponible")
            }
            codec = try {
                val formato = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, tasa, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            } catch (t: Throwable) {
                grabadora.release()
                throw t
            }
            grabadora.startRecording()
        } catch (t: Throwable) {
            Log.w("VirdCam", "Se graba sin sonido", t)
            audioNoDisponible()
            return
        }
        val info = MediaCodec.BufferInfo()
        val descarte = ByteBuffer.allocateDirect(4096)
        var muestras = 0L
        try {
            while (!terminando) {
                if (pausado) {
                    descarte.clear()
                    grabadora.read(descarte, 4096)
                } else {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val leidos = grabadora.read(buf, minOf(buf.capacity(), 4096))
                        if (leidos > 0) {
                            codec.queueInputBuffer(idx, 0, leidos, muestras * 1_000_000L / tasa, 0)
                            muestras += leidos / 2
                        } else {
                            codec.queueInputBuffer(idx, 0, 0, muestras * 1_000_000L / tasa, 0)
                        }
                    }
                }
                while (true) {
                    val r = vaciar(codec, false, info, 0)
                    if (r == 0) break
                    if (r == 2) return
                }
            }
            // Fin del flujo de audio.
            val limite = System.nanoTime() + 2_000_000_000L
            var enviado = false
            while (System.nanoTime() < limite) {
                if (!enviado) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        codec.queueInputBuffer(idx, 0, 0, muestras * 1_000_000L / tasa, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        enviado = true
                    }
                }
                if (vaciar(codec, false, info, 10_000) == 2) break
            }
        } catch (t: Throwable) {
            Log.e("VirdCam", "Error en el codificador de audio", t)
        } finally {
            runCatching { grabadora.stop() }
            grabadora.release()
            runCatching { codec.stop() }
            codec.release()
        }
    }
}
