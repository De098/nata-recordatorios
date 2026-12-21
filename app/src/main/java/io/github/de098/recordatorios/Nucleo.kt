package io.github.de098.recordatorios

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/** Aviso «al empezar el día» dentro de la lista de avisos (en los archivos se guarda como "dia"). */
const val DIA = -100

/** Algo apuntado: una tarea (avisa hasta «Hecho») o una cita (avisa antes). Los cumpleaños son citas anuales. */
data class Item(
    val id: String,
    val texto: String,
    val tipo: String,            // "tarea" | "cita"
    val inicio: LocalDateTime,   // en los cumpleaños, con el año 2000 (cuenta todos los años)
    val repetir: String,         // no | diario | semanal | mensual | anual | ciclo
    val ciclo: Pair<Int, Int>?,  // días sí, días no
    val color: String,
    val cada: Int,               // tareas: minutos entre avisos hasta «Hecho»
    val imp: Boolean,            // texto TODO EN MAYÚSCULAS = importante
    val notas: String,
    val avisos: List<Int>,       // minutos antes, o DIA
    val cumple: Boolean,
    val nacido: Int?,
    val antes: Int,
    val hasta: String? = null,          // último día (AAAA-MM-DD) en que aún toca: «borrar esta y las siguientes»
    val salvo: Set<String> = emptySet(),  // días sueltos quitados de la serie («borrar solo esta»)
    val alarma: Boolean = false,         // 11-nov: el aviso suena como despertador y sale a pantalla completa
    val cuenta: Boolean = false,         // 11-nov: cuenta atrás («faltan N días»)
    val conHora: Boolean = false,        // cuenta atrás con hora (si no, es de un día entero)
    val creado: String? = null,          // 1-dic: cuándo se apuntó (AAAA-MM-DDTHH:MM), para la barra del widget Cuenta atrás
    val semana: Int = 0,                 // 1-dic, repetir «mes_semana»: 1-4 = primer…cuarto, -1 = último
    val dsem: Int = 0,                   //   y el día de la semana (1 = lunes … 7 = domingo)
    val sonido: String = "",             // 1-dic: sonido propio del aviso (uri de Android); vacío = el del canal
    val veces: Int = 0,                  // 7-dic: «Termina tras N veces» (0 = nunca); el fin de verdad está en «hasta»
    val archivado: Boolean = false,      // 7-dic: archivado = fuera del calendario y sin avisos, se puede sacar
) {
    /** Cumpleaños y cuentas atrás sin hora: sin hora. */
    val todoElDia get() = cumple || (cuenta && !conHora)
}

/**
 * Datos y reglas de fechas. Cada cosa es un archivo .json en items/ y cada «hecho» un archivo vacío en hechos/
 * (dentro de la carpeta privada de la app).
 */
object Nucleo {
    const val CADA_HORAS = 6
    /** Opciones «Recordar cada» (minutos → texto en el idioma del móvil). */
    val CADA get() = listOf(15 to s(R.string.cada_15), 30 to s(R.string.cada_30), 60 to s(R.string.cada_60), 120 to s(R.string.cada_120),
        180 to s(R.string.cada_180), 360 to s(R.string.cada_360), 720 to s(R.string.cada_720), 1440 to s(R.string.cada_1440))
    val GRACIA_CITA: Duration = Duration.ofHours(2)   // aviso «a la hora»: aún vale un rato después
    val REPETIR get() = listOf("no" to s(R.string.rep_no), "diario" to s(R.string.rep_diario), "semanal" to s(R.string.rep_semanal),
        "mensual" to s(R.string.rep_mensual), "mes_semana" to s(R.string.rep_mes_semana), "mes_ultimo" to s(R.string.rep_mes_ultimo), "ciclo" to s(R.string.rep_ciclo), "anual" to s(R.string.rep_anual))
    /** 1-dic (D): «el primer sábado / el último viernes de cada mes» y «el último día de cada mes». */
    val REGLAS_MES = setOf("mes_semana", "mes_ultimo")
    val HORA_CUMPLE: LocalTime = LocalTime.of(9, 0)
    val AVISOS_CUMPLE = listOf(1440, DIA)
    val AVISOS get() = listOf(0 to s(R.string.av_0), 30 to s(R.string.av_30), 60 to s(R.string.av_60), 120 to s(R.string.av_120),
        180 to s(R.string.av_180), 360 to s(R.string.av_360), DIA to s(R.string.av_dia),
        1440 to s(R.string.av_1440), 2880 to s(R.string.av_2880), 10080 to s(R.string.av_10080))
    /** Colores con su código (sin texto: se puede leer sin Context). */
    val COLORES_HEX = listOf("" to null, "rojo" to "#e01b24", "naranja" to "#ff7800", "amarillo" to "#f6d32d", "verde" to "#2ec27e",
        "azul" to "#3584e4", "morado" to "#9141ac", "marron" to "#986a44", "negro" to "#000000")
    val COLOR_ITEM get() = listOf(Triple("", s(R.string.c_app), null), Triple("rojo", "🔴 " + s(R.string.c_rojo), "#e01b24"),
        Triple("naranja", "🟠 " + s(R.string.c_naranja), "#ff7800"), Triple("amarillo", "🟡 " + s(R.string.c_amarillo), "#f6d32d"),
        Triple("verde", "🟢 " + s(R.string.c_verde), "#2ec27e"), Triple("azul", "🔵 " + s(R.string.c_azul), "#3584e4"),
        Triple("morado", "🟣 " + s(R.string.c_morado), "#9141ac"), Triple("marron", "🟤 " + s(R.string.c_marron), "#986a44"),
        Triple("negro", "⚫ " + s(R.string.c_negro), "#000000"))
    /** 11-nov: estas horas se cambian en Ajustes (ajustes_nat.json); por defecto 7:00, 6:00 las importantes y resumen a las 8:00. */
    val horaDia: LocalTime get() = horaAj("horaDia", LocalTime.of(7, 0))
    val horaDiaImportante: LocalTime get() = horaDia.let { if (it.hour >= 1) it.minusHours(1) else LocalTime.MIN }
    /** null = resumen diario desactivado */
    val horaResumen: LocalTime? get() = if (ajustesNat().optString("resumen", "si") == "no") null else horaAj("horaResumen", LocalTime.of(8, 0))
    // de lunes a domingo / de enero a diciembre, en el idioma del móvil (res/values*/strings.xml)
    val DIAS get() = ctx.resources.getStringArray(R.array.dias_l).toList()
    val DIAS_REP get() = ctx.resources.getStringArray(R.array.dias_rep).toList()   // los de «Todos los lunes…» / «Every Monday…»
    val DIAS_C get() = ctx.resources.getStringArray(R.array.dias_c).toList()
    val MESES_C get() = ctx.resources.getStringArray(R.array.meses_c).toList()
    val MESES get() = ctx.resources.getStringArray(R.array.meses_l).toList()
    private val ORDINAL get() = ctx.resources.getStringArray(R.array.ordinal)   // st, nd, rd, th (en castellano, vacíos)
    private fun ordinal(n: Int): String = ORDINAL[when { n % 100 in 11..13 -> 3; n % 10 == 1 -> 0; n % 10 == 2 -> 1; n % 10 == 3 -> 2; else -> 3 }]

