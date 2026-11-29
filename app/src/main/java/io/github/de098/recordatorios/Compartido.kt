package io.github.de098.recordatorios

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/**
 * 29-nov (D): «Enviar» una tarea o cita a otra app (WhatsApp, correo…). Deja leer, solo a la app elegida y solo
 * mientras dura el envío, los .ics de la carpeta caché «compartir». Sin AndroidX: hace lo mínimo de un FileProvider.
 */
class Compartido : ContentProvider() {
    companion object {
        fun carpeta(c: Context) = File(c.cacheDir, "compartir").apply { mkdirs() }
        fun uri(c: Context, f: File): Uri = Uri.parse("content://${c.packageName}.compartir/${Uri.encode(f.name)}")
    }

    private fun archivo(u: Uri): File? {
        val c = context ?: return null
        val nombre = u.lastPathSegment ?: return null
        if (nombre.contains('/') || nombre.startsWith(".")) return null
        return File(carpeta(c), nombre).takeIf { it.isFile }
    }

    override fun onCreate() = true
    override fun getType(u: Uri) = "text/calendar"

    override fun openFile(u: Uri, modo: String): ParcelFileDescriptor {
        val f = archivo(u) ?: throw java.io.FileNotFoundException()
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(u: Uri, columnas: Array<out String>?, sel: String?, args: Array<out String>?, orden: String?): Cursor {
        val f = archivo(u)
        val cols = columnas?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }?.toTypedArray()
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            if (f != null) addRow(cols.map { if (it == OpenableColumns.SIZE) f.length() else f.name }.toTypedArray())
        }
    }

    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
}
