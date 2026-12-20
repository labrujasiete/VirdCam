package com.virdcam.app.grabacion

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guarda fotos en la galería (Imágenes/VirdCam) y busca la última captura. */
object Galeria {

    fun guardarFoto(context: Context, bmp: Bitmap): Uri? {
        val resolver = context.contentResolver
        val nombre = "VirdCam_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())}.jpg"
        val valores = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/VirdCam")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores) ?: return null
        return try {
            resolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            null
        }
    }

    /** La captura más reciente hecha por VirdCam (foto o video), con su tipo MIME. */
    fun ultima(context: Context): Pair<Uri, String>? {
        val resolver = context.contentResolver
        val coleccion = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val proyeccion = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE)
        val filtro = "(${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ?)" +
            " AND ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE 'VirdCam_%'"
        val args = arrayOf("${Environment.DIRECTORY_PICTURES}/VirdCam%", "${Environment.DIRECTORY_MOVIES}/VirdCam%")
        return runCatching {
            resolver.query(coleccion, proyeccion, filtro, args, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
                if (!c.moveToFirst()) return null
                val id = c.getLong(0)
                val mime = c.getString(1) ?: "image/jpeg"
                val esVideo = c.getInt(2) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val base = if (esVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                ContentUris.withAppendedId(base, id) to mime
            }
        }.getOrNull()
    }

    fun miniatura(context: Context, uri: Uri): Bitmap? =
        runCatching { context.contentResolver.loadThumbnail(uri, Size(256, 256), null) }.getOrNull()
}
