package io.github.de098.recordatorios

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

/**
 * Widgets (8-nov-2026, pedido por D): Próximos (con ✔ Hecho), Mes (puntos de colores) y Botones (Apuntar / Nota nueva).
 * Leen los datos locales de la app (Calendario) cada vez que se repintan; tema claro/oscuro el de la app.
 */
object Widgets {
    const val ACC_MES = "io.github.de098.recordatorios.WIDGET_MES"

    private class Paleta(val oscuro: Boolean) {
        val texto = if (oscuro) 0xFFF3F3F6.toInt() else 0xFF241F31.toInt()
        val suave = if (oscuro) 0xFFC2C0C9.toInt() else 0xFF6F6A78.toInt()
        val hoyTexto = if (oscuro) 0xFF10131A.toInt() else 0xFFFFFFFF.toInt()
        val rojo = if (oscuro) 0xFFFF7B6E.toInt() else 0xFFC01C28.toInt()
        val borde = if (oscuro) 0xFFA3B5BE.toInt() else 0xFF78858F.toInt()
        val fondo = if (oscuro) R.drawable.w_fondo_oscuro else R.drawable.w_fondo_claro
        val boton = if (oscuro) R.drawable.w_boton_oscuro else R.drawable.w_boton_claro
        val hoy = if (oscuro) R.drawable.w_hoy_oscuro else R.drawable.w_hoy_claro
    }

