package com.example.colmado

import com.example.colmado.licensing.DeviceCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeviceCodeTest {
    private val hash = ByteArray(32) { (it * 37 + 11).toByte() }

    @Test
    fun formatoYDigitoDeControl() {
        val code = DeviceCode.fromHash(hash)
        assertTrue(Regex("CLM-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}").matches(code), code)
        assertTrue(DeviceCode.isValid(code))
        assertEquals(code, DeviceCode.fromHash(hash.copyOf()))
    }

    @Test
    fun detectaErroresDeTecleo() {
        val code = DeviceCode.fromHash(hash)
        val i = code.indexOfFirst { it.isDigit() && it != '0' }
        val typo = code.substring(0, i) + (if (code[i] == '9') '8' else code[i] + 1) + code.substring(i + 1)
        assertFalse(DeviceCode.isValid(typo))
    }

    @Test
    fun normalizaLoQueTecleaElUsuario() {
        val code = DeviceCode.fromHash(hash)
        val tecleado = code.lowercase().replace("-", " ").replace('0', 'o')
        assertTrue(DeviceCode.isValid(tecleado))
        assertEquals(code, DeviceCode.normalize(tecleado))
    }
}
