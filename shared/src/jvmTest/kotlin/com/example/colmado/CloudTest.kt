package com.example.colmado

import com.example.colmado.data.CloudNet
import com.example.colmado.data.CloudService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.SampleData
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncJson
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * La app con Colmado en la nube de verdad: enlazar, sincronizar en los dos sentidos y recuperar el
 * negocio en un equipo vacío. Necesita la API corriendo (COLMADO_CLOUD_URL) y la licencia real de este
 * PC en ~/.colmado/licencia.lic; si falta algo, la prueba no hace nada.
 */
class CloudTest {
    private val url = System.getenv("COLMADO_CLOUD_URL")
    private val licenseFile = File(System.getProperty("user.home"), ".colmado/licencia.lic")

    @Test
    fun enlazarSincronizarYRecuperarDesdeLaNube() {
        if (url.isNullOrBlank() || !licenseFile.isFile) return
        val license = licenseFile.readText()
        val code = com.example.colmado.licensing.LicenseCodec.decode(license)?.first
            ?.let { com.example.colmado.licensing.LicenseCodec.parsePayload(it) }?.deviceCode ?: return

        // El negocio en el PC
        val pc = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(pc, code)
        val admin = UserService(pc, code).createAdmin("Ana", "1234")
        SampleData.load(pc, code, admin).getOrThrow()
        val cloud = CloudService(pc, code, "PC de prueba", { license })

        // La dueña crea su cuenta y enlaza el negocio: sube la copia completa
        val email = "app-${UUID.randomUUID()}@prueba.local"
        val token = cloud.login(url, email, "clave-de-prueba-1", createAccount = true, name = "Ana")
        val rows = cloud.link(url, token, "Colmado de prueba", admin)
        assertTrue(rows > 50, "la nube guardó $rows filas")
        assertEquals(CloudService.normalize(url), cloud.url())
        assertTrue(cloud.sync().ok)
        // Este equipo conserva su número en el negocio; la nube es un equipo más
        val devices = SyncEngine(pc, code).devices().associate { it.code to it.number }
        assertEquals(1L, devices[code])
        assertEquals(2L, devices[CloudService.HUB_CODE])

        // Desde la web se crea un producto: llega al PC en el siguiente intercambio
        val business = SyncEngine(pc, code).businessId()
        val unit = pc.catalogQueries.selectUnits().executeAsList().first().id
        val body = SyncJson.encode(mapOf("name" to "Producto de la web", "unitId" to unit, "costCents" to 0L, "priceCents" to 5000L, "minStockMilli" to 0L))
        val r = CloudNet.request("POST", "${cloud.url()}/businesses/$business/products", body.encodeToByteArray(), "application/json", token)
        assertEquals(201, r.status, r.body.decodeToString())
        val s = cloud.sync()
        assertTrue(s.ok && s.received >= 1, "recibidos ${s.received}: ${s.error}")
        assertTrue(pc.catalogQueries.productsFull().executeAsList().any { it.name == "Producto de la web" })

        // Se rompe el equipo: uno vacío recupera el negocio desde la nube y sigue sincronizando
        val fresh = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(fresh, code)
        val restored = CloudService(fresh, code, "PC nuevo", { license })
        val list = restored.businesses(url, token)
        assertEquals(listOf(business), list.map { it.id })
        val result = restored.restore(url, token, business, null)
        assertTrue(result.ok, result.error)
        assertEquals(
            pc.catalogQueries.productsFull().executeAsList().map { it.id }.sorted(),
            fresh.catalogQueries.productsFull().executeAsList().map { it.id }.sorted(),
        )
        assertTrue(UserService(fresh, code).hasAdmin())
        assertEquals(CloudService.normalize(url), restored.url())
        assertTrue(restored.backups(url, token, business).isNotEmpty())
        assertTrue(restored.sync().ok)
    }
}
