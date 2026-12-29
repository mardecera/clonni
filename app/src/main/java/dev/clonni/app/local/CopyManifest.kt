package dev.clonni.app.local

import android.R.attr
import android.annotation.SuppressLint
import android.content.pm.ServiceInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer

internal const val COPY_PREFIX = "dev.clonni.copy."
internal const val SOURCE = "dev.clonni.source"

// Constantes del XML binario. CopySpec solo activa dataSync a partir de Android 10.
@SuppressLint("InlinedApi")
private const val SERVICE_TYPE_ATTR = attr.foregroundServiceType
@SuppressLint("InlinedApi")
private const val DATA_SYNC_TYPE = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC

// Algunas apps incluyen ApplicationInfo.loadLabel() en User-Agent. OkHttp exige ASCII imprimible.
// La actividad del lanzador conserva el nombre visible completo, incluidos los acentos.
internal fun applicationLabel(label: String): String =
    Normalizer.normalize(label.replace('·', '-'), Normalizer.Form.NFD)
        .filter { it in ' '..'~' }.trim().trimEnd('-').trimEnd().ifEmpty { "Copia" }

/** Android binary XML (ResourceTypes.h). Un escritor por manifiesto. */
internal class CopyManifest {
    private val ids = linkedMapOf(
        "theme" to attr.theme, "label" to attr.label, "name" to attr.name,
        "exported" to attr.exported, "value" to attr.value, "minSdkVersion" to attr.minSdkVersion,
        "versionCode" to attr.versionCode, "targetSdkVersion" to attr.targetSdkVersion,
        "allowBackup" to attr.allowBackup, "enabled" to attr.enabled,
        "authorities" to attr.authorities, "process" to attr.process,
        "initOrder" to attr.initOrder,
        "hasCode" to attr.hasCode, "extractNativeLibs" to attr.extractNativeLibs,
        "resource" to attr.resource, "grantUriPermissions" to attr.grantUriPermissions,
        "versionName" to attr.versionName, "targetActivity" to attr.targetActivity,
    ).apply {
        if (android.os.Build.VERSION.SDK_INT >= 28) put("appComponentFactory", attr.appComponentFactory)
    }
    private val pool = ids.keys.toMutableList()
    private val indices = pool.withIndex().associate { it.value to it.index }.toMutableMap()
    private var namespace = -1
    private var output = ByteBuffer.allocate(32 * 1024).order(ByteOrder.LITTLE_ENDIAN)

    private fun index(text: String): Int = indices.getOrPut(text) {
        require(text.length < 32768) { "Texto de manifiesto demasiado largo." }
        pool.add(text)
        pool.lastIndex
    }

    private fun reserve(bytes: Int) {
        if (output.remaining() >= bytes) return
        val required = output.position() + bytes
        require(required <= 4 * 1024 * 1024) { "El manifiesto supera los 4 MiB." }
        val buffer = ByteBuffer.allocate(maxOf(required, output.capacity() * 2)).order(ByteOrder.LITTLE_ENDIAN)
        output.flip()
        buffer.put(output)
        output = buffer
    }

    private fun ints(vararg values: Int) {
        reserve(values.size * 4)
        values.forEach { output.putInt(it) }
    }

    private fun node(type: Int, size: Int) = ints(0x00100000 or type, size, 1, -1)

    private data class Attribute(val name: String, val type: Int, val data: Int)
    private fun text(name: String, value: String) = Attribute(name, 3, index(value))
    private fun number(name: String, value: Int) = Attribute(name, 16, value)
    private fun flag(name: String, value: Boolean) = Attribute(name, 18, if (value) -1 else 0)

    private fun metadata(values: Map<String, Any>) {
        for ((key, value) in values) {
            if (key == SOURCE) continue
            val attr = when (value) {
                is Boolean -> flag("value", value)
                is String -> text("value", value)
                is Float -> Attribute("value", 4, value.toBits())
                is Int -> if (value ushr 24 == 0x7f) Attribute("resource", 1, value) else number("value", value)
                else -> continue
            }
            element("meta-data", text("name", key), attr)
        }
    }

    private fun element(name: String, vararg attributes: Attribute, body: () -> Unit = {}) {
        val tag = index(name)
        node(0x102, 36 + 20 * attributes.size)
        ints(-1, tag, 0x00140014, attributes.size, 0)
        for (a in attributes.sortedBy { ids[it.name] ?: Int.MAX_VALUE }) {
            ints(if (a.name in ids) namespace else -1, index(a.name),
                if (a.type == 3) a.data else -1, (a.type shl 24) or 8, a.data)
        }
        body()
        node(0x103, 24)
        ints(-1, tag)
    }

    // Motor actual: conservar atributos tipados y la jerarquía del manifiesto transformado.
    fun encodeTree(root: XmlNode): ByteArray {
        ids.clear()
        pool.clear()
        indices.clear()
        fun collect(node: XmlNode) {
            for (a in node.attrs) {
                if (a.id == 0) {
                    require(a.name == "package" || a.name == "split")
                    continue
                }
                require(a.name != "package" && a.name != "split" && a.id ushr 24 == 1)
                require(ids.getOrPut(a.name) { a.id } == a.id)
                index(a.name)
            }
            node.children.forEach(::collect)
        }
        collect(root)
        namespace = index(ANDROID_NS)
        val prefix = index("android")
        node(0x100, 24)
        ints(prefix, namespace)
        fun write(item: XmlNode) {
            val attrs = item.attrs.map {
                if (it.type == 3) text(it.name, requireNotNull(it.text)) else Attribute(it.name, it.type, it.data)
            }
            element(item.tag, *attrs.toTypedArray()) { item.children.forEach(::write) }
        }
        write(root)
        return finish(prefix)
    }

