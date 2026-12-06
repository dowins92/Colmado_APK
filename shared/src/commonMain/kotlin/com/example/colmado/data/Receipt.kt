package com.example.colmado.data

/** Una fila de importes del comprobante ("Descuento", "-$50.00"). */
data class ReceiptRow(val label: String, val value: String, val strong: Boolean = false)

/** Un producto del comprobante: nombre y "2 und × $150.00", con su importe. */
data class ReceiptItem(val name: String, val detail: String, val amount: String)

/**
 * Comprobante de venta listo para imprimir (impresora térmica) o convertir en imagen. Es el
 * mismo para el Mostrador y para Ventas realizadas.
 */
data class Receipt(
    val business: String?,
    val number: String,
    val date: String,
    val headerLines: List<String>,
    val items: List<ReceiptItem>,
    val rows: List<ReceiptRow>,
    val footer: String = "¡Gracias por su compra!",
    val cancelled: Boolean = false,
) {
    companion object {
        fun money(c: Long): String {
            val abs = if (c < 0) -c else c
            val units = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
            return (if (c < 0) "-" else "") + "$" + units + "." + (abs % 100).toString().padStart(2, '0')
        }

        /** Comprobante de una venta registrada. */
        fun of(sale: SaleRecord, business: String?, formatDate: (Long) -> String): Receipt = Receipt(
            business = business,
            number = sale.number,
            date = formatDate(sale.doc.created_at),
            headerLines = listOf(sale.area, "Atendió: ${sale.seller}"),
            items = sale.lines.map { l ->
                ReceiptItem(l.product_name, "${Quantities.format(l.qty_milli)} ${l.unit_abbr} × ${money(l.unit_price_cents)}", money(l.total_cents))
            },
            rows = buildList {
                if (sale.doc.discount_cents > 0) add(ReceiptRow("Descuento", "-" + money(sale.doc.discount_cents)))
                if (sale.doc.surcharge_cents > 0) add(ReceiptRow("Recargo transferencia", "+" + money(sale.doc.surcharge_cents)))
                add(ReceiptRow("TOTAL", money(sale.doc.total_cents), strong = true))
                sale.payments.forEach { p ->
                    add(ReceiptRow(PaymentLabels.of(p.method), money(p.amount_cents)))
                    p.reference?.takeIf { p.method == "TRANSFER" }?.let { add(ReceiptRow("Código", it)) }
                    p.payer_phone?.takeIf { p.method == "TRANSFER" }?.let { add(ReceiptRow("Teléfono", it)) }
                    p.received_cents?.let { r -> if (r != p.amount_cents) { add(ReceiptRow("Recibido", money(r))); add(ReceiptRow("Cambio", money(p.change_cents ?: 0))) } }
                }
            },
            cancelled = sale.cancelled,
        )
    }
}

/**
 * Comandos ESC/POS para las impresoras térmicas de 58 mm (32 caracteres por línea). Las tildes y
 * la ñ se cambian por letras simples: muchas impresoras baratas no traen la página de códigos
 * del español y imprimirían símbolos raros.
 */
object EscPos {
    const val WIDTH = 32
    private const val ESC: Byte = 0x1B
    private const val GS: Byte = 0x1D

    fun ascii(text: String): String = buildString {
        text.forEach { c ->
            append(
                when (c) {
                    'á', 'à', 'ä', 'â' -> 'a'; 'é', 'è', 'ë', 'ê' -> 'e'; 'í', 'ì', 'ï', 'î' -> 'i'
                    'ó', 'ò', 'ö', 'ô' -> 'o'; 'ú', 'ù', 'ü', 'û' -> 'u'; 'ñ' -> 'n'
                    'Á', 'À', 'Ä', 'Â' -> 'A'; 'É', 'È', 'Ë', 'Ê' -> 'E'; 'Í', 'Ì', 'Ï', 'Î' -> 'I'
                    'Ó', 'Ò', 'Ö', 'Ô' -> 'O'; 'Ú', 'Ù', 'Ü', 'Û' -> 'U'; 'Ñ' -> 'N'
                    '¡', '¿' -> ' '; '×' -> 'x'; '·' -> '-'; '—', '–' -> '-'
                    else -> if (c.code in 32..126 || c == '\n') c else '?'
                }
            )
        }
    }.replace("  ", " ").trim()

    /** Texto a la izquierda y valor a la derecha en una línea de [width] caracteres. */
    fun twoColumns(left: String, right: String, width: Int = WIDTH): String {
        val r = ascii(right)
        val l = ascii(left).take(maxOf(1, width - r.length - 1))
        return l + " ".repeat(maxOf(1, width - l.length - r.length)) + r
    }

    /** Las líneas de texto del comprobante (sin comandos), útiles también para la vista previa. */
    fun lines(receipt: Receipt, width: Int = WIDTH): List<String> = buildList {
        val rule = "-".repeat(width)
        if (receipt.cancelled) add("*** ANULADO ***")
        add("Comprobante ${receipt.number}")
        add(receipt.date)
        receipt.headerLines.forEach { add(ascii(it).take(width)) }
        add(rule)
        receipt.items.forEach { item ->
            ascii(item.name).chunked(width).forEach { add(it) }
            add(twoColumns("  " + item.detail, item.amount, width))
        }
        add(rule)
        receipt.rows.forEach { add(twoColumns(it.label, it.value, width)) }
        add(rule)
    }

    fun bytes(receipt: Receipt): ByteArray {
        val out = ArrayList<Byte>()
        fun cmd(vararg b: Int) = b.forEach { out.add(it.toByte()) }
        fun text(s: String) = ascii(s).encodeToByteArray().forEach { out.add(it) }
        fun line(s: String) { text(s); cmd(0x0A) }

        cmd(ESC.toInt(), 0x40) // reiniciar
        cmd(ESC.toInt(), 0x61, 1) // centrado
        receipt.business?.let { cmd(ESC.toInt(), 0x45, 1); cmd(GS.toInt(), 0x21, 0x11); line(it.take(16)); cmd(GS.toInt(), 0x21, 0); cmd(ESC.toInt(), 0x45, 0) }
        lines(receipt).forEachIndexed { i, l ->
            val isRule = l.isNotEmpty() && l.all { it == '-' }
            if (i > 0 && isRule) cmd(ESC.toInt(), 0x61, 0) // tras la cabecera, a la izquierda
            val strong = receipt.rows.any { it.strong && l.startsWith(ascii(it.label)) }
            if (strong) { cmd(ESC.toInt(), 0x45, 1); cmd(GS.toInt(), 0x21, 0x01) }
            line(l)
            if (strong) { cmd(GS.toInt(), 0x21, 0); cmd(ESC.toInt(), 0x45, 0) }
        }
        cmd(ESC.toInt(), 0x61, 1)
        line(receipt.footer)
        cmd(ESC.toInt(), 0x64, 4) // avanzar papel
        cmd(GS.toInt(), 0x56, 66, 0) // cortar (si la impresora tiene cuchilla)
        return out.toByteArray()
    }
}