    private val CLAVE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm")
    val ISO_MIN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    lateinit var base: File
    private lateinit var ctx: Context

    /** Texto de res/values (en el idioma del móvil) con sus huecos; sirve en los object que no tienen Context. */
    fun s(id: Int, vararg a: Any): String = ctx.getString(id, *a)

    /** Texto con plural (una cosa / varias): la cantidad elige la forma y se pasa también como primer hueco salvo que se den otros. */
    fun n(id: Int, cantidad: Int, vararg a: Any): String =
        ctx.resources.getQuantityString(id, cantidad, *(if (a.isEmpty()) arrayOf<Any>(cantidad) else a))
    private val items get() = File(base, "items")
    private val hechos get() = File(base, "hechos")

    fun iniciar(c: Context) {
        ctx = c.applicationContext
        if (!::base.isInitialized) base = c.applicationContext.filesDir
    }

    // ---------------------------------------------------------------- ajustes que usa el móvil (horas de los avisos)

    private val ajFile get() = File(base, "ajustes_nat.json")
    @Volatile private var ajCache: Pair<Long, JSONObject>? = null

    fun ajustesNat(): JSONObject {
        val f = ajFile; val m = f.lastModified()
        ajCache?.let { if (m != 0L && it.first == m) return it.second }
        val j = try { JSONObject(f.readText()) } catch (_: Exception) { JSONObject() }
        ajCache = m to j
        return j
    }

    @Synchronized
    fun ajusteNatPoner(k: String, v: String) {
        val j = JSONObject(ajustesNat().toString()); j.put(k, v)
        escribir(ajFile, j.toString()); ajCache = null
    }

    private fun horaAj(k: String, def: LocalTime): LocalTime =
        try { LocalTime.parse(ajustesNat().optString(k, "")) } catch (_: Exception) { def }

    // ---------------------------------------------------------------- avisos pospuestos (botones «10 min», «1 hora», «Mañana»)

    class Pospuesto(val id: String, val hasta: LocalDateTime, val titulo: String, val texto: String, val tipo: String,
                    val dia: String, val alarma: Boolean, val sonido: String = "")   // 2-dic: con su sonido propio

    private val pospFile get() = File(base, "pospuestos.json")

    fun pospuestos(): Map<String, Pospuesto> {
        val m = mutableMapOf<String, Pospuesto>()
        try {
            val a = JSONArray(pospFile.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                m[o.getString("id")] = Pospuesto(o.getString("id"), LocalDateTime.parse(o.getString("hasta")), o.optString("titulo"),
                    o.optString("texto"), o.optString("tipo", "otro"), o.optString("dia"), o.optBoolean("alarma"), o.optString("sonido"))
            }
        } catch (_: Exception) {}
        return m
    }

    /** Deja el aviso `id` para `hasta`. Se olvidan los pospuestos de hace más de un día. */
    @Synchronized
    fun posponer(p: Pospuesto) {
        val cuando = LocalDateTime.now().minusDays(1)
        val a = JSONArray()
        for ((k, v) in pospuestos() + (p.id to p)) {
            if (v.hasta < cuando) continue
            a.put(JSONObject().put("id", k).put("hasta", v.hasta.format(ISO_MIN)).put("titulo", v.titulo).put("texto", v.texto)
                .put("tipo", v.tipo).put("dia", v.dia).put("alarma", v.alarma).put("sonido", v.sonido))
        }
        escribir(pospFile, a.toString())
    }

    /** True si esa tarea («id__AAAAMMDDTHHMM») ya está marcada hecha. */
    fun claveHecha(clave: String) = File(hechos, clave).exists()
    fun existe(id: String) = File(items, "$id.json").exists()

    // ---------------------------------------------------------------- datos

