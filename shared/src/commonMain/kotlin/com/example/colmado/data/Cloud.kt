package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/** Respuesta de una petición a la nube. */
class CloudResponse(val status: Int, val body: ByteArray)

/**
 * Red hacia Colmado en la nube (en el PC y en Android). Las peticiones bloquean: se hacen dentro de
 * [background], nunca en el hilo de la pantalla.
 */
expect object CloudNet {
    val supported: Boolean
    fun request(method: String, url: String, body: ByteArray?, contentType: String?, bearer: String?): CloudResponse
    fun gunzip(data: ByteArray): ByteArray
    fun gzip(data: ByteArray): ByteArray
    fun background(block: () -> Unit)
}

/** Error de la nube con el motivo en español (sin conexión, contraseña, licencia…). */
class CloudException(message: String) : Exception(message)

/** Un negocio de la cuenta. */
data class CloudBusiness(val id: String, val name: String, val devices: Int)

/** Una copia guardada en la nube. */
data class CloudBackup(val id: String, val atMillis: Long, val rows: Long, val kind: String) {
    val daily: Boolean get() = kind == "daily"
}

/**
 * Colmado en la nube desde la app:
 * - [link]: la dueña enlaza el negocio con su cuenta y sube la copia completa.
 * - [sync]: cualquier equipo con licencia intercambia cambios con la nube (lo hecho en la web llega aquí).
 * - [restore]: un equipo nuevo o reiniciado recupera el negocio desde una copia de la nube.
 *
 * La dirección de la nube se guarda como ajuste del negocio, así que les llega a todos sus equipos.
 */
