package com.example.colmado.data.export

/**
 * ZIP mínimo (archivos sin comprimir, «stored»): lo justo para armar un .xlsx en cualquier
 * plataforma sin librerías externas.
 */
internal class ZipWriter {
    private class Entry(val name: ByteArray, val data: ByteArray, val crc: Int, val offset: Int)

    private val out = Bytes()
    private val entries = ArrayList<Entry>()

    fun add(name: String, data: ByteArray) {
        val n = name.encodeToByteArray()
        val crc = crc32(data)
        val offset = out.size
        out.int(0x04034b50); out.short(20); out.short(0x0800); out.short(0) // cabecera local, UTF-8, sin compresión
        out.short(0); out.short(0x21) // hora y fecha (1980-01-01)
        out.int(crc); out.int(data.size); out.int(data.size)
        out.short(n.size); out.short(0)
        out.bytes(n); out.bytes(data)
        entries += Entry(n, data, crc, offset)
    }

    fun finish(): ByteArray {
        val start = out.size
        entries.forEach { e ->
            out.int(0x02014b50); out.short(20); out.short(20); out.short(0x0800); out.short(0)
            out.short(0); out.short(0x21)
            out.int(e.crc); out.int(e.data.size); out.int(e.data.size)
            out.short(e.name.size); out.short(0); out.short(0); out.short(0); out.short(0); out.int(0)
            out.int(e.offset); out.bytes(e.name)
        }
        val size = out.size - start
        out.int(0x06054b50); out.short(0); out.short(0); out.short(entries.size); out.short(entries.size)
        out.int(size); out.int(start); out.short(0)
        return out.toByteArray()
    }

    private companion object {
        val table = IntArray(256) { n ->
            var c = n
            repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
            c
        }

        fun crc32(data: ByteArray): Int {
            var c = -1
            for (b in data) c = table[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
            return c.inv()
        }
    }
}

/** Búfer de bytes que crece (little endian para ZIP). */
internal class Bytes {
    private var buf = ByteArray(4096)
    var size = 0
        private set

    private fun ensure(n: Int) {
        if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n))
    }

    fun byte(v: Int) { ensure(1); buf[size++] = v.toByte() }
    fun short(v: Int) { byte(v and 0xFF); byte((v ushr 8) and 0xFF) }
    fun int(v: Int) { short(v and 0xFFFF); short((v ushr 16) and 0xFFFF) }
    fun bytes(b: ByteArray) { ensure(b.size); b.copyInto(buf, size); size += b.size }
    fun ascii(s: String) = bytes(s.encodeToByteArray())
    fun toByteArray(): ByteArray = buf.copyOf(size)
}
