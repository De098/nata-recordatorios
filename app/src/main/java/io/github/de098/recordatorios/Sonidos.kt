package io.github.de098.recordatorios

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import org.json.JSONArray

/**
 * 1-dic (D): sonido propio para cada tarea o cita (se activa en Ajustes → «Sonido propio por aviso»; por defecto no).
 * En Android el sonido va en el canal del aviso, así que cada sonido elegido tiene su canal («Sonido: …»).
 */
object Sonidos {
    @Volatile private var cache: String? = null
    private var sonando: Ringtone? = null

    /** JSON [[uri, nombre], …] con los sonidos de notificación del móvil. */
    fun lista(c: Context): String {
        cache?.let { return it }
        val a = JSONArray()
        try {
            val rm = RingtoneManager(c.applicationContext); rm.setType(RingtoneManager.TYPE_NOTIFICATION)
            rm.cursor.use { cur ->
                while (cur.moveToNext()) {
                    val uri = rm.getRingtoneUri(cur.position)?.toString() ?: continue
                    a.put(JSONArray(listOf(uri, cur.getString(RingtoneManager.TITLE_COLUMN_INDEX) ?: uri)))
                }
            }
        } catch (_: Exception) {}
        return a.toString().also { if (a.length() > 0) cache = it }
    }

    /** Suena una vez para probarlo (para el anterior si sigue sonando). */
    @Synchronized
    fun probar(c: Context, uri: String) {
        try { sonando?.stop() } catch (_: Exception) {}
        sonando = null
        if (uri.isEmpty()) return
        try { sonando = RingtoneManager.getRingtone(c.applicationContext, Uri.parse(uri))?.also { it.play() } } catch (_: Exception) {}
    }

    /** Canal con ese sonido (lo crea la primera vez); si falla, el canal normal del tipo. */
    fun canal(c: Context, uri: String, normal: String): String {
        val id = "son_" + Integer.toHexString(uri.hashCode())
        return try {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(id) == null) {
                val u = Uri.parse(uri)
                val nombre = try { RingtoneManager.getRingtone(c, u)?.getTitle(c) } catch (_: Exception) { null } ?: "-"
                nm.createNotificationChannel(NotificationChannel(id, c.getString(R.string.canal_sonido, nombre), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(u, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    enableVibration(true)
                    description = c.getString(R.string.canal_sonido_desc)
                })
            }
            id
        } catch (_: Exception) { normal }
    }
}
