package com.example.colmado.data.export

import com.example.colmado.data.Quantities
import com.example.colmado.data.StaffService
import com.example.colmado.db.Payroll
import com.example.colmado.db.Payroll_line

/** Una persona de la nómina con su nombre y sus descuentos legales ya leídos. */
class PayrollRow(val name: String, val jobTitle: String?, val line: Payroll_line, val legal: List<Pair<String, Long>>)

/**
 * Nómina en Excel y en PDF (apaisado), y el recibo de pago de cada persona en PDF (vertical), para
 * firmar o enviar.
 */
object PayrollExport {
    private fun money(c: Long) = c / 100.0
    private fun m(c: Long) = c.toString().let { "$" + (c / 100).toString().reversed().chunked(3).joinToString(",").reversed() + "." + (kotlin.math.abs(c) % 100).toString().padStart(2, '0') }

    private fun period(p: Payroll) = "${StaffService.shortDate(p.period_from)} al ${StaffService.shortDate(p.period_to - 1)}"

    fun baseName(number: String) = "Nomina_" + number.replace(Regex("[^A-Za-z0-9]+"), "_")

    fun xlsx(p: Payroll, number: String, business: String?, rows: List<PayrollRow>): ExportFile {
        val headers = listOf("N.º", "Trabajador", "Turnos", "Horas", "Ventas", "Fijo", "Por turnos", "Por horas", "Porciento", "Bonificación", "Devengado", "Desc. legales", "Anticipos", "Faltantes", "Neto")
        val sheet = XlsxSheet("Nómina", listOf(5.0, 28.0, 8.0, 8.0, 12.0, 11.0, 11.0, 11.0, 11.0, 12.0, 12.0, 12.0, 11.0, 11.0, 12.0))
        val last = headers.size - 1
        sheet.merge(sheet.row(Cell.T("Nómina $number", CellStyle.Title)), 0, last)
        business?.let { sheet.merge(sheet.row(Cell.T(it, CellStyle.Subtitle)), 0, last) }
        sheet.merge(sheet.row(Cell.T("Período: ${period(p)}", CellStyle.Subtitle)), 0, last)
        sheet.row()
        sheet.row(*headers.map { Cell.T(it, CellStyle.Header) }.toTypedArray())
        rows.forEachIndexed { i, r ->
            val l = r.line
            sheet.row(
                Cell.N((i + 1).toDouble()), Cell.T(r.name), Cell.N(l.shifts.toDouble()), Cell.N(l.hours_milli / 1000.0),
                Cell.N(money(l.sales_cents), CellStyle.Money), Cell.N(money(l.fixed_cents), CellStyle.Money), Cell.N(money(l.shift_pay_cents), CellStyle.Money),
                Cell.N(money(l.hour_pay_cents), CellStyle.Money), Cell.N(money(l.commission_cents), CellStyle.Money), Cell.N(money(l.bonus_cents), CellStyle.Money),
                Cell.N(money(l.gross_cents), CellStyle.Money), Cell.N(money(l.legal_cents), CellStyle.Money), Cell.N(money(l.advances_cents), CellStyle.Money),
                Cell.N(money(l.charges_cents), CellStyle.Money), Cell.N(money(l.net_cents), CellStyle.MoneyBold),
            )
        }
        val total = buildList<Cell> {
            add(Cell.T("TOTAL", CellStyle.TextBold)); repeat(9) { add(Cell.T("", CellStyle.TextBold)) }
            add(Cell.N(money(rows.sumOf { it.line.gross_cents }), CellStyle.MoneyBold))
            add(Cell.N(money(rows.sumOf { it.line.legal_cents }), CellStyle.MoneyBold))
            add(Cell.N(money(rows.sumOf { it.line.advances_cents }), CellStyle.MoneyBold))
            add(Cell.N(money(rows.sumOf { it.line.charges_cents }), CellStyle.MoneyBold))
            add(Cell.N(money(rows.sumOf { it.line.net_cents }), CellStyle.MoneyBold))
        }
        sheet.merge(sheet.row(*total.toTypedArray()), 0, 9)
        sheet.row()
        sheet.row(Cell.T("Aprobó: ______________________"), Cell.Empty, Cell.Empty, Cell.Empty, Cell.Empty, Cell.T("Fecha: ____________"))
        return ExportFile("${baseName(number)}.xlsx", IpvExport.XLSX_MIME, sheet.toBytes())
    }

