package dev.clonni.app.local

import android.R.attr
import android.annotation.SuppressLint

internal const val ENGINE_MARKER = "dev.clonni.engine"
internal const val ENGINE_VERSION = 2
internal val COMPONENTS = setOf("activity", "activity-alias", "receiver", "service", "provider")

internal fun rewriteOwned(source: String, pkg: String, value: String) =
    if (value == source || value.startsWith("$source.")) pkg + value.removePrefix(source) else "$pkg.$value"

private fun string(name: String, id: Int, text: String) = XmlAttr(name, id, 3, text = text)
private fun name(value: String) = string("name", attr.name, value)
private fun flag(name: String, id: Int, enabled: Boolean) = XmlAttr(name, id, 18, if (enabled) -1 else 0)
private fun XmlNode.keep(vararg keys: Int) = attrs.filter { it.id in keys }
private fun XmlNode.className(source: String, key: Int = attr.name): String {
    val value = requireNotNull(this[key]?.text) { "Nombre de clase no compatible en $tag." }
    return when {
        value.startsWith('.') -> source + value
        '.' !in value -> "$source.$value"
        else -> value
    }
}

private fun XmlNode.metadata() = children.mapNotNull {
    when {
        it.tag == "meta-data" && it[attr.name]?.text !in setOf(SOURCE, ENGINE_MARKER) ->
            XmlNode(it.tag, it.keep(attr.name, attr.resource, attr.value))
        it.tag == "property" -> XmlNode(it.tag, it.keep(attr.name, attr.resource, attr.value))
        else -> null
    }
}

private fun XmlNode.queries() = XmlNode("queries", children = children.mapNotNull { child ->
    when (child.tag) {
        "package", "provider" -> XmlNode(child.tag, child.keep(attr.name, attr.authorities))
        "intent" -> XmlNode("intent", children = child.children.mapNotNull { part ->
            when (part.tag) {
                "action", "category" -> XmlNode(part.tag, part.keep(attr.name))
                "data" -> XmlNode("data", part.keep(attr.scheme, attr.host, attr.port, attr.path,
                    attr.pathPrefix, attr.pathPattern, attr.mimeType))
                else -> null
            }
        })
        else -> null
    }
})

private fun launcherFilter() = XmlNode("intent-filter", children = listOf(
    XmlNode("action", listOf(name("android.intent.action.MAIN"))),
    XmlNode("category", listOf(name("android.intent.category.LAUNCHER"))),
))

// Nunca publicar enlaces, filtros de otras apps ni un segundo icono en el lanzador.
private fun XmlNode.privateFilters() = children.filter { it.tag == "intent-filter" }.mapNotNull { filter ->
    val parts = filter.children.mapNotNull {
        when (it.tag) {
            "action", "category" -> XmlNode(it.tag, it.keep(attr.name))
            "data" -> XmlNode("data", it.keep(attr.scheme, attr.host, attr.port, attr.path, attr.pathPrefix,
                attr.pathPattern, attr.mimeType))
            else -> null
        }
    }
    if (parts.none { it.tag == "action" } || parts.any {
        it[attr.name]?.text in setOf("android.intent.category.LAUNCHER", "android.intent.category.LEANBACK_LAUNCHER")
    }) null else XmlNode("intent-filter", filter.keep(attr.priority), parts)
}

internal data class ManifestTarget(
    val source: String, val pkg: String, val label: String, val launcher: String, val icon: Int,
    val min: Int, val target: Int, val approved: Set<String>,
)

internal data class Transformed(
    val root: XmlNode, val omitted: List<String>, val selfPermissions: Set<String> = emptySet(),
) {
    val app get() = root.children.single { it.tag == "application" }
    val components get() = app.children.filter { it.tag in COMPONENTS }
    val libraries get() = app.children.filter { it.tag == "uses-library" }

    fun encode(): ByteArray {
        val bytes = CopyManifest().encodeTree(root)
        check(BinaryManifest(bytes).parse() == root) { "El manifiesto generado perdió atributos o componentes." }
        return bytes
    }
}

// Solo serializamos identificadores constantes. Android ignora los atributos de versiones posteriores.
@SuppressLint("InlinedApi")
internal class ManifestTransform(private val to: ManifestTarget) {
    private val omitted = mutableListOf<String>()
    private val source = to.source
    private val pkg = to.pkg
    private val internalLabel = applicationLabel(to.label)
    private val owned = mutableMapOf<String, String>()

    private fun permission(value: String?) = value?.let { owned[it] ?: it }

