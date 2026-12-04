package com.example.colmado.licencias

import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicenseSigner
import java.io.File
import java.security.PrivateKey

/** Licencia ya emitida, tal como se guarda en el registro. */
data class IssuedLicense(
    val serial: String,
    val issuedOn: String,
    val business: String,
    val contact: String,
    val deviceCode: String,
    val expiresOn: String,
    val modules: Set<LicenseModule>,
    val file: String,
)

/**
 * Datos locales del generador, fuera del repositorio:
 * `%USERPROFILE%\.colmado-licencias\` con la clave privada, la pública y el registro de emisiones.
 */
class LicenciasData(val dir: File = File(System.getProperty("user.home"), ".colmado-licencias")) {
    private val privateFile = File(dir, "clave_privada.txt")
    private val publicFile = File(dir, "clave_publica.txt")
    private val registryFile = File(dir, "registro.csv")

    fun hasKeys() = privateFile.isFile && publicFile.isFile

    /** Crea el par de claves solo si no existe (nunca sobrescribe una clave privada). */
    fun createKeysIfMissing(): String {
        if (!hasKeys()) {
            dir.mkdirs()
            val pair = LicenseSigner.generateKeyPair()
            privateFile.writeText(pair.privateKeyBase64)
            publicFile.writeText(pair.publicKeyBase64)
        }
        return publicKey()
    }

    fun publicKey(): String = publicFile.readText().trim()

    fun privateKey(): PrivateKey = LicenseSigner.privateKey(privateFile.readText())

    fun loadRegistry(): List<IssuedLicense> {
        if (!registryFile.isFile) return emptyList()
        return registryFile.readLines().drop(1).mapNotNull { line ->
            val c = line.split(';')
            if (c.size < 8) return@mapNotNull null
            IssuedLicense(
                serial = c[0], issuedOn = c[1], business = c[2], contact = c[3], deviceCode = c[4], expiresOn = c[5],
                modules = c[6].split(',').mapNotNull { n -> LicenseModule.entries.firstOrNull { it.name == n } }.toSet(),
                file = c[7],
            )
        }.sortedByDescending { it.issuedOn + it.serial }
    }

    fun append(entry: IssuedLicense) {
        dir.mkdirs()
        if (!registryFile.isFile) registryFile.writeText("serie;emitida;negocio;contacto;dispositivo;expira;modulos;archivo\n")
        fun clean(s: String) = s.replace(';', ',').replace('\n', ' ')
        registryFile.appendText(
            listOf(
                entry.serial, entry.issuedOn, clean(entry.business), clean(entry.contact), entry.deviceCode,
                entry.expiresOn, entry.modules.joinToString(",") { it.name }, clean(entry.file),
            ).joinToString(";") + "\n"
        )
    }
}
