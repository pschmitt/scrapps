package dev.pschmitt.scrapps

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Rewrites the string pool of a compiled (binary) Android XML file such as an APK's
 * AndroidManifest.xml. Everything else in the file refers to strings by index, so replacing
 * the pool and fixing the chunk sizes is enough to change a package name, label or meta-data value
 * of any length.
 */
internal object AxmlStrings {
    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val UTF8_FLAG = 1 shl 8

    fun read(xml: ByteArray): List<String> = parse(xml).strings

    /** Returns [xml] with every pool string passed through [transform]. */
    fun rewrite(xml: ByteArray, transform: (String) -> String): ByteArray {
        val pool = parse(xml)
        val newPool = encodePool(pool.strings.map(transform), pool.utf8)
        val out = ByteArray(xml.size - pool.size + newPool.size)
        System.arraycopy(xml, 0, out, 0, pool.offset)
        System.arraycopy(newPool, 0, out, pool.offset, newPool.size)
        System.arraycopy(xml, pool.offset + pool.size, out, pool.offset + newPool.size, xml.size - pool.offset - pool.size)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).putInt(4, out.size)
        return out
    }

    private class Pool(val offset: Int, val size: Int, val utf8: Boolean, val strings: List<String>)

    private fun parse(xml: ByteArray): Pool {
        val buf = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN)
        require(buf.getShort(0).toInt() and 0xffff == RES_XML_TYPE) { "Not a binary XML file" }
        val offset = buf.getShort(2).toInt() and 0xffff
        require(buf.getShort(offset).toInt() and 0xffff == RES_STRING_POOL_TYPE) { "No string pool after the XML header" }
        val size = buf.getInt(offset + 4)
        val count = buf.getInt(offset + 8)
        val styles = buf.getInt(offset + 12)
        val flags = buf.getInt(offset + 16)
        val stringsStart = buf.getInt(offset + 20)
        require(styles == 0) { "Styled strings are not supported" }
        val headerSize = buf.getShort(offset + 2).toInt() and 0xffff
        val utf8 = flags and UTF8_FLAG != 0
        val strings = (0 until count).map { i ->
            val at = offset + stringsStart + buf.getInt(offset + headerSize + 4 * i)
            if (utf8) decodeUtf8(buf, at) else decodeUtf16(buf, at)
        }
        return Pool(offset, size, utf8, strings)
    }

    private fun decodeUtf8(buf: ByteBuffer, start: Int): String {
        var at = start
        // Character count, then byte count; each one or two bytes.
        at += if (buf.get(at).toInt() and 0x80 != 0) 2 else 1
        val high = buf.get(at).toInt() and 0xff
        val length: Int
        if (high and 0x80 != 0) {
            length = ((high and 0x7f) shl 8) or (buf.get(at + 1).toInt() and 0xff)
            at += 2
        } else {
            length = high
            at += 1
        }
        val bytes = ByteArray(length)
        for (i in 0 until length) bytes[i] = buf.get(at + i)
        return String(bytes, Charsets.UTF_8)
    }

    private fun decodeUtf16(buf: ByteBuffer, start: Int): String {
        var at = start
        val high = buf.getShort(at).toInt() and 0xffff
        val length: Int
        if (high and 0x8000 != 0) {
            length = ((high and 0x7fff) shl 16) or (buf.getShort(at + 2).toInt() and 0xffff)
            at += 4
        } else {
            length = high
            at += 2
        }
        val chars = CharArray(length) { buf.getChar(at + 2 * it) }
        return String(chars)
    }

    private fun encodePool(strings: List<String>, utf8: Boolean): ByteArray {
        val data = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { i, s ->
            offsets[i] = data.size()
            if (utf8) {
                val bytes = s.toByteArray(Charsets.UTF_8)
                writeUtf8Length(data, s.length)
                writeUtf8Length(data, bytes.size)
                data.write(bytes)
                data.write(0)
            } else {
                writeUtf16Length(data, s.length)
                s.forEach { c ->
                    data.write(c.code and 0xff)
                    data.write(c.code ushr 8)
                }
                data.write(0)
                data.write(0)
            }
        }
        while (data.size() % 4 != 0) data.write(0)
        val headerSize = 28
        val stringsStart = headerSize + 4 * strings.size
        val total = stringsStart + data.size()
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(RES_STRING_POOL_TYPE.toShort())
        out.putShort(headerSize.toShort())
        out.putInt(total)
        out.putInt(strings.size)
        out.putInt(0)
        out.putInt(if (utf8) UTF8_FLAG else 0)
        out.putInt(stringsStart)
        out.putInt(0)
        offsets.forEach(out::putInt)
        out.put(data.toByteArray())
        return out.array()
    }

    private fun writeUtf8Length(out: ByteArrayOutputStream, length: Int) {
        require(length < 0x8000) { "String too long" }
        if (length > 0x7f) {
            out.write(0x80 or (length ushr 8))
            out.write(length and 0xff)
        } else {
            out.write(length)
        }
    }

    private fun writeUtf16Length(out: ByteArrayOutputStream, length: Int) {
        if (length > 0x7fff) {
            val high = 0x8000 or (length ushr 16)
            out.write(high and 0xff)
            out.write(high ushr 8)
        }
        val low = length and 0xffff
        out.write(low and 0xff)
        out.write(low ushr 8)
    }
}