    fun apply(original: XmlNode, split: String? = null): Transformed {
        require(pkg.startsWith(COPY_PREFIX) && pkg != source && original.raw("package") == source &&
            original.raw("split") == split) { "La APK no corresponde a la aplicación seleccionada." }
        require(original.children.none { it.tag == "instrumentation" || it.tag == "uses-split" }) {
            "La aplicación requiere instrumentación o módulos adicionales."
        }
        val rootAttrs = mutableListOf(string("package", 0, pkg))
        rootAttrs += original.keep(attr.versionCode, attr.versionName, attr.versionCodeMajor)
        val sdk = XmlNode("uses-sdk", listOf(XmlAttr("minSdkVersion", attr.minSdkVersion, 16, maxOf(26, to.min)),
            XmlAttr("targetSdkVersion", attr.targetSdkVersion, 16, to.target)))
        val app = original.children.single { it.tag == "application" }
        if (split != null) {
            require(split.matches(Regex("config\\.[A-Za-z0-9_.]+")) &&
                app.children.all { it.tag == "meta-data" || it.tag == "property" } &&
                original.children.all { it.tag in setOf("uses-sdk", "application", "uses-feature", "meta-data") }) {
                "El módulo $split no es una configuración simple."
            }
            rootAttrs.add(string("split", 0, split))
            val config = app.keep(attr.extractNativeLibs) + flag("hasCode", attr.hasCode, false)
            return result(rootAttrs, listOf(sdk, XmlNode("application", config, app.metadata())))
        }
        for (node in original.children.filter { it.tag == "permission" }) {
            val current = requireNotNull(node[attr.name]?.text) { "Permiso propio sin nombre." }
            owned[current] = rewriteOwned(source, pkg, current)
        }
        val declared = original.children.filter { it.tag in setOf("uses-permission", "uses-permission-sdk-23") }
        val permissions = declared.mapNotNull { node ->
            val current = node[attr.name]?.text ?: return@mapNotNull null
            val mapped = owned[current] ?: current.takeIf { it in to.approved } ?: return@mapNotNull null
            XmlNode(node.tag, listOf(name(mapped)) + node.keep(attr.maxSdkVersion, attr.usesPermissionFlags))
        }
        require(permissions.mapNotNull { it[attr.name]?.text }.toSet().containsAll(to.approved)) {
            "Una declaración de permisos no coincide con la APK original."
        }
        val defined = original.children.filter { it.tag == "permission" }.map { node ->
            val mapped = owned.getValue(requireNotNull(node[attr.name]?.text))
            XmlNode("permission", listOf(name(mapped)) + node.keep(attr.protectionLevel, attr.label,
                attr.description, attr.permissionGroup))
        }
        val applicationAttrs = app.keep(attr.theme, attr.hardwareAccelerated, attr.largeHeap, attr.supportsRtl,
            attr.networkSecurityConfig, attr.usesCleartextTraffic, attr.resizeableActivity, attr.appCategory,
            attr.enableOnBackInvokedCallback, attr.localeConfig, attr.directBootAware).toMutableList()
        for ((key, field) in listOf(attr.name to "name", attr.appComponentFactory to "appComponentFactory")) {
            if (app[key] != null) applicationAttrs.add(string(field, key, app.className(source, key)))
        }
        applicationAttrs.add(string("label", attr.label, internalLabel))
        applicationAttrs.add(flag("allowBackup", attr.allowBackup, false))
        applicationAttrs.add(flag("extractNativeLibs", attr.extractNativeLibs, true))
        if (to.icon != 0) applicationAttrs.add(XmlAttr("icon", attr.icon, 1, to.icon))
        val children = mutableListOf(
            XmlNode("meta-data", listOf(name(SOURCE), string("value", attr.value, source))),
            XmlNode("meta-data", listOf(name(ENGINE_MARKER), XmlAttr("value", attr.value, 16, ENGINE_VERSION))),
        )
        children += app.metadata()
        for (child in app.children) {
            when (child.tag) {
                "meta-data", "property" -> Unit
                "uses-library", "uses-native-library" -> {
                    require(!child[attr.name]?.text.isNullOrBlank()) { "Biblioteca sin nombre." }
                    children.add(XmlNode(child.tag, child.keep(attr.name, attr.required)))
                }
                "uses-static-library", "uses-sdk-library", "static-library", "sdk-library" ->
                    error("Dependencia de biblioteca versionada no compatible: ${child.tag}.")
                in COMPONENTS -> component(child)?.let(children::add)
                else -> omitted.add(child.tag)
            }
        }
        require(children.count { it[attr.exported]?.data == -1 } == 1) { "No se encontró un lanzador único." }
        val aliases = children.filter { it.tag == "activity-alias" }
        val activities = children.filter { it.tag == "activity" }.associateBy { it[attr.name]?.text }
        for (alias in aliases) {
            val target = requireNotNull(activities[alias[attr.targetActivity]?.text]) { "Alias sin actividad." }
            if (alias[attr.exported]?.data == -1) require(target[attr.permission] == null) { "Alias protegido." }
        }
        val features = original.children.filter { it.tag == "uses-feature" }.map {
            XmlNode(it.tag, it.keep(attr.name, attr.required, attr.glEsVersion, attr.version))
        }
        val queries = original.children.filter { it.tag == "queries" }.map { it.queries() }
        val manifestMeta = original.metadata()
        val known = setOf("application", "uses-sdk", "uses-feature", "uses-permission",
            "uses-permission-sdk-23", "permission", "queries", "meta-data", "property")
        omitted += original.children.filter { it.tag !in known }.map { it.tag }
        val self = permissions.mapNotNull { it[attr.name]?.text }.filter { it.startsWith("$pkg.") }.toSet()
        return result(rootAttrs, listOf(sdk) + defined + permissions + features + queries + manifestMeta +
            XmlNode("application", applicationAttrs, children), self)
    }