    fun pdf(p: Payroll, number: String, business: String?, rows: List<PayrollRow>): ExportFile {
        val pdf = PdfDocumentWriter()
        val mg = 36f
        val right = pdf.pageWidth - mg
        val cols = listOf(
            Triple("Trabajador", 0f, false), Triple("Turnos", 40f, true), Triple("Horas", 40f, true), Triple("Ventas", 64f, true),
            Triple("Fijo+turnos+h", 72f, true), Triple("Porciento", 60f, true), Triple("Bonif.", 54f, true), Triple("Devengado", 66f, true),
            Triple("Legales", 56f, true), Triple("Anticipos", 58f, true), Triple("Faltantes", 58f, true), Triple("Neto", 68f, true),
        )
        val fixed = cols.sumOf { it.second.toDouble() }.toFloat()
        val widths = cols.map { if (it.second == 0f) (right - mg) - fixed else it.second }
        val xs = widths.runningFold(mg) { a, w -> a + w }
        val rowH = 16f
        fun header(): Float {
            var y = mg + 14
            pdf.text(mg, y, "Nómina $number", 15f, bold = true, color = Triple(0.075f, 0.19f, 0.42f))
            pdf.text(right, y, "Página ${pdf.pageCount}", 8f, align = PdfDocumentWriter.Align.Right, gray = 0.45f)
            y += 16
            pdf.text(mg, y, listOfNotNull(business, "Período: ${period(p)}").joinToString("   ·   "), 9f, gray = 0.35f)
            y += 14
            pdf.fillRect(mg, y, right - mg, rowH + 2, 0.86f, 0.9f, 0.96f)
            cols.forEachIndexed { i, c ->
                val x = if (c.third) xs[i] + widths[i] - 4 else xs[i] + 4
                pdf.text(x, y + 12, c.first, 8f, bold = true, align = if (c.third) PdfDocumentWriter.Align.Right else PdfDocumentWriter.Align.Left)
            }
            return y + rowH + 2
        }
        var y = header()
        rows.forEachIndexed { i, r ->
            if (y + rowH > pdf.pageHeight - mg - 60) { pdf.newPage(); y = header() }
            val l = r.line
            val values = listOf(
                r.name, l.shifts.toString(), Quantities.format(l.hours_milli), m(l.sales_cents), m(l.fixed_cents + l.shift_pay_cents + l.hour_pay_cents),
                m(l.commission_cents), m(l.bonus_cents), m(l.gross_cents), m(l.legal_cents), m(l.advances_cents), m(l.charges_cents), m(l.net_cents),
            )
            if (i % 2 == 1) pdf.fillRect(mg, y, right - mg, rowH, 0.97f, 0.98f, 1f)
            values.forEachIndexed { c, v ->
                val x = if (cols[c].third) xs[c] + widths[c] - 4 else xs[c] + 4
                pdf.text(x, y + 11.5f, v, 8.5f, bold = c == values.lastIndex, align = if (cols[c].third) PdfDocumentWriter.Align.Right else PdfDocumentWriter.Align.Left, maxWidth = widths[c] - 8)
            }
            pdf.line(mg, y + rowH, right, y + rowH, 0.3f, 0.8f)
            y += rowH
        }
        y += 4
        pdf.fillRect(mg, y, right - mg, rowH + 2, 0.86f, 0.9f, 0.96f)
        pdf.text(mg + 4, y + 12, "TOTAL", 9f, bold = true)
        pdf.text(right - 4, y + 12, m(rows.sumOf { it.line.net_cents }), 9.5f, bold = true, align = PdfDocumentWriter.Align.Right)
        pdf.text(xs[8] - 4, y + 12, "Devengado ${m(rows.sumOf { it.line.gross_cents })}", 8.5f, align = PdfDocumentWriter.Align.Right)
        val sy = minOf(y + 60, pdf.pageHeight - mg - 10)
        pdf.line(mg, sy, mg + 220, sy, 0.6f, 0.3f)
        pdf.text(mg, sy + 12, "Aprobó", 9f, gray = 0.35f)
        pdf.text(pdf.pageWidth / 2, pdf.pageHeight - 18, "Colmado · KHRONOS DeV", 7.5f, align = PdfDocumentWriter.Align.Center, gray = 0.55f)
        return ExportFile("${baseName(number)}.pdf", IpvExport.PDF_MIME, pdf.toBytes())
    }

