package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Supply_request

/** Estado de un pedido de materias primas. */
enum class SupplyStatus(val label: String) {
    PENDING("Pendiente"), SERVED("Atendido"), REJECTED("Rechazado"), CANCELLED("Cancelado");

    companion object {
        fun of(value: String) = entries.firstOrNull { it.name == value } ?: PENDING
    }
}

/** Una línea de un pedido, con lo que hay en el almacén elegido para atenderlo. */
data class SupplyLine(val id: String, val productId: String, val name: String, val unit: String, val decimals: Boolean, val qtyMilli: Long)

/**
 * Pedidos de materias primas (v12). El elaborador pide al almacén lo que necesita su área de
 * elaboración; el administrador lo atiende con una salida («Salida a venta o elaboración») desde
 * el almacén que elija, total o parcialmente, o lo rechaza con un motivo. Quien pidió puede
 * cancelarlo mientras siga pendiente.
 */
class SupplyRequestService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)

    /** Pedidos (pendientes primero); [locationId] null = de todas las áreas. */
    fun list(locationId: String? = null, limit: Long = 200): List<Supply_request> =
        db.requestsQueries.requests(locationId, limit).executeAsList()

    fun pending(): List<Supply_request> = db.requestsQueries.pendingRequests().executeAsList()
    fun byId(id: String): Supply_request? = db.requestsQueries.requestById(id).executeAsOneOrNull()

    fun lines(requestId: String): List<SupplyLine> = db.requestsQueries.requestLines(requestId).executeAsList().map {
        SupplyLine(it.id, it.product_id, it.product_name, it.unit_abbr, it.unit_decimals == 1L, it.qty_milli)
    }

    /** «PED-01-0001» (con el número del dispositivo si ya se sincronizó). */
    fun number(r: Supply_request): String {
        val device = db.syncQueries.selectDevice(r.origin_device).executeAsOneOrNull()?.number
        return PREFIX + (device?.let { "-" + it.toString().padStart(2, '0') } ?: "") + "-" + r.number.toString().padStart(4, '0')
    }

    /** El elaborador pide [lines] (producto → cantidad) para su área de elaboración. */
    fun create(locationId: String, lines: List<Pair<String, Long>>, notes: String?, userId: String): Result<String> {
        val loc = operations.locations().firstOrNull { it.id == locationId }
            ?: return Result.failure(IllegalArgumentException("Elige el área de elaboración"))
        if (loc.kind != "PRODUCTION") return Result.failure(IllegalArgumentException("Los pedidos son para un área de elaboración"))
        val wanted = lines.filter { it.second > 0 }
        if (wanted.isEmpty()) return Result.failure(IllegalArgumentException("Añade al menos una materia prima"))
        if (wanted.map { it.first }.toSet().size != wanted.size) return Result.failure(IllegalArgumentException("Hay una materia prima repetida"))
        return db.transactionWithResult {
            val now = clock()
            db.documentsQueries.ensureSequence(SEQUENCE)
            db.documentsQueries.incrementSequence(SEQUENCE)
            val number = db.documentsQueries.currentSequence(SEQUENCE).executeAsOne()
            val id = newId()
            db.requestsQueries.insertRequest(id, number, locationId, notes?.trim()?.ifBlank { null }, userId, now, now, deviceCode)
            wanted.forEachIndexed { i, (productId, qty) ->
                db.requestsQueries.insertRequestLine(newId(), id, (i + 1).toLong(), productId, qty, now, now, deviceCode)
            }
            db.auditQueries.insert(newId(), now, userId, "SUPPLY_REQUESTED", "supply_request", id, loc.name, deviceCode)
            Result.success(id)
        }
    }

    /**
     * El administrador atiende el pedido con una salida desde [fromLocationId] hacia el área que
     * pidió. [quantities]: línea del pedido → cantidad que se envía (0 = no se envía esa línea).
     */
    fun serve(requestId: String, fromLocationId: String, quantities: Map<String, Long>, userId: String): OperationResult {
        val r = byId(requestId) ?: return OperationResult.Failed("El pedido no existe")
        if (r.status != SupplyStatus.PENDING.name) return OperationResult.Failed("Este pedido ya está cerrado")
        if (fromLocationId == r.location_id) return OperationResult.Failed("Elige el almacén desde el que se envía")
        val lines = lines(requestId)
        val sent = lines.mapNotNull { l -> (quantities[l.id] ?: l.qtyMilli).takeIf { it > 0 }?.let { OperationLine(l.productId, it) } }
        if (sent.isEmpty()) return OperationResult.Failed("Indica lo que se envía")
        val result = operations.post(
            DocumentType.ISSUE, userId, sent, fromLocationId = fromLocationId, toLocationId = r.location_id,
            notes = "Pedido ${number(r)}",
        )
        if (result is OperationResult.Done) {
            val now = clock()
            db.transaction {
                db.requestsQueries.answerRequest(SupplyStatus.SERVED.name, userId, now, null, result.documentId, requestId)
                db.auditQueries.insert(newId(), now, userId, "SUPPLY_SERVED", "supply_request", requestId, result.number, deviceCode)
            }
        }
        return result
    }

    /** El administrador rechaza el pedido; el motivo es obligatorio. */
    fun reject(requestId: String, reason: String, userId: String): String? = answer(requestId, SupplyStatus.REJECTED, reason, userId, "SUPPLY_REJECTED")

    /** Quien pidió (o el administrador) lo cancela mientras siga pendiente. */
    fun cancel(requestId: String, userId: String): String? = answer(requestId, SupplyStatus.CANCELLED, null, userId, "SUPPLY_CANCELLED")

    private fun answer(requestId: String, status: SupplyStatus, reason: String?, userId: String, action: String): String? {
        val r = byId(requestId) ?: return "El pedido no existe"
        if (r.status != SupplyStatus.PENDING.name) return "Este pedido ya está cerrado"
        if (status == SupplyStatus.REJECTED && reason.isNullOrBlank()) return "Indica el motivo"
        val now = clock()
        db.transaction {
            db.requestsQueries.answerRequest(status.name, userId, now, reason?.trim(), null, requestId)
            db.auditQueries.insert(newId(), now, userId, action, "supply_request", requestId, reason?.trim(), deviceCode)
        }
        return null
    }

    companion object {
        const val PREFIX = "PED"
        private const val SEQUENCE = "SUPPLY_REQUEST"
    }
}
