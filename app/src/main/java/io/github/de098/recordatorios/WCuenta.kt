package io.github.de098.recordatorios

import android.app.Activity
import android.app.AlarmManager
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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Widget «Cuenta atrás» (11-nov, pedido por D): enseña el tiempo que falta para UNA cuenta atrás de las apuntadas.
 * Se pueden poner varios, cada uno con la suya (al añadirlo sale la lista; al mantenerlo pulsado se puede cambiar).
 *  · Sin hora: «N días» (hoy: «¡Hoy!»).
 *  · Con hora: «N días» y debajo «19 h 01 min» (el último día, en grande). Lo escribe la app y se repinta
 *    cada vez que cambia el minuto (alarma sin despertar el móvil: con la pantalla apagada espera).
 */
object Cuenta {
    const val ACC_REFRESCAR = "io.github.de098.recordatorios.WIDGET_CUENTA"
    private const val PREFS = "cuenta_widgets"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun elegida(c: Context, wid: Int): String? = prefs(c).getString("w$wid", null)
    fun elegir(c: Context, wid: Int, id: String) { prefs(c).edit().putString("w$wid", id).apply() }
    fun olvidar(c: Context, wid: Int) {
        prefs(c).edit().remove("w$wid").apply()
        c.getSystemService(AlarmManager::class.java).cancel(pendiente(c, wid))
    }

    /** Las cuentas atrás apuntadas: las que aún no han llegado primero (la más cercana arriba) y después las pasadas. */
    fun lista(c: Context): List<Item> {
        Nucleo.iniciar(c)
        val ahora = LocalDateTime.now()
        return Nucleo.leerItems().filter { it.cuenta }
            .sortedWith(compareBy({ it.inicio < ahora.truncatedTo(ChronoUnit.DAYS) }, { it.inicio }))
    }

    private class Paleta(val oscuro: Boolean) {
        val texto = if (oscuro) 0xFFF0EFF3.toInt() else 0xFF241F31.toInt()
        val suave = if (oscuro) 0xFFA6A2AD.toInt() else 0xFF6F6A78.toInt()
        val fondo = if (oscuro) R.drawable.w_fondo_oscuro else R.drawable.w_fondo_claro
        val acento = if (oscuro) 0xFF4FC3F7.toInt() else 0xFF0288D1.toInt()
    }

    private fun paleta(c: Context): Paleta {
        val t = c.getSharedPreferences("sincro", Context.MODE_PRIVATE).getString("tema", null)
        val sistema = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return Paleta(if (t != null) t == "oscuro" else sistema)
    }

    private fun pendiente(c: Context, wid: Int): PendingIntent =
        PendingIntent.getBroadcast(c, 9700 + wid, Intent(c, WCuenta::class.java).setAction(ACC_REFRESCAR).putExtra("wid", wid),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** 2-dic: alarma exacta (ya sin despertar: el texto se pone al día al encender la pantalla)
     *  y nunca en el pasado (si caía justo en el límite no se programaba la siguiente y el widget se quedaba parado). */
    private fun avisarEn(c: Context, wid: Int, cuandoMs: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val t = maxOf(cuandoMs, System.currentTimeMillis() + 1000)
        val pi = pendiente(c, wid)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC, t, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC, t, pi)
    }

    fun actualizar(c: Context) {
        val am = AppWidgetManager.getInstance(c)
        for (id in am.getAppWidgetIds(ComponentName(c, WCuenta::class.java))) try { pintar(c, am, id) } catch (_: Exception) {}
    }

