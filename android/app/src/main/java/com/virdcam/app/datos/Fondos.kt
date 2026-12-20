package com.virdcam.app.datos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * Fondos virtuales: unos generados (chroma y degradados, iguales a los de escritorio)
 * y las imágenes que el usuario agregue, que se copian a la carpeta interna "fondos".
 */
sealed class Fondo(val nombre: String) {
    class Generado(nombre: String, val arriba: Int, val abajo: Int) : Fondo(nombre)
    class Imagen(val archivo: File) : Fondo(archivo.nameWithoutExtension)
}

class Fondos(private val context: Context) {
    private val carpeta = File(context.filesDir, "fondos").apply { mkdirs() }

    private val incluidos = listOf(
        Fondo.Generado("Verde chroma", 0xFF40B100.toInt(), 0xFF40B100.toInt()),
        Fondo.Generado("Azul chroma", 0xFF0047BB.toInt(), 0xFF0047BB.toInt()),
        Fondo.Generado("Atardecer", 0xFFFF3C8C.toInt(), 0xFFFFAA3C.toInt()),
        Fondo.Generado("Noche", 0xFF140A3C.toInt(), 0xFF5A288C.toInt()),
        Fondo.Generado("Estudio", 0xFF464646.toInt(), 0xFF191919.toInt()),
    )

    /** Las imágenes del usuario van primero, como en escritorio. */
    fun lista(): List<Fondo> {
        val imagenes = carpeta.listFiles { f -> f.extension.lowercase() in EXTENSIONES }
            .orEmpty().sortedBy { it.name.lowercase() }.map { Fondo.Imagen(it) }
        return imagenes + incluidos
    }

    /**
     * Bitmap del fondo listo para subir a la GPU. Las imágenes se reducen para que su
     * lado largo no pase de [maxLado]; los degradados se generan muy chicos porque la
     * GPU los estira sin perder calidad.
     */
    fun bitmap(fondo: Fondo, maxLado: Int): Bitmap? = when (fondo) {
        is Fondo.Generado -> degradado(fondo, 4, 256)
        is Fondo.Imagen -> decodificar(fondo.archivo, maxLado)
    }

    fun miniatura(fondo: Fondo, ancho: Int, alto: Int): Bitmap? {
        val bmp = when (fondo) {
            is Fondo.Generado -> return degradado(fondo, ancho, alto)
            is Fondo.Imagen -> decodificar(fondo.archivo, maxOf(ancho, alto) * 2) ?: return null
        }
        // Recorte "cover" para la miniatura.
        val escala = maxOf(ancho.toFloat() / bmp.width, alto.toFloat() / bmp.height)
        val salida = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        Canvas(salida).drawBitmap(bmp, Matrix().apply {
            postScale(escala, escala)
            postTranslate((ancho - bmp.width * escala) / 2f, (alto - bmp.height * escala) / 2f)
        }, Paint(Paint.FILTER_BITMAP_FLAG))
        return salida
    }

    /** Copia imágenes elegidas por el usuario. Devuelve cuántas se agregaron. */
    fun agregar(uris: List<Uri>): Int {
        var n = 0
        for (uri in uris) {
            runCatching {
                var nombre = nombreDe(uri) ?: "fondo_${System.currentTimeMillis()}.jpg"
                if (File(nombre).extension.lowercase() !in EXTENSIONES) nombre += ".jpg"
                var destino = File(carpeta, nombre)
                var i = 2
                while (destino.exists()) {
                    destino = File(carpeta, "${File(nombre).nameWithoutExtension} ($i).${File(nombre).extension}")
                    i++
                }
                context.contentResolver.openInputStream(uri)!!.use { entrada ->
                    destino.outputStream().use { entrada.copyTo(it) }
                }
                n++
            }
        }
        return n
    }

    fun eliminar(fondo: Fondo): Boolean = fondo is Fondo.Imagen && fondo.archivo.delete()

    private fun nombreDe(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun degradado(f: Fondo.Generado, ancho: Int, alto: Int): Bitmap {
        val bmp = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, alto.toFloat(), f.arriba, f.abajo, Shader.TileMode.CLAMP)
        }
        Canvas(bmp).drawRect(0f, 0f, ancho.toFloat(), alto.toFloat(), paint)
        return bmp
    }

    private fun decodificar(archivo: File, maxLado: Int): Bitmap? {
        val opc = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo.path, opc)
        if (opc.outWidth <= 0) return null
        var muestra = 1
        while (maxOf(opc.outWidth, opc.outHeight) / (muestra * 2) >= maxLado) muestra *= 2
        val bmp = BitmapFactory.decodeFile(archivo.path, BitmapFactory.Options().apply {
            inSampleSize = muestra
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null
        // Respeta la orientación EXIF de las fotos del celular.
        val grados = runCatching {
            when (ExifInterface(archivo.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (grados == 0f) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(grados) }, true)
    }

    companion object {
        val EXTENSIONES = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic")
    }
}
