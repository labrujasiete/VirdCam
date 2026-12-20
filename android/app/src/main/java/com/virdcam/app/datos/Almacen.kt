package com.virdcam.app.datos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Flash { APAGADO, ENCENDIDO, LINTERNA }
enum class Modo { FOTO, VIDEO }

/** Ajustes de la app (lo que en escritorio va en "app" dentro de config.json). */
data class Ajustes(
    val frontal: Boolean = false,
    val resolucion: Int = 1080,          // 720 o 1080 (lado corto)
    val aspecto43: Boolean = false,      // false = 16:9
    val fps: Int = 30,
    val estabilizacion: Boolean = true,
    val espejoFrontal: Boolean = true,   // voltea solo la vista previa con la cámara frontal
    val cuadricula: Boolean = false,
    val sonido: Boolean = true,
    val volumenDispara: Boolean = true,
    val grabarAudio: Boolean = true,
    val videoAlta: Boolean = true,
    val temporizador: Int = 0,           // 0, 3 o 10 segundos
    val flash: Flash = Flash.APAGADO,
    val mostrarFps: Boolean = false,
    val modo: Modo = Modo.FOTO,
    val fondo: String? = null,           // nombre del fondo virtual elegido
    val seccion: Int = 0,
)

data class Preset(val nombre: String, val efectos: Map<String, Float>, val fondo: String?)

/**
 * Guarda y lee la configuración. Los presets van en presets.json con el mismo formato
 * que la versión de escritorio: puedes copiar ese archivo a la carpeta de la app.
 */
class Almacen(context: Context) {
    private val prefs = context.getSharedPreferences("virdcam", Context.MODE_PRIVATE)
    private val archivoPresets = File(context.filesDir, "presets.json")

    fun cargarEfectos(): Map<String, EstadoEfecto> {
        val estado = Efectos.LISTA.associate { it.tecla to EstadoEfecto() }.toMutableMap()
        runCatching {
            val json = JSONObject(prefs.getString("efectos", null) ?: return estado)
            for (tecla in json.keys()) {
                if (tecla !in estado) continue
                val v = json.getJSONObject(tecla)
                estado[tecla] = EstadoEfecto(
                    v.optBoolean("activo", false),
                    v.optDouble("intensidad", 0.5).toFloat().coerceIn(0f, 1f),
                )
            }
        }
        // Solo un efecto de fondo a la vez.
        val vistos = mutableSetOf<String>()
        for (ef in Efectos.LISTA) {
            val g = ef.grupo ?: continue
            if (estado[ef.tecla]!!.activo) {
                if (g in vistos) estado[ef.tecla] = estado[ef.tecla]!!.copy(activo = false)
                vistos += g
            }
        }
        return estado
    }

    fun guardarEfectos(efectos: Map<String, EstadoEfecto>) {
        val json = JSONObject()
        for ((tecla, e) in efectos) {
            json.put(tecla, JSONObject().put("activo", e.activo).put("intensidad", e.intensidad.toDouble()))
        }
        prefs.edit().putString("efectos", json.toString()).apply()
    }

    fun cargarAjustes(): Ajustes {
        val d = Ajustes()
        val j = runCatching { JSONObject(prefs.getString("ajustes", null) ?: "{}") }.getOrDefault(JSONObject())
        return Ajustes(
            frontal = j.optBoolean("frontal", d.frontal),
            resolucion = j.optInt("resolucion", d.resolucion).let { if (it == 720) 720 else 1080 },
            aspecto43 = j.optBoolean("aspecto43", d.aspecto43),
            fps = j.optInt("fps", d.fps).let { if (it == 60) 60 else 30 },
            estabilizacion = j.optBoolean("estabilizacion", d.estabilizacion),
            espejoFrontal = j.optBoolean("espejoFrontal", d.espejoFrontal),
            cuadricula = j.optBoolean("cuadricula", d.cuadricula),
            sonido = j.optBoolean("sonido", d.sonido),
            volumenDispara = j.optBoolean("volumenDispara", d.volumenDispara),
            grabarAudio = j.optBoolean("grabarAudio", d.grabarAudio),
            videoAlta = j.optBoolean("videoAlta", d.videoAlta),
            temporizador = j.optInt("temporizador", d.temporizador).let { if (it in listOf(0, 3, 10)) it else 0 },
            flash = runCatching { Flash.valueOf(j.optString("flash")) }.getOrDefault(d.flash),
            mostrarFps = j.optBoolean("mostrarFps", d.mostrarFps),
            modo = runCatching { Modo.valueOf(j.optString("modo")) }.getOrDefault(d.modo),
            fondo = j.optString("fondo", "").ifEmpty { null },
            seccion = j.optInt("seccion", 0).coerceIn(0, 3),
        )
    }

