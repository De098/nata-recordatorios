package io.github.de098.recordatorios

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.window.OnBackInvokedDispatcher
import java.io.ByteArrayInputStream
import kotlin.concurrent.thread

/**
 * Recordatorios. Calendario y Notas son dos páginas web empaquetadas en la app (assets/web), cada una en su WebView
 * (cambiar de una a otra es instantáneo). Todo se queda en el móvil: la app no tiene permiso de internet y las
 * peticiones de las páginas (/cal/…, /notas/…) las contesta [Rutas] a través del puente «Recordatorios».
 * Se cambia de página con el menú del logo (menu.js).
 */
class MainActivity : Activity() {

    companion object {
        const val EXTRA_DIA = "dia"           // AAAA-MM-DD: abrir el calendario en ese día
        const val EXTRA_PESTANA = "pestana"   // "cal" o "notas"
        const val EXTRA_ACCION = "accion"     // widgets: "nuevo" (Añadir en el calendario) o "nota" (Nota nueva)
        private val DIA_OK = Regex("""\d{4}-\d{2}-\d{2}""")
        private val HOST = Uri.parse(Rutas.ORIGEN).host
        private const val PEDIR_EXPORTAR = 41
        private const val PEDIR_IMPORTAR = 42
        private const val PEDIR_CARPETA = 43
        private const val PEDIR_EXPORTAR_ICS = 44
        private const val PERMISO_CONTACTOS = 45
        private const val PEDIR_IMAGEN = 46   // botón «imagen» de las notas (<input type=file>)
        private const val MAX_COPIA = 50 * 1024 * 1024   // 50 MB
    }

    private class Pestana(val id: String, val ruta: String) {
        lateinit var web: WebView
        var cargada = false
        var jsPendiente: String? = null   // JS a ejecutar cuando la página esté lista (botones del widget)
        var lista = false                 // la página terminó de cargar
    }

    private val pestanas = listOf(Pestana("cal", "/cal"), Pestana("notas", "/notas"))
    private var actual = pestanas[0]
    private var diaPendiente: String? = null
    private lateinit var raiz: LinearLayout
    private var icsPendiente: Ics.Lectura? = null   // .ics leído que espera la respuesta de «¿traer las pasadas?»
    private var cumplesPendientes: Contactos.Lectura? = null   // cumpleaños de los contactos que esperan el «Traer»

    /** Lo que las páginas pueden pedirle a la app. */
    private inner class Puente {
        /** Contesta /cal/… y /notas/…: devuelve {estado, tipo, cuerpo}. */
        @JavascriptInterface
        fun pedir(metodo: String, ruta: String, cuerpo: String): String =
            Rutas.pedir(this@MainActivity, metodo, ruta, cuerpo)

        /** Menú del logo: guardar una copia de seguridad (el sistema pregunta dónde). */
        @JavascriptInterface
        fun exportar() = runOnUiThread {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, Copia.nombreArchivo())
            try { startActivityForResult(i, PEDIR_EXPORTAR) } catch (_: Exception) { aviso(getString(R.string.err_guardar_movil)) }
        }