    /** True si el texto está todo en mayúsculas y tiene al menos 3 letras («DNI», «DENTISTA 10:00»). */
    fun importante(texto: String): Boolean {
        val letras = texto.filter { it.isLetter() }
        return letras.length >= 3 && letras.all { it.isUpperCase() }
    }

    /** Texto de un campo JSON (null y ausente = ""). */
    fun txt(j: JSONObject, k: String): String = if (j.isNull(k)) "" else j.opt(k).toString()

    /** "AAAA-MM-DD" si x es una fecha válida; si no, null. */
    private fun diaIso(x: Any?): String? =
        try { if (x == null || x == JSONObject.NULL) null else LocalDate.parse(x.toString().take(10)).toString() } catch (_: Exception) { null }

    /**
     * Todo lo apuntado. 7-dic (D): lo ARCHIVADO no sale (ni en el calendario, ni en avisos, ni en widgets, ni al buscar);
     * con `archivados = true` salen solo los archivados, y con `todos = true` todo.
     */
    fun leerItems(archivados: Boolean = false, todos: Boolean = false): List<Item> =
        leerTodos().filter { todos || it.archivado == archivados }

    private fun leerTodos(): List<Item> {
        val lista = mutableListOf<Item>()
        val nombres = items.list() ?: return lista
        val validos = AVISOS.map { it.first }
        for (n in nombres) {
            if (!n.endsWith(".json") || n.startsWith(".")) continue
            try {
                val j = JSONObject(File(items, n).readText())
                var inicio = LocalDateTime.parse(j.getString("inicio"))
                var tipo = j.optString("tipo", "tarea")
                var repetir = j.optString("repetir", "no")
                val antes = j.optInt("antes", 1440)
                val color = txt(j, "color").takeIf { c -> COLORES_HEX.any { it.first == c } } ?: ""
                val cada = maxOf(5, j.optInt("cada", CADA_HORAS * 60))
                val texto = txt(j, "texto")
                val av = j.optJSONArray("avisos")
                var avisos = if (av != null) (0 until av.length()).mapNotNull { leerAviso(av.get(it)) }
                             else if (antes >= 0) listOf(antes) else emptyList()
                avisos = avisos.filter { it in validos || it >= 0 }
                val cumple = j.optBoolean("cumple")
                val cuenta = !cumple && j.optBoolean("cuenta")
                if (cuenta) { tipo = "cita"; repetir = "no" }
                var nacido: Int? = null
                if (cumple) {
                    tipo = "cita"; repetir = "anual"
                    inicio = inicio.withYear(2000)   // bisiesto: el 29 de febrero también vale
                    nacido = j.optInt("nacido", 0).takeIf { it != 0 }
                }
                var ciclo: Pair<Int, Int>? = null
                if (repetir == "ciclo") {
                    val c = j.getJSONArray("ciclo")
                    val si = c.getInt(0); val no = c.getInt(1)
                    if (si < 1 || no < 0) continue
                    ciclo = si to no
                }
                val hasta = diaIso(j.opt("hasta"))
                val salvo = j.optJSONArray("salvo")?.let { a -> (0 until a.length()).mapNotNull { k -> diaIso(a.opt(k)) }.toSet() } ?: emptySet()
                lista += Item(j.getString("id"), texto, tipo, inicio, repetir, ciclo, color, cada, importante(texto),
                    txt(j, "notas").trim(), avisos, cumple, nacido, antes, hasta, salvo, j.optBoolean("alarma"), cuenta, cuenta && j.optBoolean("conhora"), txt(j, "creado").ifEmpty { null }).conExtras(j)
            } catch (_: Exception) {
                // archivo roto: se ignora
            }
        }
        return lista
    }

    /** 1-dic: semana/dsem (si faltan, del día de inicio) y sonido. */
    private fun Item.conExtras(j: JSONObject): Item {
        var sem = 0; var ds = 0
        if (repetir in REGLAS_MES) {
            ds = j.optInt("dsem", 0).takeIf { it in 1..7 } ?: inicio.dayOfWeek.value
            sem = j.optInt("semana", 0).takeIf { it in listOf(1, 2, 3, 4, -1) }
                ?: if (inicio.dayOfMonth + 7 > inicio.toLocalDate().lengthOfMonth()) -1 else (inicio.dayOfMonth - 1) / 7 + 1
        }
        return copy(semana = sem, dsem = ds, sonido = txt(j, "sonido"),
            veces = if (repetir != "no") j.optInt("veces", 0).coerceIn(0, MAX_VECES) else 0, archivado = txt(j, "archivado").isNotEmpty())
    }

    private fun leerAviso(v: Any?): Int? = when (v) {
        "dia" -> DIA
        is Number -> v.toInt().takeIf { it >= 0 }
        else -> null
    }

    fun avisoJson(a: Int): Any = if (a == DIA) "dia" else a

