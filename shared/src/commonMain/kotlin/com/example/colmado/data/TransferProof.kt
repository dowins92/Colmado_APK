package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/**
 * Comprobante de un pago por transferencia: el código que da la aplicación del banco
 * (Transfermóvil, EnZona…) a quien transfiere y el teléfono desde el que transfirió.
 * Los dos son obligatorios, para poder comprobar cada cobro con el banco.
 */
object TransferProof {
    /** Código limpio (sin espacios, en mayúsculas), o null si no parece un código válido. */
    fun code(text: String?): String? {
        val c = text.orEmpty().filterNot { it.isWhitespace() }.uppercase()
        return c.takeIf { it.length in 4..40 && it.all { ch -> ch.isLetterOrDigit() || ch == '-' } }
    }

    /** Móvil cubano de 8 cifras (acepta +53 delante), o null si no es válido. */
    fun phone(text: String?): String? {
        var d = text.orEmpty().filter { it.isDigit() }
        if (d.length == 10 && d.startsWith("53")) d = d.drop(2)
        return d.takeIf { it.length == 8 && (it[0] == '5' || it[0] == '6') }
    }

    /** Error a mostrar si faltan los datos o el código ya se cobró; null si todo está bien. */
    fun check(db: ColmadoDatabase, code: String?, phone: String?): String? {
        if (code.isNullOrBlank()) return "Escribe el código de la transferencia que le llegó al cliente"
        val c = code(code) ?: return "El código de la transferencia no es válido"
        if (phone.isNullOrBlank()) return "Escribe el teléfono desde el que se hizo la transferencia"
        phone(phone) ?: return "El teléfono debe ser un móvil de 8 cifras (5xxxxxxx)"
        if (db.documentsQueries.transferCodeUsed(c).executeAsOne() > 0) return "Esa transferencia ($c) ya se cobró antes"
        return null
    }
}