class CloudService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val deviceName: String,
    /** Texto de la licencia de este equipo (la nube la pide en cada mensaje). */
    private val licenseText: () -> String?,
    private val clock: () -> Long = ::nowMillis,
) {
    private val engine = SyncEngine(db, deviceCode)

    /** Dirección de la nube del negocio (null si no se ha enlazado). */
    fun url(): String? = db.settingsQueries.get(KEY_URL).executeAsOneOrNull()?.takeIf { it.isNotBlank() }

    /** Último intercambio correcto de este equipo con la nube desde que se abrió la app (no se guarda: no viaja). */
    fun lastSync(): Long? = lastSyncAt

    // ------------------------------------------------------------ Cuenta

    /** Entra en la cuenta de la dueña (o la crea) y devuelve el token para las demás peticiones. */
    fun login(url: String, email: String, password: String, createAccount: Boolean, name: String? = null): String {
        val base = normalize(url)
        val body = buildMap<String, Any?> {
            put("email", email.trim().lowercase())
            put("password", password)
            if (createAccount) put("name", name?.trim()?.ifBlank { null } ?: email.substringBefore('@'))
        }
        val r = json("POST", "$base/auth/${if (createAccount) "register" else "login"}", body, null)
        return (r as? Map<*, *>)?.get("accessToken") as? String ?: throw CloudException("La nube no devolvió la sesión")
    }

    // ------------------------------------------------------------ Enlazar y subir la copia

    /** Enlaza este negocio con la cuenta y sube la copia completa. Devuelve las filas que guardó la nube. */
    fun link(url: String, token: String, businessName: String, userId: String): Long {
        val base = normalize(url)
        val license = licenseText() ?: throw CloudException("Este equipo no tiene licencia")
        val secret = engine.syncSecret() ?: throw CloudException("Primero configura el negocio (administrador y datos)")
        json("POST", "$base/businesses/link", mapOf(
            "businessId" to engine.businessId(), "name" to businessName.take(80), "syncSecret" to secret,
            "deviceCode" to deviceCode, "license" to license,
        ), token)
        // Este equipo conserva su número en el negocio; la nube se numera después
        engine.ensureSelf(deviceName)
        // La copia sube en partes (el servidor limita el tamaño de cada petición)
        var applied = 0L
        engine.exportAll().split(PAGE_ROWS, 0).forEach { part ->
            val seed = call(base, secret, "seed", mapOf("name" to deviceName, "changes" to part.toJson()))
            applied += seed["applied"] as? Long ?: 0
        }
        db.transaction {
            db.settingsQueries.put(KEY_URL, base, clock())
            db.auditQueries.insert(newId(), clock(), userId, "CLOUD_LINKED", "setting", KEY_URL, base, deviceCode)
        }
        // Lo subido ya lo tiene la nube: el próximo intercambio parte de aquí
        sync()
        return applied
    }

    // ------------------------------------------------------------ Sincronizar

    /** Un intercambio en los dos sentidos con la nube (como con el móvil principal de la tienda). */
    fun sync(): SyncSummary {
        val base = url() ?: return SyncSummary(0, 0, 0, "Este negocio no está enlazado con la nube")
        val license = licenseText() ?: return SyncSummary(0, 0, 0, "Este equipo no tiene licencia")
        val secret = engine.syncSecret() ?: return SyncSummary(0, 0, 0, "Este equipo aún no tiene los datos del negocio")
        val invite = ShopInvite(null, null, emptyList(), 0, secret, engine.businessId(), HUB_CODE)
        val guest = SyncGuest(engine, deviceCode, invite, deviceName, extra = mapOf("license" to license), pageRows = PAGE_ROWS) { op, body -> post(base, op, body) }
        val summary = try {
            guest.sync()
        } catch (e: SyncAuthException) {
            SyncSummary(0, 0, 0, "La nube tiene otra clave para este negocio")
        } catch (e: CloudException) {
            SyncSummary(0, 0, 0, e.message)
        } catch (e: Exception) {
            SyncSummary(0, 0, 0, "Sin conexión con la nube")
        }
        if (summary.ok) lastSyncAt = clock()
        return summary
    }

    // ------------------------------------------------------------ Restaurar

    fun businesses(url: String, token: String): List<CloudBusiness> {
        val list = json("GET", "${normalize(url)}/businesses", null, token) as? List<*> ?: return emptyList()
        return list.mapNotNull { it as? Map<*, *> }.map {
            CloudBusiness(it["id"] as String, it["name"] as? String ?: "Negocio", (it["devices"] as? Long ?: 0).toInt())
        }
    }

    fun backups(url: String, token: String, businessId: String): List<CloudBackup> {
        val list = json("GET", "${normalize(url)}/businesses/$businessId/backups", null, token) as? List<*> ?: return emptyList()
        return list.mapNotNull { it as? Map<*, *> }.map {
            CloudBackup(it["id"] as String, it["atMs"] as? Long ?: 0, it["rows"] as? Long ?: 0, it["kind"] as? String ?: "manual")
        }
    }

    /**
     * Recupera el negocio en este equipo (vacío) desde una copia de la nube. Sin [backupId], desde
     * cómo está el negocio ahora en la nube (se guarda antes una copia, para que quede constancia).
     */
    fun restore(url: String, token: String, businessId: String, backupId: String?): ApplyResult {
        val base = normalize(url)
        if (engine.hasOwnData()) return ApplyResult(0, 0, 0, "Este equipo ya tiene datos propios. Para recuperar el negocio desde la nube, reinicia la app primero.")
        val id = backupId ?: run {
            val made = json("POST", "$base/businesses/$businessId/backups", null, token) as? Map<*, *>
            if (made?.get("created") != true) return ApplyResult(0, 0, 0, made?.get("message") as? String ?: "La nube todavía no tiene datos de este negocio")
            made["id"] as String
        }
        // La copia baja por páginas (el servidor limita el tamaño de cada respuesta); la primera empieza de cero
        var offset = 0L
        var total = ApplyResult(0, 0, 0)
        var first = true
        while (true) {
            val r = try {
                send("GET", "$base/businesses/$businessId/backups/$id/rows?offset=$offset&limit=$PAGE_ROWS", null, null, token)
            } catch (e: CloudException) {
                // Una nube anterior sin páginas: la copia entera de una vez
                if (first) return restoreWhole(base, token, businessId, id) else throw e
            }
            @Suppress("UNCHECKED_CAST")
            val page = try {
                SyncJson.decode(CloudNet.gunzip(r.body).decodeToString()) as Map<String, Any?>
            } catch (e: Exception) {
                return ApplyResult(0, 0, 0, "La copia descargada no es válida")
            }
            val part = Changeset.fromJson(page["changes"] as String)
            val result = if (first) engine.joinBusiness(part) else engine.continueJoin(part)
            if (!result.ok) return result
            total = ApplyResult(total.applied + result.applied, total.skipped + result.skipped, total.conflicts + result.conflicts)
            first = false
            offset = page["next"] as? Long ?: break
        }
        // Lo que llegó en una página antes que aquello a lo que apunta ya se aplicó al recibir el resto
        val pending = engine.retryOpenConflicts()
        db.settingsQueries.put(KEY_URL, base, clock())
        return ApplyResult(total.applied + pending, total.skipped, engine.openConflicts().size)
    }

    private fun restoreWhole(base: String, token: String, businessId: String, id: String): ApplyResult {
        val r = send("GET", "$base/businesses/$businessId/backups/$id/download", null, null, token)
        val full = try {
            Changeset.fromJson(CloudNet.gunzip(r.body).decodeToString())
        } catch (e: Exception) {
            return ApplyResult(0, 0, 0, "La copia descargada no es válida")
        }
        val result = engine.joinBusiness(full)
        if (result.ok) db.settingsQueries.put(KEY_URL, base, clock())
        return result
    }

    // ------------------------------------------------------------ Red

    private fun post(base: String, op: String, body: ByteArray): ByteArray {
        val r = send("POST", "$base/sync/${engine.businessId()}/$op", body, "application/octet-stream", null)
        return r.body
    }

    /** Mensaje cifrado con la clave del negocio a una operación de sincronización. */
    private fun call(base: String, secret: String, op: String, payload: Map<String, Any?>): Map<String, Any?> {
        val key = SyncProtocol.keyFor(secret)
        val message = payload + mapOf("device" to deviceCode, "license" to licenseText())
        val r = send("POST", "$base/sync/${engine.businessId()}/$op", SyncProtocol.seal(key, message, compress = true), "application/octet-stream", null)
        val answer = try { SyncProtocol.open(key, r.body) } catch (e: Exception) { throw CloudException("La nube tiene otra clave para este negocio") }
        (answer["error"] as? String)?.let { throw CloudException(it) }
        return answer
    }

    private fun json(method: String, url: String, body: Map<String, Any?>?, token: String?): Any? {
        val r = send(method, url, body?.let { SyncJson.encode(it).encodeToByteArray() }, if (body != null) "application/json" else null, token)
        val text = r.body.decodeToString()
        return if (text.isBlank()) null else runCatching { SyncJson.decode(text) }.getOrElse { throw CloudException("Respuesta no válida de la nube") }
    }

    private fun send(method: String, url: String, body: ByteArray?, contentType: String?, token: String?): CloudResponse {
        if (!CloudNet.supported) throw CloudException("La nube no está disponible en este equipo")
        val r = try {
            CloudNet.request(method, url, body, contentType, token)
        } catch (e: CloudException) {
            throw e
        } catch (e: Exception) {
            throw CloudException("No se pudo conectar con la nube. Revisa la dirección y la conexión a internet.")
        }
        if (r.status in 200..299) return r
        throw CloudException(errorText(r))
    }

    private fun errorText(r: CloudResponse): String {
        val message = runCatching { (SyncJson.decode(r.body.decodeToString()) as? Map<*, *>)?.get("message") }.getOrNull()
        val text = when (message) {
            is String -> message
            is List<*> -> message.joinToString(". ")
            else -> null
        }
        return when {
            r.status == 401 && text != null && text != "Unauthorized" -> text
            r.status == 401 -> "Correo o contraseña incorrectos"
            r.status == 404 && text == null -> "No se encontró la nube en esa dirección"
            text != null -> text
            else -> "La nube respondió con un error (${r.status})"
        }
    }

    companion object {
        const val HUB_CODE = "CLM-NUBE"
        const val KEY_URL = "cloud_url"

        /** Filas por mensaje con la nube: muy por debajo del límite de 4,5 MB por petición de Vercel. */
        const val PAGE_ROWS = 3000
        private var lastSyncAt: Long? = null

        /** «colmado.ejemplo.com» → «https://colmado.ejemplo.com» (sin barra final). */
        fun normalize(url: String): String {
            val u = url.trim().trimEnd('/')
            return if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u"
        }
    }
}
