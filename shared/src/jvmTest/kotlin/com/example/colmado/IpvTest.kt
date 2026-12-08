package com.example.colmado

import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.IpvService
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductService
import com.example.colmado.data.SampleData
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.data.export.IpvExport
import com.example.colmado.platform.formatDateTime
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** IPV del turno: Inicial + Entradas − Ventas + Otros = Final, y su exportación a Excel y PDF. */
class IpvTest {
    @Test
    fun ipvDelTurnoCuadraYSeExporta() {
        val device = "CLM-TEST-0000-0000-0000"
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        val ops = OperationsService(db, device)
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val pan = ProductService(db, device).all().first { it.name == "Pan de agua" }
        val before = ops.stockOf(pan.id, area)

        Thread.sleep(5)
        val session = CashService(db, device).open(area, 0, admin).getOrThrow()
        Thread.sleep(5)
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(pan.id, 10_000)), fromLocationId = central, toLocationId = area))
        // Vende 4 panes en el Mostrador
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área"), admin)
        repeat(4) { vm.add(vm.products.first { it.id == pan.id }) }
        vm.receivedText = "1000"
        vm.charge()
        // Un pan dañado: merma (va a «Otros»)
        val reason = WarehouseSettings(db, device).reasons().first().id
        assertIs<OperationResult.Done>(ops.post(DocumentType.SHRINKAGE, admin, listOf(OperationLine(pan.id, 1_000)), fromLocationId = area, reasonId = reason))

        val ipv = IpvService(db, device).of(session, "Bodega Ana")!!
        val row = ipv.rows.first { it.productId == pan.id }
        assertEquals(before, row.openingMilli)
        assertEquals(10_000, row.entriesMilli)
        assertEquals(before + 10_000, row.totalMilli)
        assertEquals(4_000, row.salesMilli)
        assertEquals(-1_000, row.otherMilli)
        assertEquals(before + 10_000 - 4_000 - 1_000, row.finalMilli)
        assertEquals(ops.stockOf(pan.id, area), row.finalMilli)
        assertEquals(4 * pan.price_cents, row.amountCents)
        assertTrue(ipv.hasOther)
        assertTrue(ipv.rows.all { it.openingMilli + it.entriesMilli - it.salesMilli + it.otherMilli == it.finalMilli })

        // Exportación: un .xlsx válido (zip con sus partes) y un PDF
        val name = IpvExport.baseName(ipv, "2026-12-08")
        val xlsx = IpvExport.xlsx(ipv, ::formatDateTime, name)
        val pdf = IpvExport.pdf(ipv, ::formatDateTime, name)
        val dir = File("build/ipv-muestra").apply { mkdirs() }
        val xf = File(dir, xlsx.name).apply { writeBytes(xlsx.bytes) }
        File(dir, pdf.name).writeBytes(pdf.bytes)
        ZipFile(xf).use { z ->
            val names = z.entries().toList().map { it.name }
            assertTrue("xl/worksheets/sheet1.xml" in names && "xl/styles.xml" in names, names.toString())
            val sheet = z.getInputStream(z.getEntry("xl/worksheets/sheet1.xml")).readBytes().decodeToString()
            assertTrue("Pan de agua" in sheet)
        }
        assertTrue(pdf.bytes.decodeToString(0, 8).startsWith("%PDF-1.4"))
        assertTrue(pdf.bytes.decodeToString().trimEnd().endsWith("%%EOF"))
    }
}