    /** Escribe de golpe (archivo temporal y renombrar), para no dejar nunca uno a medias. */
    fun escribir(f: File, contenido: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, ".${f.name}.${UUID.randomUUID().toString().take(6)}.tmp")
        tmp.writeText(contenido)
        if (!tmp.renameTo(f)) { f.writeText(contenido); tmp.delete() }
    }

    /** Apunta algo nuevo; con id reescribe uno ya apuntado, conservando «creado» y campos desconocidos. */
    fun guardarItem(texto: String, inicio: LocalDateTime, repetir: String, tipo: String = "tarea", antes0: Int = 1440,
                    ciclo: Pair<Int, Int>? = null, avisos0: List<Int>? = null, cada: Int? = null, color: String = "",
                    id: String? = null, cumple: Boolean = false, nacido: Int? = null, notas0: String? = null,
                    alarma: Boolean = false, cuenta: Boolean = false, conHora: Boolean = false,
                    extra: Map<String, Any?> = emptyMap()): Item {
        val previo = id?.let { try { JSONObject(File(items, "$it.json").readText()) } catch (_: Exception) { null } } ?: JSONObject()
        val ahoraTxt = LocalDateTime.now().format(ISO_MIN)
        val nuevoId = id ?: UUID.randomUUID().toString().replace("-", "").take(12)
        val j = JSONObject()
        j.put("id", nuevoId); j.put("texto", texto.trim()); j.put("tipo", tipo)
        j.put("inicio", inicio.format(ISO_MIN)); j.put("repetir", repetir)
        j.put("creado", txt(previo, "creado").ifEmpty { ahoraTxt })
        if (id != null) {
            j.put("editado", ahoraTxt)
            val conocidos = setOf("id", "texto", "tipo", "inicio", "repetir", "creado", "editado", "ciclo", "color",
                "cada", "avisos", "antes", "cumple", "nacido", "notas", "alarma", "cuenta", "conhora")
            for (k in previo.keys()) if (k !in conocidos) j.put(k, previo.get(k))   // también hasta / salvo
            val h = diaIso(j.opt("hasta"))
            if (h != null && inicio.toLocalDate().toString() > h) j.remove("hasta")   // se movió la serie más allá de su fin
        }
        if (repetir == "ciclo" && ciclo != null) j.put("ciclo", JSONArray(listOf(ciclo.first, ciclo.second)))
        val notas = (notas0 ?: txt(previo, "notas")).trim()
        if (notas.isNotEmpty()) j.put("notas", notas)
        if (cumple) {
            j.put("cumple", true)
            if (nacido != null) j.put("nacido", nacido)
        }
        if (color.isNotEmpty()) j.put("color", color)
        // 1-dic: semana/dsem, sonido; null o "" = quitar. Lo que no venga se conserva (copiado de «previo»).
        for ((k, v) in extra) if (v == null || v == "") j.remove(k) else j.put(k, v)
        if (alarma) j.put("alarma", true)
        if (cuenta && !cumple) { j.put("cuenta", true); if (conHora) j.put("conhora", true) }
        val avisos = avisos0 ?: if (antes0 >= 0) listOf(antes0) else emptyList()
        var antes = antes0
        if (tipo == "tarea") j.put("cada", cada ?: (CADA_HORAS * 60))
        if (tipo == "cita") {
            j.put("avisos", JSONArray(avisos.map { avisoJson(it) }))
            antes = avisos.filter { it >= 0 }.minOrNull() ?: -1
            j.put("antes", antes)
        }
        escribir(File(items, "$nuevoId.json"), j.toString(1))
        val salvoGuardado = j.optJSONArray("salvo")?.let { a -> (0 until a.length()).mapNotNull { k -> diaIso(a.opt(k)) }.toSet() } ?: emptySet()
        return Item(nuevoId, texto.trim(), tipo, inicio, repetir, ciclo, color, cada ?: (CADA_HORAS * 60),
            importante(texto), notas, avisos, cumple, nacido, antes, diaIso(j.opt("hasta")), salvoGuardado, alarma, cuenta && !cumple, cuenta && !cumple && conHora, j.optString("creado").ifEmpty { null }).conExtras(j)
    }

    fun borrarItem(it: Item) {
        File(items, "${it.id}.json").delete()
        hechos.listFiles()?.forEach { f -> if (f.name.startsWith(it.id + "__")) f.delete() }
    }

    // ---------------------------------------------------------------- papelera (29-nov, D)
    // Lo que se borra entero va a papelera/ (el mismo .json con «borrado») y se quita solo a los 30 días.
    // Sus «hechos» se dejan donde estaban: al recuperarlo vuelve con su historial (y su racha).

    const val DIAS_PAPELERA = 30L
    private val papelera get() = File(base, "papelera")

    fun aPapelera(it: Item) {
        val f = File(items, "${it.id}.json")
        try {
            val j = JSONObject(f.readText()).put("borrado", LocalDateTime.now().format(ISO_MIN))
            papelera.mkdirs()
            escribir(File(papelera, "${it.id}.json"), j.toString(1))
            f.delete()
        } catch (_: Exception) {   // disco lleno: moverlo tal cual no ocupa más; nunca se borra del todo
            try { papelera.mkdirs(); f.renameTo(File(papelera, "${it.id}.json")) } catch (_: Exception) {}
        }
        limpiarPapelera()
    }

    private fun borradoEl(j: JSONObject): LocalDateTime =
        try { LocalDateTime.parse(j.getString("borrado")) } catch (_: Exception) { LocalDateTime.now() }

    /** Quita del todo lo que lleva más de 30 días en la papelera. */
    fun limpiarPapelera() {
        val tope = LocalDateTime.now().minusDays(DIAS_PAPELERA)
        for (f in papelera.listFiles() ?: return) {
            if (!f.name.endsWith(".json")) continue
            val j = try { JSONObject(f.readText()) } catch (_: Exception) { null }
            if (j == null || borradoEl(j) < tope) eliminarDePapelera(f.name.removeSuffix(".json"))
        }
    }

    /** Lo que hay en la papelera, lo último borrado arriba: [{id, t, tipo, cumple, quedan (días), rep}]. */
    fun papeleraLista(): JSONArray {
        limpiarPapelera()
        val ahora = LocalDateTime.now()
        val l = mutableListOf<Pair<LocalDateTime, JSONObject>>()
        for (f in papelera.listFiles() ?: emptyArray()) {
            if (!f.name.endsWith(".json")) continue
            val j = try { JSONObject(f.readText()) } catch (_: Exception) { continue }
            val b = borradoEl(j)
            val quedan = maxOf(1L, DIAS_PAPELERA - Duration.between(b, ahora).toDays())
            val cumple = j.optBoolean("cumple")
            l += b to JSONObject().put("id", j.optString("id")).put("t", txt(j, "texto")).put("tipo", if (cumple) "cumple" else j.optString("tipo", "tarea"))
                .put("quedan", quedan).put("rep", j.optString("repetir", "no") != "no")
        }
        return JSONArray(l.sortedByDescending { it.first }.map { it.second })
    }

    /** Vuelve a items/ tal como estaba. Devuelve su texto, o null si ya no está. */
    fun restaurar(id: String): String? {
        if (!Regex("[0-9a-f]{6,32}").matches(id)) return null
        val f = File(papelera, "$id.json")
        val j = try { JSONObject(f.readText()) } catch (_: Exception) { return null }
        j.remove("borrado")
        escribir(File(items, "$id.json"), j.toString(1))
        f.delete()
        return txt(j, "texto")
    }

    fun eliminarDePapelera(id: String) {
        if (!Regex("[0-9a-f]{6,32}").matches(id)) return
        File(papelera, "$id.json").delete()
        if (!existe(id)) hechos.listFiles()?.forEach { f -> if (f.name.startsWith(id + "__")) f.delete() }
    }

    fun vaciarPapelera() { for (f in papelera.listFiles() ?: emptyArray()) eliminarDePapelera(f.name.removeSuffix(".json")) }

    /**
     * Algo que se repite: quita solo la vez del día `dia` (modo "esta") o esa y todas las siguientes ("siguientes").
     * Si "siguientes" empieza en la primera vez, se borra todo. Devuelve false si no queda nada.
     */
    fun quitarVez(it: Item, dia: LocalDate, modo: String): Boolean {
        val f = File(items, "${it.id}.json")
        val j = JSONObject(f.readText())
        if (modo == "siguientes") {
            if (!dia.isAfter(it.inicio.toLocalDate())) { aPapelera(it); return false }   // 29-nov: a la papelera
            val hasta = dia.minusDays(1).toString()
            j.put("hasta", hasta)
            val nuevos = JSONArray()
            j.optJSONArray("salvo")?.let { a -> for (k in 0 until a.length()) if (a.optString(k) <= hasta) nuevos.put(a.optString(k)) }
            j.put("salvo", nuevos)   // las sueltas de después del fin ya sobran
            j.remove("veces")   // 7-dic: el fin ya no es «tras N veces», es este día
        } else {
            val s = sortedSetOf<String>()
            j.optJSONArray("salvo")?.let { a -> for (k in 0 until a.length()) s += a.optString(k) }
            s += dia.toString()
            j.put("salvo", JSONArray(s.toList()))
        }
        j.put("editado", LocalDateTime.now().format(ISO_MIN))
        escribir(f, j.toString(1))
        return true
    }

    // ---------------------------------------------------------------- 7-dic (D): tras N veces y archivar

    const val MAX_VECES = 999

    /** Día (AAAA-MM-DD) de la vez número `n` de la serie, sin contar las quitadas; null si no llega a tantas. */
    fun diaDeLaVez(it: Item, n: Int): String? {
        val sin = it.copy(hasta = null)
        var o = siguiente(sin, it.inicio.minusMinutes(1)); var k = 1
        while (o != null && k < n) { o = siguiente(sin, o); k++ }
        return o?.toLocalDate()?.toString()
    }

    /** Pone «veces» y su fin («hasta») en el archivo; con 0 quita los dos. Devuelve el item ya al día. */
    fun ponerVeces(it: Item, n: Int): Item {
        val f = File(items, "${it.id}.json")
        val j = try { JSONObject(f.readText()) } catch (_: Exception) { return it }
        var hasta: String? = null
        if (n > 0 && it.repetir != "no") {
            hasta = diaDeLaVez(it, n.coerceAtMost(MAX_VECES))
            j.put("veces", n.coerceAtMost(MAX_VECES))
            if (hasta != null) j.put("hasta", hasta) else j.remove("hasta")
        } else {
            j.remove("veces"); j.remove("hasta")
        }
        escribir(f, j.toString(1))
        return it.copy(veces = j.optInt("veces", 0), hasta = hasta)
    }

    /** Archiva (o saca del archivo) algo apuntado: lo demás del archivo no se toca. */
    fun archivar(id: String, si: Boolean): Boolean {
        val f = File(items, "$id.json")
        val j = try { JSONObject(f.readText()) } catch (_: Exception) { return false }
        val ahora = LocalDateTime.now().format(ISO_MIN)
        if (si) j.put("archivado", ahora) else j.remove("archivado")
        j.put("editado", ahora)
        escribir(f, j.toString(1))
        return true
    }

    fun clave(it: Item, cuando: LocalDateTime) = "${it.id}__${cuando.format(CLAVE)}"
    fun estaHecho(it: Item, cuando: LocalDateTime) = File(hechos, clave(it, cuando)).exists()
    fun marcarHecho(it: Item, cuando: LocalDateTime) = escribir(File(hechos, clave(it, cuando)), "")
    fun desmarcarHecho(it: Item, cuando: LocalDateTime) { File(hechos, clave(it, cuando)).delete() }

    // ---------------------------------------------------------------- fechas

    private fun dias(a: LocalDateTime, b: LocalDateTime) = Duration.between(a, b).toDays()

    /** La última vez que tocaba (<= ahora) sin contar las quitadas (salvo) ni las de después del fin (hasta). */
    fun ultima(it: Item, ahora0: LocalDateTime): LocalDateTime? {
        var ahora = ahora0
        it.hasta?.let { h -> val tope = LocalDate.parse(h).atTime(23, 59, 59); if (tope < ahora) ahora = tope }
        var u = ultima0(it, ahora)
        var n = 0
        while (u != null && u.toLocalDate().toString() in it.salvo && n < 400) { u = ultima0(it, u.minusMinutes(1)); n++ }
        return u
    }

    /** La próxima vez que toca (> ahora) sin contar las quitadas (salvo); null si ya pasó el fin (hasta). */
    fun siguiente(it: Item, ahora: LocalDateTime): LocalDateTime? {
        var o = siguiente0(it, ahora)
        for (n in 0 until 400) {
            val x = o ?: return null
            val d = x.toLocalDate().toString()
            if (it.hasta != null && d > it.hasta) return null
            if (d !in it.salvo) return x
            o = siguiente0(it, x)
        }
        return null
    }

    /** La última vez que tocaba (<= ahora), o null si aún no ha tocado nunca (sin mirar hasta / salvo). */
    /** 1-dic: la vez del mes `ym` en las repeticiones mes_semana / mes_ultimo, a la hora de inicio. */
    private fun diaRegla(it: Item, ym: YearMonth): LocalDateTime {
        val d = when {
            it.repetir == "mes_ultimo" -> ym.atEndOfMonth()
            it.semana > 0 -> ym.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(it.semana, DayOfWeek.of(it.dsem)))
            else -> ym.atDay(1).with(TemporalAdjusters.lastInMonth(DayOfWeek.of(it.dsem)))
        }
        return d.atTime(it.inicio.toLocalTime())
    }

    private fun ultima0(it: Item, ahora: LocalDateTime): LocalDateTime? {
        val ini = it.inicio
        if (ini > ahora) return null
        if (it.repetir in REGLAS_MES) {
            val ym = YearMonth.from(ahora)
            var o = diaRegla(it, ym)
            if (o > ahora) o = diaRegla(it, ym.minusMonths(1))
            return if (o >= ini) o else null
        }
        return when (it.repetir) {
            "diario" -> ini.plusDays(dias(ini, ahora))
            "semanal" -> ini.plusWeeks(dias(ini, ahora) / 7)
            "mensual" -> {
                var k = (ahora.year - ini.year) * 12L + ahora.monthValue - ini.monthValue
                while (k > 0 && ini.plusMonths(k) > ahora) k--
                ini.plusMonths(k)
            }
            "anual" -> {
                var k = (ahora.year - ini.year).toLong()
                while (k > 0 && ini.plusMonths(12 * k) > ahora) k--
                ini.plusMonths(12 * k)
            }
            "ciclo" -> {
                val (si, no) = it.ciclo!!
                var d = dias(ini, ahora)
                if (d % (si + no) >= si) d = d - d % (si + no) + si - 1   // hoy es día «no»: el último día «sí»
                ini.plusDays(d)
            }
            else -> ini
        }
    }

    /** La próxima vez que toca (> ahora), o null si era de una vez y ya pasó (sin mirar hasta / salvo). */
    private fun siguiente0(it: Item, ahora: LocalDateTime): LocalDateTime? {
        val ini = it.inicio
        if (it.repetir in REGLAS_MES) {   // la primera vez no tiene por qué ser el día de inicio
            val b = maxOf(ahora, ini.minusMinutes(1))
            var ym = YearMonth.from(b)
            for (k in 0 until 3) { val o = diaRegla(it, ym); if (o > b) return o; ym = ym.plusMonths(1) }
            return null
        }
        if (ini > ahora) return ini
        val u = ultima0(it, ahora)!!
        return when (it.repetir) {
            "diario" -> u.plusDays(1)
            "semanal" -> u.plusWeeks(1)
            "mensual" -> ini.plusMonths((u.year - ini.year) * 12L + u.monthValue - ini.monthValue + 1)
            "anual" -> ini.plusMonths(12L * (u.year - ini.year + 1))
            "ciclo" -> {
                val (si, no) = it.ciclo!!
                var d = dias(ini, u) + 1
                if (d % (si + no) >= si) d = d - d % (si + no) + si + no   // cae en día «no»: al siguiente ciclo
                ini.plusDays(d)
            }
            else -> null
        }
    }

    /** Todas las veces que toca entre desde (incluido) y hasta (excluido). */
    fun ocurrencias(it: Item, desde: LocalDateTime, hasta: LocalDateTime): List<LocalDateTime> {
        var o: LocalDateTime? = ultima(it, desde)
        if (o == null) o = siguiente(it, it.inicio.minusMinutes(1))   // aún no ha tocado nunca: la primera vez que valga
        val salida = mutableListOf<LocalDateTime>()
        while (o != null && o < hasta && salida.size < 400) {
            if (o >= desde) salida += o
            o = siguiente(it, o)
        }
        return salida
    }

    /**
     * 29-nov (D): racha de una tarea DIARIA (medicinas…): días seguidos hechos hasta hoy. Si la de hoy aún no está
     * hecha cuenta desde ayer; si ayer se quedó sin hacer, 0. Los días quitados («borrar solo esta») no la cortan.
     * Solo las diarias: las de cada N días u otras repeticiones no llevan racha.
     */
    fun racha(it: Item, ahora: LocalDateTime): Int {
        if (it.tipo != "tarea" || it.repetir != "diario") return 0
        var o = ultima(it, ahora) ?: return 0
        if (!estaHecho(it, o)) {
            if (o.toLocalDate() != ahora.toLocalDate()) return 0
            o = ultima(it, o.minusMinutes(1)) ?: return 0
        }
        var n = 0
        var x: LocalDateTime? = o
        while (x != null && n < 999 && estaHecho(it, x)) { n++; x = ultima(it, x.minusMinutes(1)) }
        return n
    }

    /** Tareas: la vez que está sin hacer, o null. */
    fun pendiente(it: Item, ahora: LocalDateTime): LocalDateTime? {
        if (it.tipo != "tarea") return null
        val u = ultima(it, ahora) ?: return null
        return if (estaHecho(it, u)) null else u
    }

    /** Avisos previos: los de la cita y, si es importante, además «el día» y (solo las citas) 1 día antes. */
    fun avisosDe(it: Item): List<Int> {
        val avs = if (it.tipo == "cita") it.avisos.toMutableList() else mutableListOf()
        // 11-nov (D): las tareas no avisan el día antes, ni siquiera las importantes (solo «el día»)
        if (it.imp) for (extra in if (it.tipo == "cita") listOf(1440, DIA) else listOf(DIA)) if (extra !in avs) avs += extra
        return avs
    }

    /** [(aviso, desde, hasta)]: cada aviso puede salir entre desde y hasta. */
    fun ventanasAviso(it: Item, o: LocalDateTime): List<Triple<Int, LocalDateTime, LocalDateTime>> =
        avisosDe(it).map { a ->
            if (a == DIA) {
                var desde = o.toLocalDate().atTime(if (it.imp) horaDiaImportante else horaDia)
                if (desde > o) desde = o.toLocalDate().atStartOfDay()
                val hasta = if (it.todoElDia) o.toLocalDate().atTime(23, 59) else o
                Triple(a, desde, hasta)
            } else Triple(a, o.minusMinutes(a.toLong()), o.plus(if (a == 0) GRACIA_CITA else Duration.ZERO))
        }

    // ---------------------------------------------------------------- textos

    /** «hoy a las 19:00» / «today at 19:00»; conAnio añade el año a las fechas lejanas («lun 16 nov 2027 a las…»). */
    fun fechaCorta(d: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now(), conAnio: Boolean = false): String {
        val hora = d.format(HM)
        val hoy = ahora.toLocalDate()
        return when (d.toLocalDate()) {
            hoy -> s(R.string.f_hoy_a, hora)
            hoy.plusDays(1) -> s(R.string.f_manana_a, hora)
            hoy.minusDays(1) -> s(R.string.f_ayer_a, hora)
            else -> if (conAnio) s(R.string.f_dia_anio_a, DIAS_C[d.dayOfWeek.value - 1], d.dayOfMonth, MESES_C[d.monthValue - 1], d.year, hora)
                else s(R.string.f_dia_a, DIAS_C[d.dayOfWeek.value - 1], d.dayOfMonth, MESES_C[d.monthValue - 1], hora)
        }
    }

    /** Como fechaCorta pero sin hora (cumpleaños). */
    fun diaCorto(d: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now()): String =
        when (java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), d.toLocalDate())) {
            0L -> s(R.string.d_hoy)
            1L -> s(R.string.d_manana)
            -1L -> s(R.string.d_ayer)
            else -> s(R.string.d_dia, DIAS_C[d.dayOfWeek.value - 1], d.dayOfMonth, MESES_C[d.monthValue - 1]) +
                (if (d.year != ahora.year) " ${d.year}" else "")
        }

    /** Texto para enseñar: en los cumpleaños «🎂 Cumple de Ana · 30 años». */
    fun titulo(it: Item, o: LocalDateTime? = null): String {
        if (it.cuenta) {
            val n = if (o == null) null else java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), o.toLocalDate())
            return "⏳ ${it.texto}" + when {
                n == null || n < 0 -> ""
                n == 0L -> s(R.string.t_cuenta_hoy)
                n == 1L -> s(R.string.t_cuenta_manana)
                else -> s(R.string.t_cuenta_faltan, (n ?: 0L).toInt())
            }
        }
        if (!it.cumple) return it.texto
        var t = s(R.string.t_cumple, it.texto)
        if (it.nacido != null && o != null && o.year - it.nacido > 0) t += s(R.string.t_cumple_edad, o.year - it.nacido)
        return t
    }

    /** (título, texto) del aviso de cumpleaños, con fiesta. */
    fun avisoCumple(it: Item, o: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now()): Pair<String, String> {
        val n = java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), o.toLocalDate())
        val nombre = it.texto
        val anos = it.nacido?.let { o.year - it }?.takeIf { it > 0 }
        return when {
            n <= 0 -> s(R.string.ac_hoy_t, nombre) to
                (if (anos != null) s(R.string.ac_hoy_x_edad, anos) else s(R.string.ac_hoy_x))
            n == 1L -> s(R.string.ac_manana_t, nombre) to
                (if (anos != null) s(R.string.ac_manana_x_edad, anos) else s(R.string.ac_manana_x))
            else -> s(R.string.ac_dia_t, nombre, diaCorto(o, ahora)) to
                (if (anos != null) s(R.string.ac_dia_x_edad, n.toInt(), anos) else s(R.string.ac_dia_x, n.toInt()))
        }
    }

    /** (título, texto) del aviso de una cuenta atrás. */
    fun avisoCuenta(it: Item, o: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now()): Pair<String, String> {
        val n = java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), o.toLocalDate())
        return when {
            n <= 0 -> s(R.string.acu_hoy_t, it.texto) to s(R.string.acu_hoy_x)
            n == 1L -> s(R.string.acu_manana_t, it.texto) to s(R.string.acu_manana_x)
            else -> "⏳ ${it.texto}" to s(R.string.acu_dia_x, n.toInt(), diaCorto(o, ahora))
        }
    }

    /** Añade «📝 notas» al texto si las hay (largo = recortar). */
    fun conNotas(texto: String, it: Item, sep: String = "\n", largo: Int? = null): String {
        if (it.notas.isEmpty()) return texto
        var n = it.notas.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (largo != null && n.length > largo) n = n.take(largo - 1).trimEnd() + "…"
        return "$texto$sep📝 $n"
    }

    /** Para buscar: minúsculas y sin tildes. */
    fun normal(t: String): String =
        Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    fun coincide(it: Item, busca: String): Boolean {
        val b = normal(busca).trim()
        return b.isEmpty() || b in normal(listOf(it.texto, it.notas, titulo(it)).joinToString(" "))
    }

    fun cuandoTxt(it: Item, d: LocalDateTime, ahora: LocalDateTime = LocalDateTime.now()) =
        if (it.todoElDia) diaCorto(d, ahora) else fechaCorta(d, ahora)

    fun describirRepeticion(it: Item): String {
        val t = describirRepeticion0(it)
        val h = it.hasta
        if (h == null || it.repetir == "no") return t
        val d = LocalDate.parse(h)
        return t + s(R.string.r_hasta, d.dayOfMonth, MESES[d.monthValue - 1])
    }

    private fun describirRepeticion0(it: Item): String {
        val ini = it.inicio
        val hora = ini.format(HM)
        return when (it.repetir) {
            "anual" -> if (it.cumple) s(R.string.r_anual_cumple, ini.dayOfMonth, MESES[ini.monthValue - 1])
                else s(R.string.r_anual, ini.dayOfMonth, MESES[ini.monthValue - 1], hora)
            "diario" -> s(R.string.r_diario, hora)
            "semanal" -> s(R.string.r_semanal, DIAS_REP[ini.dayOfWeek.value - 1], hora)
            "mensual" -> s(R.string.r_mensual, ini.dayOfMonth, hora, ordinal(ini.dayOfMonth))
            "mes_ultimo" -> s(R.string.r_mes_ultimo, hora)
            "mes_semana" -> {   // 1-dic: el ordinal lleva su artículo y va en masculino o femenino según el día (italiano, portugués)
                val ord = ctx.resources.getStringArray(R.array.mes_ord)
                val fem = ctx.resources.getIntArray(R.array.dias_fem).getOrElse(it.dsem - 1) { 0 } == 1
                val k = listOf(1, 2, 3, 4, -1).indexOf(it.semana).coerceAtLeast(0) + if (fem) 5 else 0
                s(R.string.r_mes_semana, ord[k], DIAS[it.dsem - 1], hora).replaceFirstChar { c -> c.uppercase() }
            }
            "ciclo" -> {
                val (si, no) = it.ciclo!!
                val t = if (si == 1 && no == 1) s(R.string.r_ciclo_1_1) else n(R.plurals.r_ciclo, si, si, no)
                s(R.string.r_ciclo_resto, t, hora, ini.dayOfMonth, MESES_C[ini.monthValue - 1])
            }
            else -> s(R.string.rep_no)
        }
    }

    /** Resumen de buenos días: lo de hoy y las tareas atrasadas, o null si no hay nada. */
    fun resumenDia(ahora: LocalDateTime): String? {
        val d0 = ahora.toLocalDate().atStartOfDay()
        val d1 = d0.plusDays(1)
        val cumples = mutableListOf<String>()
        val cosas = mutableListOf<Pair<LocalDateTime, String>>()
        var atrasadas = 0
        for (it in leerItems()) {
            val p = pendiente(it, ahora)
            if (p != null && p < d0) atrasadas++
            for (o in ocurrencias(it, d0, d1)) {
                val marca = if (it.imp) "‼ " else ""
                when {
                    it.todoElDia -> cumples += conNotas(marca + titulo(it, o), it, " · ", 60)
                    it.tipo == "tarea" && estaHecho(it, o) -> {}
                    else -> cosas += o to conNotas("$marca${if (it.tipo == "cita") "📅" else "⏰"} ${o.format(HM)} ${it.texto}", it, " · ", 60)
                }
            }
        }
        if (cumples.isEmpty() && cosas.isEmpty() && atrasadas == 0) return null
        val lineas = mutableListOf(s(R.string.res_hoy, DIAS[ahora.dayOfWeek.value - 1], ahora.dayOfMonth))
        lineas += cumples
        lineas += cosas.sortedWith(compareBy({ it.first }, { it.second })).map { it.second }
        if (atrasadas > 0) {
            lineas += n(R.plurals.res_atrasadas, atrasadas)
        }
        return lineas.joinToString("\n")
    }

    fun hoy(): LocalDate = LocalDate.now()
}
