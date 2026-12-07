package io.github.de098.recordatorios

import android.content.Context
import android.provider.ContactsContract
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Ajustes → «Traer cumpleaños de los contactos»: lee los cumpleaños apuntados en los contactos del móvil y los
 * apunta como cumpleaños de la app (cita anual a las 9:00, aviso el día antes y el mismo día, como uno nuevo a mano).
 *
 * Se hace una vez, al pulsar el botón; la app no vuelve a mirar los contactos. No se duplica nada: lo que ya se trajo
 * (mismo id, que sale del nombre y el día) o un cumpleaños apuntado a mano con el mismo nombre y día se deja como está,
 * así que pulsar otra vez solo trae los nuevos y no pisa lo que se haya cambiado.
 */
object Contactos {
    private val N = Nucleo
    // «1990-05-30», «--05-30» (sin año, Google), «19900530», «1990-05-30T00:00:00Z»…
    private val FECHA = Regex("""^\s*(?:(\d{4})|-)-?(\d{1,2})-?(\d{1,2})""")

    class Cumple(val id: String, val nombre: String, val dia: LocalDate, val nacido: Int?)
    class Lectura(val nuevos: List<Cumple>, val yaEstaban: Int)

    /** Lee los cumpleaños de los contactos (hace falta el permiso READ_CONTACTS). */
    fun leer(ctx: Context): Lectura {
        val vistos = mutableMapOf<String, Cumple>()
        val c = ctx.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE),
            "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Event.TYPE} = ?",
            arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()),
            null) ?: return Lectura(emptyList(), 0)
        c.use {
            while (it.moveToNext()) {
                val nombre = it.getString(0)?.trim().orEmpty()
                val f = FECHA.find(it.getString(1).orEmpty()) ?: continue
                if (nombre.isEmpty()) continue
                val mes = f.groupValues[2].toInt(); val d = f.groupValues[3].toInt()
                // año 2000 como los cumpleaños apuntados a mano (es bisiesto: vale también el 29 de febrero)
                val dia = try { LocalDate.of(2000, mes, d) } catch (_: Exception) { continue }
                // sin año, algunos móviles guardan 1604 o 1900: solo vale un año creíble
                val anio = f.groupValues[1].toIntOrNull()?.takeIf { a -> a in 1901..LocalDate.now().year }
                val id = idDe("${N.normal(nombre)}|$mes-$d")
                // el mismo contacto puede salir varias veces (Google, WhatsApp, SIM…): una sola, mejor con año
                val previo = vistos[id]
                if (previo == null || (previo.nacido == null && anio != null)) vistos[id] = Cumple(id, nombre, dia, anio)
            }
        }
        val items = File(N.base, "items")
        val aMano = N.leerItems(todos = true).filter { it.cumple }   // 7-dic: también los archivados (no traerlos otra vez)
            .map { "${N.normal(it.texto)}|${it.inicio.monthValue}-${it.inicio.dayOfMonth}" }.toSet()
        val (ya, nuevos) = vistos.values.partition { x ->
            File(items, "${x.id}.json").exists() ||
                "${N.normal(x.nombre)}|${x.dia.monthValue}-${x.dia.dayOfMonth}" in aMano
        }
        return Lectura(nuevos.sortedWith(compareBy({ it.dia }, { it.nombre })), ya.size)
    }

    /** Apunta los cumpleaños leídos. Devuelve el mensaje para enseñar. */
    @Synchronized
    fun guardar(l: Lectura): String {
        for (x in l.nuevos)
            N.guardarItem(x.nombre, LocalDateTime.of(x.dia, LocalTime.of(9, 0)), "anual", "cita", 1440,
                avisos0 = listOf(1440, DIA), id = x.id, cumple = true, nacido = x.nacido)
        var msj = N.s(R.string.cc_traidos, N.n(R.plurals.cc_cumples, l.nuevos.size))
        if (l.yaEstaban > 0) msj += N.n(R.plurals.cc_ya, l.yaEstaban)
        return msj
    }

    private fun idDe(t: String): String =
        MessageDigest.getInstance("SHA-1").digest("contacto|$t".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(12)
}
