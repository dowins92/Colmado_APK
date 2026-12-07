package com.example.colmado

import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductService
import com.example.colmado.data.SampleData
import com.example.colmado.data.ShiftGoodsService
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.nowMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Mercancía recibida: la existencia al abrir la caja y lo que llega al área durante el turno. */
class ShiftGoodsTest {
    @Test
    fun inicialYRecibidoDelTurno() {
        val device = "CLM-TEST-0000-0000-0000"
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        var t = nowMillis() + 60_000
        val ops = OperationsService(db, device) { t }
        val cash = CashService(db, device) { t }
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val pan = ProductService(db, device).all().first { it.name == "Pan de agua" }.id
        val before = ops.stockOf(pan, area)

        // Abre el turno y le llegan dos entregas del almacén
        t += 1_000
        val session = cash.open(area, 0, admin).getOrThrow()
        t += 1_000
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(pan, 5_000)), fromLocationId = central, toLocationId = area))
        t += 1_000
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(pan, 2_000)), fromLocationId = central, toLocationId = area))

        val goods = ShiftGoodsService(db, device).of(session)!!
        assertTrue(goods.open)
        assertEquals(before, goods.opening.firstOrNull { it.productId == pan }?.qtyMilli ?: 0)
        assertEquals(2, goods.receptions.size)
        assertEquals(ops.locationName(central), goods.receptions.first().from)
        val p = goods.products.first { it.productId == pan }
        assertEquals(7_000, p.receivedMilli)
        assertEquals(before + 7_000, p.totalMilli)

        // Tras cerrar, lo que llegue ya es del turno siguiente; el inicial no cambia
        t += 1_000
        cash.close(session, 0, null, admin).getOrThrow()
        t += 1_000
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(pan, 1_000)), fromLocationId = central, toLocationId = area))
        val closed = ShiftGoodsService(db, device).of(session)!!
        assertEquals(2, closed.receptions.size)
        assertEquals(before, closed.opening.firstOrNull { it.productId == pan }?.qtyMilli ?: 0)

        // El turno nuevo empieza con lo que había al abrirlo (incluida la entrega de después del cierre)
        t += 1_000
        val next = cash.open(area, 0, admin).getOrThrow()
        val g2 = ShiftGoodsService(db, device).of(next)!!
        assertEquals(before + 8_000, g2.opening.first { it.productId == pan }.qtyMilli)
        assertTrue(g2.receptions.isEmpty())
        assertEquals(next, ShiftGoodsService(db, device).sessions(area).first().id)
    }
}
