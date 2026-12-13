package com.example.colmado.data.export

import com.example.colmado.data.IpvReport
import com.example.colmado.data.Quantities
import com.example.colmado.data.Qty
import com.example.colmado.data.moneyText

/** Un archivo listo para guardar o compartir. */
class ExportFile(val name: String, val mime: String, val bytes: ByteArray)

/**
 * IPV del turno en Excel y en PDF, con el modelo estándar:
 * Producto · U/M · Precio · Inicial · Entradas · Total · Ventas · Final · Importe
 * (y «Otros» solo si hubo mermas, ajustes o traslados en el turno), encabezado y firmas.
 */
object IpvExport {
    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val PDF_MIME = "application/pdf"

    /** «IPV_Area_de_venta_1_2026-12-08». */
    fun baseName(r: IpvReport, date: String): String {
        // Sin acentos ni espacios: el nombre viaja bien por WhatsApp, Telegram y memorias USB
        val plain = r.area.map { ch ->
            when (ch) { 'á', 'Á' -> 'a'; 'é', 'É' -> 'e'; 'í', 'Í' -> 'i'; 'ó', 'Ó' -> 'o'; 'ú', 'Ú', 'ü', 'Ü' -> 'u'; 'ñ' -> 'n'; 'Ñ' -> 'N'; else -> ch }
        }.joinToString("")
        return "IPV_" + plain.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_') + "_" + date
    }

    private fun qty(milli: Long) = milli.toDouble() / Qty.ONE
    private fun money(cents: Long) = cents / 100.0

    /** [formatTime]: convierte una hora (ms) en texto «dd/mm/aaaa hh:mm». */
    fun xlsx(r: IpvReport, formatTime: (Long) -> String, fileName: String): ExportFile {
        val other = r.hasOther
        val headers = buildList {
            addAll(listOf("N.º", "Producto", "U/M", "Precio", "Inicial", "Entradas", "Total", "Ventas"))
            if (other) add("Otros")
            addAll(listOf("Final", "Importe"))
        }
        val widths = buildList {
            addAll(listOf(5.0, 34.0, 7.0, 11.0, 10.0, 10.0, 10.0, 10.0))
            if (other) add(10.0)
            addAll(listOf(10.0, 13.0))
        }
        val last = headers.size - 1
        val sheet = XlsxSheet("IPV", widths)
        sheet.merge(sheet.row(Cell.T("IPV · Informe de productos vendidos", CellStyle.Title)), 0, last)
        r.business?.let { sheet.merge(sheet.row(Cell.T(it, CellStyle.Subtitle)), 0, last) }
        sheet.merge(sheet.row(Cell.T("Área: ${r.area}", CellStyle.Subtitle)), 0, last)
        sheet.merge(sheet.row(Cell.T("Abrió: ${r.openedBy} · ${formatTime(r.openedAt)}", CellStyle.Subtitle)), 0, last)
        sheet.merge(
            sheet.row(Cell.T(r.closedAt?.let { "Cerró: ${r.closedBy ?: "—"} · ${formatTime(it)}" } ?: "Turno abierto (datos hasta el momento de exportar)", CellStyle.Subtitle)),
            0, last,
        )
        sheet.row()
        sheet.row(*headers.map { Cell.T(it, CellStyle.Header) }.toTypedArray())
        rowsInto(sheet, r, other)
        return ExportFile("$fileName.xlsx", XLSX_MIME, sheet.toBytes())
    }

