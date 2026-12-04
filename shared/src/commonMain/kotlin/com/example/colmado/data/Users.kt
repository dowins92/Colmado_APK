package com.example.colmado.data

import com.example.colmado.db.App_user
import com.example.colmado.db.ColmadoDatabase

/** Hash de PIN con sal (PBKDF2). Nunca se guarda el PIN. */
expect object PinHasher {
    fun newSalt(): String
    fun hash(pin: String, salt: String): String
}

enum class UserRole { ADMIN, SELLER }

/** Permisos que el administrador puede dar a cada vendedor dentro de Ventas. */
enum class SellerPermission(val label: String) {
    SELL("Vender en el mostrador"),
    APPLY_DISCOUNT("Aplicar descuentos"),
    RETURNS("Registrar devoluciones"),
    SALES_HISTORY("Ver ventas realizadas"),
    CUSTOMERS("Gestionar clientes"),
    CASH_CLOSE("Abrir y cerrar caja"),
    REPORTS("Ver reportes de ventas"),
    CANCEL_SALE("Anular ventas"),
}

class UserException(message: String) : Exception(message)

/** Reglas de usuarios: un único administrador; vendedores con permisos por vendedor; PIN de 4 a 6 dígitos. */
class UserService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun hasAdmin(): Boolean = db.usersQueries.adminCount().executeAsOne() > 0

    /** Se llama justo después de activar la licencia. Falla si ya existe un administrador. */
    fun createAdmin(name: String, pin: String): String {
        if (hasAdmin()) throw UserException("Ya existe un administrador")
        return createUser(name, pin, UserRole.ADMIN)
    }

    fun createSeller(
        name: String,
        pin: String,
        permissions: Set<SellerPermission> = setOf(SellerPermission.SELL),
        locationIds: Set<String> = emptySet(),
    ): String = db.transactionWithResult {
        val id = createUser(name, pin, UserRole.SELLER)
        permissions.forEach { db.usersQueries.grantPermission(id, it.name) }
        locationIds.forEach { db.usersQueries.assignLocation(id, it) }
        id
    }

    /** Devuelve el usuario si el PIN es correcto y está activo. */
    fun login(userId: String, pin: String): App_user? {
        val user = db.usersQueries.selectById(userId).executeAsOneOrNull() ?: return null
        if (user.deleted_at != null || user.active == 0L) return null
        return if (PinHasher.hash(pin, user.pin_salt) == user.pin_hash) user else null
    }

    /** Usuarios que aparecen en la pantalla de inicio de sesión. */
    fun loginList(): List<App_user> = db.usersQueries.selectForLogin().executeAsList()

    /** Áreas de venta del usuario: el administrador puede trabajar en todas. */
    fun salesAreasOf(user: App_user): List<com.example.colmado.db.Location> =
        if (user.role == UserRole.ADMIN.name) db.locationsQueries.selectByKind("SALES_AREA").executeAsList()
        else db.usersQueries.locationsOf(user.id).executeAsList().filter { it.kind == "SALES_AREA" }

    /** Deja constancia en la auditoría (inicios y cierres de sesión, etc.). */
    fun audit(userId: String?, action: String, details: String? = null) {
        db.auditQueries.insert(newId(), clock(), userId, action, "app_user", userId, details, deviceCode)
    }

    fun changePin(userId: String, newPin: String) {
        validatePin(newPin)
        val salt = PinHasher.newSalt()
        db.usersQueries.updatePin(PinHasher.hash(newPin, salt), salt, clock(), userId)
    }

    fun permissionsOf(user: App_user): Set<SellerPermission> =
        if (user.role == UserRole.ADMIN.name) SellerPermission.entries.toSet()
        else db.usersQueries.permissionsOf(user.id).executeAsList()
            .mapNotNull { p -> SellerPermission.entries.firstOrNull { it.name == p } }.toSet()

    private fun createUser(name: String, pin: String, role: UserRole): String {
        if (name.isBlank()) throw UserException("El nombre es obligatorio")
        validatePin(pin)
        val id = newId()
        val salt = PinHasher.newSalt()
        val now = clock()
        db.usersQueries.insert(id, name.trim(), role.name, PinHasher.hash(pin, salt), salt, now, now, deviceCode)
        return id
    }

    private fun validatePin(pin: String) {
        if (pin.length !in 4..6 || !pin.all { it.isDigit() }) throw UserException("El PIN debe tener entre 4 y 6 dígitos")
    }
}

/** Datos mínimos de una instalación nueva: unidades de medida, almacén central y primera área de venta. */
object DatabaseSeeder {
    fun ensureDefaults(db: ColmadoDatabase, deviceCode: String, now: Long = nowMillis()) = db.transaction {
        if (db.catalogQueries.selectUnits().executeAsList().isEmpty()) {
            listOf(
                Triple("Unidad", "und.", 0L), Triple("Kilogramo", "kg", 1L), Triple("Libra", "lb", 1L),
                Triple("Litro", "L", 1L), Triple("Paquete", "paq.", 0L), Triple("Caja", "caja", 0L),
            ).forEach { (name, abbr, decimals) ->
                db.catalogQueries.insertUnit(newId(), name, abbr, decimals, now, now, deviceCode)
            }
        }
        if (db.locationsQueries.selectByKind("CENTRAL").executeAsList().isEmpty()) {
            db.locationsQueries.insert(newId(), "Almacén central", "CENTRAL", now, now, deviceCode)
        }
        if (db.locationsQueries.selectByKind("SALES_AREA").executeAsList().isEmpty()) {
            db.locationsQueries.insert(newId(), "Área de venta 1", "SALES_AREA", now, now, deviceCode)
        }
    }
}
