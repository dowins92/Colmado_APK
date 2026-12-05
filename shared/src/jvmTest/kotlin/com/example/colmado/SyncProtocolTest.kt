package com.example.colmado

import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.LocationService
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncAuthException
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncGuest
import com.example.colmado.data.SyncHost
import com.example.colmado.data.SyncProtocol
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.data.newId
import com.example.colmado.data.nowMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Protocolo entre el móvil de la dueña (SyncHost) y el de la vendedora (SyncGuest), sin red. */
class SyncProtocolTest {
    private class Phone(val code: String) {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()).also { DatabaseSeeder.ensureDefaults(it, code) }
        val users = UserService(db, code)
        val inventory = InventoryService(db, code)
        val sync = SyncEngine(db, code)
        val area get() = LocationService(db, code).all().first { it.kind == "SALES_AREA" }.id
        val central get() = LocationService(db, code).all().first { it.kind == "CENTRAL" }.id
    }

    private val owner = Phone("CLM-DUENA")
    private val seller = Phone("CLM-VENDEDORA")
    private val token = SyncProtocol.newToken()
    private val host = SyncHost(owner.sync, token)
    private val invite = ShopInvite("DIRECT-Colmado", "clave123", listOf("192.168.49.1"), SyncProtocol.PORT, token, owner.sync.businessId(), owner.code)
    private val guest = SyncGuest(seller.sync, seller.code, invite) { op, body -> host.handle(op, body) }

    @Test
    fun laInvitacionDelQrIdaYVuelta() {
        assertEquals(invite, ShopInvite.parse(invite.toQr()))
        assertNull(ShopInvite.parse("https://ejemplo.com"))
        assertNull(ShopInvite.parse(ShopInvite.PREFIX + "{roto"))
    }

    @Test
    fun unirseVenderYActualizarEnLosDosSentidos() {
        val admin = owner.users.createAdmin("Ana", "1234")
        val luis = owner.users.createSeller("Luis", "5678", setOf(SellerPermission.SUSPEND_SALE), setOf(owner.area))
        val unit = WarehouseSettings(owner.db, owner.code).units().first().id
        val refresco = newId()
        owner.db.catalogQueries.insertProduct(refresco, "Refresco", null, unit, null, 100, 150, 0, null, 0, null, nowMillis(), nowMillis(), owner.code)
        owner.inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(refresco, Qty.units(20))), toLocationId = owner.area))

        // Se une: recibe todo y su número de dispositivo
        val join = guest.join("Móvil de Luis")
        assertTrue(join.ok, join.error)
        assertNotNull(seller.users.login(luis, "5678"))
        assertEquals(2, seller.sync.deviceNumber())
        assertEquals(Qty.units(20), seller.inventory.stockOf(refresco, seller.area))
        assertTrue(seller.code in host.lastContact)

        // La vendedora vende y sincroniza: la venta llega a la dueña
        val sale = seller.inventory.post(DocumentInput(DocumentType.SALE, luis, listOf(LineInput(refresco, Qty.units(4), unitPriceCents = 150)), fromLocationId = seller.area))
        assertTrue(sale is PostResult.Posted)
        val first = guest.sync()
        assertTrue(first.ok, first.error)
        assertEquals(Qty.units(16), owner.inventory.stockOf(refresco, owner.area))

        // La dueña da salida de más mercancía; la vendedora la recibe
        owner.inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(refresco, Qty.units(10))), toLocationId = owner.central))
        owner.inventory.post(DocumentInput(DocumentType.ISSUE, admin, listOf(LineInput(refresco, Qty.units(10))), fromLocationId = owner.central, toLocationId = owner.area))
        assertTrue(guest.waitForHost(0) > seller.sync.receivedFrom(owner.code)) // hay cambios: responde al momento
        val second = guest.sync()
        assertTrue(second.ok, second.error)
        assertTrue(second.received > 0)
        assertEquals(Qty.units(26), seller.inventory.stockOf(refresco, seller.area))

        // Sin cambios nuevos, un intercambio más no aplica nada
        assertEquals(0, guest.sync().received)
    }

    @Test
    fun sinElTokenDelQrNoSeEntra() {
        owner.users.createAdmin("Ana", "1234")
        val impostor = SyncGuest(seller.sync, seller.code, invite.copy(token = SyncProtocol.newToken())) { op, body -> host.handle(op, body) }
        assertFailsWith<SyncAuthException> { impostor.join("Intruso") }
    }

    @Test
    fun unMovilNoUnidoNoPuedeSincronizar() {
        owner.users.createAdmin("Ana", "1234")
        val summary = guest.sync()
        assertTrue(!summary.ok)
    }
}
