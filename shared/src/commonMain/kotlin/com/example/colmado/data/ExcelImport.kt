package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import kotlin.math.roundToLong

/** Una fila del Excel lista para importar. [exists]: ya hay un producto con ese nombre (no se repite). */
data class ImportItem(val name: String, val category: String?, val costCents: Long, val priceCents: Long, val exists: Boolean)

/**
 * Lee la primera hoja de un .xlsx. [entries]: los archivos XML del libro (ruta → texto), tal como
 * salen del ZIP. Devuelve las filas con sus celdas por columna (A = 0, B = 1…).
 */
object XlsxReader {
    fun firstSheet(entries: Map<String, String>): List<List<String>> {
        val shared = entries["xl/sharedStrings.xml"]?.let { xml ->
            Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { si -> texts(si.groupValues[1]) }.toList()
        } ?: emptyList()
        val sheetPath = firstSheetPath(entries) ?: entries.keys.filter { it.startsWith("xl/worksheets/sheet") }.minOrNull()
            ?: error("El archivo no tiene hojas")
        val sheet = entries[sheetPath] ?: error("No se encontró la primera hoja del libro")
        return Regex("<row[ >](.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(sheet).map { row ->
            val cells = HashMap<Int, String>()
            Regex("<c ([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).forEach { c ->
                val attrs = c.groupValues[1]
                val ref = Regex("r=\"([A-Z]+)\\d+\"").find(attrs)?.groupValues?.get(1) ?: return@forEach
                val body = c.groupValues[2]
                val type = Regex("t=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
                val v = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.let(::unescape)
                cells[column(ref)] = when (type) {
                    "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                    "inlineStr" -> texts(body)
                    else -> v ?: ""
                }.trim()
            }
            val width = (cells.keys.maxOrNull() ?: -1) + 1
            List(width) { cells[it] ?: "" }
        }.toList()
    }

    /** La primera hoja según el libro (no siempre es sheet1.xml). */
    private fun firstSheetPath(entries: Map<String, String>): String? {
        val workbook = entries["xl/workbook.xml"] ?: return null
        val rid = Regex("<sheet [^>]*r:id=\"([^\"]+)\"").find(workbook)?.groupValues?.get(1) ?: return null
        val rels = entries["xl/_rels/workbook.xml.rels"] ?: return null
        val target = Regex("<Relationship [^>]*>").findAll(rels).map { it.value }
            .firstOrNull { it.contains("Id=\"$rid\"") }
            ?.let { Regex("Target=\"([^\"]+)\"").find(it)?.groupValues?.get(1) } ?: return null
        return if (target.startsWith("/")) target.removePrefix("/") else "xl/" + target.removePrefix("./")
    }

    private fun texts(xml: String) = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(xml).joinToString("") { unescape(it.groupValues[1]) }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun column(letters: String): Int = letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
}

/**
 * Importar productos desde Excel con el formato del inventario: Categoría · Descripción · Costo ·
 * Precio de venta. La categoría se pone en su primera fila y vale para las de debajo. Cada fila es un
 * producto (si dos se llaman igual, se numeran). Los productos se crean solo en Productos, sin
 * existencias: entran con las entradas al almacén.
 */
object ProductImport {
    /** Lee las filas del Excel. Falla con un mensaje claro si no tiene el formato esperado. */
    fun parse(rows: List<List<String>>): Result<List<Triple<String, String?, Pair<Long, Long>>>> = runCatching {
        val headerIndex = rows.indexOfFirst { row -> row.any { it.lowercase().let { c -> "descrip" in c || "producto" in c || "nombre" in c } } }
        if (headerIndex < 0) error("No encuentro la columna «Descripción». El Excel debe tener las columnas Categoría, Descripción, Costo y Precio de venta.")
        val header = rows[headerIndex].map { it.lowercase() }
        val nameCol = header.indexOfFirst { "descrip" in it || "producto" in it || "nombre" in it }
        val categoryCol = header.indexOfFirst { "categ" in it }
        val costCol = header.indexOfFirst { "costo" in it }
        val priceCol = header.indexOfFirst { "venta" in it }.takeIf { it >= 0 } ?: header.indexOfFirst { "precio" in it && "costo" !in it }
        if (costCol < 0 || priceCol < 0) error("No encuentro las columnas «Costo» y «Precio de venta».")
        var category: String? = null
        val out = ArrayList<Triple<String, String?, Pair<Long, Long>>>()
        rows.drop(headerIndex + 1).forEach { row ->
            fun cell(i: Int) = if (i >= 0) row.getOrNull(i)?.trim().orEmpty() else ""
            cell(categoryCol).takeIf { it.isNotBlank() }?.let { category = it.replaceFirstChar { c -> c.uppercase() } }
            val name = cell(nameCol).replace(Regex("\\s+"), " ")
            if (name.isBlank()) return@forEach
            out += Triple(name, category, money(cell(costCol)) to money(cell(priceCol)))
        }
        if (out.isEmpty()) error("El Excel no tiene productos debajo de los títulos.")
        out
    }