    /** Recibo de pago de una persona (A4 vertical), con el desglose y espacio para firmar. */
    fun receipt(p: Payroll, number: String, business: String?, r: PayrollRow): ExportFile {
        val pdf = PdfDocumentWriter(pageWidth = 595f, pageHeight = 842f)
        val mg = 48f
        val right = pdf.pageWidth - mg
        var y = mg + 16
        pdf.text(mg, y, "Recibo de pago", 18f, bold = true, color = Triple(0.075f, 0.19f, 0.42f))
        y += 20
        business?.let { pdf.text(mg, y, it, 10f, gray = 0.35f); y += 14 }
        pdf.text(mg, y, "Nómina $number · período ${period(p)}", 10f, gray = 0.35f)
        y += 26
        pdf.text(mg, y, r.name, 13f, bold = true)
        r.jobTitle?.let { pdf.text(right, y, it, 10f, align = PdfDocumentWriter.Align.Right, gray = 0.35f) }
        y += 22
        val l = r.line
        fun row(label: String, value: String, bold: Boolean = false, red: Boolean = false) {
            pdf.text(mg, y, label, 10.5f, bold = bold)
            pdf.text(right, y, value, 10.5f, bold = bold, align = PdfDocumentWriter.Align.Right, color = if (red) Triple(0.85f, 0.19f, 0.15f) else null)
            pdf.line(mg, y + 6, right, y + 6, 0.3f, 0.85f)
            y += 20
        }
        pdf.text(mg, y, "DEVENGADO", 9f, bold = true, gray = 0.45f); y += 16
        row("Turnos trabajados", l.shifts.toString())
        if (l.hours_milli > 0) row("Horas", Quantities.format(l.hours_milli))
        if (l.fixed_cents > 0) row("Salario fijo", m(l.fixed_cents))
        if (l.shift_pay_cents > 0) row("Pago por turnos", m(l.shift_pay_cents))
        if (l.hour_pay_cents > 0) row("Pago por horas", m(l.hour_pay_cents))
        if (l.commission_cents > 0) row("Porciento sobre ventas de ${m(l.sales_cents)}", m(l.commission_cents))
        if (l.bonus_cents > 0) row("Bonificación", m(l.bonus_cents))
        row("Total devengado", m(l.gross_cents), bold = true)
        y += 8
        pdf.text(mg, y, "DESCUENTOS", 9f, bold = true, gray = 0.45f); y += 16
        r.legal.forEach { (name, cents) -> row(name, "-" + m(cents), red = true) }
        if (l.advances_cents > 0) row("Anticipos", "-" + m(l.advances_cents), red = true)
        if (l.charges_cents > 0) row("Responsabilidad material (faltantes)", "-" + m(l.charges_cents), red = true)
        if (r.legal.isEmpty() && l.advances_cents == 0L && l.charges_cents == 0L) row("Sin descuentos", m(0))
        y += 8
        pdf.fillRect(mg, y - 4, right - mg, 26f, 0.86f, 0.9f, 0.96f)
        pdf.text(mg + 8, y + 13, "NETO A COBRAR", 12f, bold = true)
        pdf.text(right - 8, y + 13, m(l.net_cents), 14f, bold = true, align = PdfDocumentWriter.Align.Right)
        y += 70
        pdf.line(mg, y, mg + 200, y, 0.6f, 0.3f)
        pdf.text(mg, y + 13, "Recibí conforme", 9f, gray = 0.35f)
        pdf.line(right - 200, y, right, y, 0.6f, 0.3f)
        pdf.text(right - 200, y + 13, "Entregó", 9f, gray = 0.35f)
        pdf.text(pdf.pageWidth / 2, pdf.pageHeight - 20, "Colmado · KHRONOS DeV", 7.5f, align = PdfDocumentWriter.Align.Center, gray = 0.55f)
        val plain = r.name.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
        return ExportFile("Recibo_${plain}_${baseName(number)}.pdf", IpvExport.PDF_MIME, pdf.toBytes())
    }
}
