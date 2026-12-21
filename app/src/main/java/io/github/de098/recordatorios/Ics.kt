package io.github.de098.recordatorios

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Calendarios en formato iCalendar (.ics, RFC 5545): el que abren Google Calendar, Outlook, Thunderbird, etc.
 *
 * Exportar: cada cosa apuntada pasa a un VEVENT (con su repetición, días quitados y avisos). Lo propio de la app
 * (tarea, cumpleaños, cuenta atrás, color…) va en propiedades X-NATA-…, que los otros calendarios ignoran y que esta
 * app vuelve a leer: exportar e importar aquí mismo deja todo igual.
 *
 * Importar AÑADE: el id sale del UID del archivo, así que traer dos veces el mismo .ics sustituye en vez de duplicar.
 * Lo que se repite de una forma que la app no tiene (p. ej. «el segundo martes de cada mes») se trae una sola vez.
 */
object Ics {
    private val N = Nucleo
    private const val DOMINIO = "nata-recordatorios"
    private val ID = Regex("[0-9a-f]{6,32}")
    private val F_DIA: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val F_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val DIAS_ICS = mapOf("MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY,
        "TH" to DayOfWeek.THURSDAY, "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY)

    /** ¿Es un .ics? (lo mira «Importar» para saber si es una copia .json o un calendario) */
    fun es(texto: String) = texto.trimStart('\uFEFF', ' ', '\r', '\n', '\t').startsWith("BEGIN:VCALENDAR", ignoreCase = true)

    fun nombreArchivo(): String = "recordatorios-${LocalDate.now()}.ics"

    // ------------------------------------------------------------------------------------------------ exportar

    /** 29-nov (D): nombre del .ics de «Enviar» una sola cosa (su texto, sin signos raros). */
    fun nombreUno(it: Item): String =
        (if (it.cumple) N.titulo(it) else it.texto).replace(Regex("[^\\p{L}\\p{N} _-]+"), " ").trim()
            .replace(Regex("\\s+"), "-").take(40).ifEmpty { "recordatorio" } + ".ics"

    /** 29-nov (D): lo que va escrito en el mensaje al «Enviar»: el título y cuándo toca (la próxima vez). */
    fun resumen(it: Item): String {
        val ahora = LocalDateTime.now()
        val o = N.siguiente(it, if (it.todoElDia) ahora.toLocalDate().atStartOfDay() else ahora) ?: it.inicio
        val rep = if (it.repetir != "no") " (" + N.describirRepeticion(it) + ")" else ""
        return N.titulo(it, o) + "\n" + N.cuandoTxt(it, o, ahora) + rep + (if (it.notas.isNotEmpty()) "\n" + it.notas else "")
    }

    /** Todo lo apuntado (Ajustes → Exportar) o solo lo que se pase (29-nov: «Enviar» una tarea o cita). */
    @Synchronized
    fun exportar(lista: List<Item> = N.leerItems()): String {
        val sb = StringBuilder()
        fun l(t: String) = sb.append(doblar(t)).append("\r\n")
        l("BEGIN:VCALENDAR"); l("VERSION:2.0"); l("PRODID:-//De098//Nata Recordatorios//ES"); l("CALSCALE:GREGORIAN")
        val sello = LocalDateTime.now(ZoneOffset.UTC).format(F_HORA) + "Z"
        val minDia = N.horaDia.toSecondOfDay() / 60
        for (it in lista.sortedBy { it.inicio }) {
            val sinHora = it.todoElDia
            val inicio = if (it.cumple) it.inicio.withYear(it.nacido ?: LocalDate.now().year.let { a ->
                    // 29 de febrero: un año que lo tenga (en los demás saldría el 28, y al traerlo se quedaría así)
                    if (it.inicio.monthValue == 2 && it.inicio.dayOfMonth == 29) (a downTo a - 8).first { x -> java.time.Year.isLeap(x.toLong()) } else a
                })
                else if (it.repetir in N.REGLAS_MES) N.siguiente(it, it.inicio.minusMinutes(1)) ?: it.inicio   // 1-dic: que empiece en una vez de verdad
                else it.inicio
            val partes = if (it.repetir == "ciclo" && it.ciclo != null) it.ciclo.first else 1
            for (k in 0 until partes) {
                val ini = inicio.plusDays(k.toLong())
                l("BEGIN:VEVENT")
                l("UID:${it.id}${if (k > 0) "-$k" else ""}@$DOMINIO")
                l("DTSTAMP:$sello")
                if (sinHora) {
                    l("DTSTART;VALUE=DATE:${ini.format(F_DIA)}")
                    l("DTEND;VALUE=DATE:${ini.plusDays(1).format(F_DIA)}")
                } else l("DTSTART:${ini.format(F_HORA)}")
                l("SUMMARY:${escapar(if (it.cumple) N.titulo(it) else it.texto)}")
                if (it.notas.isNotEmpty()) l("DESCRIPTION:${escapar(it.notas)}")
                val regla = when (it.repetir) {
                    "diario" -> "FREQ=DAILY"; "semanal" -> "FREQ=WEEKLY"; "mensual" -> "FREQ=MONTHLY"; "anual" -> "FREQ=YEARLY"
                    "ciclo" -> it.ciclo?.let { c -> "FREQ=DAILY;INTERVAL=${c.first + c.second}" }
                    // 1-dic: «el último viernes de cada mes» (BYDAY=-1FR) y «el último día de cada mes» (BYMONTHDAY=-1)
                    "mes_semana" -> "FREQ=MONTHLY;BYDAY=${it.semana}${DIAS_ICS.entries.first { d -> d.value.value == it.dsem }.key}"
                    "mes_ultimo" -> "FREQ=MONTHLY;BYMONTHDAY=-1"
                    else -> null
                }
                if (regla != null) {
                    val hasta = it.hasta?.let { h -> LocalDate.parse(h) }
                    l("RRULE:$regla" + (hasta?.let { h -> ";UNTIL=" + if (sinHora) h.format(F_DIA) else h.atTime(23, 59, 59).format(F_HORA) } ?: ""))
                    for (d in it.salvo.sorted()) {
                        val dia = LocalDate.parse(d)
                        l(if (sinHora) "EXDATE;VALUE=DATE:${dia.format(F_DIA)}" else "EXDATE:${dia.atTime(ini.toLocalTime()).format(F_HORA)}")
                    }
                }
                // lo propio de la app (solo en la primera parte; las demás partes de un ciclo se saltan al importar)
                if (k > 0) l("X-NATA-PARTE:$k")
                else {
                    l("X-NATA-TIPO:${it.tipo}")
                    if (it.cumple) l("X-NATA-CUMPLE:${it.nacido ?: 1}")
                    if (it.cuenta) l("X-NATA-CUENTA:${if (it.conHora) "hora" else "dia"}")
                    if (it.repetir == "ciclo" && it.ciclo != null) l("X-NATA-CICLO:${it.ciclo.first},${it.ciclo.second}")
                    if (it.color.isNotEmpty()) l("X-NATA-COLOR:${it.color}")
                    if (it.alarma) l("X-NATA-ALARMA:1")
                    if (it.tipo == "cita") l("X-NATA-AVISOS:${it.avisos.joinToString(",") { a -> if (a == DIA) "dia" else "$a" }.ifEmpty { "no" }}")
                }
                // avisos que entienden los demás calendarios (minutos antes de la hora; sin hora, desde las 0:00 del día)
                val avisos = if (it.tipo == "tarea") listOf(0) else it.avisos
                for (a in avisos.distinct()) {
                    val antes = when {   // minutos antes del momento de referencia (negativo = después)
                        sinHora && a == DIA -> -minDia
                        sinHora -> a - minDia
                        a == DIA -> (ini.toLocalTime().toSecondOfDay() / 60 - minDia).takeIf { m -> m >= 0 } ?: continue
                        else -> a
                    }
                    l("BEGIN:VALARM"); l("ACTION:DISPLAY"); l("DESCRIPTION:${escapar(it.texto)}")
                    l("TRIGGER:${if (antes > 0) "-" else ""}PT${kotlin.math.abs(antes)}M"); l("END:VALARM")
                }
                l("END:VEVENT")
            }
        }
        l("END:VCALENDAR")
        return sb.toString()
    }

    private fun escapar(t: String) = t.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "")

