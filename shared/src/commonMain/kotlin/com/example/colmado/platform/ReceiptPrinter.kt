package com.example.colmado.platform

import androidx.compose.runtime.Composable
import com.example.colmado.data.Receipt

/** Una impresora Bluetooth emparejada con el teléfono. */
data class PrinterDevice(val address: String, val name: String)

/**
 * Impresión de comprobantes: en una impresora térmica Bluetooth (58 mm, ESC/POS) emparejada con el
 * teléfono, o como imagen para compartir (WhatsApp, Telegram…) si no hay impresora.
 * La impresora elegida se guarda en este teléfono (cada móvil puede tener la suya).
 */
interface ReceiptPrinter {
    val bluetoothAvailable: Boolean

    /** Impresora elegida en este teléfono, si hay. */
    fun selected(): PrinterDevice?
    fun select(device: PrinterDevice?)

    /** Impresoras emparejadas. Pide el permiso de Bluetooth si hace falta (por eso es asíncrono). */
    fun pairedPrinters(onResult: (Result<List<PrinterDevice>>) -> Unit)

    /** Imprime en segundo plano; [onDone] se llama en el hilo principal. */
    fun print(receipt: Receipt, onDone: (Result<Unit>) -> Unit)

    /** Comparte el comprobante como imagen. */
    fun shareImage(receipt: Receipt)

    // Textos que cambian según el equipo (móvil con Bluetooth o PC con impresoras de Windows)
    val chooseLabel: String get() = "Elegir impresora Bluetooth"
    val noPrintersHint: String get() = "No hay dispositivos emparejados. Empareja la impresora en Ajustes de Android → Bluetooth (el PIN suele ser 0000 o 1234) y vuelve aquí."
    val imageLabel: String get() = "Compartir como imagen"
}

@Composable
expect fun rememberReceiptPrinter(): ReceiptPrinter

/** Plataformas sin Bluetooth ni compartir imagen todavía. */
object NoReceiptPrinter : ReceiptPrinter {
    override val bluetoothAvailable = false
    override fun selected(): PrinterDevice? = null
    override fun select(device: PrinterDevice?) = Unit
    override fun pairedPrinters(onResult: (Result<List<PrinterDevice>>) -> Unit) = onResult(Result.success(emptyList()))
    override fun print(receipt: Receipt, onDone: (Result<Unit>) -> Unit) = onDone(Result.failure(UnsupportedOperationException("Disponible en Android")))
    override fun shareImage(receipt: Receipt) = Unit
}
