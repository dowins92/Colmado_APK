package com.example.colmado.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import com.example.colmado.db.ColmadoDatabase

/**
 * Paquete de cambios entre dispositivos: las filas de cada tabla sincronizada, tal cual están
 * en la base de origen. Es el mismo formato por Wi-Fi local, por archivo o hacia la nube.
 *
 * @param toSeq último cambio del origen incluido; el receptor lo guarda como su cursor.
 * @param full true si es una copia completa del negocio (para «Unirse a un negocio existente»).
 */
class Changeset(
    val businessId: String,
    val fromDevice: String,
    val toSeq: Long,
    val full: Boolean,
    val tables: Map<String, List<Map<String, Any?>>>,
) {
    val rowCount: Int get() = tables.values.sumOf { it.size }

    /**
     * El paquete en partes de como mucho [maxRows] filas, en el mismo orden (los padres antes que los hijos).
     * Solo la última lleva [toSeq]; las demás llevan [partialToSeq] (lo que el otro ya tenía), para que si
     * el envío se corta a medias el cursor no avance de más.
     */
    fun split(maxRows: Int, partialToSeq: Long): List<Changeset> {
        if (rowCount <= maxRows) return listOf(this)
        val flat = tables.flatMap { (table, rows) -> rows.map { table to it } }
        val chunks = flat.chunked(maxRows)
        return chunks.mapIndexed { i, chunk ->
            val t = LinkedHashMap<String, MutableList<Map<String, Any?>>>()
            chunk.forEach { (table, row) -> t.getOrPut(table) { ArrayList() }.add(row) }
            Changeset(businessId, fromDevice, if (i == chunks.lastIndex) toSeq else partialToSeq, full && i == 0, t)
        }
    }

    fun toJson(): String = SyncJson.encode(
        mapOf("v" to FORMAT, "business" to businessId, "from" to fromDevice, "toSeq" to toSeq, "full" to full, "tables" to tables)
    )

    companion object {
        const val FORMAT = 1L

        @Suppress("UNCHECKED_CAST")
        fun fromJson(json: String): Changeset {
            val m = SyncJson.decode(json) as? Map<String, Any?> ?: error("Paquete no válido")
            require(m["v"] == FORMAT) { "Versión de paquete no admitida: ${m["v"]}" }
            return Changeset(
                businessId = m["business"] as String,
                fromDevice = m["from"] as String,
                toSeq = m["toSeq"] as Long,
                full = m["full"] as Boolean,
                tables = (m["tables"] as Map<String, List<Map<String, Any?>>>),
            )
        }
    }
}

/** Resultado de aplicar un paquete. */
data class ApplyResult(val applied: Int, val skipped: Int, val conflicts: Int, val error: String? = null) {
    val ok: Boolean get() = error == null
}

/**
 * Motor de sincronización. Cada tipo de dato se mezcla con su regla:
 * - LWW (datos maestros): gana el cambio con `updated_at` más reciente (reloj lógico híbrido);
 *   en empate, una comparación fija del contenido, para que todos los dispositivos lleguen a lo mismo.
 * - IMMUTABLE (movimientos, auditoría, líneas, pagos, tasas): solo se añaden.
 * - DOCUMENT: el estado solo avanza (borrador → confirmado → anulado); a igual estado, LWW.
 * Las existencias no viajan: se recalculan al recibir movimientos nuevos.
 */