    private fun rowsInto(sheet: XlsxSheet, r: IpvReport, other: Boolean) {
        r.rows.forEachIndexed { i, row ->
            val cells = buildList<Cell> {
                add(Cell.N((i + 1).toDouble(), CellStyle.Qty))
                add(Cell.T(row.name))
                add(Cell.T(row.unit))
                // Si el precio cambió en el turno, el importe va en una línea por cada precio (debajo)
                add(if (row.priceChanged) Cell.T("Varios") else Cell.N(money(row.priceCents), CellStyle.Money))
                add(Cell.N(qty(row.openingMilli)))
                add(Cell.N(qty(row.entriesMilli)))
                add(Cell.N(qty(row.totalMilli)))
                add(Cell.N(qty(row.salesMilli)))
                if (other) add(Cell.N(qty(row.otherMilli)))
                add(Cell.N(qty(row.finalMilli)))
                add(if (row.priceChanged) Cell.Empty else Cell.N(money(row.amountCents), CellStyle.Money))
            }
            sheet.row(*cells.toTypedArray())
            if (row.priceChanged) row.prices.forEach { p ->
                val sub = buildList<Cell> {
                    add(Cell.Empty)
                    add(Cell.T("   vendido a ${p.priceCents.moneyText()}"))
                    add(Cell.T(row.unit))
                    add(Cell.N(money(p.priceCents), CellStyle.Money))
                    repeat(3) { add(Cell.Empty) }
                    add(Cell.N(qty(p.salesMilli)))
                    if (other) add(Cell.Empty)
                    add(Cell.Empty)
                    add(Cell.N(money(p.amountCents), CellStyle.Money))
                }
                sheet.row(*sub.toTypedArray())
            }
        }
        val span = if (other) 9 else 8
        val total = buildList<Cell> {
            add(Cell.T("TOTAL", CellStyle.TextBold))
            repeat(span) { add(Cell.T("", CellStyle.TextBold)) }
            add(Cell.N(money(r.amountCents), CellStyle.MoneyBold))
        }
        sheet.merge(sheet.row(*total.toTypedArray()), 0, span)
        sheet.row()
        sheet.row(Cell.T("Vendido según la caja", CellStyle.Normal), Cell.Empty, Cell.Empty, Cell.N(money(r.cashSalesCents), CellStyle.Money))
        if (r.differenceCents != 0L) {
            sheet.row(Cell.T("Diferencia (descuentos y recargos)", CellStyle.Normal), Cell.Empty, Cell.Empty, Cell.N(money(r.differenceCents), CellStyle.Money))
        }
        if (other) sheet.row(Cell.T("«Otros»: mermas, ajustes, traslados o cajas desagregadas en el área durante el turno.", CellStyle.Subtitle))
        sheet.row()
        sheet.row()
        sheet.row(Cell.T("Entregó: ______________________"), Cell.Empty, Cell.Empty, Cell.Empty, Cell.Empty, Cell.T("Recibió: ______________________"))
    }

