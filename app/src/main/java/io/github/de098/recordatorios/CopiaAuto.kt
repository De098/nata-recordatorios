package io.github.de098.recordatorios

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Copia de seguridad automática (11-nov-2026): una vez por semana se guarda un archivo .json en Descargas/Recordatorios
 * (el mismo formato que «Exportar», se recupera con «Importar»). Solo se escribe si algo ha cambiado desde la última
 * copia, y se conservan las [CONSERVAR] más recientes. No hace falta ningún permiso: es un archivo creado por la propia
 * app en Descargas (MediaStore, Android 10 o superior). Si se desinstala la app, las copias se quedan en Descargas.
 * Se comprueba cada vez que se ponen al día los avisos (cada 15 min, al abrir la app…): [siToca] es barato.
 */
object CopiaAuto {
    private const val PREFS = "copiaauto"
    private const val CARPETA = "Recordatorios"
    private const val PREFIJO = "recordatorios-copia-auto-"
    private const val CONSERVAR = 8
    private const val CADA_MS = 7 * 24 * 3600 * 1000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun activa(c: Context): Boolean = prefs(c).getBoolean("activa", true)
    fun poner(c: Context, si: Boolean) { prefs(c).edit().putBoolean("activa", si).apply() }

    /** Fecha de la última copia hecha («2026-11-11») o vacío si aún no hay. */
    fun ultima(c: Context): String {
        val t = prefs(c).getLong("ultima", 0L)
        return if (t == 0L) "" else java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
    }

    /** Hace la copia si está activada y ha pasado una semana. */
    @Synchronized
    fun siToca(c: Context) {
        if (!activa(c)) return
        val p = prefs(c)
        val ahora = System.currentTimeMillis()
        val ult = p.getLong("ultima", 0L)
        // reloj atrasado (ult en el futuro): se trata como si tocara
        if (ult in 1..ahora && ahora - ult < CADA_MS) return
        hacer(c, forzar = false)
    }

    /** Hace una copia ya (botón de Ajustes). Devuelve el mensaje para enseñar. */
    @Synchronized
    fun ahora(c: Context): String = hacer(c, forzar = true)

    private fun hacer(c: Context, forzar: Boolean): String {
        val ctx = c.applicationContext
        Nucleo.iniciar(ctx)
        val p = prefs(ctx)
        val ahora = System.currentTimeMillis()
        return try {
            val j = JSONObject(Copia.exportar())
            val vacia = j.optJSONArray("items")?.length() == 0 && j.optJSONArray("notas")?.length() == 0
            if (vacia) { p.edit().putLong("ultima", ahora).apply(); return "No hay nada que guardar todavía" }
            j.remove("fecha")                                  // la fecha cambia siempre: no cuenta para comparar
            val huella = java.security.MessageDigest.getInstance("SHA-1").digest(j.toString().toByteArray())
                .joinToString("") { "%02x".format(it) }
            if (!forzar && huella == p.getString("huella", "")) {   // nada ha cambiado desde la última copia
                p.edit().putLong("ultima", ahora).apply(); return "Sin cambios desde la última copia"
            }
            guardar(ctx, Copia.exportar())
            p.edit().putLong("ultima", ahora).putString("huella", huella).apply()
            limpiar(ctx)
            "Copia guardada en Descargas/$CARPETA"
        } catch (_: Exception) {
            "No se ha podido guardar la copia"   // se reintenta en el siguiente repaso (no se anota «ultima»)
        }
    }

    private fun guardar(c: Context, texto: String) {
        val r = c.contentResolver
        val hoy = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm"))
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$PREFIJO$hoy.json")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/$CARPETA")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw IllegalStateException("sin sitio")
        try {
            r.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) }
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            try { r.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    /** Borra las más antiguas de las que ha creado esta app (las de una instalación anterior no son visibles). */
    private fun limpiar(c: Context) {
        val r = c.contentResolver
        val lista = mutableListOf<Pair<String, android.net.Uri>>()
        r.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("Download/$CARPETA%", "$PREFIJO%"), null)?.use { q ->
            while (q.moveToNext()) {
                val nombre = q.getString(1) ?: continue
                lista += nombre to android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, q.getLong(0))
            }
        }
        for ((_, uri) in lista.sortedByDescending { it.first }.drop(CONSERVAR)) {
            try { r.delete(uri, null, null) } catch (_: Exception) {}
        }
    }
}
