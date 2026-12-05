package com.example.colmado.platform

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.colmado.data.EscPos
import com.example.colmado.data.Receipt
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/** Servicio de puerto serie (SPP): el que usan las impresoras térmicas Bluetooth. */
private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

@Composable
actual fun rememberReceiptPrinter(): ReceiptPrinter {
    val context = LocalContext.current
    val printer = remember { AndroidReceiptPrinter(context.applicationContext) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        printer.onPermission(granted)
    }
    return remember { printer.also { it.askPermission = { permission.launch(Manifest.permission.BLUETOOTH_CONNECT) } } }
}

private class AndroidReceiptPrinter(private val context: Context) : ReceiptPrinter {
    private val prefs = context.getSharedPreferences("colmado_impresora", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    var askPermission: () -> Unit = {}
    private var waiting: (() -> Unit)? = null

    override val bluetoothAvailable: Boolean get() = adapter != null

    override fun selected(): PrinterDevice? {
        val address = prefs.getString("address", null) ?: return null
        return PrinterDevice(address, prefs.getString("name", null) ?: address)
    }

    override fun select(device: PrinterDevice?) {
        prefs.edit().apply {
            if (device == null) clear() else putString("address", device.address).putString("name", device.name)
        }.apply()
    }

    private fun hasPermission() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Con permiso, sigue; sin él, lo pide y sigue al concederlo. */
    private fun withPermission(onDenied: () -> Unit, action: () -> Unit) {
        if (hasPermission()) return action()
        waiting = { if (hasPermission()) action() else onDenied() }
        askPermission()
    }

    fun onPermission(@Suppress("UNUSED_PARAMETER") granted: Boolean) {
        waiting?.invoke()
        waiting = null
    }

    @SuppressLint("MissingPermission")
    override fun pairedPrinters(onResult: (Result<List<PrinterDevice>>) -> Unit) {
        val bt = adapter ?: return onResult(Result.failure(IllegalStateException("Este teléfono no tiene Bluetooth")))
        withPermission({ onResult(Result.failure(IllegalStateException("Sin el permiso de Bluetooth no se puede imprimir"))) }) {
            if (!bt.isEnabled) return@withPermission onResult(Result.failure(IllegalStateException("El Bluetooth está apagado. Enciéndelo y vuelve a intentarlo.")))
            onResult(Result.success(bt.bondedDevices.orEmpty().map { PrinterDevice(it.address, it.name ?: it.address) }.sortedBy { it.name }))
        }
    }

    @SuppressLint("MissingPermission")
    override fun print(receipt: Receipt, onDone: (Result<Unit>) -> Unit) {
        val target = selected() ?: return onDone(Result.failure(IllegalStateException("Elige primero la impresora")))
        val bt = adapter ?: return onDone(Result.failure(IllegalStateException("Este teléfono no tiene Bluetooth")))
        withPermission({ onDone(Result.failure(IllegalStateException("Sin el permiso de Bluetooth no se puede imprimir"))) }) {
            if (!bt.isEnabled) return@withPermission onDone(Result.failure(IllegalStateException("El Bluetooth está apagado. Enciéndelo y vuelve a intentarlo.")))
            val data = EscPos.bytes(receipt)
            thread(name = "imprimir-comprobante") {
                val result = runCatching {
                    runCatching { bt.cancelDiscovery() }
                    val device = bt.getRemoteDevice(target.address)
                    device.createRfcommSocketToServiceRecord(SPP).use { socket ->
                        socket.connect()
                        socket.outputStream.apply { write(data); flush() }
                        Thread.sleep(400) // que termine de recibir antes de cortar la conexión
                    }
                }.recoverCatching { throw IllegalStateException("No se pudo conectar con «${target.name}». Comprueba que está encendida y cerca.") }
                main.post { onDone(result) }
            }
        }
    }

    override fun shareImage(receipt: Receipt) {
        val dir = File(context.cacheDir, "comprobantes").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Comprobante-${receipt.number}.png")
        file.outputStream().use { render(receipt).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.respaldos", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Enviar comprobante").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Dibuja el comprobante como un ticket blanco (ancho de 58 mm a buena resolución). */
    private fun render(receipt: Receipt): Bitmap {
        val width = 576
        val pad = 28f
        val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = 26f; color = android.graphics.Color.BLACK }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 38f; color = android.graphics.Color.BLACK; textAlign = Paint.Align.CENTER }
        val small = Paint(mono).apply { textAlign = Paint.Align.CENTER }
        // Con tildes en la imagen (no es una impresora): 34 columnas con letra monoespaciada
        val cols = ((width - 2 * pad) / mono.measureText("M")).toInt()
        val body = buildList {
            if (receipt.cancelled) add("*** ANULADO ***")
            add("Comprobante ${receipt.number}")
            add(receipt.date)
            receipt.headerLines.forEach { add(it) }
            add("-".repeat(cols))
            receipt.items.forEach { i -> i.name.chunked(cols).forEach { add(it) }; add(pair("  " + i.detail, i.amount, cols)) }
            add("-".repeat(cols))
            receipt.rows.forEach { add(pair(it.label, it.value, cols)) }
            add("-".repeat(cols))
        }
        val lineH = 36f
        val height = (pad * 2 + (if (receipt.business != null) 60 else 0) + lineH * (body.size + 2)).toInt()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        var y = pad + 34f
        receipt.business?.let { c.drawText(it, width / 2f, y, title); y += 60f }
        body.forEach { line ->
            val strong = receipt.rows.any { it.strong && line.startsWith(it.label) }
            mono.isFakeBoldText = strong
            c.drawText(line, pad, y, mono)
            y += lineH
        }
        y += lineH / 2
        c.drawText(receipt.footer, width / 2f, y, small)
        return bmp
    }

    private fun pair(left: String, right: String, cols: Int): String {
        val l = left.take(maxOf(1, cols - right.length - 1))
        return l + " ".repeat(maxOf(1, cols - l.length - right.length)) + right
    }
}