    /** 1-dic: HyperOS no hace caso a los tintes en los widgets (setColorFilter / setBackgroundTintList): todo salía
     *  del mismo color. Ahora cada punto o barra es una imagen ya pintada con su color (se reutiliza por color). */
    private val imagenes = HashMap<String, Bitmap>()
    private fun imagen(c: Context, col: Int, anchoDp: Float, altoDp: Float, radioDp: Float): Bitmap =
        imagenes.getOrPut("$col|$anchoDp|$altoDp|$radioDp") {
            val d = c.resources.displayMetrics.density
            val w = maxOf(1, (anchoDp * d).toInt()); val h = maxOf(1, (altoDp * d).toInt())
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                Canvas(b).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radioDp * d, radioDp * d,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
            }
        }

    private fun paleta(c: Context): Paleta {
        val t = c.getSharedPreferences("sincro", Context.MODE_PRIVATE).getString("tema", null)
        val sistema = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return Paleta(if (t != null) t == "oscuro" else sistema)
    }

    /** Lo apuntado desde una semana antes del mes (desplazado) hasta ~2 meses después, como lo pide la web. */
    private fun datos(c: Context, desplaza: Int = 0): JSONObject? = try {
        Nucleo.iniciar(c)
        val desde = LocalDate.now().withDayOfMonth(1).plusMonths(desplaza.toLong()).minusDays(7)
        Calendario.datos(desde, desde.plusDays(60))
    } catch (_: Exception) { null }

    fun actualizarTodos(c: Context) {
        val am = AppWidgetManager.getInstance(c)
        for (id in am.getAppWidgetIds(ComponentName(c, WProximos::class.java))) proximos(c, am, id)
        for (id in am.getAppWidgetIds(ComponentName(c, WMes::class.java))) mes(c, am, id)
        for (id in am.getAppWidgetIds(ComponentName(c, WMesGrande::class.java))) mesGrande(c, am, id)
        for (id in am.getAppWidgetIds(ComponentName(c, WBotones::class.java))) botones(c, am, id)
        Cuenta.actualizar(c)
    }

    private fun abrir(c: Context, rc: Int, dia: String? = null, pestana: String? = null, accion: String? = null): PendingIntent {
        val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        dia?.let { i.putExtra(MainActivity.EXTRA_DIA, it) }
        pestana?.let { i.putExtra(MainActivity.EXTRA_PESTANA, it) }
        accion?.let { i.putExtra(MainActivity.EXTRA_ACCION, it) }
        return PendingIntent.getActivity(c, rc, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // nombres en el idioma del móvil (de Nucleo); dow = Calendar.DAY_OF_WEEK (domingo = 1)
    private fun diaC(dow: Int) = Nucleo.DIAS_C[(dow + 5) % 7]
    private fun diaL(dow: Int) = Nucleo.DIAS[(dow + 5) % 7]
    private val MESES get() = Nucleo.MESES

    private fun nombreDia(d: String, hoy: String): String {
        val f = Calendar.getInstance().apply { set(d.substring(0, 4).toInt(), d.substring(5, 7).toInt() - 1, d.substring(8, 10).toInt()) }
        val h = Calendar.getInstance().apply { set(hoy.substring(0, 4).toInt(), hoy.substring(5, 7).toInt() - 1, hoy.substring(8, 10).toInt()) }
        val dif = ((f.timeInMillis - h.timeInMillis) / 86_400_000.0).let { Math.round(it).toInt() }
        return when (dif) {
            0 -> Nucleo.s(R.string.w_hoy); 1 -> Nucleo.s(R.string.w_manana)
            else -> Nucleo.s(R.string.d_dia, diaC(f.get(Calendar.DAY_OF_WEEK)).replaceFirstChar { it.uppercase() }, f.get(Calendar.DAY_OF_MONTH), Nucleo.MESES_C[f.get(Calendar.MONTH)])
        }
    }

    // ---------------------------------------------------------------- PRÓXIMOS (un día; ‹ › saltan a días con cosas)
    const val ACC_PROX = "io.github.de098.recordatorios.WIDGET_PROX"

    private fun hoyIso(): String = String.format(Locale.ROOT, "%tF", Calendar.getInstance())

    /** Días (AAAA-MM-DD) que tienen algo, desde hoy, ordenados. */
    private fun diasConCosas(d: JSONObject?): List<String> {
        val cs = d?.optJSONArray("cosas") ?: return emptyList()
        val hoy = hoyIso()
        return (0 until cs.length()).map { cs.getJSONObject(it).optString("d") }.filter { it >= hoy }.distinct().sorted()
    }

    /** Día que enseña el widget (hoy si no se ha movido o si el elegido ya pasó). */
    fun diaProximos(c: Context, wid: Int): String {
        val g = c.getSharedPreferences("sincro", Context.MODE_PRIVATE).getString("prox_$wid", null)
        val hoy = hoyIso()
        return if (g == null || g < hoy) hoy else g
    }

    /** ‹ (-1) o › (+1): al día anterior/siguiente que tenga algo (hacia atrás, como mucho hasta hoy). */
    fun moverProximos(c: Context, wid: Int, delta: Int) {
        val dia = diaProximos(c, wid); val hoy = hoyIso()
        val dias = diasConCosas(datos(c))
        val nuevo = if (delta > 0) dias.firstOrNull { it > dia } ?: dia
                    else dias.lastOrNull { it < dia && it >= hoy } ?: hoy
        c.getSharedPreferences("sincro", Context.MODE_PRIVATE).edit().putString("prox_$wid", nuevo).apply()
    }

    private fun proximos(c: Context, am: AppWidgetManager, wid: Int) {
        val p = paleta(c)
        val v = RemoteViews(c.packageName, R.layout.w_proximos)
        v.setInt(R.id.raiz, "setBackgroundResource", p.fondo)
        v.setTextColor(R.id.titulo, p.texto); v.setTextColor(R.id.vacio, p.suave)
        for (b in intArrayOf(R.id.ant, R.id.sig, R.id.actualizar)) { v.setInt(b, "setBackgroundResource", p.boton); v.setTextColor(b, p.texto) }
        v.setOnClickPendingIntent(R.id.actualizar, PendingIntent.getActivity(c, 9100 + wid,
            Intent(c, AccionWidget::class.java).putExtra("accion", "actualizar"), PendingIntent.FLAG_IMMUTABLE))

        val d = datos(c)
        val hoy = hoyIso()
        val dia = diaProximos(c, wid)
        val dias = diasConCosas(d)
        // título: «Hoy, domingo 8» / «Mañana, lunes 9» / «Jueves 12 nov»
        val f = Calendar.getInstance().apply { set(dia.substring(0, 4).toInt(), dia.substring(5, 7).toInt() - 1, dia.substring(8, 10).toInt()) }
        val nombre = nombreDia(dia, hoy)
        v.setTextViewText(R.id.titulo, if (nombre == Nucleo.s(R.string.w_hoy) || nombre == Nucleo.s(R.string.w_manana))
            "$nombre, ${diaL(f.get(Calendar.DAY_OF_WEEK))} ${f.get(Calendar.DAY_OF_MONTH)}" else nombre)
        v.setOnClickPendingIntent(R.id.titulo, abrir(c, 9000 + wid, dia = dia, pestana = "cal"))
        // flechas: apagadas si no hay a dónde ir
        val hayAnt = dia > hoy; val haySig = dias.any { it > dia }
        v.setTextColor(R.id.ant, if (hayAnt) p.texto else (p.texto and 0x00FFFFFF) or 0x40000000)
        v.setTextColor(R.id.sig, if (haySig) p.texto else (p.texto and 0x00FFFFFF) or 0x40000000)
        for ((b, delta) in listOf(R.id.ant to -1, R.id.sig to 1))
            v.setOnClickPendingIntent(b, PendingIntent.getBroadcast(c, 9800 + wid * 2 + (delta + 1) / 2,
                Intent(c, WProximos::class.java).setAction(ACC_PROX).putExtra("wid", wid).putExtra("delta", delta),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        val filas = filasProximos(c, wid, d)
        val vacio = filas.isEmpty()
        if (vacio) v.setTextViewText(R.id.vacio, if (dias.any { it > dia }) c.getString(R.string.w_vacio_sig) else c.getString(R.string.w_nada_dia))
        v.setViewVisibility(R.id.vacio, if (vacio) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.lista, if (vacio) View.GONE else View.VISIBLE)
        if (Build.VERSION.SDK_INT >= 31) {
            val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2).setHasStableIds(true)
            filas.forEachIndexed { i, r -> items.addItem(i.toLong(), r) }
            v.setRemoteAdapter(R.id.lista, items.build())
        } else {
            // Android 10-11: la lista la rellena ServicioProximos (con las mismas filas); la uri distinta por widget
            // hace que Android no confunda las listas de dos widgets Próximos
            v.setRemoteAdapter(R.id.lista, Intent(c, ServicioProximos::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid).setData(Uri.parse("recordatorios://proximos/$wid")))
        }
        v.setPendingIntentTemplate(R.id.lista, PendingIntent.getActivity(c, 9200 + wid,
            Intent(c, AccionWidget::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        am.updateAppWidget(wid, v)
        if (Build.VERSION.SDK_INT < 31) am.notifyAppWidgetViewDataChanged(wid, R.id.lista)
    }

    /** Las filas de la lista de Próximos (cabeceras «Atrasadas»/«Hoy» y cosas del día que enseña el widget). */
    fun filasProximos(c: Context, wid: Int, leidos: JSONObject? = datos(c)): List<RemoteViews> {
        val p = paleta(c)
        val d = leidos
        val hoy = hoyIso()
        val dia = diaProximos(c, wid)
        val items = mutableListOf<RemoteViews>()
        if (d != null) {
            fun fila(o: JSONObject, sub: String, atrasada: Boolean) {
                val r = RemoteViews(c.packageName, R.layout.w_proximos_fila)
                val imp = o.optBoolean("imp"); val hecho = o.optBoolean("hecho")
                r.setTextViewText(R.id.t, o.optString("tt", o.optString("t")))   // importante: en rojo (sin ❗, como pidió D)
                r.setTextColor(R.id.t, when { hecho -> p.suave; imp -> p.rojo; else -> p.texto })
                r.setTextViewText(R.id.s, sub); r.setTextColor(R.id.s, if (atrasada) p.rojo else p.suave)
                r.setImageViewBitmap(R.id.barra, imagen(c, try { Color.parseColor(o.optString("c")) } catch (_: Exception) { p.suave }, 5f, 38f, 2.5f))
                r.setOnClickFillInIntent(R.id.fila, Intent().putExtra("accion", "abrir").putExtra("dia", o.optString("d")))
                val k = o.optString("k")
                if (o.optString("tipo") == "tarea" && k.isNotEmpty() && !hecho && (atrasada || o.optBoolean("pasada"))) {   // solo cuando ya ha llegado su hora
                    r.setViewVisibility(R.id.hecho, View.VISIBLE)
                    r.setOnClickFillInIntent(R.id.hecho, Intent().putExtra("accion", "hecho").putExtra("k", k).putExtra("t", o.optString("t")))
                } else r.setViewVisibility(R.id.hecho, View.GONE)   // las filas se reaprovechan: esconderlo si no toca
                items += r
            }
            fun cab(t: String) {
                val h = RemoteViews(c.packageName, R.layout.w_proximos_cab)
                h.setTextViewText(R.id.cab, t); h.setTextColor(R.id.cab, p.suave)
                items += h
            }
            // hoy: primero lo atrasado de otros días
            val pend = d.optJSONArray("pendientes") ?: JSONArray()
            val pendK = (0 until pend.length()).map { pend.getJSONObject(it).optString("k") }.toSet()
            val atrasadas = (0 until pend.length()).map { pend.getJSONObject(it) }.filter { it.optString("d") < hoy }
            if (dia == hoy && atrasadas.isNotEmpty()) {
                cab(c.getString(R.string.w_atrasadas))
                for (o in atrasadas) fila(o, c.getString(R.string.av_tocaba, o.optString("cuando")), true)
                cab(c.getString(R.string.w_hoy))
            }
            val cosas = d.optJSONArray("cosas") ?: JSONArray()
            for (i in 0 until cosas.length()) {
                val o = cosas.getJSONObject(i)
                if (o.optString("d") != dia) continue
                if (dia == hoy && o.optString("k") in pendK && o.optString("d") < hoy) continue
                val sub = listOfNotNull(o.optString("h").ifEmpty { null }, if (o.optBoolean("hecho")) c.getString(R.string.w_sub_hecha) else null,
                    if (o.optString("tipo") == "cita" && !o.optBoolean("cumple")) c.getString(R.string.w_sub_cita) else null,
                    o.optString("notas").ifEmpty { null }).joinToString(" · ")
                fila(o, sub, false)
            }
        }
        return items
    }

    // ---------------------------------------------------------------- MES
    private fun mes(c: Context, am: AppWidgetManager, wid: Int) {
        val p = paleta(c)
        val prefs = c.getSharedPreferences("sincro", Context.MODE_PRIVATE)
        val desplaza = prefs.getInt("mes_$wid", 0)
        Nucleo.iniciar(c)   // los nombres de los meses salen de los textos de la app
        val v = RemoteViews(c.packageName, R.layout.w_mes)
        v.setInt(R.id.raiz, "setBackgroundResource", p.fondo)
        v.setTextColor(R.id.mes, p.texto)
        for (b in intArrayOf(R.id.ant, R.id.sig)) { v.setInt(b, "setBackgroundResource", p.boton); v.setTextColor(b, p.texto) }
        val semana = intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6)
        for (s in semana) v.setTextColor(s, p.suave)

        val hoy = Calendar.getInstance()
        val m = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, desplaza) }
        v.setTextViewText(R.id.mes, MESES[m.get(Calendar.MONTH)].replaceFirstChar { it.uppercase() } + " " + m.get(Calendar.YEAR))
        // puntos por día (colores de lo apuntado; hechos más claros)
        val puntos = HashMap<String, MutableList<Int>>(); val imps = HashSet<String>()
        for (cs in listOfNotNull(datos(c, desplaza)?.optJSONArray("cosas"))) {
            for (i in 0 until cs.length()) {
                val o = cs.getJSONObject(i); val dd = o.optString("d")
                val col = try { Color.parseColor(o.optString("c")) } catch (_: Exception) { p.suave }
                val l = puntos.getOrPut(dd) { mutableListOf() }
                if (l.size < 3 && col !in l) l += if (o.optBoolean("hecho")) (col and 0x00FFFFFF) or 0x55000000 else col
                if (o.optBoolean("imp")) imps += dd
            }
        }
        val dia = m.clone() as Calendar
        dia.add(Calendar.DAY_OF_MONTH, -((m.get(Calendar.DAY_OF_WEEK) + 5) % 7))   // empezar en lunes
        for (n in 0 until 42) {
            val idC = c.resources.getIdentifier("c$n", "id", c.packageName)
            val idN = c.resources.getIdentifier("n$n", "id", c.packageName)
            val iso = String.format(Locale.ROOT, "%04d-%02d-%02d", dia.get(Calendar.YEAR), dia.get(Calendar.MONTH) + 1, dia.get(Calendar.DAY_OF_MONTH))
            val delMes = dia.get(Calendar.MONTH) == m.get(Calendar.MONTH)
            val esHoy = dia.get(Calendar.YEAR) == hoy.get(Calendar.YEAR) && dia.get(Calendar.DAY_OF_YEAR) == hoy.get(Calendar.DAY_OF_YEAR)
            v.setTextViewText(idN, dia.get(Calendar.DAY_OF_MONTH).toString())
            v.setTextColor(idN, when { esHoy -> p.hoyTexto; iso in imps && delMes -> p.rojo; delMes -> p.texto; else -> (p.texto and 0x00FFFFFF) or 0x55000000 })
            v.setInt(idN, "setBackgroundResource", if (esHoy) p.hoy else 0)
            val cols = puntos[iso].orEmpty()
            for (j in 0 until 3) {
                val idQ = c.resources.getIdentifier("q${n}_$j", "id", c.packageName)
                val col = cols.getOrNull(j)
                v.setViewVisibility(idQ, if (col == null) View.GONE else View.VISIBLE)
                if (col != null) v.setImageViewBitmap(idQ, imagen(c, if (delMes) col else (col and 0x00FFFFFF) or 0x55000000, 7f, 7f, 3.5f))
            }
            v.setOnClickPendingIntent(idC, abrir(c, wid * 100 + n, dia = iso, pestana = "cal"))
            dia.add(Calendar.DAY_OF_MONTH, 1)
        }
        v.setOnClickPendingIntent(R.id.mes, abrir(c, 9300 + wid))
        for ((b, delta) in listOf(R.id.ant to -1, R.id.sig to 1))
            v.setOnClickPendingIntent(b, PendingIntent.getBroadcast(c, wid * 10 + delta + 5,
                Intent(c, WMes::class.java).setAction(ACC_MES).putExtra("wid", wid).putExtra("delta", delta),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        am.updateAppWidget(wid, v)
    }

    // ---------------------------------------------------------------- MES CON LO APUNTADO (11-nov, D: como el mes grande de la web)
    /** Cada día con lo apuntado escrito (título con su color de fondo); caben más líneas cuanto más alto es el widget. */
    fun mesGrande(c: Context, am: AppWidgetManager, wid: Int) {
        val p = paleta(c)
        val prefs = c.getSharedPreferences("sincro", Context.MODE_PRIVATE)
        val desplaza = prefs.getInt("mes_$wid", 0)
        Nucleo.iniciar(c)
        val v = RemoteViews(c.packageName, R.layout.w_mes_grande)
        v.setInt(R.id.raiz, "setBackgroundResource", p.fondo)
        v.setTextColor(R.id.mes, p.texto)
        for (b in intArrayOf(R.id.ant, R.id.sig)) { v.setInt(b, "setBackgroundResource", p.boton); v.setTextColor(b, p.texto) }
        for (s in intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6)) v.setTextColor(s, p.suave)

        // líneas por día según el alto del widget (en dp): cabecera ~80 dp, 6 filas, ~13 dp por línea
        val alto = am.getAppWidgetOptions(wid).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 300
        val lineas = (((alto - 80) / 6f - 24) / 13f).toInt().coerceIn(1, 4)

        val hoy = Calendar.getInstance()
        val m = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, desplaza) }
        v.setTextViewText(R.id.mes, MESES[m.get(Calendar.MONTH)].replaceFirstChar { it.uppercase() } + " " + m.get(Calendar.YEAR))
        val porDia = HashMap<String, MutableList<JSONObject>>()
        datos(c, desplaza)?.optJSONArray("cosas")?.let { cs ->
            for (i in 0 until cs.length()) { val o = cs.getJSONObject(i); porDia.getOrPut(o.optString("d")) { mutableListOf() } += o }
        }
        val celda = if (p.oscuro) R.drawable.w_celda_oscuro else R.drawable.w_celda_claro
        // fondo de cada cosa: color liso (1-dic: HyperOS no respeta el tinte y todo salía del mismo color)
        fun fondo(id: Int, color: Int) = v.setInt(id, "setBackgroundColor", color)
        val dia = m.clone() as Calendar
        dia.add(Calendar.DAY_OF_MONTH, -((m.get(Calendar.DAY_OF_WEEK) + 5) % 7))   // empezar en lunes
        for (n in 0 until 42) {
            val idG = c.resources.getIdentifier("g$n", "id", c.packageName)
            val idN = c.resources.getIdentifier("gn$n", "id", c.packageName)
            val iso = String.format(Locale.ROOT, "%04d-%02d-%02d", dia.get(Calendar.YEAR), dia.get(Calendar.MONTH) + 1, dia.get(Calendar.DAY_OF_MONTH))
            val delMes = dia.get(Calendar.MONTH) == m.get(Calendar.MONTH)
            val esHoy = dia.get(Calendar.YEAR) == hoy.get(Calendar.YEAR) && dia.get(Calendar.DAY_OF_YEAR) == hoy.get(Calendar.DAY_OF_YEAR)
            val cosas = porDia[iso].orEmpty()
            val imp = cosas.any { it.optBoolean("imp") }
            val claro = { col: Int -> if (delMes) col else (col and 0x00FFFFFF) or 0x55000000 }
            v.setInt(idG, "setBackgroundResource", celda)
            v.setTextViewText(idN, dia.get(Calendar.DAY_OF_MONTH).toString())
            v.setTextColor(idN, when { esHoy -> p.hoyTexto; imp && delMes -> p.rojo; else -> claro(p.texto) })
            v.setInt(idN, "setBackgroundResource", if (esHoy) p.hoy else 0)
            // lo que no quepa: la última línea dice «+N»
            val ver = if (cosas.size > lineas) cosas.take(lineas - 1) else cosas
            for (j in 0 until 4) {
                val idE = c.resources.getIdentifier("ge${n}_$j", "id", c.packageName)
                val o = ver.getOrNull(j)
                val mas = o == null && j == ver.size && cosas.size > ver.size
                v.setViewVisibility(idE, if (o != null || mas) View.VISIBLE else View.GONE)
                if (mas) {
                    v.setTextViewText(idE, "+${cosas.size - ver.size}")
                    v.setTextColor(idE, claro(p.suave))
                    fondo(idE, Color.TRANSPARENT)
                } else if (o != null) {
                    val col = try { Color.parseColor(o.optString("c")) } catch (_: Exception) { p.suave }
                    val hecho = o.optBoolean("hecho")
                    val t = o.optString("tt").ifEmpty { o.optString("t") }
                    v.setTextViewText(idE, if (o.optBoolean("imp")) SpannableStringBuilder(t).apply {
                        setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else t)
                    v.setTextColor(idE, claro(if (hecho) p.suave else p.texto))
                    // color de la cosa, suave (como en la web); lo hecho y los otros meses, más claro aún
                    val alfa = if (hecho || !delMes) 0x26 else if (p.oscuro) 0x66 else 0x55
                    fondo(idE, (col and 0x00FFFFFF) or (alfa shl 24))
                }
            }
            v.setOnClickPendingIntent(idG, abrir(c, wid * 100 + n, dia = iso, pestana = "cal"))
            dia.add(Calendar.DAY_OF_MONTH, 1)
        }
        v.setOnClickPendingIntent(R.id.mes, abrir(c, 9300 + wid))
        for ((b, delta) in listOf(R.id.ant to -1, R.id.sig to 1))
            v.setOnClickPendingIntent(b, PendingIntent.getBroadcast(c, wid * 10 + delta + 5,
                Intent(c, WMesGrande::class.java).setAction(ACC_MES).putExtra("wid", wid).putExtra("delta", delta),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        am.updateAppWidget(wid, v)
    }

    // ---------------------------------------------------------------- BOTONES
    private fun botones(c: Context, am: AppWidgetManager, wid: Int) {
        val p = paleta(c)
        val v = RemoteViews(c.packageName, R.layout.w_botones)
        v.setInt(R.id.raiz, "setBackgroundResource", p.fondo)
        for (t in intArrayOf(R.id.bapuntar_t, R.id.bnota_t)) v.setTextColor(t, p.texto)
        v.setInt(R.id.raya, "setColorFilter", p.borde)
        v.setOnClickPendingIntent(R.id.bapuntar, abrir(c, 9500 + wid, pestana = "cal", accion = "nuevo"))
        v.setOnClickPendingIntent(R.id.bnota, abrir(c, 9600 + wid, pestana = "notas", accion = "nota"))
        am.updateAppWidget(wid, v)
    }
}

class WProximos : AppWidgetProvider() {
    override fun onUpdate(c: Context, am: AppWidgetManager, ids: IntArray) = Widgets.actualizarTodos(c)
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Widgets.ACC_PROX) {
            Widgets.moverProximos(c, i.getIntExtra("wid", 0), i.getIntExtra("delta", 0))
            Widgets.actualizarTodos(c)
        } else super.onReceive(c, i)
    }
}

/** Android 10-11: da las filas de la lista de Próximos (en 12+ van dentro del propio widget). */
class ServicioProximos : RemoteViewsService() {
    override fun onGetViewFactory(i: Intent): RemoteViewsFactory =
        FabricaProximos(applicationContext, i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
}

private class FabricaProximos(val c: Context, val wid: Int) : RemoteViewsService.RemoteViewsFactory {
    private var filas: List<RemoteViews> = emptyList()
    override fun onCreate() {}
    override fun onDataSetChanged() { filas = try { Widgets.filasProximos(c, wid) } catch (_: Exception) { emptyList() } }
    override fun onDestroy() {}
    override fun getCount() = filas.size
    override fun getViewAt(pos: Int): RemoteViews = filas.getOrNull(pos) ?: RemoteViews(c.packageName, R.layout.w_proximos_cab)
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 2
    override fun getItemId(pos: Int) = pos.toLong()
    override fun hasStableIds() = true
}

class WBotones : AppWidgetProvider() {
    override fun onUpdate(c: Context, am: AppWidgetManager, ids: IntArray) = Widgets.actualizarTodos(c)
}

/** «Mes con lo apuntado» (11-nov): mismo cambio de mes que WMes; al cambiar el tamaño caben más o menos líneas. */
class WMesGrande : WMes() {
    override fun onAppWidgetOptionsChanged(c: Context, am: AppWidgetManager, wid: Int, op: Bundle) = Widgets.mesGrande(c, am, wid)
}

open class WMes : AppWidgetProvider() {
    override fun onUpdate(c: Context, am: AppWidgetManager, ids: IntArray) = Widgets.actualizarTodos(c)
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Widgets.ACC_MES) {
            val wid = i.getIntExtra("wid", 0); val delta = i.getIntExtra("delta", 0)
            val pr = c.getSharedPreferences("sincro", Context.MODE_PRIVATE)
            val nuevo = pr.getInt("mes_$wid", 0) + delta
            pr.edit().putInt("mes_$wid", nuevo).apply()
            Widgets.actualizarTodos(c)
        } else super.onReceive(c, i)
    }
}

/** Pulsaciones dentro de los widgets: sin pantalla (se cierra al momento). Hecho = como «✔ Hecho» en la web. */
class AccionWidget : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val app = applicationContext
        Nucleo.iniciar(app)
        when (intent.getStringExtra("accion")) {
            "hecho" -> {
                val k = intent.getStringExtra("k") ?: ""
                val t = intent.getStringExtra("t") ?: ""
                Calendario.marcar(k)
                Avisos.cancelar(app, k)
                Programador.pronto(app)
                Toast.makeText(app, app.getString(R.string.w_toast_hecho, t), Toast.LENGTH_SHORT).show()
            }
            "actualizar" -> { Programador.pronto(app); Toast.makeText(app, app.getString(R.string.w_toast_actualizado), Toast.LENGTH_SHORT).show() }
            "abrir" -> startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_DIA, intent.getStringExtra("dia")).putExtra(MainActivity.EXTRA_PESTANA, "cal"))
        }
        finish()
    }
}
