package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.colmado.data.EscPos
import com.example.colmado.data.Receipt
import java.awt.Color
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Font
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.print.DocFlavor
import javax.print.PrintServiceLookup
import javax.print.SimpleDoc
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

@Composable
actual fun rememberReceiptPrinter(): ReceiptPrinter = remember { DesktopReceiptPrinter }

/**
 * Impresión en el PC: la impresora térmica de tickets se instala en Windows como una impresora
 * más; se le envían los comandos ESC/POS directamente. Sin impresora, el comprobante se guarda
 * como imagen.
 */
object DesktopReceiptPrinter : ReceiptPrinter {
    private val prefs = Preferences.userRoot().node("colmado/impresora")

    // En el PC no hay Bluetooth: se listan las impresoras instaladas en Windows
    override val bluetoothAvailable: Boolean = true

    override fun selected(): PrinterDevice? = prefs.get("nombre", null)?.let { PrinterDevice(it, it) }

    override fun select(device: PrinterDevice?) {
        if (device == null) prefs.remove("nombre") else prefs.put("nombre", device.name)
    }

    override fun pairedPrinters(onResult: (Result<List<PrinterDevice>>) -> Unit) = onResult(runCatching {
        PrintServiceLookup.lookupPrintServices(null, null).map { PrinterDevice(it.name, it.name) }
    })

    override fun print(receipt: Receipt, onDone: (Result<Unit>) -> Unit) {
        val name = selected()?.name ?: return onDone(Result.failure(IllegalStateException("Elige primero la impresora")))
        val data = EscPos.bytes(receipt)
        thread(name = "imprimir-comprobante", isDaemon = true) {
            val result = runCatching {
                val service = PrintServiceLookup.lookupPrintServices(null, null).firstOrNull { it.name == name }
                    ?: error("La impresora «$name» no está disponible")
                service.createPrintJob().print(SimpleDoc(data, DocFlavor.BYTE_ARRAY.AUTOSENSE, null), null)
            }
            SwingUtilities.invokeLater { onDone(result) }
        }
    }

    override val chooseLabel = "Elegir impresora"
    override val noPrintersHint = "No hay impresoras instaladas en Windows. Instala la impresora de tickets (con su programa o desde Configuración → Impresoras) y vuelve aquí."
    override val imageLabel = "Guardar como imagen"

    override fun shareImage(receipt: Receipt) {
        val dialog = FileDialog(null as Frame?, "Guardar comprobante", FileDialog.SAVE).apply { file = "Comprobante-${receipt.number}.png"; isVisible = true }
        val chosen = dialog.file ?: return
        val file = File(dialog.directory, if (chosen.endsWith(".png")) chosen else "$chosen.png")
        ImageIO.write(render(receipt), "png", file)
        runCatching { Desktop.getDesktop().open(file) }
    }

    private fun render(receipt: Receipt): BufferedImage {
        val lines = buildList {
            receipt.business?.let { add(it) }
            addAll(EscPos.lines(receipt))
            add(receipt.footer)
        }
        val width = 420
        val lineH = 22
        val img = BufferedImage(width, 30 + lineH * (lines.size + 1), BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE; g.fillRect(0, 0, img.width, img.height)
        g.color = Color.BLACK
        g.font = Font(Font.MONOSPACED, Font.PLAIN, 15)
        lines.forEachIndexed { i, l -> g.drawString(l, 16, 30 + i * lineH) }
        g.dispose()
        return img
    }
}