    private fun component(node: XmlNode): XmlNode? {
        val cls = node.className(source)
        val main = node.tag in setOf("activity", "activity-alias") && cls == to.launcher
        val permission = node[attr.permission]?.text
        if (node.tag == "service" && permission?.startsWith("android.permission.BIND_") == true &&
            permission != BIND_JOB) {
            omitted.add("servicio protegido: ${cls.substringAfterLast('.')}")
            return null
        }
        require(!main || node[attr.permission] == null) { "El lanzador requiere un permiso." }
        val attrs = mutableListOf(name(cls), flag("exported", attr.exported, main))
        if (!main) {
            attrs += node.keep(attr.enabled, attr.label, attr.icon)
            permission(node[attr.permission]?.text)?.let { attrs.add(string("permission", attr.permission, it)) }
        }
        if (main && to.label != internalLabel) attrs.add(string("label", attr.label, to.label))
        attrs += node.keep(attr.directBootAware)
        node[attr.process]?.text?.let {
            val process = it.removePrefix(source)
            if (process.startsWith(':')) attrs.add(string("process", attr.process, process))
            else if (it != source) omitted.add("proceso externo")
        }
        val nested = node.metadata().toMutableList()
        when (node.tag) {
            "activity" -> attrs += node.keep(attr.theme, attr.launchMode, attr.configChanges,
                attr.screenOrientation, attr.windowSoftInputMode, attr.noHistory, attr.excludeFromRecents,
                attr.hardwareAccelerated, attr.resizeableActivity, attr.supportsPictureInPicture,
                attr.documentLaunchMode, attr.stateNotNeeded, attr.enableOnBackInvokedCallback)
            "activity-alias" -> attrs.add(string("targetActivity", attr.targetActivity,
                node.className(source, attr.targetActivity)))
            "service" -> attrs += node.keep(attr.foregroundServiceType, attr.isolatedProcess, attr.stopWithTask)
            "provider" -> {
                val authorities = requireNotNull(node[attr.authorities]?.text) { "Proveedor sin autoridad compatible." }
                val mapped = authorities.split(';').joinToString(";") {
                    if (it.startsWith("$source.")) pkg + it.removePrefix(source) else "$pkg.external.$it"
                }
                attrs.add(string("authorities", attr.authorities, mapped))
                attrs += node.keep(attr.initOrder)
                permission(node[attr.readPermission]?.text)?.let {
                    attrs.add(string("readPermission", attr.readPermission, it))
                }
                permission(node[attr.writePermission]?.text)?.let {
                    attrs.add(string("writePermission", attr.writePermission, it))
                }
                if (node.children.none { it.tag == "grant-uri-permission" || it.tag == "path-permission" }) {
                    attrs += node.keep(attr.grantUriPermissions)
                } else omitted.add("delegación de URI restringida")
            }
        }
        if (main) nested.add(launcherFilter()) else if (node.tag != "provider") nested += node.privateFilters()
        return XmlNode(node.tag, attrs, nested)
    }

    private fun result(attrs: List<XmlAttr>, children: List<XmlNode>, self: Set<String> = emptySet()): Transformed {
        // Android ordena los atributos por ID. Comparar el árbol serializado con ese mismo orden.
        fun sorted(node: XmlNode): XmlNode {
            require(node.attrs.distinctBy { it.name }.size == node.attrs.size)
            return node.copy(attrs = node.attrs.sortedBy { if (it.id == 0) Int.MAX_VALUE else it.id },
                children = node.children.map(::sorted))
        }
        return Transformed(sorted(XmlNode("manifest", attrs, children)), omitted.distinct(), self)
    }
}