class SyncEngine(
    private val driver: SqlDriver,
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    constructor(db: ColmadoDatabase, deviceCode: String) : this(driverOf(db), db, deviceCode)

    private enum class Kind { LWW, IMMUTABLE, DOCUMENT }

    private class Spec(val name: String, val key: String, val kind: Kind, val orderBy: String)

    /** Tablas sincronizadas, en orden de dependencias (los padres antes que los hijos). */
    private val specs = listOf(
        Spec("device", "code", Kind.LWW, "number"),
        Spec("setting", "key", Kind.LWW, "key"),
        Spec("currency", "code", Kind.LWW, "is_base DESC, code"),
        Spec("location", "id", Kind.LWW, "created_at, id"),
        Spec("category", "id", Kind.LWW, "(parent_id IS NOT NULL), created_at, id"),
        Spec("unit", "id", Kind.LWW, "created_at, id"),
        Spec("adjustment_reason", "id", Kind.LWW, "created_at, id"),
        Spec("app_user", "id", Kind.LWW, "created_at, id"),
        Spec("party", "id", Kind.LWW, "created_at, id"),
        Spec("product", "id", Kind.LWW, "unbundle_into_id IS NOT NULL, created_at, id"),
        Spec("recipe", "id", Kind.LWW, "created_at, id"),
        Spec("recipe_line", "id", Kind.LWW, "created_at, id"),
        Spec("purchase_order", "id", Kind.LWW, "created_at, id"),
        Spec("purchase_order_line", "id", Kind.LWW, "created_at, id"),
        Spec("exchange_rate", "id", Kind.IMMUTABLE, "created_at, id"),
        Spec("cash_session", "id", Kind.LWW, "created_at, id"),
        Spec("document", "id", Kind.DOCUMENT, "created_at, id"),
        Spec("document_line", "id", Kind.IMMUTABLE, "created_at, id"),
        Spec("supply_request", "id", Kind.LWW, "created_at, id"),
        Spec("supply_request_line", "id", Kind.LWW, "created_at, id"),
        Spec("payment", "id", Kind.IMMUTABLE, "created_at, id"),
        Spec("cost_change", "id", Kind.IMMUTABLE, "created_at, id"),
        Spec("inventory_movement", "id", Kind.IMMUTABLE, "created_at, id"),
        Spec("currency_purchase", "id", Kind.LWW, "created_at, id"),
        Spec("customer_payment", "id", Kind.LWW, "created_at, id"),
        Spec("stock_count", "id", Kind.LWW, "created_at, id"),
        Spec("stock_count_line", "id", Kind.LWW, "created_at, id"),
        // v15: personal y nómina
        Spec("staff_profile", "id", Kind.LWW, "created_at, id"),
        Spec("staff_attendance", "id", Kind.LWW, "created_at, id"),
        Spec("staff_charge", "id", Kind.LWW, "created_at, id"),
        Spec("staff_advance", "id", Kind.LWW, "created_at, id"),
        Spec("payroll", "id", Kind.LWW, "created_at, id"),
        Spec("payroll_line", "id", Kind.LWW, "created_at, id"),
        Spec("audit_log", "id", Kind.IMMUTABLE, "at, id"),
    )

    // ------------------------------------------------------------ Identidad

    fun businessId(): String = db.settingsQueries.get(KEY_BUSINESS_ID).executeAsOneOrNull()
        ?: error("El negocio no tiene identificador (falta inicializar la base)")

    /**
     * Clave del negocio para sincronizar sin códigos: todos los equipos que tienen los datos del
     * negocio la calculan igual (a partir del negocio y de su administrador, que nunca se anuncian
     * en la red). Un equipo vacío no la tiene: se une con el QR, una copia o el PIN de la dueña.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun syncSecret(): String? {
        val business = db.settingsQueries.get(KEY_BUSINESS_ID).executeAsOneOrNull() ?: return null
        val admin = db.usersQueries.selectAdmin().executeAsList().minByOrNull { it.created_at } ?: return null
        val digest = SyncCrypto.sha256("colmado-negocio:$business:${admin.id}".encodeToByteArray())
        return kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT).encode(digest.copyOf(16))
    }

    /** Número corto de este dispositivo (1 = el de la dueña), o null si aún no está registrado. */
    fun deviceNumber(): Long? = db.syncQueries.selectDevice(deviceCode).executeAsOneOrNull()?.number

    /** Código de este móvil (para marcarlo en la lista de móviles del negocio). */
    fun selfCode(): String = deviceCode

    /** Registra este dispositivo si no lo está (el primero del negocio recibe el 1). */
    fun ensureSelf(name: String): Long = registerDevice(deviceCode, name)

    /** Registra un dispositivo del negocio y devuelve su número corto. */
    fun registerDevice(code: String, name: String): Long = db.transactionWithResult {
        db.syncQueries.selectDevice(code).executeAsOneOrNull()?.number ?: run {
            val number = db.syncQueries.maxDeviceNumber().executeAsOne() + 1
            val now = clock()
            db.syncQueries.insertDevice(code, number, name, now, now, deviceCode)
            number
        }
    }

    fun receivedFrom(peer: String): Long = db.syncQueries.receivedFrom(peer).executeAsOneOrNull() ?: 0

    /** Último cambio registrado en este dispositivo. */
    fun currentSeq(): Long = db.syncQueries.maxSeq().executeAsOne()

    fun devices() = db.syncQueries.selectDevices().executeAsList()
    fun peers() = db.syncQueries.selectPeers().executeAsList()
    fun openConflicts() = db.syncQueries.openConflicts().executeAsList()

    // ------------------------------------------------------------ Exportar

    /** Cambios hechos o recibidos aquí después de [sinceSeq] (el cursor que guarda el otro dispositivo). */
    fun exportChanges(sinceSeq: Long): Changeset {
        val to = db.syncQueries.maxSeq().executeAsOne()
        // Si el otro móvil va «por delante» (aquí se restauró una copia antigua), se le manda todo de nuevo:
        // aplicar dos veces lo mismo no cambia nada
        if (sinceSeq > to) return exportAll().let { Changeset(it.businessId, it.fromDevice, it.toSeq, full = false, tables = it.tables) }
        val changed = db.syncQueries.changesBetween(sinceSeq, to).executeAsList()
            .groupBy({ it.table_name }, { it.row_id })
        val tables = LinkedHashMap<String, List<Map<String, Any?>>>()
        specs.forEach { spec ->
            val ids = changed[spec.name] ?: return@forEach
            val rows = ids.distinct().chunked(400).flatMap { chunk ->
                readRows(spec, "${spec.key} IN (${chunk.joinToString(",") { "?" }})", chunk)
            }.sortedWith(rowOrder(spec))
            if (rows.isNotEmpty()) tables[spec.name] = rows
        }
        return Changeset(businessId(), deviceCode, to, full = false, tables = tables)
    }

    /** Copia completa del negocio, para un dispositivo que se une. */
    fun exportAll(): Changeset {
        val to = db.syncQueries.maxSeq().executeAsOne()
        val tables = LinkedHashMap<String, List<Map<String, Any?>>>()
        specs.forEach { spec -> readRows(spec, null, emptyList()).takeIf { it.isNotEmpty() }?.let { tables[spec.name] = it } }
        return Changeset(businessId(), deviceCode, to, full = true, tables = tables)
    }

    // ------------------------------------------------------------ Aplicar

    /** Aplica los cambios recibidos de otro dispositivo del mismo negocio. Aplicarlos dos veces no cambia nada. */
    fun apply(changeset: Changeset): ApplyResult {
        if (changeset.businessId != businessId()) {
            return ApplyResult(0, 0, 0, "Los datos son de otro negocio: no se pueden mezclar")
        }
        return db.transactionWithResult { applyRows(changeset) }
            .also { if (it.applied > 0) DataChanges.notifyChanged() }
    }

    /** Este dispositivo tiene datos propios (administrador, documentos o actividad) y no puede unirse a otro negocio. */
    fun hasOwnData(): Boolean =
        count("app_user") > 0 || count("document") > 0 || count("inventory_movement") > 0 || count("audit_log") > 0

    /**
     * «Unirse a un negocio existente»: reemplaza los datos iniciales de este dispositivo por la copia
     * completa del negocio. Solo se permite si aún no tiene datos propios.
     */
    fun joinBusiness(full: Changeset): ApplyResult {
        if (!full.full) return ApplyResult(0, 0, 0, "Para unirse hace falta la copia completa del negocio")
        if (hasOwnData()) return ApplyResult(0, 0, 0, "Este dispositivo ya tiene datos propios y no puede unirse a otro negocio")
        return db.transactionWithResult {
            WIPE_ORDER.forEach { driver.execute(null, "DELETE FROM $it", 0) }
            val result = applyRows(full)
            // Todo lo recibido ya lo tiene el negocio: no hace falta devolverlo
            db.syncQueries.clearOutbox()
            result
        }.also { if (it.ok) DataChanges.notifyChanged() }
    }

    /**
     * Sigue recuperando el negocio por partes: tras [joinBusiness] con la primera página, aplica las siguientes.
     * Como en la primera, lo recibido no se vuelve a mandar (ya lo tiene el negocio).
     */
    fun continueJoin(page: Changeset): ApplyResult {
        if (page.businessId != businessId()) return ApplyResult(0, 0, 0, "Los datos son de otro negocio: no se pueden mezclar")
        return db.transactionWithResult {
            val result = applyRows(page)
            db.syncQueries.clearOutbox()
            result
        }.also { if (it.applied > 0) DataChanges.notifyChanged() }
    }

    private fun applyRows(cs: Changeset): ApplyResult {
        var applied = 0; var skipped = 0; var maxTime = 0L
        val failed = ArrayList<FailedRow>()
        specs.forEach { spec ->
            cs.tables[spec.name]?.forEach { row ->
                maxTime = maxOf(maxTime, (row["updated_at"] ?: row["created_at"] ?: row["at"]) as? Long ?: 0)
                when (val r = applyRow(spec, row)) {
                    RowOutcome.Applied -> applied++
                    RowOutcome.Skipped -> skipped++
                    is RowOutcome.Failed -> failed += FailedRow(spec, row, r.reason)
                }
            }
        }
        // Una fila puede fallar solo porque llegó antes que otra a la que apunta (p. ej. una caja antes
        // que su producto suelto, o sus movimientos antes que la caja): se reintenta con el resto ya aplicado
        val left = retryRows(failed) { applied++ }
        left.forEach { f ->
            db.syncQueries.insertConflict(newId(), f.spec.name, f.row[f.spec.key] as? String ?: "", f.reason, canonical(f.row), cs.fromDevice, clock())
        }
        // Y lo que falló en intercambios anteriores (si ahora ya se puede aplicar, se aplica)
        applied += retryOpenConflicts()
        // Tablas desconocidas (de una versión más nueva de la app) se ignoran sin romper nada
        SyncClock.observe(maxTime)
        db.syncQueries.ensurePeer(cs.fromDevice)
        db.syncQueries.markReceived(cs.toSeq, clock(), cs.fromDevice)
        return ApplyResult(applied, skipped, left.size)
    }

    private class FailedRow(val spec: Spec, val row: Map<String, Any?>, val reason: String)

    /** Reintenta las filas que fallaron mientras alguna se pueda aplicar; devuelve las que siguen fallando. */
    private fun retryRows(failed: List<FailedRow>, onApplied: () -> Unit): List<FailedRow> {
        var pending = failed
        while (pending.isNotEmpty()) {
            val next = pending.mapNotNull { f ->
                when (val r = applyRow(f.spec, f.row)) {
                    is RowOutcome.Failed -> FailedRow(f.spec, f.row, r.reason)
                    RowOutcome.Applied -> { onApplied(); null }
                    RowOutcome.Skipped -> null
                }
            }
            if (next.size == pending.size) return next
            pending = next
        }
        return pending
    }

    /**
     * Vuelve a intentar los cambios recibidos que no se pudieron aplicar (guardados en sync_conflict).
     * Los que ya se aplican (o ya no hace falta aplicar) quedan resueltos. Devuelve cuántos se aplicaron.
     */
    @Suppress("UNCHECKED_CAST")
    fun retryOpenConflicts(): Int {
        val open = db.syncQueries.openConflicts().executeAsList()
        if (open.isEmpty()) return 0
        val bySpec = specs.associateBy { it.name }
        var items = open.mapNotNull { c ->
            val spec = bySpec[c.table_name] ?: return@mapNotNull null
            val row = runCatching { SyncJson.decode(c.payload) as Map<String, Any?> }.getOrNull() ?: return@mapNotNull null
            Triple(c.id, spec, row)
        }.sortedBy { specs.indexOf(it.second) }
        var applied = 0
        while (items.isNotEmpty()) {
            val next = items.filter { (id, spec, row) ->
                when (applyRow(spec, row)) {
                    is RowOutcome.Failed -> true
                    RowOutcome.Applied -> { applied++; db.syncQueries.resolveConflict(clock(), id); false }
                    RowOutcome.Skipped -> { db.syncQueries.resolveConflict(clock(), id); false }
                }
            }
            if (next.size == items.size) break
            items = next
        }
        return applied
    }

    private sealed interface RowOutcome {
        data object Applied : RowOutcome
        data object Skipped : RowOutcome
        data class Failed(val reason: String) : RowOutcome
    }

    private fun applyRow(spec: Spec, remote: Map<String, Any?>): RowOutcome {
        val id = remote[spec.key] as? String ?: return RowOutcome.Skipped
        val local = readRows(spec, "${spec.key} = ?", listOf(id)).firstOrNull()
        val write = when {
            local == null -> true
            spec.kind == Kind.IMMUTABLE -> false
            canonical(local) == canonical(remote) -> false
            spec.kind == Kind.DOCUMENT && rank(remote) != rank(local) -> rank(remote) > rank(local)
            else -> newer(remote, local)
        }
        if (!write) return RowOutcome.Skipped
        // Cada fila en su propio punto de guardado: si falla, se deshace solo esa fila
        driver.execute(null, "SAVEPOINT sync_row", 0)
        return try {
            writeRow(spec, remote, exists = local != null)
            if (spec.name == "inventory_movement") applyStock(remote)
            driver.execute(null, "RELEASE sync_row", 0)
            RowOutcome.Applied
        } catch (e: Exception) {
            driver.execute(null, "ROLLBACK TO sync_row", 0)
            driver.execute(null, "RELEASE sync_row", 0)
            RowOutcome.Failed(e.message ?: e::class.simpleName ?: "Error")
        }
    }

    private fun rank(row: Map<String, Any?>): Int = when (row["status"]) {
        "DRAFT" -> 0; "CONFIRMED" -> 1; "CANCELLED" -> 2; else -> -1
    }

    /** Último cambio gana; en empate decide el contenido, igual en todos los dispositivos. */
    private fun newer(remote: Map<String, Any?>, local: Map<String, Any?>): Boolean {
        val r = remote["updated_at"] as? Long ?: 0
        val l = local["updated_at"] as? Long ?: 0
        return if (r != l) r > l else canonical(remote) > canonical(local)
    }

    private fun writeRow(spec: Spec, row: Map<String, Any?>, exists: Boolean) {
        val cols = columns(spec.name).filter { (name, _) -> row.containsKey(name) }
        val id = row[spec.key]
        if (exists) {
            val set = cols.filter { it.first != spec.key }
            driver.execute(null, "UPDATE ${spec.name} SET ${set.joinToString(", ") { "${it.first} = ?" }} WHERE ${spec.key} = ?", set.size + 1) {
                set.forEachIndexed { i, (name, type) -> bind(i, type, row[name]) }
                bindString(set.size, id as String)
            }
        } else {
            driver.execute(null, "INSERT INTO ${spec.name} (${cols.joinToString(", ") { it.first }}) VALUES (${cols.joinToString(", ") { "?" }})", cols.size) {
                cols.forEachIndexed { i, (name, type) -> bind(i, type, row[name]) }
            }
        }
        if (spec.name == "app_user") {
            // Permisos y áreas del vendedor viajan con su usuario: se reemplazan enteros
            val userId = id as String
            driver.execute(null, "DELETE FROM user_permission WHERE user_id = ?", 1) { bindString(0, userId) }
            driver.execute(null, "DELETE FROM user_location WHERE user_id = ?", 1) { bindString(0, userId) }
            (row[PERMISSIONS] as? List<*>)?.forEach { p ->
                driver.execute(null, "INSERT INTO user_permission(user_id, permission) VALUES (?, ?)", 2) { bindString(0, userId); bindString(1, p as String) }
            }
            (row[LOCATIONS] as? List<*>)?.forEach { loc ->
                driver.execute(null, "INSERT INTO user_location(user_id, location_id) VALUES (?, ?)", 2) { bindString(0, userId); bindString(1, loc as String) }
            }
        }
    }

    /** Un movimiento nuevo cambia las existencias de su ubicación. */
    private fun applyStock(movement: Map<String, Any?>) {
        val product = movement["product_id"] as String
        val location = movement["location_id"] as String
        val delta = movement["qty_delta_milli"] as Long
        val now = clock()
        driver.execute(null, "INSERT OR IGNORE INTO stock(product_id, location_id, qty_milli, updated_at) VALUES (?, ?, 0, ?)", 3) {
            bindString(0, product); bindString(1, location); bindLong(2, now)
        }
        driver.execute(null, "UPDATE stock SET qty_milli = qty_milli + ?, updated_at = ? WHERE product_id = ? AND location_id = ?", 4) {
            bindLong(0, delta); bindLong(1, now); bindString(2, product); bindString(3, location)
        }
    }

    // ------------------------------------------------------------ Lectura genérica

    private val columnCache = HashMap<String, List<Pair<String, String>>>()

    /** Columnas de la tabla y su tipo declarado, leídas del propio esquema. */
    private fun columns(table: String): List<Pair<String, String>> = columnCache.getOrPut(table) {
        driver.executeQuery(null, "PRAGMA table_info($table)", { c ->
            val out = ArrayList<Pair<String, String>>()
            while (c.next().value) out += c.getString(1)!! to (c.getString(2) ?: "").uppercase()
            QueryResult.Value(out)
        }, 0).value
    }

    private fun readRows(spec: Spec, where: String?, args: List<String>): List<Map<String, Any?>> {
        val cols = columns(spec.name)
        val sql = "SELECT ${cols.joinToString(", ") { it.first }} FROM ${spec.name}" +
            (if (where != null) " WHERE $where" else "") + " ORDER BY ${spec.orderBy}"
        val rows = driver.executeQuery(null, sql, { c ->
            val out = ArrayList<Map<String, Any?>>()
            while (c.next().value) out += LinkedHashMap<String, Any?>().also { row ->
                cols.forEachIndexed { i, (name, type) -> row[name] = read(c, i, type) }
            }
            QueryResult.Value(out)
        }, args.size) { args.forEachIndexed { i, a -> bindString(i, a) } }.value
        return if (spec.name == "app_user") rows.map { withUserChildren(it) } else rows
    }

    private fun withUserChildren(user: Map<String, Any?>): Map<String, Any?> {
        val id = user["id"] as String
        fun list(sql: String) = driver.executeQuery(null, sql, { c ->
            val out = ArrayList<String>()
            while (c.next().value) out += c.getString(0)!!
            QueryResult.Value(out.sorted())
        }, 1) { bindString(0, id) }.value
        return LinkedHashMap(user).apply {
            put(PERMISSIONS, list("SELECT permission FROM user_permission WHERE user_id = ?"))
            put(LOCATIONS, list("SELECT location_id FROM user_location WHERE user_id = ?"))
        }
    }

    private fun read(c: SqlCursor, i: Int, type: String): Any? = when {
        type.contains("INT") -> c.getLong(i)
        type.contains("REAL") || type.contains("FLOA") || type.contains("DOUB") -> c.getDouble(i)
        else -> c.getString(i)
    }

    private fun SqlPreparedStatement.bind(i: Int, type: String, v: Any?) {
        when (v) {
            null -> if (type.contains("INT")) bindLong(i, null) else bindString(i, null)
            is Long -> bindLong(i, v)
            is Int -> bindLong(i, v.toLong())
            is Boolean -> bindLong(i, if (v) 1 else 0)
            is Double -> bindDouble(i, v)
            else -> bindString(i, v.toString())
        }
    }

    private fun rowOrder(spec: Spec): Comparator<Map<String, Any?>> = when (spec.name) {
        "category" -> compareBy({ it["parent_id"] != null }, { it["created_at"] as? Long })
        // Los productos sueltos antes que las cajas que se desagregan en ellos (la caja apunta al suelto)
        "product" -> compareBy({ it["unbundle_into_id"] != null }, { it["created_at"] as? Long })
        "device" -> compareBy { it["number"] as? Long }
        "setting", "currency" -> compareBy { it[spec.key] as? String }
        "audit_log" -> compareBy { it["at"] as? Long }
        else -> compareBy { it["created_at"] as? Long }
    }

    /** Texto fijo de una fila (claves ordenadas) para comparar contenidos. */
    private fun canonical(row: Map<String, Any?>): String = SyncJson.encode(row.entries.sortedBy { it.key }.associate { it.key to it.value })

    private fun count(table: String): Long =
        driver.executeQuery(null, "SELECT COUNT(*) FROM $table", { c -> c.next(); QueryResult.Value(c.getLong(0) ?: 0) }, 0).value

    companion object {
        const val KEY_BUSINESS_ID = "business_id"
        private const val PERMISSIONS = "_permissions"
        private const val LOCATIONS = "_locations"

        /** Orden de borrado al unirse a un negocio (hijos antes que padres). */
        private val WIPE_ORDER = listOf(
            "payroll_line", "payroll", "staff_charge", "staff_advance", "staff_attendance", "staff_profile",
            "user_permission", "user_location", "stock", "payment", "cost_change", "document_line", "stock_count_line", "stock_count", "supply_request_line", "supply_request", "document",
            "purchase_order_line", "purchase_order", "recipe_line", "recipe",
            "customer_payment", "currency_purchase", "cash_session", "exchange_rate", "product", "party", "app_user",
            "adjustment_reason", "unit", "category", "location", "currency", "setting", "device",
            "document_sequence", "sync_conflict", "sync_peer", "sync_outbox",
        )
    }
}
