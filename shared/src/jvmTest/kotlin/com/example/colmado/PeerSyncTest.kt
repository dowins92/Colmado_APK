package com.example.colmado

import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.FoundPeer
import com.example.colmado.data.OperationsService
import com.example.colmado.data.PeerSync
import com.example.colmado.data.SalesService
import com.example.colmado.data.SampleData
import com.example.colmado.data.ShopBeacon
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncGuest
import com.example.colmado.data.SyncHost
import com.example.colmado.data.SyncProtocol
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Sincronización total sin códigos: los equipos del mismo negocio se reconocen por la clave del negocio. */
class PeerSyncTest {
    @Test
    fun dosEquiposDelNegocioSeSincronizanSinQr() {
        val pcCode = "CLM-PC00-0000-0000-0001"
        val pc = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(pc, pcCode)
        val admin = UserService(pc, pcCode).createAdmin("Ana", "1234")
        SampleData.load(pc, pcCode, admin).getOrThrow()
        val pcEngine = SyncEngine(pc, pcCode).also { it.ensureSelf("PC de la tienda") }

        // El móvil ya tenía los datos del negocio (se unió una vez, con otra clave de sesión)
        val phoneCode = "CLM-MOVL-0000-0000-0001"
        val phone = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(phone, phoneCode)
        val phoneEngine = SyncEngine(phone, phoneCode)
        val oldToken = SyncProtocol.newToken()
        val oldHost = SyncHost(pcEngine, oldToken)
        val invite = ShopInvite(null, null, listOf("x"), 1, oldToken, pcEngine.businessId(), pcCode)
        assertTrue(SyncGuest(phoneEngine, phoneCode, invite) { op, body -> oldHost.handle(op, body) }.join("Móvil").ok)

        // Los dos derivan la misma clave del negocio
        val secret = assertNotNull(pcEngine.syncSecret())
        assertEquals(secret, phoneEngine.syncSecret())

        // El PC abre la tienda con esa clave y se anuncia; el móvil vende y sincroniza solo
        val host = SyncHost(pcEngine, secret)
        val area = OperationsService(phone, phoneCode).locations().first { it.kind == "SALES_AREA" }.id
        CashService(phone, phoneCode).open(area, 0, admin)
        val vm = MostradorViewModel(MostradorStore(phone, phoneCode, area, "Área"), admin)
        vm.onBarcode("7501000002")
        vm.receivedText = "150"
        vm.charge()

        val sync = PeerSync(phoneEngine, phoneCode, "Móvil") { _, _ -> { op, body -> host.handle(op, body) } }
        assertTrue(sync.ready)
        val found = listOf(
            FoundPeer(ShopBeacon(pcEngine.businessId(), 8765, pcCode), "10.0.0.2"),
            FoundPeer(ShopBeacon("otro-negocio", 8765, "CLM-OTRO"), "10.0.0.3"),
            FoundPeer(ShopBeacon(pcEngine.businessId(), 8765, phoneCode), "10.0.0.4"), // él mismo
        )
        val results = sync.cycle(found)
        assertEquals(1, results.size)
        assertTrue(results.single().summary.ok, results.single().summary.error)
        assertEquals(1, SalesService(pc, pcCode).sales(0, Long.MAX_VALUE).size)
    }

    @Test
    fun unEquipoConOtraClaveNoEntra() {
        val code = "CLM-PC00-0000-0000-0002"
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, code)
        UserService(db, code).createAdmin("Ana", "1234")
        val engine = SyncEngine(db, code).also { it.ensureSelf("PC") }
        val host = SyncHost(engine, SyncProtocol.newToken())
        val other = "CLM-PC00-0000-0000-0003"
        val db2 = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db2, other)
        // Mismo negocio en apariencia, pero sin la clave correcta: rechazado
        val sync = PeerSync(SyncEngine(db, other), other, "Intruso") { _, _ -> { op, body -> host.handle(op, body) } }
        val r = sync.cycle(listOf(FoundPeer(ShopBeacon(engine.businessId(), 8765, code), "10.0.0.2")))
        assertTrue(r.isEmpty() || !r.single().summary.ok)
    }
}
