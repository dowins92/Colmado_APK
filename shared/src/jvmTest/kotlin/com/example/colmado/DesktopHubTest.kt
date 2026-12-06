package com.example.colmado

import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationsService
import com.example.colmado.data.SampleData
import com.example.colmado.data.SalesService
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncGuest
import com.example.colmado.data.SyncHost
import com.example.colmado.data.SyncProtocol
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.sync.MiniHttpServer
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * El PC como centro del negocio, por red de verdad: el servidor del PC escucha en este equipo y
 * un «móvil» se une a la tienda, vende y sincroniza por HTTP (como harán los móviles por la Wi-Fi).
 */
class DesktopHubTest {
    @Test
    fun unMovilSeUneAlPcYSusVentasLlegan() {
        // El PC con los datos del negocio
        val pcCode = "CLM-PC00-0000-0000-0000"
        val pc = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(pc, pcCode)
        val admin = UserService(pc, pcCode).createAdmin("Ana", "1234")
        SampleData.load(pc, pcCode, admin).getOrThrow()
        val pcEngine = SyncEngine(pc, pcCode).also { it.ensureSelf("PC de la tienda") }
        val token = SyncProtocol.newToken()
        val host = SyncHost(pcEngine, token, sleep = { Thread.sleep(it) })
        val port = 18765
        val server = MiniHttpServer(port) { op, body -> host.handle(op, body) }
        server.start()
        try {
            val invite = ShopInvite(null, null, listOf("127.0.0.1"), port, token, pcEngine.businessId(), pcCode, null)
            val transport = { op: String, body: ByteArray ->
                val conn = URL("http://127.0.0.1:$port/$op").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"; conn.doOutput = true; conn.connectTimeout = 5_000; conn.readTimeout = 30_000
                conn.outputStream.use { it.write(body) }
                assertEquals(200, conn.responseCode)
                conn.inputStream.use { it.readBytes() }
            }
            // Un móvil nuevo importa los datos del PC
            val phoneCode = "CLM-MOVL-0000-0000-0000"
            val phone = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
            DatabaseSeeder.ensureDefaults(phone, phoneCode)
            val phoneEngine = SyncEngine(phone, phoneCode)
            val guest = SyncGuest(phoneEngine, phoneCode, invite, transport = transport)
            assertTrue(guest.join("Móvil de venta").ok)
            assertEquals(pcEngine.businessId(), phoneEngine.businessId())

            // Vende en el móvil y sincroniza: la venta llega al PC
            val area = OperationsService(phone, phoneCode).locations().first { it.kind == "SALES_AREA" }.id
            CashService(phone, phoneCode).open(area, 0, admin)
            val vm = MostradorViewModel(MostradorStore(phone, phoneCode, area, "Área"), admin)
            vm.onBarcode("7501000002")
            vm.receivedText = "150"
            vm.charge()
            val summary = guest.sync()
            assertTrue(summary.ok, summary.error)
            assertEquals(1, SalesService(pc, pcCode).sales(0, Long.MAX_VALUE).size)
            assertTrue(host.lastContact.containsKey(phoneCode))
        } finally {
            server.stop()
        }
    }
}
