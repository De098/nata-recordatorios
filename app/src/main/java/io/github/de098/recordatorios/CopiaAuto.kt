package io.github.de098.recordatorios

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Copia de seguridad automática (11-nov-2026): una vez por semana se guarda un archivo .json en Documentos/Recordatorios
 * (el mismo formato que «Exportar», se recupera con «Importar»). Solo se escribe si algo ha cambiado desde la última
 * copia, y se conservan las [CONSERVAR] más recientes. No hace falta ningún permiso: es un archivo creado por la propia
 * app en Documentos (MediaStore, Android 10 o superior). Si se desinstala la app, las copias se quedan en Documentos.
 *
 * Carpeta elegida: con MediaStore una app solo ve los archivos que creó ella, así que tras reinstalar no podría borrar
 * las copias de la instalación anterior. Si la persona elige la carpeta una vez (selector del sistema, Ajustes), la app
 * recibe permiso sobre TODO lo que hay dentro y guarda y limpia ahí, también las copias viejas. Sin carpeta elegida
 * (o si se pierde el permiso) se sigue usando Documentos/Recordatorios por MediaStore.
 * Se comprueba cada vez que se ponen al día los avisos (cada 15 min, al abrir la app…): [siToca] es barato.
 */
object CopiaAuto {
    private const val PREFS = "copiaauto"
    /** Nombre histórico de la carpeta (instalaciones antiguas y migración desde Descargas). */
    private const val CARPETA_HISTORICA = "Recordatorios"
    /** Documents/Recordatorios: los archivos que no son foto, música ni vídeo van por la colección general de MediaStore. */
    private val ARCHIVOS: Uri get() = MediaStore.Files.getContentUri("external")
    private const val PREFIJO = "recordatorios-copia-auto-"
    private const val CONSERVAR = 8
    private const val CADA_MS = 7 * 24 * 3600 * 1000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun activa(c: Context): Boolean = prefs(c).getBoolean("activa", true)
    fun poner(c: Context, si: Boolean) { prefs(c).edit().putBoolean("activa", si).apply() }

    /** Carpeta elegida (árbol del selector) si aún tenemos permiso para escribir en ella. */
    private fun carpeta(c: Context): Uri? {
        val t = prefs(c).getString("carpeta", null) ?: return null
        val u = Uri.parse(t)
        val ok = c.contentResolver.persistedUriPermissions.any { it.uri == u && it.isWritePermission }
        return if (ok) u else null
    }