    /** PDF en A4 apaisado; si hay muchos productos sigue en otras páginas con la cabecera repetida. */
    fun pdf(r: IpvReport, formatTime: (Long) -> String, fileName: String): ExportFile {
        val pdf = PdfDocumentWriter()
        val other = r.hasOther
        val m = 36f
        val right = pdf.pageWidth - m
        // Columnas: (título, ancho, alineado a la derecha)
        val cols = buildList {
            add(Triple("N.º", 26f, true)); add(Triple("Producto", 0f, false)); add(Triple("U/M", 36f, false))
            add(Triple("Precio", 62f, true)); add(Triple("Inicial", 56f, true)); add(Triple("Entradas", 58f, true))
            add(Triple("Total", 56f, true)); add(Triple("Ventas", 56f, true))
            if (other) add(Triple("Otros", 52f, true))
            add(Triple("Final", 56f, true)); add(Triple("Importe", 76f, true))
        }
        val fixed = cols.sumOf { it.second.toDouble() }.toFloat()
        val widths = cols.map { if (it.second == 0f) (right - m) - fixed else it.second }
        val xs = widths.runningFold(m) { acc, w -> acc + w }
        val rowH = 16f

        fun header(): Float {
            var y = m + 14
            pdf.text(m, y, "IPV · Informe de productos vendidos", 15f, bold = true, color = Triple(0.075f, 0.19f, 0.42f))
            pdf.text(right, y, "Página ${pdf.pageCount}", 8f, align = PdfDocumentWriter.Align.Right, gray = 0.45f)
            y += 16
            val info = listOfNotNull(
                r.business, "Área: ${r.area}",
                "Abrió: ${r.openedBy} · ${formatTime(r.openedAt)}",
                r.closedAt?.let { "Cerró: ${r.closedBy ?: "—"} · ${formatTime(it)}" } ?: "Turno abierto (datos hasta el momento de exportar)",
            )
            pdf.text(m, y, info.joinToString("   ·   "), 9f, gray = 0.35f, maxWidth = right - m)
            y += 14
            // Cabecera de la tabla
            pdf.fillRect(m, y, right - m, rowH + 2, 0.86f, 0.9f, 0.96f)
            cols.forEachIndexed { i, c ->
                val x = if (c.third) xs[i] + widths[i] - 4 else xs[i] + 4
                pdf.text(x, y + 12, c.first, 8.5f, bold = true, align = if (c.third) PdfDocumentWriter.Align.Right else PdfDocumentWriter.Align.Left)
            }
            pdf.strokeRect(m, y, right - m, rowH + 2)
            return y + rowH + 2
        }

        var y = header()
        fun line(values: List<String>, shaded: Boolean, gray: Float = 0f) {
            if (y + rowH > pdf.pageHeight - m - 90) { pdf.newPage(); y = header() }
            if (shaded) pdf.fillRect(m, y, right - m, rowH, 0.97f, 0.98f, 1f)
            values.forEachIndexed { c, v ->
                val alignRight = cols[c].third
                val x = if (alignRight) xs[c] + widths[c] - 4 else xs[c] + 4
                pdf.text(x, y + 11.5f, v, 8.5f, align = if (alignRight) PdfDocumentWriter.Align.Right else PdfDocumentWriter.Align.Left, maxWidth = widths[c] - 8, gray = gray)
            }
            pdf.line(m, y + rowH, right, y + rowH, 0.3f, 0.8f)
            y += rowH
        }
        r.rows.forEachIndexed { i, row ->
            line(buildList {
                add((i + 1).toString()); add(row.name); add(row.unit)
                // Si el precio cambió en el turno, el importe va en una línea por cada precio (debajo)
                add(if (row.priceChanged) "Varios" else row.priceCents.moneyText())
                add(Quantities.format(row.openingMilli)); add(Quantities.format(row.entriesMilli))
                add(Quantities.format(row.totalMilli)); add(Quantities.format(row.salesMilli))
                if (other) add(Quantities.format(row.otherMilli))
                add(Quantities.format(row.finalMilli)); add(if (row.priceChanged) "" else row.amountCents.moneyText())
            }, shaded = i % 2 == 1)
            if (row.priceChanged) row.prices.forEach { p ->
                line(buildList {
                    add(""); add("   vendido a ${p.priceCents.moneyText()}"); add(row.unit); add(p.priceCents.moneyText())
                    add(""); add(""); add(""); add(Quantities.format(p.salesMilli))
                    if (other) add("")
                    add(""); add(p.amountCents.moneyText())
                }, shaded = i % 2 == 1, gray = 0.3f)
            }
        }
        // Líneas verticales de la tabla en la última página no hacen falta: filas con separadores bastan
        y += 4
        pdf.fillRect(m, y, right - m, rowH + 2, 0.86f, 0.9f, 0.96f)
        pdf.text(m + 4, y + 12, "TOTAL", 9f, bold = true)
        pdf.text(right - 4, y + 12, r.amountCents.moneyText(), 9.5f, bold = true, align = PdfDocumentWriter.Align.Right)
        y += rowH + 18
        pdf.text(m, y, "Vendido según la caja: ${r.cashSalesCents.moneyText()}", 9f)
        if (r.differenceCents != 0L) {
            y += 13
            pdf.text(m, y, "Diferencia (descuentos y recargos): ${r.differenceCents.moneyText()}", 9f, gray = 0.35f)
        }
        if (other) {
            y += 13
            pdf.text(m, y, "«Otros»: mermas, ajustes, traslados o cajas desagregadas en el área durante el turno.", 8.5f, gray = 0.45f)
        }
        // Firmas
        val sy = minOf(y + 46, pdf.pageHeight - m - 10)
        pdf.line(m, sy, m + 220, sy, 0.6f, 0.3f)
        pdf.text(m, sy + 12, "Entregó", 9f, gray = 0.35f)
        pdf.line(right - 220, sy, right, sy, 0.6f, 0.3f)
        pdf.text(right - 220, sy + 12, "Recibió", 9f, gray = 0.35f)
        pdf.text(pdf.pageWidth / 2, pdf.pageHeight - 18, "Colmado · KHRONOS DeV", 7.5f, align = PdfDocumentWriter.Align.Center, gray = 0.55f)
        return ExportFile("$fileName.pdf", PDF_MIME, pdf.toBytes())
    }
}