    fun pintar(c: Context, am: AppWidgetManager, wid: Int) {
        Nucleo.iniciar(c)
        val p = paleta(c)
        val v = RemoteViews(c.packageName, R.layout.w_cuenta)
        v.setInt(R.id.raiz, "setBackgroundResource", p.fondo)
        v.setTextColor(R.id.cnombre, p.texto); v.setTextColor(R.id.cfecha, p.suave)
        v.setTextColor(R.id.cdias, p.acento); v.setTextColor(R.id.ccrono, p.acento)
        // 2-dic: el lanzador reaprovecha la vista anterior: si en la última hora se ocultó «días», al llegar la hora
        // «ya es la hora» no salía. Se vuelve a enseñar siempre y cada caso oculta lo que no use.
        v.setViewVisibility(R.id.cdias, View.VISIBLE)
        val item = elegida(c, wid)?.let { id -> Nucleo.leerItems().firstOrNull { it.id == id && it.cuenta } }
        if (item == null) {
            // sin elegir o borrada: tocar para elegir otra
            v.setTextViewText(R.id.cnombre, c.getString(R.string.w_nombre_cuenta))
            v.setTextViewText(R.id.cdias, c.getString(R.string.wc_elegir))
            v.setViewVisibility(R.id.ccrono, View.GONE); v.setViewVisibility(R.id.cfecha, View.GONE); v.setViewVisibility(R.id.cbarra, View.GONE)
            v.setOnClickPendingIntent(R.id.raiz, PendingIntent.getActivity(c, 9800 + wid,
                Intent(c, CuentaConfig::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            am.updateAppWidget(wid, v); return
        }
        val ahora = LocalDateTime.now()
        val dia = item.inicio.toLocalDate()
        v.setTextViewText(R.id.cnombre, item.texto)
        v.setTextViewText(R.id.cfecha, Nucleo.diaCorto(item.inicio, ahora) + if (item.conHora) " · " + item.inicio.format(Nucleo.HM) else "")
        v.setViewVisibility(R.id.cfecha, View.VISIBLE)
        v.setOnClickPendingIntent(R.id.raiz, PendingIntent.getActivity(c, 9900 + wid,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_DIA, dia.toString()).putExtra(MainActivity.EXTRA_PESTANA, "cal"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        barra(c, am, wid, v, item, ahora, p.oscuro)
        val zona = ZoneId.systemDefault()
        val mananaMs = ahora.toLocalDate().plusDays(1).atTime(0, 1).atZone(zona).toInstant().toEpochMilli()   // al cambiar de día
        val proximaMs: Long
        if (!item.conHora) {
            val n = ChronoUnit.DAYS.between(ahora.toLocalDate(), dia)
            v.setTextViewText(R.id.cdias, when {
                n > 1 -> c.getString(R.string.wc_dias, n.toInt()); n == 1L -> c.getString(R.string.w_manana); n == 0L -> c.getString(R.string.wc_hoy)
                n == -1L -> c.getString(R.string.wc_ayer); else -> c.getString(R.string.wc_hace, (-n).toInt())
            })
            v.setViewVisibility(R.id.ccrono, View.GONE)
            proximaMs = mananaMs
        } else {
            // 2-dic tarde: ya NO se usa el Chronometer del sistema. El lanzador de HyperOS lo pintaba con otra base
            // (35:52:06 cuando faltaban 19 h: imposible, nunca pasa de 24 h). Ahora el texto lo escribe la app
            // («19 h 01 min»; h y min valen en todos los idiomas) y se repinta cada vez que cambia el minuto.
            val ahoraMs = System.currentTimeMillis()
            val faltaMs = item.inicio.atZone(zona).toInstant().toEpochMilli() - ahoraMs
            if (faltaMs <= 0) {
                v.setTextViewText(R.id.cdias, c.getString(R.string.wc_ya_hora))
                v.setViewVisibility(R.id.ccrono, View.GONE)
                proximaMs = mananaMs
            } else {
                val minMs = 60_000L
                val mins = (faltaMs + minMs - 1) / minMs          // redondeo hacia arriba: nunca «0 min» antes de la hora
                val d = mins / 1440; val h = (mins % 1440) / 60; val m = mins % 60
                val hm = if (h > 0) "$h h " + "%02d".format(m) + " min" else "$m min"
                if (d >= 1) {
                    v.setTextViewText(R.id.cdias, c.resources.getQuantityString(R.plurals.wc_n_dias, d.toInt(), d.toInt()))
                    v.setTextViewText(R.id.ccrono, hm)
                    v.setViewVisibility(R.id.ccrono, if (mins % 1440 == 0L) View.GONE else View.VISIBLE)   // días justos: sin «0 min»
                } else {
                    // menos de un día: las horas y minutos en grande
                    v.setTextViewText(R.id.cdias, hm)
                    v.setViewVisibility(R.id.ccrono, View.GONE)
                }
                proximaMs = ahoraMs + (faltaMs - (mins - 1) * minMs)   // justo cuando baja el minuto
            }
        }
        avisarEn(c, wid, proximaMs)
        am.updateAppWidget(wid, v)
    }
}

/** 1-dic: barra de progreso de la cuenta atrás, del día en que se apuntó hasta el día que llega; con el color de la cosa.
 *  Es una imagen ya pintada (HyperOS no respeta los tintes en los widgets). */
private fun barra(c: Context, am: AppWidgetManager, wid: Int, v: RemoteViews, item: Item, ahora: LocalDateTime, oscuro: Boolean) {
    val desde = try { item.creado?.let { LocalDateTime.parse(it) } } catch (_: Exception) { null }
    val hasta = if (item.conHora) item.inicio else item.inicio.toLocalDate().atStartOfDay()
    if (desde == null || !hasta.isAfter(desde)) { v.setViewVisibility(R.id.cbarra, View.GONE); return }
    val total = Duration.between(desde, hasta).toMinutes().toDouble().coerceAtLeast(1.0)
    val hecho = (Duration.between(desde, ahora).toMinutes() / total).coerceIn(0.0, 1.0)
    val hex = Nucleo.COLORES_HEX.firstOrNull { it.first == item.color }?.second ?: "#29b6f6"   // sin color: azul de la app
    val col = Color.parseColor(if (hex == "#000000" && oscuro) "#c0bfbc" else hex)
    val d = c.resources.displayMetrics.density
    val anchoDp = (am.getAppWidgetOptions(wid).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 120) - 28).coerceAtLeast(40)
    val w = (anchoDp * d).toInt(); val h = (7 * d).toInt(); val r = h / 2f
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val cv = Canvas(b); val pintura = Paint(Paint.ANTI_ALIAS_FLAG)
    pintura.color = (col and 0x00FFFFFF) or 0x40000000
    cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, pintura)
    pintura.color = col
    if (hecho > 0) cv.drawRoundRect(RectF(0f, 0f, maxOf(h.toFloat(), (w * hecho).toFloat()), h.toFloat()), r, r, pintura)
    v.setImageViewBitmap(R.id.cbarra, b)
    v.setViewVisibility(R.id.cbarra, View.VISIBLE)
}

class WCuenta : AppWidgetProvider() {
    override fun onUpdate(c: Context, am: AppWidgetManager, ids: IntArray) { for (id in ids) try { Cuenta.pintar(c, am, id) } catch (_: Exception) {} }
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Cuenta.ACC_REFRESCAR -> {
                val wid = i.getIntExtra("wid", 0)
                if (wid != 0) try { Cuenta.pintar(c, AppWidgetManager.getInstance(c), wid) } catch (_: Exception) {}
            }
            // 2-dic: el cronómetro cuenta desde el encendido del móvil, así que tras reiniciar (o si cambia la hora o la zona)
            // el widget enseñaba un tiempo que no era; además al reiniciar o actualizar la app se pierden sus alarmas.
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Cuenta.actualizar(c)
            else -> super.onReceive(c, i)
        }
    }
    override fun onAppWidgetOptionsChanged(c: Context, am: AppWidgetManager, wid: Int, op: Bundle) = Cuenta.pintar(c, am, wid)
    override fun onDeleted(c: Context, ids: IntArray) { for (id in ids) Cuenta.olvidar(c, id) }
}

/** Al añadir el widget (o al cambiarlo con una pulsación larga): lista de las cuentas atrás para elegir una. */
class CuentaConfig : Activity() {
    private var wid = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        setResult(RESULT_CANCELED)
        wid = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (wid == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val oscuro = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val fondo = if (oscuro) Color.parseColor("#1E1E24") else Color.parseColor("#F6F5F4")
        val texto = if (oscuro) Color.parseColor("#F0EFF3") else Color.parseColor("#241F31")
        val suave = if (oscuro) Color.parseColor("#A6A2AD") else Color.parseColor("#6F6A78")
        val tarjeta = if (oscuro) Color.parseColor("#2B2B33") else Color.WHITE
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(24)); setBackgroundColor(fondo) }
        col.addView(TextView(this).apply {
            text = getString(R.string.wc_cual); textSize = 20f; typeface = Typeface.DEFAULT_BOLD; setTextColor(texto); setPadding(dp(4), 0, 0, dp(12))
        })
        val cuentas = Cuenta.lista(this)
        if (cuentas.isEmpty()) {
            col.addView(TextView(this).apply {
                text = getString(R.string.wc_ninguna)
                textSize = 16f; setTextColor(suave); setPadding(dp(4), dp(8), dp(4), dp(16))
            })
            col.addView(Button(this).apply {
                text = getString(R.string.wc_abrir); isAllCaps = false
                setOnClickListener {
                    startActivity(Intent(this@CuentaConfig, MainActivity::class.java).putExtra(MainActivity.EXTRA_PESTANA, "cal")
                        .putExtra(MainActivity.EXTRA_ACCION, "nuevo"))
                    finish()
                }
            })
        }
        val ahora = LocalDateTime.now()
        for (it in cuentas) {
            val n = ChronoUnit.DAYS.between(ahora.toLocalDate(), it.inicio.toLocalDate())
            val cuando = Nucleo.diaCorto(it.inicio, ahora) + (if (it.conHora) " · " + it.inicio.format(Nucleo.HM) else "") +
                when { n > 1 -> getString(R.string.wc_faltan, n.toInt()); n < 0 -> getString(R.string.wc_paso); else -> "" }
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply { setColor(tarjeta); cornerRadius = dp(14).toFloat(); setStroke(dp(1), Color.parseColor("#78858F")) }
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
                addView(TextView(this@CuentaConfig).apply { text = "⏳ " + it.texto; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(texto) })
                addView(TextView(this@CuentaConfig).apply { text = cuando; textSize = 14f; setTextColor(suave) })
                setOnClickListener { _ -> elegir(it.id) }
            })
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(fondo); addView(col) })
    }

    private fun elegir(id: String) {
        Cuenta.elegir(this, wid, id)
        Cuenta.pintar(this, AppWidgetManager.getInstance(this), wid)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid))
        finish()
    }
}