    /**
     * Nombre de la carpeta por defecto dentro de Documentos. Se decide la primera vez que hace falta y se guarda para
     * siempre (preferencia «carpetaNombre»), aunque luego cambie el idioma: si ya había copias en Documents/Recordatorios
     * (instalación antigua) se queda «Recordatorios»; si no, el nombre del idioma del móvil (string carpeta_nombre).
     */
    @Synchronized
    fun carpetaDefecto(c: Context): String {
        val ctx = c.applicationContext
        val p = prefs(ctx)
        p.getString("carpetaNombre", null)?.let { if (it.isNotBlank()) return it }
        val existe = try {
            java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), CARPETA_HISTORICA).exists() ||
                ctx.contentResolver.query(ARCHIVOS, arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("Documents/$CARPETA_HISTORICA%"), null)?.use { it.count > 0 } ?: false
        } catch (_: Exception) { false }
        val n = if (existe) CARPETA_HISTORICA else ctx.getString(R.string.carpeta_nombre)
        p.edit().putString("carpetaNombre", n).apply()
        return n
    }

    /** Ruta para enseñar («Documents/Daybook», «Documentos/Recordatorios»…). */
    fun rutaDefecto(c: Context): String = c.getString(R.string.carpeta_def, carpetaDefecto(c))

    /** Nombre para enseñar en Ajustes («Documents/Recordatorios») o vacío si no hay carpeta elegida. */
    fun nombreCarpeta(c: Context): String {
        val u = carpeta(c) ?: return ""
        val id = try { DocumentsContract.getTreeDocumentId(u) } catch (_: Exception) { return c.getString(R.string.ca_carpeta_elegida) }
        return id.substringAfter(':', id).ifEmpty { c.getString(R.string.ca_memoria_interna) }
    }

    /** Carpeta para abrir el selector: Documentos/Recordatorios (si no existe, el sistema abre otra). */
    fun carpetaInicial(c: Context): Uri =
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/${carpetaDefecto(c)}")

    /** Guarda la carpeta que ha elegido la persona (con permiso permanente) y suelta la anterior. */
    @Synchronized
    fun elegirCarpeta(c: Context, u: Uri): String {
        val ctx = c.applicationContext
        val r = ctx.contentResolver
        val modo = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        r.takePersistableUriPermission(u, modo)
        val antes = prefs(ctx).getString("carpeta", null)
        if (antes != null && antes != u.toString())
            try { r.releasePersistableUriPermission(Uri.parse(antes), modo) } catch (_: Exception) {}
        prefs(ctx).edit().putString("carpeta", u.toString()).apply()
        return hacer(ctx, forzar = true)   // copia ya en la carpeta nueva y limpia lo viejo que haya en ella
    }

    /**
     * Crea la carpeta Documentos/Recordatorios si aún no existe (al instalar, al actualizar y al abrir la app), para que
     * esté ahí desde el principio. Si ya existe (o ya la creó esta app) no hace nada, así no se repite ni se duplica.
     * Una carpeta no se puede crear vacía con MediaStore: se deja dentro un LEEME que explica para qué es.
     * Si la persona ha elegido otra carpeta, esa ya existe y no hay nada que crear.
     */
    @Synchronized
    fun preparar(c: Context) {
        val ctx = c.applicationContext
        try { migrarDeDescargas(ctx) } catch (_: Exception) {}
        if (!activa(ctx) || carpeta(ctx) != null) return
        val p = prefs(ctx)
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), carpetaDefecto(ctx))
        if (dir.exists()) { p.edit().putBoolean("carpetaCreada", true).apply(); return }
        if (p.getBoolean("carpetaCreada", false)) return   // ya la creó esta app (si la han borrado, la recrea la próxima copia)
        val r = ctx.contentResolver
        val ya = r.query(ARCHIVOS, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("Documents/${carpetaDefecto(ctx)}%"), null)?.use { it.count > 0 } ?: false
        if (!ya) try {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "LEEME-recordatorios.txt")
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/${carpetaDefecto(ctx)}")
            }
            val uri = r.insert(ARCHIVOS, v)
            if (uri != null) r.openOutputStream(uri, "wt")!!.use {
                it.write(ctx.getString(R.string.ca_leeme, carpetaDefecto(ctx)).toByteArray())
            }
        } catch (_: Exception) { return }
        p.edit().putBoolean("carpetaCreada", true).apply()
    }

    /**
     * Las primeras versiones guardaban en Descargas/Recordatorios: se pasan a Documentos/Recordatorios (una sola vez) y se
     * quita la carpeta vieja. Android solo deja mover los archivos que creó esta instalación; si hay otros (de una
     * instalación anterior) la carpeta vieja se queda.
     */
    private fun migrarDeDescargas(ctx: Context) {
        val p = prefs(ctx)
        if (p.getBoolean("migradoDocumentos", false)) return
        val r = ctx.contentResolver
        val viejos = mutableListOf<Pair<Long, String>>()
        r.query(ARCHIVOS, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("Download/$CARPETA_HISTORICA/%"), null)?.use { q ->
            while (q.moveToNext()) viejos += q.getLong(0) to (q.getString(1) ?: "")
        }
        for ((id, nombre) in viejos) {
            val uri = android.content.ContentUris.withAppendedId(ARCHIVOS, id)
            try {   // mover de verdad (no copiar): se cambia la carpeta del archivo
                r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/${carpetaDefecto(ctx)}") }, null, null)
                continue
            } catch (_: Exception) {}
            try {   // si no se deja mover: copiar a Documentos y borrar el de Descargas
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                    put(MediaStore.MediaColumns.MIME_TYPE, if (nombre.endsWith(".txt")) "text/plain" else "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/${carpetaDefecto(ctx)}")
                }
                val nuevo = r.insert(ARCHIVOS, v) ?: continue
                r.openInputStream(uri)!!.use { entrada -> r.openOutputStream(nuevo, "wt")!!.use { salida -> entrada.copyTo(salida) } }
                r.delete(uri, null, null)
            } catch (_: Exception) {}
        }
        // la carpeta vieja, si ya está vacía
        try {
            val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), CARPETA_HISTORICA)
            if (dir.isDirectory && dir.list()?.isEmpty() == true) dir.delete()
        } catch (_: Exception) {}
        p.edit().putBoolean("migradoDocumentos", true).apply()
    }

    /** Vuelve a la carpeta por defecto (Documentos/Recordatorios, automática) y hace una copia ya. */
    @Synchronized
    fun usarPorDefecto(c: Context): String {
        val ctx = c.applicationContext
        val antes = prefs(ctx).getString("carpeta", null)
        if (antes != null) try {
            ctx.contentResolver.releasePersistableUriPermission(Uri.parse(antes),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: Exception) {}
        prefs(ctx).edit().remove("carpeta").apply()
        preparar(ctx)
        return hacer(ctx, forzar = true)
    }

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
            if (vacia) { p.edit().putLong("ultima", ahora).apply(); return ctx.getString(R.string.ca_nada) }
            j.remove("fecha")                                  // la fecha cambia siempre: no cuenta para comparar
            val huella = java.security.MessageDigest.getInstance("SHA-1").digest(j.toString().toByteArray())
                .joinToString("") { "%02x".format(it) }
            if (!forzar && huella == p.getString("huella", "")) {   // nada ha cambiado desde la última copia
                p.edit().putLong("ultima", ahora).apply(); return ctx.getString(R.string.ca_sin_cambios)
            }
            val texto = Copia.exportar()
            val arbol = carpeta(ctx)
            val sitio = if (arbol != null && guardarEnCarpeta(ctx, arbol, texto)) {
                limpiarCarpeta(ctx, arbol); nombreCarpeta(ctx)
            } else {   // sin carpeta elegida o no se ha podido escribir en ella
                guardar(ctx, texto); limpiar(ctx); rutaDefecto(ctx)
            }
            p.edit().putLong("ultima", ahora).putString("huella", huella).apply()
            ctx.getString(R.string.ca_guardada_en, sitio)
        } catch (_: Exception) {
            ctx.getString(R.string.err_copia_guardar)   // se reintenta en el siguiente repaso (no se anota «ultima»)
        }
    }

    private fun nombreNuevo() = PREFIJO + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")) + ".json"

    /** Escribe la copia en la carpeta elegida. false si no se ha podido (carpeta borrada, sin sitio…). */
    private fun guardarEnCarpeta(c: Context, arbol: Uri, texto: String): Boolean {
        val r = c.contentResolver
        var doc: Uri? = null
        return try {
            val padre = DocumentsContract.buildDocumentUriUsingTree(arbol, DocumentsContract.getTreeDocumentId(arbol))
            doc = DocumentsContract.createDocument(r, padre, "application/json", nombreNuevo()) ?: return false
            r.openOutputStream(doc, "wt")!!.use { it.write(texto.toByteArray()) }
            true
        } catch (_: Exception) {
            doc?.let { try { DocumentsContract.deleteDocument(r, it) } catch (_: Exception) {} }
            false
        }
    }

    /** Borra las copias automáticas más antiguas de la carpeta elegida, también las de instalaciones anteriores. */
    private fun limpiarCarpeta(c: Context, arbol: Uri) {
        val r = c.contentResolver
        val hijos = DocumentsContract.buildChildDocumentsUriUsingTree(arbol, DocumentsContract.getTreeDocumentId(arbol))
        val lista = mutableListOf<Pair<String, String>>()   // nombre, id del documento
        try {
            r.query(hijos, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null)?.use { q ->
                while (q.moveToNext()) {
                    val nombre = q.getString(1) ?: continue
                    if (nombre.startsWith(PREFIJO) && nombre.endsWith(".json")) lista += nombre to q.getString(0)
                }
            }
        } catch (_: Exception) { return }
        for ((_, id) in lista.sortedByDescending { it.first }.drop(CONSERVAR)) {
            try { DocumentsContract.deleteDocument(r, DocumentsContract.buildDocumentUriUsingTree(arbol, id)) } catch (_: Exception) {}
        }
    }

    private fun guardar(c: Context, texto: String) {
        val r = c.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombreNuevo())
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/${carpetaDefecto(c)}")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(ARCHIVOS, v) ?: throw IllegalStateException("sin sitio")
        try {
            r.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) }
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            try { r.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    /** Borra las más antiguas de las que ha creado esta app (sin carpeta elegida, las de una instalación anterior no se ven). */
    private fun limpiar(c: Context) {
        val r = c.contentResolver
        val lista = mutableListOf<Pair<String, android.net.Uri>>()
        r.query(ARCHIVOS,
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("Documents/${carpetaDefecto(c)}%", "$PREFIJO%"), null)?.use { q ->
            while (q.moveToNext()) {
                val nombre = q.getString(1) ?: continue
                lista += nombre to android.content.ContentUris.withAppendedId(ARCHIVOS, q.getLong(0))
            }
        }
        for ((_, uri) in lista.sortedByDescending { it.first }.drop(CONSERVAR)) {
            try { r.delete(uri, null, null) } catch (_: Exception) {}
        }
    }
}
