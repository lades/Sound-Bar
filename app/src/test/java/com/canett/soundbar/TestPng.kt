package com.canett.soundbar

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

object TestPng {
    /** PNG minimal (RGB, sans filtre) : la JVM des tests n'a pas java.awt à côté d'android.jar. */
    fun encode(rgb: IntArray, width: Int, height: Int): ByteArray {
        fun chunk(out: DataOutputStream, type: String, data: ByteArray) {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            out.writeInt(data.size)
            out.write(typeBytes)
            out.write(data)
            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(data)
            out.writeInt(crc.value.toInt())
        }
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(width)
            writeInt(height)
            writeByte(8) // 8 bits par canal
            writeByte(2) // RGB
            writeByte(0)
            writeByte(0)
            writeByte(0)
        }
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            for (y in 0 until height) {
                z.write(0)
                for (x in 0 until width) {
                    val c = rgb[y * width + x]
                    z.write((c shr 16) and 0xFF)
                    z.write((c shr 8) and 0xFF)
                    z.write(c and 0xFF)
                }
            }
        }
        val file = ByteArrayOutputStream()
        val out = DataOutputStream(file)
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(out, "IHDR", header.toByteArray())
        chunk(out, "IDAT", raw.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        return file.toByteArray()
    }
}
