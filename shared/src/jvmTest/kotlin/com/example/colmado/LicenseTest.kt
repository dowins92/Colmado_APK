package com.example.colmado

import com.example.colmado.licensing.DeviceCode
import com.example.colmado.licensing.License
import com.example.colmado.licensing.LicenseCheck
import com.example.colmado.licensing.LicenseCodec
import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicenseSigner
import com.example.colmado.licensing.LicenseVerifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LicenseTest {
    private val keys = LicenseSigner.generateKeyPair()
    private val device = DeviceCode.fromHash(ByteArray(32) { it.toByte() })
    private val license = License(
        serial = LicenseSigner.newSerial(),
        deviceCode = device,
        business = "Colmado La Esquina",
        contact = "809-555-0101",
        issuedOn = "2026-12-04",
        expiresOn = "2027-12-04",
        modules = setOf(LicenseModule.Venta, LicenseModule.Almacen),
    )
    private val text = LicenseSigner.sign(license, LicenseSigner.privateKey(keys.privateKeyBase64))

    private fun check(t: String = text, dev: String = device, today: String = "2027-01-15", key: String = keys.publicKeyBase64) =
        LicenseVerifier.check(t, dev, today, key)

    @Test
    fun licenciaValida() {
        val result = check()
        assertIs<LicenseCheck.Valid>(result)
        assertEquals(license, result.license)
        assertTrue(text.startsWith(LicenseCodec.HEADER))
    }

    @Test
    fun valeHastaElUltimoDiaIncluido() {
        assertIs<LicenseCheck.Valid>(check(today = "2027-12-04"))
        assertIs<LicenseCheck.Expired>(check(today = "2027-12-05"))
    }

    @Test
    fun rechazaOtroDispositivo() {
        val other = DeviceCode.fromHash(ByteArray(32) { (it + 1).toByte() })
        assertIs<LicenseCheck.WrongDevice>(check(dev = other))
    }

    @Test
    fun rechazaContenidoManipulado() {
        // Se reescribe la fecha de expiración dentro del contenido, conservando la firma original
        val (payload, signature) = LicenseCodec.decode(text)!!
        val forged = payload.decodeToString().replace("expira=2027-12-04", "expira=2099-12-31").encodeToByteArray()
        assertIs<LicenseCheck.BadSignature>(check(t = LicenseCodec.encode(forged, signature)))
    }

    @Test
    fun rechazaFirmaDeOtraClave() {
        val otherKeys = LicenseSigner.generateKeyPair()
        assertIs<LicenseCheck.BadSignature>(check(key = otherKeys.publicKeyBase64))
    }

    @Test
    fun toleraEspaciosAlPegar() {
        val pasted = "  " + text.replace("\n", "\r\n   ") + "\n\n"
        assertIs<LicenseCheck.Valid>(check(t = pasted))
    }

    @Test
    fun rechazaTextoCualquiera() {
        assertIs<LicenseCheck.InvalidFormat>(check(t = "LICENCIA-DE-PRUEBA"))
    }
}
