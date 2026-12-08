package com.example.colmado.data.export

/**
 * PDF mínimo escrito a mano, sin librerías: páginas con texto (Helvetica y Helvetica-Bold, las
 * fuentes estándar de todo lector de PDF, con codificación WinAnsi para los acentos), líneas y
 * rectángulos. Coordenadas en puntos con el origen arriba a la izquierda.
 */
class PdfDocumentWriter(val pageWidth: Float = 842f, val pageHeight: Float = 595f) {
    enum class Align { Left, Right, Center }

    private val pages = ArrayList<StringBuilder>()
    private var page = StringBuilder()

    init { pages += page }

    fun newPage() { page = StringBuilder(); pages += page }

    val pageCount: Int get() = pages.size

    /** Texto en (x, y) = línea base. Se recorta con «…» si no cabe en [maxWidth]. */
    fun text(
        x: Float, y: Float, s: String, size: Float = 9f, bold: Boolean = false,
        align: Align = Align.Left, maxWidth: Float? = null, gray: Float = 0f, color: Triple<Float, Float, Float>? = null,
    ) {
        var t = s
        if (maxWidth != null && width(t, size, bold) > maxWidth) {
            while (t.isNotEmpty() && width("$t…", size, bold) > maxWidth) t = t.dropLast(1)
            t = "$t…"
        }
        val w = width(t, size, bold)
        val left = when (align) { Align.Left -> x; Align.Right -> x - w; Align.Center -> x - w / 2 }
        val fill = color?.let { "${f(it.first)} ${f(it.second)} ${f(it.third)} rg" } ?: "${f(gray)} g"
        page.append("BT $fill /${if (bold) "F2" else "F1"} ${f(size)} Tf ${f(left)} ${f(pageHeight - y)} Td (${escape(t)}) Tj ET\n")
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 0.5f, gray: Float = 0.6f) {
        page.append("${f(gray)} G ${f(width)} w ${f(x1)} ${f(pageHeight - y1)} m ${f(x2)} ${f(pageHeight - y2)} l S\n")
    }

    fun fillRect(x: Float, y: Float, w: Float, h: Float, r: Float, g: Float, b: Float) {
        page.append("${f(r)} ${f(g)} ${f(b)} rg ${f(x)} ${f(pageHeight - y - h)} ${f(w)} ${f(h)} re f\n")
    }

    fun strokeRect(x: Float, y: Float, w: Float, h: Float, width: Float = 0.5f, gray: Float = 0.6f) {
        page.append("${f(gray)} G ${f(width)} w ${f(x)} ${f(pageHeight - y - h)} ${f(w)} ${f(h)} re S\n")
    }

    /** Ancho del texto en puntos (métricas de Helvetica). */
    fun width(s: String, size: Float, bold: Boolean = false): Float {
        var units = 0
        for (ch in s) units += glyphWidth(ch)
        return units * size / 1000f * (if (bold) 1.06f else 1f)
    }

    fun toBytes(): ByteArray {
        val out = Bytes()
        val offsets = ArrayList<Int>()
        fun obj(body: ByteArray) {
            offsets += out.size
            out.ascii("${offsets.size} 0 obj\n"); out.bytes(body); out.ascii("\nendobj\n")
        }
        // Cabecera y una línea con bytes altos: indica a los programas que el archivo es binario
        out.ascii("%PDF-1.4\n%"); out.bytes(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))
        // 1 catálogo, 2 árbol de páginas, 3 y 4 fuentes, después cada página con su contenido
        val n = pages.size
        val pageIds = (0 until n).map { 5 + it * 2 }
        obj("<< /Type /Catalog /Pages 2 0 R >>".encodeToByteArray())
        obj("<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count $n >>".encodeToByteArray())
        obj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".encodeToByteArray())
        obj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>".encodeToByteArray())
        pages.forEachIndexed { i, content ->
            obj(("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pageWidth)} ${f(pageHeight)}] " +
                "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${pageIds[i] + 1} 0 R >>").encodeToByteArray())
            val data = winAnsi(content.toString())
            val stream = Bytes()
            stream.ascii("<< /Length ${data.size} >>\nstream\n"); stream.bytes(data); stream.ascii("\nendstream")
            obj(stream.toByteArray())
        }
        val xref = out.size
        out.ascii("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.ascii(it.toString().padStart(10, '0') + " 00000 n \n") }
        out.ascii("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    private companion object {
        fun f(v: Float): String {
            val r = kotlin.math.round(v * 100) / 100
            val l = r.toLong()
            return if (r == l.toFloat()) l.toString() else r.toString()
        }

        fun escape(s: String) = s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

        /** Caracteres fuera de Latin-1 que sí tiene WinAnsi. */
        val special = mapOf('€' to 0x80, '…' to 0x85, '–' to 0x96, '—' to 0x97, '‘' to 0x91, '’' to 0x92, '“' to 0x93, '”' to 0x94, '•' to 0x95)

        fun winAnsi(s: String): ByteArray {
            val out = ByteArray(s.length)
            s.forEachIndexed { i, ch ->
                out[i] = (special[ch] ?: if (ch.code in 0..255) ch.code else '?'.code).toByte()
            }
            return out
        }

        // Anchos de Helvetica (1/1000 de em) para ASCII 32..126
        val ascii = intArrayOf(
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
            556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
        )

        fun glyphWidth(ch: Char): Int {
            if (ch.code in 32..126) return ascii[ch.code - 32]
            val base = when (ch) {
                'á', 'à', 'ä', 'â' -> 'a'; 'é', 'è', 'ë', 'ê' -> 'e'; 'í', 'ì', 'ï', 'î' -> 'i'
                'ó', 'ò', 'ö', 'ô' -> 'o'; 'ú', 'ù', 'ü', 'û' -> 'u'; 'ñ' -> 'n'
                'Á', 'À' -> 'A'; 'É', 'È' -> 'E'; 'Í' -> 'I'; 'Ó' -> 'O'; 'Ú', 'Ü' -> 'U'; 'Ñ' -> 'N'
                '¿' -> '?'; '¡' -> '!'; '·' -> '.'; '…' -> 'm'; '–' -> 'n'; '—' -> 'M'
                else -> 'n'
            }
            return ascii[base.code - 32]
        }
    }
}