    fun guardarAjustes(a: Ajustes) {
        val j = JSONObject()
            .put("frontal", a.frontal)
            .put("resolucion", a.resolucion)
            .put("aspecto43", a.aspecto43)
            .put("fps", a.fps)
            .put("estabilizacion", a.estabilizacion)
            .put("espejoFrontal", a.espejoFrontal)
            .put("cuadricula", a.cuadricula)
            .put("sonido", a.sonido)
            .put("volumenDispara", a.volumenDispara)
            .put("grabarAudio", a.grabarAudio)
            .put("videoAlta", a.videoAlta)
            .put("temporizador", a.temporizador)
            .put("flash", a.flash.name)
            .put("mostrarFps", a.mostrarFps)
            .put("modo", a.modo.name)
            .put("fondo", a.fondo ?: "")
            .put("seccion", a.seccion)
        prefs.edit().putString("ajustes", j.toString()).apply()
    }

    // ---- Presets (presets.json, compatible con escritorio) -------------------

    fun cargarPresets(): List<Preset> =
        if (archivoPresets.exists()) runCatching { parsearPresets(archivoPresets.readText()) }.getOrDefault(emptyList()) else emptyList()

    /** Lee presets en el formato de presets.json (el mismo de escritorio). */
    fun parsearPresets(texto: String): List<Preset> {
        val lista = JSONObject(texto).optJSONArray("presets") ?: return emptyList()
        return (0 until lista.length()).mapNotNull { i ->
            val p = lista.getJSONObject(i)
            val nombre = p.optString("nombre").trim()
            if (nombre.isEmpty()) return@mapNotNull null
            val ef = p.optJSONObject("efectos") ?: JSONObject()
            val efectos = ef.keys().asSequence()
                .filter { it in Efectos.POR_TECLA }
                .associateWith { ef.optDouble(it, 0.5).toFloat().coerceIn(0f, 1f) }
            val fondo = if (p.isNull("fondo")) null else p.optString("fondo").ifEmpty { null }
            Preset(nombre, efectos, fondo)
        }
    }

    fun guardarPresets(presets: List<Preset>) {
        val lista = JSONArray()
        for (p in presets) {
            val ef = JSONObject()
            p.efectos.forEach { (t, v) -> ef.put(t, Math.round(v * 100) / 100.0) }
            lista.put(JSONObject().put("nombre", p.nombre).put("efectos", ef).put("fondo", p.fondo ?: JSONObject.NULL))
        }
        runCatching { archivoPresets.writeText(JSONObject().put("presets", lista).toString(2)) }
    }
}

object Presets {
    fun desdeEstado(nombre: String, efectos: Map<String, EstadoEfecto>, fondo: String?): Preset {
        val activos = efectos.filter { it.value.activo }
            .mapValues { Math.round(it.value.intensidad * 100) / 100f }
        return Preset(nombre, activos, if (Efectos.FONDO_VIRTUAL in activos) fondo else null)
    }

    fun coincide(p: Preset, efectos: Map<String, EstadoEfecto>, fondo: String?): Boolean {
        val actual = desdeEstado(p.nombre, efectos, fondo)
        if (actual.efectos.keys != p.efectos.keys) return false
        if (p.efectos.any { (t, v) -> kotlin.math.abs(actual.efectos[t]!! - v) > 0.005f }) return false
        return p.fondo == null || actual.fondo == p.fondo
    }
}
