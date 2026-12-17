package com.example.colmado.licensing

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Módulos que una licencia puede habilitar. */
enum class LicenseModule(val label: String) {
    Venta("Área de Venta"),
    Almacen("Almacén"),
    /** v1.1: Área de Elaboración (fichas de costo y producción); se vende aparte. */
    Elaboracion("Elaboración"),
    /** v1.1: Personal y nómina (forma de pago, faltantes, anticipos y nóminas); se vende aparte. */
    Personal("Personal y nómina"),
}

/**
 * Datos de una licencia de Colmado. Las fechas van en formato ISO "AAAA-MM-DD"
 * (así se comparan como texto y no dependen de librerías de fechas).
 */
data class License(
    val serial: String,
    val deviceCode: String,
    val business: String,
    val contact: String,
    val issuedOn: String,
    val expiresOn: String,
    val modules: Set<LicenseModule>,
    val version: Int = 1,
)

/**
 * Formato del archivo .lic:
 *
 * ```
 * -----BEGIN COLMADO LICENSE-----
 * <base64(contenido)>.<base64(firma ECDSA)>   (en líneas de 64 caracteres)
 * -----END COLMADO LICENSE-----
 * ```
 *
 * El contenido son líneas "clave=valor" en un orden fijo; la firma cubre exactamente esos bytes,
 * así que cambiar cualquier dato (por ejemplo, la fecha de expiración) invalida la licencia.
 */
@OptIn(ExperimentalEncodingApi::class)
object LicenseCodec {
    const val HEADER = "-----BEGIN COLMADO LICENSE-----"
    const val FOOTER = "-----END COLMADO LICENSE-----"

    /** Bytes canónicos que se firman. */
    fun payload(license: License): ByteArray = buildString {
        fun line(key: String, value: String) = append(key).append('=').append(value.replace('\n', ' ').trim()).append('\n')
        line("formato", "colmado-licencia")
        line("version", license.version.toString())
        line("serie", license.serial)
        line("dispositivo", license.deviceCode)
        line("negocio", license.business)
        line("contacto", license.contact)
        line("emitida", license.issuedOn)
        line("expira", license.expiresOn)
        line("modulos", license.modules.sortedBy { it.ordinal }.joinToString(",") { it.name })
    }.encodeToByteArray()

    fun parsePayload(bytes: ByteArray): License? {
        val fields = bytes.decodeToString().lines()
            .filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        if (fields["formato"] != "colmado-licencia") return null
        return License(
            serial = fields["serie"] ?: return null,
            deviceCode = fields["dispositivo"] ?: return null,
            business = fields["negocio"] ?: return null,
            contact = fields["contacto"].orEmpty(),
            issuedOn = fields["emitida"] ?: return null,
            expiresOn = fields["expira"] ?: return null,
            modules = fields["modulos"].orEmpty().split(',').filter { it.isNotBlank() }
                .mapNotNull { name -> LicenseModule.entries.firstOrNull { it.name == name } }.toSet(),
            version = fields["version"]?.toIntOrNull() ?: return null,
        )
    }

    /** Texto completo del archivo .lic. */
    fun encode(payload: ByteArray, signature: ByteArray): String {
        val body = Base64.encode(payload) + "." + Base64.encode(signature)
        return (listOf(HEADER) + body.chunked(64) + FOOTER).joinToString("\n") + "\n"
    }

    /** Separa contenido y firma; tolera espacios y saltos de línea añadidos al copiar y pegar. */
    fun decode(text: String): Pair<ByteArray, ByteArray>? {
        val body = text.replace(HEADER, "").replace(FOOTER, "").filterNot { it.isWhitespace() }
        val parts = body.split('.')
        if (parts.size != 2) return null
        return runCatching { Base64.decode(parts[0]) to Base64.decode(parts[1]) }.getOrNull()
    }
}

/** Comprueba firmas ECDSA P-256 (SHA256withECDSA) con una clave pública X.509 en Base64. */
expect object LicenseSignature {
    fun verify(payload: ByteArray, signature: ByteArray, publicKeyBase64: String): Boolean
}

/** Resultado de verificar una licencia en un dispositivo. */
sealed interface LicenseCheck {
    data class Valid(val license: License) : LicenseCheck
    data class Expired(val license: License) : LicenseCheck
    data class WrongDevice(val license: License) : LicenseCheck
    data object BadSignature : LicenseCheck
    data object InvalidFormat : LicenseCheck
}

object LicenseVerifier {
    /**
     * @param today fecha actual "AAAA-MM-DD" (la app la protege contra retrocesos del reloj).
     * Una licencia vale hasta el final del día [License.expiresOn] incluido.
     */
    fun check(text: String, deviceCode: String, today: String, publicKeyBase64: String = LicensePublicKey.VALUE): LicenseCheck {
        val (payload, signature) = LicenseCodec.decode(text) ?: return LicenseCheck.InvalidFormat
        if (!LicenseSignature.verify(payload, signature, publicKeyBase64)) return LicenseCheck.BadSignature
        val license = LicenseCodec.parsePayload(payload) ?: return LicenseCheck.InvalidFormat
        if (DeviceCode.normalize(license.deviceCode) != DeviceCode.normalize(deviceCode)) return LicenseCheck.WrongDevice(license)
        if (today > license.expiresOn) return LicenseCheck.Expired(license)
        return LicenseCheck.Valid(license)
    }
}
