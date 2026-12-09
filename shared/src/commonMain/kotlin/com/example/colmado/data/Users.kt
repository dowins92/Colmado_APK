package com.example.colmado.data

import com.example.colmado.db.App_user
import com.example.colmado.db.ColmadoDatabase

/** Hash de PIN con sal (PBKDF2). Nunca se guarda el PIN. */
expect object PinHasher {
    fun newSalt(): String
    fun hash(pin: String, salt: String): String
}

/** ADMIN: acceso a todo. SELLER: vendedor del Área de Venta. PRODUCER: elaborador (v12), produce en su área de elaboración. */
enum class UserRole(val label: String) { ADMIN("Administrador"), SELLER("Vendedor"), PRODUCER("Elaborador") }

/** Nombre del rol para mostrar («Administrador», «Vendedor», «Elaborador»). */
fun roleLabel(role: String): String = UserRole.entries.firstOrNull { it.name == role }?.label ?: role

/**
 * Acciones que el administrador puede dar a cada vendedor dentro del Área de Venta.
 * Vender siempre está permitido; el resto depende de estos permisos.
 */
enum class SellerPermission(val label: String) {
    APPLY_DISCOUNT("Aplicar descuentos"),
    SUSPEND_SALE("Poner ventas en espera"),
    FOREIGN_CURRENCY("Cobrar en otras monedas"),
    BUY_CURRENCY("Comprar divisas (USD, EUR…)"),
    RETURNS("Registrar devoluciones (devuelve dinero)"),
    SELL_ON_CREDIT("Vender fiado a clientes"),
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
        permissions: Set<SellerPermission> = setOf(SellerPermission.SUSPEND_SALE),
        locationIds: Set<String> = emptySet(),
    ): String = db.transactionWithResult {
        val id = createUser(name, pin, UserRole.SELLER)
        permissions.forEach { db.usersQueries.grantPermission(id, it.name) }
        locationIds.forEach { db.usersQueries.assignLocation(id, it) }
        id
    }

    /**
     * Elaborador: trabaja en una o varias áreas de elaboración (las elige al entrar, como el vendedor
     * su área de venta). No tiene permisos del Mostrador.
     */
    fun createProducer(name: String, pin: String, locationIds: Set<String> = emptySet()): String = db.transactionWithResult {
        val id = createUser(name, pin, UserRole.PRODUCER)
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

    /**
     * Áreas en las que trabaja el usuario y que elige al entrar: las de venta para el administrador
     * (todas) y el vendedor (las suyas); las de elaboración para el elaborador.
     */
    fun salesAreasOf(user: App_user): List<com.example.colmado.db.Location> = when (user.role) {
        UserRole.ADMIN.name -> db.locationsQueries.selectByKind("SALES_AREA").executeAsList()
        UserRole.PRODUCER.name -> db.usersQueries.locationsOf(user.id).executeAsList().filter { it.kind == "PRODUCTION" }
        else -> db.usersQueries.locationsOf(user.id).executeAsList().filter { it.kind == "SALES_AREA" }
    }

    /** Deja constancia en la auditoría (inicios y cierres de sesión, etc.). */
    fun audit(userId: String?, action: String, details: String? = null) {
        db.auditQueries.insert(newId(), clock(), userId, action, "app_user", userId, details, deviceCode)
    }

    // ---- Gestión de vendedores (solo el administrador) ----

    /** Vendedores y elaboradores (todos menos el administrador). */
    fun sellers(): List<App_user> = db.usersQueries.selectSellers().executeAsList()

    fun admins(): List<App_user> = db.usersQueries.selectAdmin().executeAsList()

    /** Hora del último inicio de sesión del usuario, o null si nunca entró. */
    fun lastLogin(userId: String): Long? = db.auditQueries.lastLoginOf(userId).executeAsOne().at

    fun rename(userId: String, name: String, adminId: String): String? {
        if (name.isBlank()) return "El nombre es obligatorio"
        db.usersQueries.updateName(name.trim(), clock(), userId)
        audit(adminId, "USER_RENAMED", name.trim(), entityId = userId)
        return null
    }

    /** Deja los permisos del vendedor exactamente como [permissions]. */
    fun setPermissions(sellerId: String, permissions: Set<SellerPermission>, adminId: String) = db.transaction {
        val current = db.usersQueries.permissionsOf(sellerId).executeAsList().toSet()
        val wanted = permissions.map { it.name }.toSet()
        (current - wanted).forEach { db.usersQueries.revokePermission(sellerId, it) }
        (wanted - current).forEach { db.usersQueries.grantPermission(sellerId, it) }
        db.usersQueries.touch(clock(), sellerId)
        audit(adminId, "PERMISSIONS_CHANGED", wanted.sorted().joinToString(","), entityId = sellerId)
    }

    fun setLocations(sellerId: String, locationIds: Set<String>, adminId: String) = db.transaction {
        val current = db.usersQueries.locationsOf(sellerId).executeAsList().map { it.id }.toSet()
        (current - locationIds).forEach { db.usersQueries.unassignLocation(sellerId, it) }
        (locationIds - current).forEach { db.usersQueries.assignLocation(sellerId, it) }
        db.usersQueries.touch(clock(), sellerId)
        audit(adminId, "AREAS_CHANGED", locationIds.size.toString(), entityId = sellerId)
    }

    /** El administrador asigna un PIN nuevo a un vendedor que lo olvidó. */
    fun resetPin(sellerId: String, newPin: String, adminId: String): String? = try {
        changePin(sellerId, newPin)
        audit(adminId, "PIN_RESET", null, entityId = sellerId)
        null
    } catch (e: UserException) {
        e.message
    }

    /** Desactivar no borra nada: el vendedor no puede entrar, pero su historial se conserva. */
    fun setActive(sellerId: String, active: Boolean, adminId: String) {
        db.usersQueries.setActive(if (active) 1 else 0, clock(), sellerId)
        audit(adminId, if (active) "USER_ENABLED" else "USER_DISABLED", null, entityId = sellerId)
    }

    /** Todos los vendedores (también los desactivados) para la pantalla de gestión. */
    fun permissionNamesOf(userId: String): Set<SellerPermission> =
        db.usersQueries.permissionsOf(userId).executeAsList().mapNotNull { p -> SellerPermission.entries.firstOrNull { it.name == p } }.toSet()

    fun locationIdsOf(userId: String): Set<String> = db.usersQueries.locationsOf(userId).executeAsList().map { it.id }.toSet()

    private fun audit(userId: String?, action: String, details: String?, entityId: String?) {
        db.auditQueries.insert(newId(), clock(), userId, action, "app_user", entityId, details, deviceCode)
    }

    /** Cambio de PIN por el propio usuario: exige el PIN actual. Devuelve un error o null. */
    fun changeOwnPin(userId: String, currentPin: String, newPin: String): String? {
        if (login(userId, currentPin) == null) return "El PIN actual no es correcto"
        return try {
            changePin(userId, newPin)
            audit(userId, "PIN_CHANGED")
            null
        } catch (e: UserException) {
            e.message
        }
    }

    fun changePin(userId: String, newPin: String) {
        validatePin(newPin)
        val salt = PinHasher.newSalt()
        db.usersQueries.updatePin(PinHasher.hash(newPin, salt), salt, clock(), userId)
    }

    fun permissionsOf(user: App_user): Set<SellerPermission> =
        if (user.role == UserRole.ADMIN.name) SellerPermission.entries.toSet()
        else if (user.role == UserRole.PRODUCER.name) emptySet()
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
        // Nomencladores básicos: unidades, categorías y motivos de ajuste
        WarehouseSettings.seedDefaults(db, deviceCode, now)
        // Identidad del negocio: solo se sincronizan dispositivos del mismo negocio
        if (db.settingsQueries.get(SyncEngine.KEY_BUSINESS_ID).executeAsOneOrNull() == null) {
            db.settingsQueries.put(SyncEngine.KEY_BUSINESS_ID, newId(), now)
        }
        if (db.locationsQueries.selectByKind("CENTRAL").executeAsList().isEmpty()) {
            db.locationsQueries.insert(newId(), "Almacén central", "CENTRAL", now, now, deviceCode)
        }
        if (db.locationsQueries.selectByKind("SALES_AREA").executeAsList().isEmpty()) {
            db.locationsQueries.insert(newId(), "Área de venta 1", "SALES_AREA", now, now, deviceCode)
        }
        // Moneda base inicial: el administrador puede cambiar su nombre y símbolo y añadir otras
        if (db.currenciesQueries.selectBase().executeAsOneOrNull() == null) {
            db.currenciesQueries.insertCurrency("CUP", "Peso cubano", "$", 1, now, now, deviceCode)
        }
    }
}
