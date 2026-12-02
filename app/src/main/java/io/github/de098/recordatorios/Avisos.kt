package io.github.de098.recordatorios

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Avisos con el nombre y el logo de la app. Los dispara una alarma local (ver [Programador]) con estos extras:
 * titulo, texto, tipo (tarea | cita | cumple | resumen | otro), dia (AAAA-MM-DD, opcional) e id.
 * Las tareas llevan el botón «✔ Hecho»; al pulsarlo el aviso pasa a «Hecha» con «Deshacer» (por si fue sin querer).
 * 10-nov (D): el aviso usa un diseño propio (letra de la app y botón verde como el de la app), con el botón
 * siempre a la vista aunque el aviso esté plegado.
 */
object Avisos {
    const val ACCION = "io.github.de098.recordatorios.AVISO"
    const val ACCION_HECHO = "io.github.de098.recordatorios.HECHO"
    const val ACCION_DESHACER = "io.github.de098.recordatorios.DESHACER"
    const val ACCION_POSPONER = "io.github.de098.recordatorios.POSPONER"   // extra «min»: minutos, o -1 = mañana
    const val ACCION_PARAR = "io.github.de098.recordatorios.PARAR"
    private const val CANAL_ALARMA = "alarma"
    private val CLAVE_TAREA = Regex("""[0-9a-f]{6,32}__\d{8}T\d{4}""")

