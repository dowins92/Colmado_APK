package com.example.colmado.data.export

/** Estilos de celda disponibles en las hojas de Colmado. */
enum class CellStyle(internal val index: Int) {
    Normal(0), Title(1), Header(2), Text(3), Qty(4), Money(5), MoneyBold(6), TextBold(7), Subtitle(8), QtyBold(9),
}

/** Una celda: texto o número (las cantidades y los importes van como número para poder sumarlos en Excel). */
sealed interface Cell {
    val style: CellStyle
    data class T(val text: String, override val style: CellStyle = CellStyle.Text) : Cell
    data class N(val value: Double, override val style: CellStyle = CellStyle.Qty) : Cell
    data object Empty : Cell { override val style = CellStyle.Normal }
}

/**
 * Hoja de cálculo .xlsx mínima y válida (una hoja), escrita a mano: textos en línea, números,
 * celdas combinadas, anchos de columna y estilos básicos (negrita, bordes, formato numérico).
 */
class XlsxSheet(private val sheetName: String, private val widths: List<Double>) {
    private val rows = ArrayList<List<Cell>>()
    private val merges = ArrayList<String>()

    /** Añade una fila; devuelve su número (desde 1). */
    fun row(vararg cells: Cell): Int { rows += cells.toList(); return rows.size }

    /** Combina las columnas [fromCol]..[toCol] (desde 0) de la fila [row]. */
    fun merge(row: Int, fromCol: Int, toCol: Int) { merges += "${col(fromCol)}$row:${col(toCol)}$row" }

    fun toBytes(): ByteArray {
        val zip = ZipWriter()
        zip.add("[Content_Types].xml", CONTENT_TYPES.encodeToByteArray())
        zip.add("_rels/.rels", RELS.encodeToByteArray())
        zip.add("xl/workbook.xml", workbook().encodeToByteArray())
        zip.add("xl/_rels/workbook.xml.rels", WORKBOOK_RELS.encodeToByteArray())
        zip.add("xl/styles.xml", STYLES.encodeToByteArray())
        zip.add("xl/worksheets/sheet1.xml", sheet().encodeToByteArray())
        return zip.finish()
    }

    private fun workbook() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="${esc(sheetName.take(31))}" sheetId="1" r:id="rId1"/></sheets></workbook>"""

    private fun sheet(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
        append("<cols>")
        widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
        append("</cols><sheetData>")
        rows.forEachIndexed { r, cells ->
            val tall = cells.any { it.style == CellStyle.Title }
            append(if (tall) """<row r="${r + 1}" ht="24" customHeight="1">""" else """<row r="${r + 1}">""")
            cells.forEachIndexed { c, cell ->
                val ref = "${col(c)}${r + 1}"
                val s = cell.style.index
                when (cell) {
                    is Cell.T -> append("""<c r="$ref" s="$s" t="inlineStr"><is><t xml:space="preserve">${esc(cell.text)}</t></is></c>""")
                    is Cell.N -> append("""<c r="$ref" s="$s"><v>${num(cell.value)}</v></c>""")
                    Cell.Empty -> append("""<c r="$ref" s="$s"/>""")
                }
            }
            append("</row>")
        }
        append("</sheetData>")
        if (merges.isNotEmpty()) {
            append("""<mergeCells count="${merges.size}">""")
            merges.forEach { append("""<mergeCell ref="$it"/>""") }
            append("</mergeCells>")
        }
        append("""<pageMargins left="0.5" right="0.5" top="0.6" bottom="0.6" header="0.3" footer="0.3"/>""")
        append("""<pageSetup paperSize="9" orientation="landscape" fitToWidth="1" fitToHeight="0"/>""")
        append("</worksheet>")
    }

    private companion object {
        fun col(i: Int): String {
            var n = i + 1
            val sb = StringBuilder()
            while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }
            return sb.toString()
        }

        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        fun num(v: Double): String {
            val l = v.toLong()
            return if (v == l.toDouble()) l.toString() else v.toString()
        }

        const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>"""

        const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

        const val WORKBOOK_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""

        // Fuentes: 0 normal, 1 negrita, 2 título (14 negrita), 3 gris (subtítulo)
        // Rellenos: 0 y 1 obligatorios, 2 gris azulado de la cabecera
        // Bordes: 0 ninguno, 1 fino
        // Formatos: 164 cantidades (hasta 3 decimales), 4 importes #,##0.00
        const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.###"/></numFmts><fonts count="4"><font><sz val="10"/><name val="Arial"/></font><font><b/><sz val="10"/><name val="Arial"/></font><font><b/><sz val="14"/><color rgb="FF13306B"/><name val="Arial"/></font><font><sz val="10"/><color rgb="FF5B6478"/><name val="Arial"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFDCE5F5"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FF9AA6BF"/></left><right style="thin"><color rgb="FF9AA6BF"/></right><top style="thin"><color rgb="FF9AA6BF"/></top><bottom style="thin"><color rgb="FF9AA6BF"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="10"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/><xf numFmtId="4" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="4" fontId="1" fillId="2" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
    }
}
