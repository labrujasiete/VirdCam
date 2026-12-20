package com.virdcam.app.gl

import android.opengl.GLES11Ext
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Programa de shaders con caché de ubicaciones de uniforms. */
class Programa(vertice: String, fragmento: String) {
    val id: Int
    private val ubicaciones = HashMap<String, Int>()

    init {
        val vs = compilar(GLES30.GL_VERTEX_SHADER, vertice)
        val fs = compilar(GLES30.GL_FRAGMENT_SHADER, fragmento)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vs)
        GLES30.glAttachShader(id, fs)
        GLES30.glLinkProgram(id)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(id)
            GLES30.glDeleteProgram(id)
            error("Error al enlazar shader: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
    }

    fun usar() = GLES30.glUseProgram(id)

    private fun u(nombre: String): Int = ubicaciones.getOrPut(nombre) { GLES30.glGetUniformLocation(id, nombre) }

    fun f(nombre: String, v: Float) = GLES30.glUniform1f(u(nombre), v)
    fun f2(nombre: String, a: Float, b: Float) = GLES30.glUniform2f(u(nombre), a, b)
    fun f3(nombre: String, a: Float, b: Float, c: Float) = GLES30.glUniform3f(u(nombre), a, b, c)
    fun f4(nombre: String, a: Float, b: Float, c: Float, d: Float) = GLES30.glUniform4f(u(nombre), a, b, c, d)
    fun i(nombre: String, v: Int) = GLES30.glUniform1i(u(nombre), v)
    fun mat4(nombre: String, m: FloatArray) = GLES30.glUniformMatrix4fv(u(nombre), 1, false, m, 0)
    fun mat2(nombre: String, m: FloatArray) = GLES30.glUniformMatrix2fv(u(nombre), 1, false, m, 0)
    fun vec4Array(nombre: String, v: FloatArray, n: Int) = GLES30.glUniform4fv(u(nombre), n, v, 0)

    fun liberar() = GLES30.glDeleteProgram(id)

    companion object {
        private fun compilar(tipo: Int, fuente: String): Int {
            val s = GLES30.glCreateShader(tipo)
            GLES30.glShaderSource(s, fuente)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                val log = GLES30.glGetShaderInfoLog(s)
                GLES30.glDeleteShader(s)
                error("Error al compilar shader: $log\n$fuente")
            }
            return s
        }
    }
}

/** Textura RGBA con su framebuffer para dibujar en ella. */
class Fbo(val ancho: Int, val alto: Int) {
    val textura: Int
    val framebuffer: Int

    init {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        textura = t[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textura)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, ancho, alto, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        parametrosTextura(GLES30.GL_TEXTURE_2D)
        val f = IntArray(1)
        GLES30.glGenFramebuffers(1, f, 0)
        framebuffer = f[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, textura, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    fun enlazar() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        GLES30.glViewport(0, 0, ancho, alto)
    }

    fun liberar() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
        GLES30.glDeleteTextures(1, intArrayOf(textura), 0)
    }
}

/** Rectángulo que cubre toda la pantalla (posición -1..1 y coordenadas de textura 0..1). */
class Cuadro {
    private val vao: Int
    private val vbo: Int

    init {
        val datos = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        val buffer = ByteBuffer.allocateDirect(datos.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(datos).position(0)
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        vao = ids[0]
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, datos.size * 4, buffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)
    }

    fun dibujar() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun liberar() {
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}

fun parametrosTextura(destino: Int) {
    GLES30.glTexParameteri(destino, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(destino, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(destino, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
    GLES30.glTexParameteri(destino, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
}

fun crearTexturaOes(): Int {
    val t = IntArray(1)
    GLES30.glGenTextures(1, t, 0)
    GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, t[0])
    parametrosTextura(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
    return t[0]
}

fun crearTextura2D(): Int {
    val t = IntArray(1)
    GLES30.glGenTextures(1, t, 0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
    parametrosTextura(GLES30.GL_TEXTURE_2D)
    return t[0]
}

/** Matrices 2x2 (en columnas, como las pide GLSL) para rotar/voltear coordenadas de textura. */
object Rot {
    val IDENTIDAD = floatArrayOf(1f, 0f, 0f, 1f)
    val ESPEJO_X = floatArrayOf(-1f, 0f, 0f, 1f)

    /**
     * Rota el contenido [grados] en sentido antihorario (las coordenadas se muestrean
     * rotadas -grados). Si [espejo], primero voltea horizontalmente.
     */
    fun de(grados: Int, espejo: Boolean = false): FloatArray {
        // n = R(-grados) * (sx * c.x, c.y)
        val (c, s) = when (((grados % 360) + 360) % 360) {
            90 -> 0f to -1f
            180 -> -1f to 0f
            270 -> 0f to 1f
            else -> 1f to 0f
        }
        val sx = if (espejo) -1f else 1f
        // R = [[c, -s], [s, c]] (filas); en columnas: (c, s), (-s, c). Con espejo, la primera columna se multiplica por sx.
        return floatArrayOf(c * sx, s * sx, -s, c)
    }
}
