package dev.clonni.app.local

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

internal const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private const val MAX_XML = 4 * 1024 * 1024

// Conservar el tipo de Res_value es importante: una referencia no es un entero ni texto.
internal data class XmlAttr(val name: String, val id: Int, val type: Int, val data: Int = 0, val text: String? = null)
internal data class XmlNode(
    val tag: String, val attrs: List<XmlAttr> = emptyList(), val children: List<XmlNode> = emptyList(),
) {
    operator fun get(id: Int) = attrs.firstOrNull { it.id == id }
    fun raw(name: String) = attrs.firstOrNull { it.id == 0 && it.name == name }?.text
}

internal fun readManifest(path: String): XmlNode = ZipFile(File(path)).use { zip ->
    val entry = requireNotNull(zip.getEntry("AndroidManifest.xml")) { "Falta el manifiesto." }
    require(entry.size in 8L..MAX_XML.toLong()) { "Tamaño de manifiesto no compatible." }
    val bytes = ByteArray(entry.size.toInt())
    zip.getInputStream(entry).buffered().use { input ->
        java.io.DataInputStream(input).readFully(bytes)
        require(input.read() == -1)
    }
    BinaryManifest(bytes).parse()
}

/** Lee los chunks RES_XML de la APK instalada. Nunca resuelve clases ni ejecuta código de la app. */
internal class BinaryManifest(private val bytes: ByteArray) {
    private val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun u16(pos: Int) = buf.getShort(pos).toInt() and 0xffff
    private fun int(pos: Int) = buf.getInt(pos)
    private var strings = emptyList<String>()
    private var ids = IntArray(0)

    private fun pool(start: Int, header: Int, end: Int): List<String> {
        require(header >= 28 && strings.isEmpty())
        val count = int(start + 8)
        val utf8 = int(start + 16) and 256 != 0
        val offset = int(start + 20)
        require(count in 1..65536 && offset in (header + count * 4)..(end - start))
        val base = start + offset
        var budget = MAX_XML
        return List(count) { i ->
            val relative = int(start + header + i * 4)
            require(relative in 0 until end - base)
            var pos = base + relative
            fun length8(): Int {
                require(pos < end)
                val first = bytes[pos++].toInt() and 255
                if (first < 128) return first
                require(pos < end)
                return ((first and 127) shl 8) or (bytes[pos++].toInt() and 255)
            }
            val length = if (utf8) length8() else u16(pos).also { pos += 2 }
            require(length < 32768)
            val size = if (utf8) length8() else length * 2
            budget -= size
            require(budget >= 0 && pos + size + (if (utf8) 1 else 2) <= end)
            String(bytes, pos, size, if (utf8) Charsets.UTF_8 else Charsets.UTF_16LE)
        }
    }

    private fun attributes(ext: Int, end: Int): List<XmlAttr> {
        val start = ext + u16(ext + 8)
        val width = u16(ext + 10)
        val count = u16(ext + 12)
        require(start >= ext + 20 && width == 20 && start + width * count <= end)
        val attrs = mutableListOf<XmlAttr>()
        for (i in 0 until count) {
            val at = start + width * i
            val ns = int(at)
            val key = int(at + 4)
            val name = strings[key]
            val id = when {
                ns == -1 && name in setOf("package", "split") -> 0
                ns >= 0 && strings[ns] == ANDROID_NS -> ids.getOrNull(key) ?: continue
                else -> continue
            }
            val type = bytes[at + 15].toInt() and 255
            val data = int(at + 16)
            require(u16(at + 12) == 8)
            attrs.add(if (type == 3) XmlAttr(name, id, type, text = strings[data]) else XmlAttr(name, id, type, data))
        }
        require(attrs.distinctBy { it.name }.size == attrs.size)
        require(attrs.filter { it.id != 0 }.distinctBy { it.id }.size == attrs.count { it.id != 0 })
        return attrs
    }

    fun parse(): XmlNode {
        require(bytes.size in 8..MAX_XML && int(0) == 0x00080003 && int(4) == bytes.size)
        val stack = ArrayDeque<XmlNode>()
        val children = ArrayDeque<MutableList<XmlNode>>()
        children.add(mutableListOf())
        var pos = 8
        var nodes = 0
        while (pos < bytes.size) {
            require(pos <= bytes.size - 8)
            val header = u16(pos + 2)
            val size = int(pos + 4)
            require(header >= 8 && size in header..(bytes.size - pos))
            val end = pos + size
            val ext = pos + header
            when (u16(pos)) {
                1 -> strings = pool(pos, header, end)
                0x180 -> {
                    require(ids.isEmpty() && (end - ext) % 4 == 0 && (end - ext) / 4 <= strings.size)
                    ids = IntArray((end - ext) / 4) { int(ext + 4 * it) }
                }
                0x102 -> {
                    require(ext + 20 <= end && stack.size < 64 && ++nodes <= 32000)
                    require(int(ext) == -1)
                    stack.add(XmlNode(strings[int(ext + 4)], attributes(ext, end)))
                    children.add(mutableListOf())
                }
                0x103 -> {
                    require(ext + 8 <= end && stack.isNotEmpty())
                    val node = stack.removeLast()
                    require(strings[int(ext + 4)] == node.tag)
                    val nested = children.removeLast()
                    children.last().add(node.copy(children = nested))
                }
                0x100, 0x101 -> Unit // La tabla de cadenas ya contiene los URI de espacios de nombres.
                else -> error("Formato de manifiesto no compatible.")
            }
            pos = end
        }
        return children.single().single().also { require(it.tag == "manifest") }
    }
}
