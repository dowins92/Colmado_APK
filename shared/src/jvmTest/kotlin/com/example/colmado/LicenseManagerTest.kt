package com.example.colmado

import com.example.colmado.licensing.Dates
import com.example.colmado.licensing.DeviceCode
import com.example.colmado.licensing.License
import com.example.colmado.licensing.LicenseCheck
import com.example.colmado.licensing.LicenseManager
import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicenseSigner
import com.example.colmado.licensing.LicenseState
import com.example.colmado.platform.InMemoryLicenseStore
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LicenseManagerTest {
    private val keys = LicenseSigner.generateKeyPair()
    private val device = DeviceCode.fromHash(ByteArray(32) { (it * 3).toByte() })
    private var today = "2027-01-10"

    private fun licenseText(expires: String = "2027-12-31", dev: String = device) = LicenseSigner.sign(
        License("LIC-TEST-0001", dev, "Colmado Prueba", "", "2027-01-01", expires, setOf(LicenseModule.Venta)),
        LicenseSigner.privateKey(keys.privateKeyBase64),
    )

    private fun manager(store: InMemoryLicenseStore) = LicenseManager(store, device, { today }, keys.publicKeyBase64)

    @Test
    fun sinLicenciaPideActivar() {
        assertEquals(LicenseState.NotActivated, manager(InMemoryLicenseStore()).evaluate())
    }

    @Test
    fun activarGuardaYQuedaActiva() {
        val store = InMemoryLicenseStore()
        assertIs<LicenseCheck.Valid>(manager(store).activate(licenseText()))
        // Simula cerrar y volver a abrir la app: un gestor nuevo con el mismo almacén
        val state = manager(store).evaluate()
        assertIs<LicenseState.Active>(state)
        assertEquals(355, state.daysLeft)
    }

    @Test
    fun noGuardaLicenciasInvalidas() {
        val store = InMemoryLicenseStore()
        val other = DeviceCode.fromHash(ByteArray(32) { 7 })
        assertIs<LicenseCheck.WrongDevice>(manager(store).activate(licenseText(dev = other)))
        assertIs<LicenseCheck.Expired>(manager(store).activate(licenseText(expires = "2027-01-01")))
        assertNull(store.loadLicenseText())
    }

    @Test
    fun avisaCuandoQuedanPocosDias() {
        val store = InMemoryLicenseStore(licenseText(expires = "2027-01-20"))
        val state = manager(store).evaluate()
        assertIs<LicenseState.Active>(state)
        assertEquals(10, state.daysLeft)
        assertTrue(state.expiringSoon)
    }

    @Test
    fun alVencerPasaASoloLectura() {
        val store = InMemoryLicenseStore(licenseText(expires = "2027-12-31"))
        today = "2028-01-01"
        assertIs<LicenseState.Expired>(manager(store).evaluate())
    }

    @Test
    fun detectaRelojAtrasado() {
        val store = InMemoryLicenseStore(licenseText(expires = "2027-02-01"))
        today = "2027-03-15"
        assertIs<LicenseState.Expired>(manager(store).evaluate())
        // El usuario atrasa el reloj para "revivir" la licencia
        today = "2027-01-20"
        assertIs<LicenseState.ClockTampered>(manager(store).evaluate())
        // Al poner la fecha correcta, vuelve el estado real
        today = "2027-03-16"
        assertIs<LicenseState.Expired>(manager(store).evaluate())
    }

    @Test
    fun toleraUnDiaPorZonaHoraria() {
        val store = InMemoryLicenseStore(licenseText(), lastSeen = "2027-01-10")
        today = "2027-01-09"
        assertIs<LicenseState.Active>(manager(store).evaluate())
    }

    @Test
    fun fechasCoincidenConJavaTime() {
        listOf("1970-01-01", "2000-02-29", "2026-12-04", "2027-03-01", "2100-12-31").forEach {
            assertEquals(LocalDate.parse(it).toEpochDay(), Dates.toEpochDay(it), it)
        }
        assertEquals("4 de diciembre de 2027", Dates.format("2027-12-04"))
    }
}