        /** Menú del logo: recuperar una copia (añade, no borra nada). */
        @JavascriptInterface
        fun importar() = runOnUiThread {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "application/octet-stream", "text/plain", "text/calendar"))
            try { startActivityForResult(i, PEDIR_IMPORTAR) } catch (_: Exception) { aviso(getString(R.string.err_abrir_archivos)) }
        }

        /** Ajustes → «Exportar al calendario (.ics)»: para abrirlo en Google Calendar, Outlook… */
        @JavascriptInterface
        fun exportarIcs() = runOnUiThread {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/calendar").putExtra(Intent.EXTRA_TITLE, Ics.nombreArchivo())
            try { startActivityForResult(i, PEDIR_EXPORTAR_ICS) } catch (_: Exception) { aviso(getString(R.string.err_guardar_movil)) }
        }

        /** 29-nov (D): formulario → «Enviar»: la tarea o cita como .ics (y escrita en el mensaje) a la app que se elija. */
        @JavascriptInterface
        fun enviar(id: String) = runOnUiThread {
            Nucleo.iniciar(this@MainActivity)
            val item = Nucleo.leerItems().firstOrNull { it.id == id } ?: return@runOnUiThread
            try {
                val dir = Compartido.carpeta(this@MainActivity)
                dir.listFiles()?.forEach { it.delete() }   // solo queda el último enviado
                val f = java.io.File(dir, Ics.nombreUno(item))
                f.writeText(Ics.exportar(listOf(item)))
                val u = Compartido.uri(this@MainActivity, f)
                val i = Intent(Intent.ACTION_SEND).setType("text/calendar")
                    .putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TEXT, Ics.resumen(item))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = android.content.ClipData.newRawUri("", u)
                startActivity(Intent.createChooser(i, getString(R.string.enviar_titulo)))
            } catch (_: Exception) { aviso(getString(R.string.err_enviar)) }
        }

        /** Respuesta de la ventana «¿traer también las pasadas?»: «futuras» | «todas» | otra cosa = cancelar. */
        @JavascriptInterface
        fun icsSeguir(modo: String) {
            val l = icsPendiente ?: return
            icsPendiente = null
            if (modo == "futuras" || modo == "todas") guardarIcs(l, modo == "todas")
        }

        /** Ajustes → «Traer cumpleaños de los contactos»: pide el permiso de contactos solo al pulsarlo. */
        @JavascriptInterface
        fun cumplesContactos() = runOnUiThread {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) leerCumples()
            else requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), PERMISO_CONTACTOS)
        }

        /** Respuesta de la ventana «¿traer N cumpleaños?»: true = traerlos. */
        @JavascriptInterface
        fun cumplesSeguir(si: Boolean) {
            val l = cumplesPendientes ?: return
            cumplesPendientes = null
            if (si) guardarCumples(l)
        }

        /** Ajustes → horas de los avisos (hora del «todo el día», resumen diario). Valor «HH:MM»; resumen = «si» | «no». */
        @JavascriptInterface fun ajusteNat(k: String): String { Nucleo.iniciar(this@MainActivity); return Nucleo.ajustesNat().optString(k, "") }
        @JavascriptInterface fun ajusteNatPoner(k: String, v: String) {
            if (k !in setOf("horaDia", "horaResumen", "resumen")) return
            Nucleo.iniciar(this@MainActivity); Nucleo.ajusteNatPoner(k, v)
            Programador.pronto(this@MainActivity)   // recolocar las alarmas con la hora nueva
        }

        /** Ajustes → Copia de seguridad automática (semanal, en Documentos/Recordatorios). */
        @JavascriptInterface fun copiaAutoActiva(): Boolean = CopiaAuto.activa(this@MainActivity)
        @JavascriptInterface fun copiaAutoPoner(si: Boolean) = CopiaAuto.poner(this@MainActivity, si)
        @JavascriptInterface fun copiaAutoUltima(): String = CopiaAuto.ultima(this@MainActivity)
        @JavascriptInterface fun copiaAutoAhora(): String = CopiaAuto.ahora(this@MainActivity)
        @JavascriptInterface fun copiaAutoCarpeta(): String = CopiaAuto.nombreCarpeta(this@MainActivity)
        @JavascriptInterface fun copiaAutoCarpetaDef(): String = CopiaAuto.rutaDefecto(this@MainActivity)
        @JavascriptInterface fun copiaAutoDefecto(): String = CopiaAuto.usarPorDefecto(this@MainActivity)

        /** Ajustes → «Carpeta de las copias»: el sistema deja elegir una carpeta y da permiso sobre todo lo que tiene
         *  dentro, así se pueden borrar también las copias viejas de una instalación anterior. */
        @JavascriptInterface
        fun copiaAutoElegir() = runOnUiThread {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, CopiaAuto.carpetaInicial(this@MainActivity))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            try { startActivityForResult(i, PEDIR_CARPETA) } catch (_: Exception) { aviso(getString(R.string.err_carpetas)) }
        }

        /** 1-dic: sonido propio por aviso (Ajustes → «Sonido propio por aviso»): lista de sonidos y probar uno. */
        @JavascriptInterface fun sonidos(): String = Sonidos.lista(this@MainActivity)
        @JavascriptInterface fun probarSonido(uri: String) = Sonidos.probar(this@MainActivity, uri)

        /** Menú del logo: versión de la app, la que pone el build (versionName); cambia sola al compilar. */
        @JavascriptInterface
        fun version(): String =
            try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

        /** Ajustes → «Buscar actualizaciones»: abre en el navegador la página de versiones de GitHub.
         *  La app no se conecta a nada (sigue sin permiso de internet): la persona mira allí si hay una nueva. */
        @JavascriptInterface
        fun abrirVersiones() = runOnUiThread {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/De098/nata-recordatorios/releases"))) }
            catch (_: Exception) { aviso(getString(R.string.err_navegador)) }
        }

        /** Tamaño de letra de Android (1 = normal); menu.js agranda toda la página en proporción. */
        @JavascriptInterface
        fun escala(): Float = resources.configuration.fontScale

        /** La web avisa del tema elegido (menu.js) para pintar a juego la barra de estado y la de gestos. */
        @JavascriptInterface
        fun tema(oscuro: Boolean, fondo: String) {
            val c = try { Color.parseColor(fondo) } catch (_: Exception) { return }
            getSharedPreferences("sincro", MODE_PRIVATE).edit().putString("tema", if (oscuro) "oscuro" else "claro").apply()
            runOnUiThread { Widgets.actualizarTodos(this@MainActivity) }
            runOnUiThread {
                raiz.setBackgroundColor(c)
                if (Build.VERSION.SDK_INT >= 30) {
                    val claras = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    window.insetsController?.setSystemBarsAppearance(if (oscuro) 0 else claras, claras)
                } else barrasAntiguas(oscuro)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        Nucleo.iniciar(this)

        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.fondo))
        }
        val zona = FrameLayout(this)
        raiz.addView(zona, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        for (p in pestanas) {
            p.web = WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.setSupportZoom(false)
                // letra de Android más pequeña: la letra la sigue (como antes, no descuadra);
                // más grande: solo letra descuadraría, así que la deja en 100 y menu.js agranda todo en proporción con escala()
                settings.textZoom = minOf(100, Math.round(resources.configuration.fontScale * 100))
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                setBackgroundColor(getColor(R.color.fondo))
                webViewClient = Cliente(p)
                webChromeClient = Elector()
                addJavascriptInterface(Puente(), "Recordatorios")
                visibility = View.GONE
            }
            zona.addView(p.web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        // pantalla completa (de borde a borde) en todas las versiones (Android 15+ ya lo hace solo):
        // las barras transparentes con el color de la app y se deja hueco para la barra de estado, la de gestos y el teclado
        bordeABorde()
        raiz.setOnApplyWindowInsetsListener { v, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val s = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(s.left, s.top, s.right, s.bottom)
                WindowInsets.CONSUMED
            } else huecoAntiguo(v, ins)
        }
        setContentView(raiz)

        // gesto atrás (Android 13+; en los anteriores entra por onBackPressed)
        if (Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { atras() }

        val inicial = estado?.getString("pestana")
        elegir(pestanas.firstOrNull { it.id == inicial } ?: pestanas[0])
        abrirDesde(intent)
        pedirPermisoAvisos()
        Programador.programarTrabajo(this)
    }

    /** Dibujar detrás de las barras de estado y de gestos, transparentes (Android 15+ ya lo hace solo). */
    @Suppress("DEPRECATION")
    private fun bordeABorde() {
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            // iconos de las barras según el modo del móvil hasta que la web diga el tema elegido (tema())
            val noche = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            barrasAntiguas(noche)
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
    }

    /** Android 10: hueco para las barras y el teclado (este ya va incluido en estas medidas). */
    @Suppress("DEPRECATION")
    private fun huecoAntiguo(v: View, ins: WindowInsets): WindowInsets {
        v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
        return ins.consumeSystemWindowInsets()
    }

    /** Android 10: iconos de las barras oscuros (tema claro) o claros (tema oscuro), con la forma antigua. */
    @Suppress("DEPRECATION")
    private fun barrasAntiguas(oscuro: Boolean) {
        val claras = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val f = window.decorView.systemUiVisibility and claras.inv()
        window.decorView.systemUiVisibility = if (oscuro) f else f or claras
    }

    /** Atrás: primero lo de la web (paneles, vistas), luego volver al calendario, luego salir. */
    private fun atras() {
        when {
            actual.web.canGoBack() -> actual.web.goBack()
            actual !== pestanas[0] -> elegir(pestanas[0])
            else -> moveTaskToBack(true)
        }
    }

    @Deprecated("Android 10-12: el gesto atrás llega por aquí")
    @Suppress("DEPRECATION")
    override fun onBackPressed() = atras()

    override fun onSaveInstanceState(s: Bundle) {
        super.onSaveInstanceState(s)
        s.putString("pestana", actual.id)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        abrirDesde(intent)
    }

    override fun onResume() {
        super.onResume()
        thread(name = "copia-carpeta") { CopiaAuto.preparar(this) }   // crea Documentos/Recordatorios si no existe (instalación nueva)
        thread(name = "programador") { Programador.ahora(this) }   // al abrir la app: avisos y widgets al día
    }

    /** Aviso pulsado o atajo de un widget: página y día. */
    private fun abrirDesde(i: Intent?) {
        i ?: return
        val dia = i.getStringExtra(EXTRA_DIA)?.takeIf { DIA_OK.matches(it) }
        val pest = pestanas.firstOrNull { it.id == i.getStringExtra(EXTRA_PESTANA) }
        when (i.getStringExtra(EXTRA_ACCION)) {
            "nuevo" -> { elegir(pestanas[0]); ejecutar(pestanas[0], "document.getElementById('bnuevo') && document.getElementById('bnuevo').click()") }
            "nota" -> { elegir(pestanas[1]); ejecutar(pestanas[1], "document.getElementById('bnueva') && document.getElementById('bnueva').click()") }
        }
        i.removeExtra(EXTRA_ACCION)
        if (i.action == Intent.ACTION_INSERT) { citaDeOtraApp(i); i.action = null }   // cita mandada por otra app (intent de calendario)
        else if (dia != null) {
            elegir(pestanas[0])
            irADia(dia)
        } else if (pest != null) elegir(pest)
        i.removeExtra(EXTRA_DIA)
        i.removeExtra(EXTRA_PESTANA)
    }

    /** Otra app manda una cita (ACTION_INSERT de calendario): se abre el editor de cita nueva ya rellenado; NO se guarda sola. */
    private fun citaDeOtraApp(i: Intent) {
        val titulo = i.getStringExtra("title") ?: ""
        val desc = i.getStringExtra("description") ?: ""
        val lugar = i.getStringExtra("eventLocation") ?: ""
        val todoElDia = i.getBooleanExtra("allDay", false)
        // el inicio puede venir como Long, Int o ausente
        val ini = (i.extras?.get("beginTime") as? Number)?.toLong()
        val zona = if (todoElDia) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault()   // los «todo el día» vienen a medianoche UTC
        val f = java.time.Instant.ofEpochMilli(ini ?: System.currentTimeMillis()).atZone(zona)
        val dia = f.toLocalDate().toString()
        val hora = if (todoElDia || ini == null) "" else String.format("%02d:%02d", f.hour, f.minute)
        val nota = listOf(desc, lugar).filter { it.isNotBlank() }.joinToString(" - ").replace(Regex("\\s+"), " ")
        val q = { t: String -> org.json.JSONObject.quote(t) }
        val js = "(function(){ if (!window.abrirNuevo) return; abrirNuevo(${q(dia)});" +
            " var g = function(x){ return document.getElementById(x); };" +
            " g('etexto').value = ${q(titulo)}; g('enotas').value = ${q(nota)};" +
            (if (hora.isNotEmpty()) " g('ehora').value = ${q(hora)};" else "") +
            " g('etipo').value = 'cita'; if (g('etipo').onchange) g('etipo').onchange(); })()"
        elegir(pestanas[0])
        ejecutar(pestanas[0], js)
    }

    private fun ejecutar(p: Pestana, js: String) {
        if (p.lista) p.web.evaluateJavascript(js, null) else p.jsPendiente = js
    }

    private fun irADia(dia: String) {
        val cal = pestanas[0]
        if (cal.lista) cal.web.evaluateJavascript("window.irADia && irADia('$dia')", null)
        else diaPendiente = dia   // se pone al terminar de cargar (onPageFinished)
    }

    private fun elegir(p: Pestana) {
        actual = p
        for (q in pestanas) q.web.visibility = if (q === p) View.VISIBLE else View.GONE
        if (!p.cargada) {
            p.cargada = true
            p.lista = false
            p.web.loadUrl(Rutas.ORIGEN + p.ruta)
        } else p.web.evaluateJavascript("window.temaMenu && temaMenu.aplicar()", null)   // por si se cambió en la otra
    }

    /** Sirve las páginas y sus archivos desde assets/web: /cal → cal.html, /notas → notas.html, /cal/x.js → x.js… */
    private fun servir(path: String): WebResourceResponse {
        val p = path.trimEnd('/')
        val nombre = when {
            p == "/cal" -> "cal.html"
            p == "/notas" -> "notas.html"
            p.startsWith("/cal/festivos/") -> "festivos/" + p.substringAfterLast('/')   // 29-nov: festivos por país
            p.startsWith("/cal/") || p.startsWith("/notas/") -> p.substringAfterLast('/')
            else -> ""
        }
        if (nombre.isNotEmpty() && ".." !in nombre) try {
            val mime = when (nombre.substringAfterLast('.', "")) {
                "html" -> "text/html"; "js" -> "text/javascript"; "svg" -> "image/svg+xml"
                "png" -> "image/png"; "woff2" -> "font/woff2"; "txt" -> "text/plain"; "json" -> "application/json"; else -> "application/octet-stream"
            }
            val texto = mime.startsWith("text/") || mime == "image/svg+xml" || mime == "application/json"
            return WebResourceResponse(mime, if (texto) "utf-8" else null, assets.open("web/$nombre"))
        } catch (_: Exception) {}
        return WebResourceResponse("text/plain", "utf-8", 404, "No encontrado", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }

    private inner class Cliente(val p: Pestana) : WebViewClient() {
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
            if (r.url.host == HOST) servir(r.url.path ?: "")
            else WebResourceResponse("text/plain", "utf-8", 404, "Sin red", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            val u = r.url
            if (u.host == HOST) {
                // menú de la web: ir a la otra página = enseñar su WebView (ya cargada)
                val otra = pestanas.firstOrNull { it !== p && (u.path == it.ruta || u.path == it.ruta + "/") }
                if (otra != null) { elegir(otra); return true }
                return false
            }
            // enlaces de fuera (p. ej. en una nota): al navegador
            try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
            return true
        }

        override fun onPageFinished(v: WebView, url: String) {
            p.lista = true
            if (p.id == "cal") diaPendiente?.let { diaPendiente = null; irADia(it) }
            p.jsPendiente?.let { p.jsPendiente = null; v.evaluateJavascript(it, null) }
        }
    }

    private fun guardarIcs(l: Ics.Lectura, pasadas: Boolean) = thread(name = "copia") {
        val msj = try {
            Ics.guardar(l, pasadas).also {
                Programador.ahora(this)
                runOnUiThread { for (p in pestanas) if (p.cargada) p.web.reload() }
            }
        } catch (_: Exception) { getString(R.string.err_copia_leer) }
        runOnUiThread { aviso(msj) }
    }

    override fun onRequestPermissionsResult(pedido: Int, permisos: Array<out String>, resultados: IntArray) {
        super.onRequestPermissionsResult(pedido, permisos, resultados)
        if (pedido != PERMISO_CONTACTOS) return
        if (resultados.firstOrNull() == PackageManager.PERMISSION_GRANTED) leerCumples()
        else aviso(getString(R.string.cc_sin_permiso))
    }

    /** Lee los cumpleaños de los contactos y pregunta en la ventana del centro (menu.js) si traerlos. */
    private fun leerCumples() = thread(name = "copia") {
        val l = try { Nucleo.iniciar(this); Contactos.leer(this) } catch (_: Exception) {
            runOnUiThread { aviso(getString(R.string.cc_error)) }; return@thread
        }
        if (l.nuevos.isEmpty()) {
            runOnUiThread { aviso(getString(if (l.yaEstaban > 0) R.string.cc_nada_nuevo else R.string.cc_ninguno)) }
            return@thread
        }
        cumplesPendientes = l
        val nombres = org.json.JSONArray(l.nuevos.take(6).map { it.nombre }).toString()
        runOnUiThread {
            actual.web.evaluateJavascript(
                "window.preguntarCumples ? (window.preguntarCumples(${l.nuevos.size}, ${l.yaEstaban}, $nombres).then(m => Recordatorios.cumplesSeguir(m === true)), 1) : 0"
            ) { r -> if (r != "1") cumplesPendientes?.let { cumplesPendientes = null; guardarCumples(it) } }
        }
    }

    private fun guardarCumples(l: Contactos.Lectura) = thread(name = "copia") {
        val msj = try {
            Contactos.guardar(l).also {
                Programador.ahora(this)
                runOnUiThread { for (p in pestanas) if (p.cargada) p.web.reload() }
            }
        } catch (_: Exception) { getString(R.string.cc_error) }
        runOnUiThread { aviso(msj) }
    }

    /** 6-dic (D): aviso ABAJO de la página, igual en todas las Nata; si la página no está lista (o no lo tiene), el de Android */
    private fun aviso(t: String) = runOnUiThread {
        if (actual.lista) actual.web.evaluateJavascript("(function(){ if (window.avisar) { avisar(" + org.json.JSONObject.quote(t) + "); return true } return false })()") { r -> if (r != "true") android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show() }
        else android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show()
    }

    // Imágenes en las notas. Sin esto el WebView no abre nada al pulsar un <input type=file>.
    // Abre la galería (o Archivos) y devuelve las imágenes elegidas a la página, que las reduce y las mete en la nota.
    private var eleccion: ValueCallback<Array<Uri>>? = null
    private inner class Elector : WebChromeClient() {
        override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            eleccion?.onReceiveValue(null)
            eleccion = cb
            val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
            return try { startActivityForResult(i, PEDIR_IMAGEN); true }
            catch (_: Exception) { eleccion = null; cb.onReceiveValue(null); false }
        }
    }
    private fun imagenesElegidas(resultado: Int, datos: Intent?) {
        val cb = eleccion ?: return
        eleccion = null
        val lista = mutableListOf<Uri>()
        if (resultado == RESULT_OK && datos != null) {
            val clip = datos.clipData
            if (clip != null) for (k in 0 until clip.itemCount) clip.getItemAt(k).uri?.let { lista.add(it) }
            else datos.data?.let { lista.add(it) }
        }
        cb.onReceiveValue(if (lista.isEmpty()) null else lista.toTypedArray())
    }

    @Deprecated("Activity sin AndroidX: es la forma de recibir el archivo elegido")
    override fun onActivityResult(pedido: Int, resultado: Int, datos: Intent?) {
        super.onActivityResult(pedido, resultado, datos)
        if (pedido == PEDIR_IMAGEN) { imagenesElegidas(resultado, datos); return }
        val uri = datos?.data
        if (resultado != RESULT_OK || uri == null) return
        if (pedido == PEDIR_CARPETA) {
            thread(name = "copia") {
                val msj = try { CopiaAuto.elegirCarpeta(this, uri) } catch (_: Exception) { getString(R.string.err_carpeta) }
                runOnUiThread {
                    aviso(msj)
                    // Ajustes abierto: que repinte la carpeta y la fecha de la última copia
                    for (p in pestanas) if (p.lista) p.web.evaluateJavascript("window.dispatchEvent(new Event('copiacarpeta'))", null)
                }
            }
            return
        }
        thread(name = "copia") {
            val msj = try {
                when (pedido) {
                    PEDIR_EXPORTAR -> {
                        val texto = Copia.exportar()
                        contentResolver.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) }
                        getString(R.string.copia_guardada)
                    }
                    PEDIR_EXPORTAR_ICS -> {
                        val texto = Ics.exportar()
                        contentResolver.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) }
                        getString(R.string.ics_guardado)
                    }
                    PEDIR_IMPORTAR -> {
                        val texto = contentResolver.openInputStream(uri)!!.use { s ->
                            // leer a trozos (readNBytes solo existe desde Android 13), como mucho MAX_COPIA
                            val b = java.io.ByteArrayOutputStream()
                            val trozo = ByteArray(64 * 1024)
                            while (true) {
                                val n = s.read(trozo)
                                if (n < 0) break
                                b.write(trozo, 0, n)
                                if (b.size() > MAX_COPIA) throw IllegalStateException("grande")
                            }
                            String(b.toByteArray())
                        }
                        if (Ics.es(texto)) {
                            val l = Ics.leer(texto) ?: return@thread
                            if (l.nuevos.isEmpty()) getString(R.string.ics_nada)
                            else if (l.pasadas == 0) { guardarIcs(l, false); return@thread }
                            else {
                                // hay cosas ya pasadas: que elija en la ventana del centro (menu.js); si la página
                                // no la tiene, solo las de hoy en adelante
                                icsPendiente = l
                                runOnUiThread {
                                    actual.web.evaluateJavascript(
                                        "window.preguntarPasadas ? (window.preguntarPasadas(${l.pasadas}).then(m => Recordatorios.icsSeguir(m || '')), 1) : 0"
                                    ) { r -> if (r != "1") icsPendiente?.let { icsPendiente = null; guardarIcs(it, false) } }
                                }
                                return@thread
                            }
                        } else Copia.importar(texto).also {
                            Programador.ahora(this)
                            runOnUiThread { for (p in pestanas) if (p.cargada) p.web.reload() }
                        }
                    }
                    else -> return@thread
                }
            } catch (_: Exception) {
                getString(when (pedido) { PEDIR_EXPORTAR -> R.string.err_copia_guardar; PEDIR_EXPORTAR_ICS -> R.string.err_ics_guardar; else -> R.string.err_copia_leer })
            }
            runOnUiThread { aviso(msj) }
        }
    }

    private fun pedirPermisoAvisos() {
        // el permiso de avisos solo hay que pedirlo desde Android 13; antes viene dado
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        Avisos.crearCanales(this)
    }
}