    /** 11-nov (D): «✔ Hecho» solo cuando ya ha llegado la hora de la tarea (como en el widget); en los avisos de antes
     *  (tareas importantes: a primera hora de ese día) no sale. La hora va en la clave «id__AAAAMMDDTHHMM». */
    private fun yaEsLaHora(clave: String): Boolean = try {
        val t = java.time.LocalDateTime.parse(clave.substringAfter("__"), java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm"))
        !t.isAfter(java.time.LocalDateTime.now().plusMinutes(1))
    } catch (_: Exception) { true }

    // canal → nombre visible en Ajustes (se puede elegir sonido/vibración de cada uno)
    private val CANALES = linkedMapOf(
        "tarea" to R.string.canal_tareas,
        "cita" to R.string.canal_citas,
        "cumple" to R.string.canal_cumples,
        "resumen" to R.string.canal_resumen,
        "otro" to R.string.canal_otros,
    )

    fun crearCanales(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        for ((id, nombre) in CANALES)
            nm.createNotificationChannel(NotificationChannel(id, c.getString(nombre), NotificationManager.IMPORTANCE_HIGH))
        // 11-nov: avisos con alarma. Suenan con el tono de despertador (aunque el móvil esté en silencio de notificaciones)
        // y vibran; el sonido se repite hasta pararlo (FLAG_INSISTENT).
        nm.createNotificationChannel(NotificationChannel(CANAL_ALARMA, c.getString(R.string.canal_alarmas), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI, android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
            description = c.getString(R.string.canal_alarmas_desc)
        })
    }

    private fun idNotificacion(id: String) = id.hashCode()
    private fun codificar(id: String) = android.net.Uri.encode(id)

    /** Quita de la barra el aviso de esa tarea (clave «id__AAAAMMDDTHHMM»), p. ej. al marcarla hecha. */
    fun cancelar(c: Context, clave: String) {
        c.getSystemService(NotificationManager::class.java).cancel(idNotificacion(clave))
    }

    /** Los datos del aviso, tal como llegan en el intent (sirven para volver a pintarlo al pulsar «Hecho» o «Deshacer»). */
    private fun datos(i: Intent, destino: Intent) = destino.apply {
        for (k in listOf("titulo", "texto", "tipo", "dia", "id")) putExtra(k, i.getStringExtra(k))
        putExtra("alarma", i.getBooleanExtra("alarma", false))
        putExtra("sonido", i.getStringExtra("sonido"))   // 2-dic: al posponer, que vuelva con su sonido propio
    }

    /** Quita el aviso de la barra (y con él el sonido de la alarma). */
    fun quitar(c: Context, i: Intent) {
        val idTxt = i.getStringExtra("id")?.takeIf { it.isNotEmpty() } ?: return
        c.getSystemService(NotificationManager::class.java).cancel(idNotificacion(idTxt))
    }

    /** Pospone el aviso `min` minutos, o hasta mañana a la hora de «todo el día» (min = -1). Los datos van en el intent. */
    fun posponer(c: Context, i: Intent, min: Int) {
        Nucleo.iniciar(c)
        val idTxt = i.getStringExtra("id")?.takeIf { it.isNotEmpty() } ?: return
        val ahora = java.time.LocalDateTime.now().withSecond(0).withNano(0)
        val hasta = if (min > 0) ahora.plusMinutes(min.toLong()) else ahora.toLocalDate().plusDays(1).atTime(Nucleo.horaDia)
        Nucleo.posponer(Nucleo.Pospuesto(idTxt, hasta, i.getStringExtra("titulo") ?: "", i.getStringExtra("texto") ?: "",
            i.getStringExtra("tipo") ?: "otro", i.getStringExtra("dia") ?: "", i.getBooleanExtra("alarma", false),
            i.getStringExtra("sonido").orEmpty()))
        quitar(c, i)
        Programador.pronto(c)
        val hora = hasta.format(Nucleo.HM)
        android.widget.Toast.makeText(c, c.getString(if (min > 0) R.string.toast_posp_hoy else R.string.toast_posp_manana, hora), android.widget.Toast.LENGTH_SHORT).show()
    }

    /** «✔ Hecho» / «Deshacer» (los usa el botón del aviso y la pantalla de la alarma). */
    fun hecho(c: Context, i: Intent, hecho: Boolean) {
        val k = i.getStringExtra("k") ?: i.getStringExtra("id")?.substringBefore("@") ?: return
        Nucleo.iniciar(c)
        if (hecho) Calendario.marcar(k) else Calendario.desmarcar(k)
        mostrar(c, i, hecha = hecho)
        Programador.pronto(c)   // con «Hecho» los avisos repetidos de esa tarea ya no se programan; con «Deshacer» vuelven
    }

    /** ¿Se puede marcar «Hecho» en este aviso? (tarea y ya es la hora) */
    fun sePuedeHecho(i: Intent): Boolean {
        val clave = i.getStringExtra("id")?.substringBefore("@") ?: return false
        return i.getStringExtra("tipo") == "tarea" && CLAVE_TAREA.matches(clave) && yaEsLaHora(clave)
    }

    /** 27-nov (D): «Posponer» solo cuando ya ha llegado la hora de la tarea o cita. No en los avisos de antes
     *  (cita dentro de una semana, cuenta atrás…) ni en los avisos sueltos sin id. */
    fun sePuedePosponer(i: Intent): Boolean {
        val clave = i.getStringExtra("id")?.substringBefore("@") ?: return false
        return i.getStringExtra("tipo")?.lowercase() in setOf("tarea", "cita") && CLAVE_TAREA.matches(clave) && yaEsLaHora(clave)
    }

    /** hecha = true: la tarea ya está marcada → «✔ Hecha» con el botón «Deshacer» (se quita sola al minuto). */
    fun mostrar(c: Context, i: Intent, hecha: Boolean = false) {
        crearCanales(c)
        val titulo = i.getStringExtra("titulo")?.takeIf { it.isNotBlank() } ?: c.getString(R.string.al_recordatorio)
        val texto = i.getStringExtra("texto") ?: ""
        val tipo = i.getStringExtra("tipo")?.lowercase()?.takeIf { it in CANALES } ?: "otro"
        val dia = i.getStringExtra("dia")?.takeIf { it.isNotEmpty() }
        val alarma = !hecha && i.getBooleanExtra("alarma", false)
        val idTxt = i.getStringExtra("id")?.takeIf { it.isNotEmpty() } ?: "$titulo|$texto|${System.currentTimeMillis()}"
        val id = idNotificacion(idTxt)

        val abrir = Intent(c, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (dia != null) putExtra(MainActivity.EXTRA_DIA, dia)
            putExtra(MainActivity.EXTRA_PESTANA, "cal")
        }
        val pi = PendingIntent.getActivity(c, id, abrir, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        // tareas: botón «✔ Hecho» (el id de la tarea es su clave; los avisos previos llevan «clave@aviso»)
        val clave = idTxt.substringBefore("@")
        val esTarea = tipo == "tarea" && CLAVE_TAREA.matches(clave) && (hecha || yaEsLaHora(clave))
        val boton: PendingIntent? = if (!esTarea) null else {
            val accion = if (hecha) ACCION_DESHACER else ACCION_HECHO
            val q = datos(i, Intent(c, HechoReceiver::class.java).setAction(accion)).putExtra("id", idTxt).putExtra("k", clave)
            PendingIntent.getBroadcast(c, id xor (if (hecha) 0x4448 else 0x4845), q,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val tit = if (hecha) c.getString(R.string.av_hecha, titulo) else titulo
        val txt = if (hecha) c.getString(R.string.av_sin_querer) else texto
        fun vista(diseno: Int) = RemoteViews(c.packageName, diseno).apply {
            setTextViewText(R.id.nt, tit)
            setTextViewText(R.id.nx, txt)
            setViewVisibility(R.id.nx, if (txt.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)
            if (boton == null) setViewVisibility(R.id.nb, android.view.View.GONE)
            else {
                setTextViewText(R.id.nb, if (hecha) c.getString(R.string.deshacer) else c.getString(R.string.hecho_btn))
                setInt(R.id.nb, "setBackgroundResource", if (hecha) R.drawable.n_boton_borde else R.drawable.w_hecho)
                setTextColor(R.id.nb, if (hecha) 0xFF26A269.toInt() else 0xFFFFFFFF.toInt())
                setOnClickPendingIntent(R.id.nb, boton)
            }
        }

        val nm = c.getSystemService(NotificationManager::class.java)
        if (hecha) nm.cancel(id)   // por si estaba sonando la alarma: que calle antes de enseñar «Hecha»
        // 1-dic: sonido propio de esa tarea o cita (su propio canal); al pasar a «Hecha», el canal normal
        val sonido = if (hecha || alarma) "" else i.getStringExtra("sonido").orEmpty()
        val b = Notification.Builder(c, if (alarma) CANAL_ALARMA else if (sonido.isNotEmpty()) Sonidos.canal(c, sonido, tipo) else tipo)
            .setSmallIcon(R.drawable.ic_aviso)
            .setColor(c.getColor(R.color.acento))
            .setContentTitle(tit)
            .setContentText(txt)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(vista(R.layout.n_aviso))
            .setCustomBigContentView(vista(R.layout.n_aviso_grande))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)   // al cambiar a «Hecha» o volver con «Deshacer», sin sonar otra vez
            .setCategory(if (tipo == "cita") Notification.CATEGORY_EVENT else Notification.CATEGORY_REMINDER)
        if (hecha) b.setTimeoutAfter(60_000)
        // 11-nov: posponer desde el aviso (tareas, citas y cuentas atrás; no cumpleaños ni resumen)
        if (!hecha && sePuedePosponer(i)) {
            val icono = android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_aviso)
            for ((n, min) in listOf(c.getString(R.string.posp_10) to 10, c.getString(R.string.posp_60) to 60, c.getString(R.string.w_manana) to -1)) {
                val q = datos(i, Intent(c, PosponerReceiver::class.java).setAction(ACCION_POSPONER)).putExtra("min", min)
                    .setData(android.net.Uri.parse("recordatorios://posponer/$min/${codificar(idTxt)}"))
                b.addAction(Notification.Action.Builder(icono, n,
                    PendingIntent.getBroadcast(c, id xor (0x5000 + min), q, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
            }
        }
        if (alarma) {
            val pantalla = datos(i, Intent(c, AlarmaActivity::class.java)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            b.setFullScreenIntent(PendingIntent.getActivity(c, id xor 0x414c, pantalla, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT), true)
            b.setCategory(Notification.CATEGORY_ALARM).setAutoCancel(false).setOnlyAlertOnce(false).setTimeoutAfter(10 * 60_000)
            val parar = datos(i, Intent(c, PosponerReceiver::class.java).setAction(ACCION_PARAR))
                .setData(android.net.Uri.parse("recordatorios://parar/${codificar(idTxt)}"))
            b.addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_aviso), c.getString(R.string.parar),
                PendingIntent.getBroadcast(c, id xor 0x5041, parar, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
            val n = b.build()
            n.flags = n.flags or Notification.FLAG_INSISTENT
            nm.notify(id, n)
        } else nm.notify(id, b.build())
    }
}

/** Salta la alarma: enseña el aviso. */
class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Avisos.ACCION) return
        Avisos.mostrar(c, i)
        // ya ha llegado la hora de esa tarea: repintar los widgets (botón «Hecho»)
        val pend = goAsync()
        kotlin.concurrent.thread(name = "repintar") { try { Widgets.actualizarTodos(c.applicationContext) } finally { pend.finish() } }
    }
}

/** Botones del aviso: «✔ Hecho» marca la tarea y deja el aviso en «Hecha» con «Deshacer»; «Deshacer» la desmarca y lo devuelve. */
class HechoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val hecho = i.action == Avisos.ACCION_HECHO
        if (!hecho && i.action != Avisos.ACCION_DESHACER) return
        Avisos.hecho(c, i, hecho)
    }
}

/** Botones «10 min», «1 hora», «Mañana» y «Parar» del aviso. */
class PosponerReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Avisos.ACCION_POSPONER -> Avisos.posponer(c, i, i.getIntExtra("min", 10))
            Avisos.ACCION_PARAR -> Avisos.quitar(c, i)
        }
    }
}