    /** Parte las líneas largas (75 bytes como mucho, sin cortar letras de varios bytes). */
    private fun doblar(t: String): String {
        if (t.toByteArray().size <= 75) return t
        val sb = StringBuilder(); var bytes = 0; var i = 0
        while (i < t.length) {
            val n = Character.charCount(t.codePointAt(i))
            val trozo = t.substring(i, i + n)
            val b = trozo.toByteArray().size
            if (bytes + b > 75) { sb.append("\r\n "); bytes = 1 }
            sb.append(trozo); bytes += b; i += n
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------------------------------------ importar

    private class Prop(val nombre: String, val param: Map<String, String>, val valor: String)
    private class Comp(val tipo: String) {
        val props = mutableListOf<Prop>()
        val hijos = mutableListOf<Comp>()
        fun p(n: String) = props.firstOrNull { it.nombre == n }
        fun todas(n: String) = props.filter { it.nombre == n }
    }

    /** Lo que se va a apuntar (ya interpretado), antes de guardarlo. */
    class Nuevo(val id: String, val texto: String, val tipo: String, val inicio: LocalDateTime, val repetir: String,
                val ciclo: Pair<Int, Int>?, val avisos: List<Int>, val color: String, val cumple: Boolean, val nacido: Int?,
                val notas: String, val alarma: Boolean, val cuenta: Boolean, val conHora: Boolean,
                val hasta: LocalDate?, val salvo: Set<LocalDate>, val semana: Int = 0, val dsem: Int = 0) {
        /** Ya no va a volver a tocar: sin repetición y de antes de hoy, o con la serie terminada antes de hoy. */
        val pasada: Boolean get() {
            val hoy = LocalDate.now()
            return if (repetir == "no") inicio.toLocalDate() < hoy else hasta != null && hasta < hoy
        }
    }

    class Lectura(val nuevos: List<Nuevo>, val raras: Int) {
        val pasadas get() = nuevos.count { it.pasada }
    }

    /** Lee el .ics; null si no es un calendario. */
    fun leer(texto: String): Lectura? {
        if (!es(texto)) return null
        // juntar las líneas partidas (las que empiezan por espacio o tabulador siguen a la anterior)
        val lineas = mutableListOf<String>()
        for (l0 in texto.removePrefix("\uFEFF").split(Regex("\r\n|\n|\r"))) {
            if ((l0.startsWith(" ") || l0.startsWith("\t")) && lineas.isNotEmpty()) lineas[lineas.size - 1] += l0.substring(1)
            else if (l0.isNotBlank()) lineas += l0
        }
        val pila = ArrayDeque<Comp>()
        val eventos = mutableListOf<Comp>()
        for (l in lineas) {
            val p = prop(l) ?: continue
            when (p.nombre) {
                "BEGIN" -> { val c = Comp(p.valor.uppercase()); pila.lastOrNull()?.hijos?.add(c); pila.addLast(c) }
                "END" -> { val c = pila.removeLastOrNull(); if (c != null && (c.tipo == "VEVENT" || c.tipo == "VTODO")) eventos += c }
                else -> pila.lastOrNull()?.props?.add(p)
            }
        }
        // una sola vez cambiada de una serie (RECURRENCE-ID): ese día se quita de la serie y la cambiada entra suelta
        for (e in eventos) {
            val rid = e.p("RECURRENCE-ID") ?: continue
            val uid = e.p("UID")?.valor?.trim() ?: continue
            eventos.firstOrNull { it.p("RECURRENCE-ID") == null && it.p("UID")?.valor?.trim() == uid }?.props?.add(Prop("EXDATE", rid.param, rid.valor))
            e.props.removeAll { it.nombre == "RRULE" || it.nombre == "UID" || it.nombre.startsWith("X-NATA-CICLO") }
            e.props.add(Prop("UID", emptyMap(), "$uid#${rid.valor.trim()}"))
        }
        val nuevos = mutableListOf<Nuevo>(); var raras = 0
        for (e in eventos) {
            try {
                val r = convertir(e) ?: continue
                nuevos += r.first; if (r.second) raras++
            } catch (_: Exception) { /* evento roto: se salta */ }
        }
        return Lectura(nuevos, raras)
    }

    /** NOMBRE;PARAM=valor;…:valor (los dos puntos dentro de comillas no cuentan) */
    private fun prop(l: String): Prop? {
        var comillas = false; var dos = -1
        for (i in l.indices) { val c = l[i]; if (c == '"') comillas = !comillas else if (c == ':' && !comillas) { dos = i; break } }
        if (dos <= 0) return null
        val cab = l.substring(0, dos).split(';')
        val param = cab.drop(1).mapNotNull { x -> x.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
        return Prop(cab[0].uppercase().trim(), param, l.substring(dos + 1))
    }

    private fun desescapar(t: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) {
                val s = t[i + 1]; sb.append(if (s == 'n' || s == 'N') '\n' else s); i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    /** Fecha u hora del .ics → (hora local del móvil, ¿sin hora?) */
    private fun fecha(p: Prop): Pair<LocalDateTime, Boolean>? = fecha(p.valor.trim().substringBefore(','), p.param["VALUE"], p.param["TZID"])

    private fun fecha(v: String, valor: String?, tz: String?): Pair<LocalDateTime, Boolean>? = try {
        if (valor.equals("DATE", true) || v.length == 8) LocalDate.parse(v.take(8), F_DIA).atStartOfDay() to true
        else {
            val base = LocalDateTime.parse(v.take(15).padEnd(15, '0'), F_HORA)
            val zona = when {
                v.endsWith("Z", true) -> ZoneOffset.UTC
                tz != null -> try { ZoneId.of(tz) } catch (_: Exception) { null }
                else -> null
            }
            (if (zona == null) base else base.atZone(zona).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()) to false
        }
    } catch (_: Exception) { null }

    /** TRIGGER (-PT15M, -P1D, -P1DT2H, PT0S…) → minutos ANTES (negativo = después). */
    private fun minutosAntes(t: String): Int? {
        val m = Regex("""([+-]?)P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""").matchEntire(t.trim().uppercase()) ?: return null
        val g = m.groupValues
        val min = (g[2].toIntOrNull() ?: 0) * 10080 + (g[3].toIntOrNull() ?: 0) * 1440 + (g[4].toIntOrNull() ?: 0) * 60 +
            (g[5].toIntOrNull() ?: 0) + (g[6].toIntOrNull() ?: 0) / 60
        return if (g[1] == "-") min else -min
    }

    private fun idDe(uid: String?, respaldo: String): String {
        if (uid != null) {
            val m = Regex("""^([0-9a-f]{6,32})@$DOMINIO$""").find(uid.trim())
            if (m != null) return m.groupValues[1]
        }
        val h = MessageDigest.getInstance("SHA-1").digest(("ics:" + (uid?.trim()?.ifEmpty { null } ?: respaldo)).toByteArray())
        return h.joinToString("") { "%02x".format(it) }.take(12)
    }

    /** Un VEVENT/VTODO → lo que se apunta (o null si no vale) y si su repetición era rara (se trae una sola vez). */
    private fun convertir(e: Comp): Pair<List<Nuevo>, Boolean>? {
        if (e.p("X-NATA-PARTE") != null) return null   // parte de un ciclo
        val estado = e.p("STATUS")?.valor?.trim()?.uppercase()
        if (estado == "CANCELLED") return null
        val esTodo = e.tipo == "VTODO"
        if (esTodo && (estado == "COMPLETED" || e.p("COMPLETED") != null)) return null
        val texto = desescapar(e.p("SUMMARY")?.valor ?: "").trim().take(300)
        if (texto.isEmpty()) return null
        val (ini0, sinHora) = (if (esTodo) e.p("DUE") ?: e.p("DTSTART") else e.p("DTSTART"))?.let { fecha(it) } ?: return null

        val xTipo = e.p("X-NATA-TIPO")?.valor?.trim()
        val cumpleX = e.p("X-NATA-CUMPLE")?.valor?.trim()
        val cumple = cumpleX != null
        val nacido = cumpleX?.toIntOrNull()?.takeIf { it in 1900..LocalDate.now().year }
        val cuentaX = e.p("X-NATA-CUENTA")?.valor?.trim()
        val cuenta = !cumple && cuentaX != null
        val conHora = cuenta && cuentaX == "hora"
        val tipo = if (cumple || cuenta) "cita" else xTipo?.takeIf { it == "tarea" || it == "cita" } ?: if (esTodo) "tarea" else "cita"
        // sin hora → a las 9:00 (como los cumpleaños); la cuenta atrás de un día entero también
        val inicio = if (sinHora && !conHora) ini0.toLocalDate().atTime(N.HORA_CUMPLE) else ini0
        val titulo = if (cumple) texto.let { t -> quitarCumple(t) } else texto

        // notas: descripción y lugar
        val desc = desescapar(e.p("DESCRIPTION")?.valor ?: "").trim()
        val lugar = desescapar(e.p("LOCATION")?.valor ?: "").trim()
        val notas = listOf(desc, if (lugar.isNotEmpty()) "📍 $lugar" else "").filter { it.isNotEmpty() }.joinToString("\n").take(500)

        // repetición
        var repetir = "no"; var ciclo: Pair<Int, Int>? = null; var rara = false
        var semana = 0; var dsem = 0   // 1-dic: «mes_semana»
        var hasta: LocalDate? = null
        var dias = listOf<DayOfWeek>()   // semanal con varios días: una cosa por cada día
        val rr = e.p("RRULE")?.valor?.split(';')?.mapNotNull { x -> x.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }?.toMap()
        if (rr != null) {
            val cada = rr["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            var otras = rr.keys - setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "WKST", "BYDAY", "BYMONTHDAY", "BYMONTH")
            var porDia = rr["BYDAY"]?.split(',')?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() } ?: emptyList()
            // 2-dic: Outlook y otros escriben «el último viernes» como BYDAY=FR;BYSETPOS=-1 (en vez de BYDAY=-1FR)
            val pos = rr["BYSETPOS"]?.trim()?.trimStart('+')?.toIntOrNull()
            if (pos != null && rr["FREQ"]?.uppercase() == "MONTHLY" && porDia.size == 1 && porDia[0] in DIAS_ICS && (pos in 1..4 || pos == -1)) {
                porDia = listOf("$pos${porDia[0]}"); otras = otras - "BYSETPOS"
            }
            val diaMes = rr["BYMONTHDAY"]?.toIntOrNull()
            val mes = rr["BYMONTH"]?.toIntOrNull()
            if (otras.isNotEmpty()) rara = true
            else when (rr["FREQ"]?.uppercase()) {
                "DAILY" -> if (porDia.isNotEmpty() || diaMes != null || mes != null) rara = true
                    else if (cada == 1) repetir = "diario" else if (cada - 1 <= 30) { repetir = "ciclo"; ciclo = 1 to cada - 1 } else rara = true
                "WEEKLY" -> {
                    dias = porDia.map { DIAS_ICS[it] ?: run { rara = true; DayOfWeek.MONDAY } }.distinct()
                    if (diaMes != null || mes != null) rara = true
                    else if (cada == 1) repetir = "semanal" else if (7 * cada - 1 <= 30) { repetir = "ciclo"; ciclo = 1 to 7 * cada - 1 } else rara = true
                }
                "MONTHLY" -> if (cada == 1 && mes == null && porDia.isEmpty() && diaMes == -1) repetir = "mes_ultimo"
                    else if (cada == 1 && mes == null && diaMes == null && porDia.size == 1 &&
                        Regex("""\+?([1-4])(MO|TU|WE|TH|FR|SA|SU)|-1(MO|TU|WE|TH|FR|SA|SU)""").matches(porDia[0])) {
                        repetir = "mes_semana"
                        semana = if (porDia[0].startsWith("-")) -1 else porDia[0].trimStart('+').take(1).toInt()
                        dsem = DIAS_ICS.getValue(porDia[0].takeLast(2)).value
                    }
                    else if (cada != 1 || porDia.isNotEmpty() || mes != null || (diaMes != null && diaMes != inicio.dayOfMonth)) rara = true else repetir = "mensual"
                "YEARLY" -> if (cada != 1 || porDia.isNotEmpty() || diaMes != null && diaMes != inicio.dayOfMonth ||
                    mes != null && mes != inicio.monthValue) rara = true else repetir = "anual"
                else -> rara = true
            }
            if (rara) { repetir = "no"; ciclo = null; dias = emptyList() }
            else {
                rr["UNTIL"]?.let { u -> hasta = fecha(u, null, null)?.first?.toLocalDate() }   // con Z ya llega en hora local
                rr["COUNT"]?.toLongOrNull()?.takeIf { it > 0 }?.let { n ->
                    val d = inicio.toLocalDate()
                    val porSemana = dias.size.coerceAtLeast(1)
                    val h = when (repetir) {
                        "diario" -> d.plusDays(n - 1); "mensual" -> d.plusMonths(n - 1); "anual" -> d.plusYears(n - 1)
                        "mes_semana", "mes_ultimo" -> d.plusMonths(n - 1).with(TemporalAdjusters.lastDayOfMonth())
                        "semanal" -> d.plusWeeks((n - 1) / porSemana + 1).minusDays(1)
                        else -> d.plusDays((n - 1) * (ciclo!!.first + ciclo!!.second))
                    }
                    hasta = hasta?.let { minOf(it, h) } ?: h
                }
            }
        }
        // ciclo de la propia app (varios días sí, varios no)
        e.p("X-NATA-CICLO")?.valor?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }?.let { c ->
            if (!rara) { repetir = "ciclo"; ciclo = c[0].coerceIn(1, 30) to c[1].coerceIn(1, 30); dias = emptyList() }
        }
        if (cumple) { repetir = "anual"; ciclo = null }
        if (cuenta) { repetir = "no"; ciclo = null }

        // días quitados de la serie
        val salvo = if (repetir == "no") emptySet() else e.todas("EXDATE").flatMap { p ->
            p.valor.split(',').mapNotNull { v -> fecha(v.trim(), p.param["VALUE"], p.param["TZID"])?.first?.toLocalDate() }
        }.toSet()

        // avisos: los de la app tal cual; si no, los VALARM; si no hay, lo de siempre (un día antes)
        val avisos: List<Int> = e.p("X-NATA-AVISOS")?.valor?.trim()?.let { a ->
            if (a == "no") emptyList<Int>() else a.split(',').mapNotNull { x -> if (x.trim() == "dia") DIA else x.trim().toIntOrNull()?.takeIf { it >= 0 } }
        } ?: run {
            val l = e.hijos.filter { it.tipo == "VALARM" }.mapNotNull { al ->
                val t = al.p("TRIGGER") ?: return@mapNotNull null
                val antes = if (t.param["VALUE"].equals("DATE-TIME", true))
                    fecha(t)?.first?.let { f -> ChronoUnit.MINUTES.between(f, ini0).toInt() } else minutosAntes(t.valor)
                when {
                    antes == null -> null
                    sinHora -> if (antes <= 0) DIA else ((antes + 1439) / 1440) * 1440   // sin hora: ese día o N días antes
                    else -> antes.takeIf { it >= 0 }
                }
            }.distinct()
            l.ifEmpty { if (sinHora) listOf(DIA) else listOf(1440) }
        }

        val color = e.p("X-NATA-COLOR")?.valor?.trim()?.takeIf { c -> N.COLORES_HEX.any { it.first == c } } ?: ""
        val alarma = !cumple && e.p("X-NATA-ALARMA") != null
        val uid = e.p("UID")?.valor
        val id0 = idDe(uid, "$texto|${ini0}")

        fun nuevo(id: String, ini: LocalDateTime) = Nuevo(id, titulo, tipo, ini, repetir, ciclo, avisos, color, cumple, nacido,
            notas, alarma, cuenta, conHora, hasta, salvo, semana, dsem)
        val lista = if (repetir == "semanal" || (repetir == "ciclo" && dias.isNotEmpty())) {
            if (dias.isEmpty() || dias == listOf(inicio.dayOfWeek)) listOf(nuevo(id0, inicio))
            else dias.mapIndexed { k, d ->
                val ini = inicio.with(TemporalAdjusters.nextOrSame(d))
                nuevo(if (k == 0) id0 else idDe(null, "$id0-$k"), ini)
            }
        } else listOf(nuevo(id0, inicio))
        return lista to rara
    }

    /** «Cumpleaños de Ana (30)» exportado por esta misma app → «Ana» */
    private fun quitarCumple(t: String): String {
        val plantilla = N.s(R.string.t_cumple, "\u0000")
        val (antes, despues) = plantilla.split('\u0000').let { it[0] to it.getOrElse(1) { "" } }
        var r = t
        if (antes.isNotEmpty() && r.startsWith(antes)) r = r.removePrefix(antes)
        r = r.replace(Regex("""\s*\(\d+\)\s*$"""), "")
        if (despues.isNotEmpty() && r.endsWith(despues)) r = r.removeSuffix(despues)
        return r.trim().ifEmpty { t }
    }

    /** Guarda lo leído. `pasadas` = traer también lo que ya no va a volver a tocar. Devuelve el mensaje para enseñar. */
    @Synchronized
    fun guardar(l: Lectura, pasadas: Boolean): String {
        var n = 0; var saltadas = 0
        val ahora = LocalDateTime.now()
        for (x in l.nuevos) {
            if (x.pasada && !pasadas) { saltadas++; continue }
            if (!ID.matches(x.id)) continue
            val it = N.guardarItem(x.texto, x.inicio, x.repetir, x.tipo, 1440, x.ciclo, x.avisos, null, x.color, id = x.id,
                cumple = x.cumple, nacido = x.nacido, notas0 = x.notas, alarma = x.alarma, cuenta = x.cuenta, conHora = x.conHora,
                extra = if (x.repetir == "mes_semana") mapOf("semana" to x.semana, "dsem" to x.dsem) else emptyMap())
            // fin de la serie y días quitados (guardarItem conserva los de antes: aquí mandan los del archivo)
            val f = File(File(N.base, "items"), "${it.id}.json")
            val j = JSONObject(f.readText())
            if (x.hasta != null && x.repetir != "no") j.put("hasta", x.hasta.toString()) else j.remove("hasta")
            if (x.salvo.isNotEmpty()) j.put("salvo", JSONArray(x.salvo.map { it.toString() }.sorted())) else j.remove("salvo")
            N.escribir(f, j.toString(1))
            // tareas ya pasadas: que no empiecen a avisar «hasta Hecho» de algo viejo
            if (x.tipo == "tarea") N.leerItems().firstOrNull { i -> i.id == it.id }?.let { i ->
                N.ultima(i, ahora)?.takeIf { u -> u < ahora.minusMinutes(1) }?.let { u -> N.marcarHecho(i, u) }
            }
            n++
        }
        var msj = if (n == 0) N.s(R.string.ics_nada) else N.s(R.string.ics_traido, N.n(R.plurals.co_cosas, n))
        if (saltadas > 0) msj += N.n(R.plurals.ics_saltadas, saltadas)
        if (l.raras > 0) msj += N.n(R.plurals.ics_raras, l.raras)
        return msj
    }
}