    /** Lo que se va a importar: los nombres repetidos en el Excel se numeran; los que ya existen se marcan. */
    fun preview(db: ColmadoDatabase, deviceCode: String, rows: List<Triple<String, String?, Pair<Long, Long>>>): List<ImportItem> {
        val existing = ProductService(db, deviceCode).all().map { it.name.trim().lowercase() }.toSet()
        val total = rows.groupingBy { it.first.lowercase() }.eachCount()
        val seen = HashMap<String, Int>()
        return rows.map { (name, category, amounts) ->
            val key = name.lowercase()
            val n = (seen[key] ?: 0) + 1
            seen[key] = n
            val finalName = if ((total[key] ?: 1) > 1 && n > 1) "$name ($n)" else name
            ImportItem(finalName, category, amounts.first, amounts.second, finalName.lowercase() in existing)
        }
    }

    /** Crea los productos elegidos (y las categorías que falten). Devuelve cuántos se crearon. */
    fun load(db: ColmadoDatabase, deviceCode: String, userId: String, items: List<ImportItem>): Result<Int> = runCatching {
        val products = ProductService(db, deviceCode)
        val warehouse = WarehouseSettings(db, deviceCode)
        val existing = products.all().map { it.name.trim().lowercase() }.toMutableSet()
        fun categoryId(name: String?): String? {
            if (name.isNullOrBlank()) return null
            return warehouse.categories().firstOrNull { it.name.equals(name, true) }?.id
                ?: run { warehouse.addCategory(name, userId); warehouse.categories().first { it.name.equals(name, true) }.id }
        }
        val unitId = warehouse.units().firstOrNull { it.name.equals("Unidad", true) }?.id
            ?: run {
                val def = Nomenclators.units.first { it.name == "Unidad" }
                warehouse.addUnit(def.name, def.abbreviation, def.decimals, userId)
                warehouse.units().first { it.name.equals("Unidad", true) }.id
            }
        var created = 0
        db.transaction {
            items.filter { it.name.trim().lowercase() !in existing }.forEach { item ->
                products.create(
                    ProductInput(
                        name = item.name, categoryId = categoryId(item.category), unitId = unitId, barcode = null,
                        costCents = item.costCents, priceCents = item.priceCents, minStockMilli = warehouse.defaultMinStockMilli(),
                        favorite = false, art = null,
                    ),
                    userId,
                ).getOrThrow()
                existing += item.name.trim().lowercase()
                created++
            }
            db.auditQueries.insert(newId(), nowMillis(), userId, "PRODUCTS_IMPORTED", "product", null, created.toString(), deviceCode)
        }
        created
    }

    /** «205», «38.9», «1 250,50» → céntimos (vacío o no numérico = 0). */
    private fun money(text: String): Long {
        val t = text.replace(" ", "").replace("$", "")
        val normalized = if (t.contains(',') && !t.contains('.')) t.replace(',', '.') else t.replace(",", "")
        return ((normalized.toDoubleOrNull() ?: 0.0) * 100).roundToLong().coerceAtLeast(0)
    }
}