    // Formato v1 congelado: solo para comprobar copias antiguas antes de migrarlas.
    fun encode(
        pkg: String, label: String, spec: CopySpec, split: String? = null,
        legacyLabel: Boolean = false,
    ): ByteArray {
        require(pkg.startsWith(COPY_PREFIX) && pkg != spec.source)
        val calendar = spec.requestCalendar && spec.source in CALENDARS
        val extra = allowedExtras(spec.source, spec.target, spec.permissions)
        require(spec.permissions.all { it in BASIC_PERMISSIONS || it in extra || (calendar && it in CALENDAR_ACCESS) })
        fun Component.isLauncher() = (tag == "activity" || tag == "activity-alias") && name == spec.launcher
        require(spec.components.count { it.isLauncher() } == 1)
        // Sin icono conservamos exactamente el formato anterior para validar las actualizaciones.
        if (split == null && spec.launcherIcon != 0) {
            ids["icon"] = attr.icon
            index("icon")
        }
        if (split == null && spec.components.any { it.dataSync }) {
            require(DATA_SYNC_PERMISSION in extra)
            ids["foregroundServiceType"] = SERVICE_TYPE_ATTR
            index("foregroundServiceType")
        }
        if (split == null && spec.apacheHttp) {
            require(spec.source == SPEEDTEST)
            ids["required"] = attr.required
            index("required")
        }
        if (split == null && spec.components.any { it.jobService }) {
            ids["permission"] = attr.permission
            index("permission")
        }
        namespace = index("http://schemas.android.com/apk/res/android")
        val prefix = index("android")
        node(0x100, 24)
        ints(prefix, namespace)
        val root = mutableListOf(text("package", pkg), number("versionCode", spec.versionCode),
            text("versionName", spec.versionName))
        if (split != null) {
            require(split.matches(Regex("config\\.[A-Za-z0-9_.]+")))
            root.add(text("split", split))
        }
        element("manifest", *root.toTypedArray()) {
            element("uses-sdk", number("minSdkVersion", maxOf(26, spec.min)), number("targetSdkVersion", spec.target))
            if (split != null) {
                element("application", flag("hasCode", false))
                return@element
            }
            spec.permissions.forEach { element("uses-permission", text("name", it)) }
            val internalLabel = if (legacyLabel) label else applicationLabel(label)
            val app = mutableListOf(text("label", internalLabel), flag("allowBackup", false), flag("extractNativeLibs", true))
            spec.application?.let { app.add(text("name", it)) }
            spec.factory?.let { app.add(text("appComponentFactory", it)) }
            if (spec.theme != 0) app.add(Attribute("theme", 1, spec.theme))
            // El lanzador (actividad o alias) hereda la referencia adaptativa de la aplicación.
            if (spec.launcherIcon != 0) app.add(Attribute("icon", 1, spec.launcherIcon))
            element("application", *app.toTypedArray()) {
                if (spec.apacheHttp) element("uses-library", text("name", APACHE_HTTP), flag("required", false))
                element("meta-data", text("name", SOURCE), text("value", spec.source))
                metadata(spec.metadata)
                spec.components.forEachIndexed { i, component ->
                    val main = component.isLauncher()
                    val attributes = mutableListOf(text("name", component.name), flag("exported", main))
                    if (main && label != internalLabel) attributes.add(text("label", label))
                    component.targetActivity?.let { attributes.add(text("targetActivity", it)) }
                    if (!component.enabled) attributes.add(flag("enabled", false))
                    if (component.jobService) {
                        require(component.tag == "service")
                        attributes.add(text("permission", BIND_JOB))
                    }
                    if (component.dataSync) {
                        require(component.tag == "service")
                        attributes.add(number("foregroundServiceType", DATA_SYNC_TYPE))
                    }
                    if (component.theme != 0) attributes.add(Attribute("theme", 1, component.theme))
                    component.process?.let { attributes.add(text("process", it)) }
                    component.authorities?.let {
                        val names = it.split(';').mapIndexed { j, authority ->
                            if (authority.startsWith("${spec.source}.")) pkg + authority.removePrefix(spec.source)
                            else "$pkg.provider$i.p$j"
                        }
                        attributes.add(text("authorities", names.joinToString(";")))
                        attributes.add(number("initOrder", component.initOrder))
                        if (component.grantUriPermissions) attributes.add(flag("grantUriPermissions", true))
                    }
                    element(component.tag, *attributes.toTypedArray()) {
                        metadata(component.metadata)
                        if (main) element("intent-filter") {
                            element("action", text("name", "android.intent.action.MAIN"))
                            element("category", text("name", "android.intent.category.LAUNCHER"))
                        }
                    }
                }
            }
        }
        return finish(prefix)
    }

    private fun finish(prefix: Int): ByteArray {
        node(0x101, 24)
        ints(prefix, namespace)
        val tree = output.array().copyOf(output.position())
        output.clear()
        ints(0x00080003, 0)
        val start = output.position()
        val dataStart = 28 + 4 * pool.size
        ints(0x001c0001, 0, pool.size, 0, 0, dataStart, 0)
        reserve(4 * pool.size)
        output.position(start + dataStart)
        pool.forEachIndexed { i, value ->
            reserve(8 + 2 * value.length)
            output.putInt(start + 28 + i * 4, output.position() - start - dataStart)
            output.putShort(value.length.toShort())
            output.put(value.toByteArray(Charsets.UTF_16LE))
            output.putShort(0)
        }
        while (output.position() % 4 != 0) output.put(0)
        output.putInt(start + 4, output.position() - start)
        ints(0x00080180, 8 + 4 * ids.size)
        ints(*ids.values.toIntArray())
        reserve(tree.size)
        output.put(tree)
        output.putInt(4, output.position())
        return output.array().copyOf(output.position())
    }
}
