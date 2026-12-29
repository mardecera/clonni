package dev.clonni.app.local

import android.R.attr
import com.android.apksig.apk.ApkUtils
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class ManifestTransformTest {
    private val wifi = "android.permission.ACCESS_WIFI_STATE"
    private val camera = "android.permission.CAMERA"
    private val target = ManifestTarget("example.weather", "${COPY_PREFIX}ctest", "Copia 1 · Tiempo",
        "example.weather.Home", 0x7f010001, 23, 36, setOf(wifi))
    private fun name(s: String) = XmlAttr("name", attr.name, 3, text = s)
    private fun named(tag: String, s: String) = XmlNode(tag, listOf(name(s)))
    private val entry = XmlNode("activity-alias", listOf(name(".Home"),
        XmlAttr("targetActivity", attr.targetActivity, 3, text = ".Main")))
    private val activity = XmlNode("activity", listOf(name("Main"),
        XmlAttr("launchMode", attr.launchMode, 16, 1), XmlAttr("exported", attr.exported, 18, -1)))
    private val job = XmlNode("service", listOf(name(".Sync"),
        XmlAttr("permission", attr.permission, 3, text = BIND_JOB),
        XmlAttr("foregroundServiceType", attr.foregroundServiceType, 17, 3)))
    private val app = XmlNode("application", listOf(name(".App"), XmlAttr("debuggable", attr.debuggable, 18, -1)),
        listOf(activity, entry, job, named("uses-library", APACHE_HTTP),
            XmlNode("meta-data", listOf(name("time"), XmlAttr("value", attr.value, 16, 0x7f010123))),
            XmlNode("receiver", listOf(name(".Ready")), listOf(XmlNode("intent-filter",
                children = listOf(named("action", "example.weather.READY"))))),
            XmlNode("provider", listOf(name(".Data"),
                XmlAttr("authorities", attr.authorities, 3, text = "example.weather.data;other.data")))))
    private fun original(application: XmlNode = app) = XmlNode("manifest",
        listOf(XmlAttr("package", 0, 3, text = target.source)),
        listOf(named("uses-permission", wifi), named("uses-permission", camera),
            named("uses-permission", "android.permission.INSTALL_PACKAGES"), application))

    @Test fun differentPackageKeepsTypedManifestWithoutExportingPrivateComponents() {
        val originalBytes = CopyManifest().encodeTree(original())
        val result = ManifestTransform(target).apply(BinaryManifest(originalBytes).parse())
        val bytes = result.encode()
        assertEquals(target.pkg, ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
        assertFalse(ApkUtils.getDebuggableFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
        assertEquals("example.weather.App", result.app[attr.name]?.text)
        assertEquals("example.weather.Home", result.components.single { it[attr.exported]?.data == -1 }[attr.name]?.text)
        assertEquals("example.weather.Main", result.components.single { it.tag == "activity-alias" }[attr.targetActivity]?.text)
        assertEquals(1, result.components.single { it.tag == "activity" }[attr.launchMode]?.data)
        assertEquals(APACHE_HTTP, result.libraries.single()[attr.name]?.text)
        val service = result.components.single { it.tag == "service" }
        assertEquals(BIND_JOB, service[attr.permission]?.text)
        assertEquals(3, service[attr.foregroundServiceType]?.data)
        assertEquals("example.weather.READY", result.components.single { it.tag == "receiver" }
            .children.single().children.single()[attr.name]?.text)
        assertEquals(16, result.app.children.single { it[attr.name]?.text == "time" }[attr.value]?.type)
        assertTrue(result.components.single { it.tag == "provider" }[attr.authorities]!!.text!!
            .split(';').all { it.startsWith(target.pkg + ".") })
        assertEquals(listOf(wifi), result.root.children.filter { it.tag == "uses-permission" }.map { it[attr.name]?.text })
    }

    @Test fun ownedPermissionsAndQueriesAreRewrittenToTheCopyPackage() {
        val owned = "example.weather.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        val original = original().copy(children = original().children + listOf(
            XmlNode("permission", listOf(name(owned), XmlAttr("protectionLevel", attr.protectionLevel, 17, 2))),
            named("uses-permission", owned),
            XmlNode("queries", children = listOf(named("package", "com.whatsapp"))),
        ))
        val result = ManifestTransform(target).apply(original)
        val rewritten = target.pkg + owned.removePrefix(target.source)
        assertEquals(setOf(rewritten), result.selfPermissions)
        assertEquals(rewritten, result.root.children.single { it.tag == "permission" }[attr.name]?.text)
        assertTrue(result.root.children.any { it.tag == "uses-permission" && it[attr.name]?.text == rewritten })
        assertEquals("com.whatsapp", result.root.children.single { it.tag == "queries" }
            .children.single()[attr.name]?.text)
        result.encode()
    }

    @Test fun permissionsAreOptInAndNeverInvented() {
        val denied = "android.permission.ACCESS_BACKGROUND_LOCATION"
        val policy = PermissionPolicy(setOf(wifi, camera, denied), 36)
        assertEquals(setOf(wifi), policy.normal)
        assertEquals(setOf(denied), policy.excluded)
        assertTrue(policy.options.values.contains(setOf(camera)))
        assertEquals(Access.NORMAL, fallbackAccess("android.permission.RECEIVE_BOOT_COMPLETED"))
        assertEquals(Access.EXCLUDED, fallbackAccess(denied))
        assertTrue(PermissionPolicy(policy.declared, 22).options.isEmpty())
        policy.validate(setOf(wifi, camera))
        assertThrows(IllegalArgumentException::class.java) { policy.validate(policy.declared) }
        assertThrows(IllegalArgumentException::class.java) { policy.validate(setOf(camera)) }
        val withCamera = ManifestTransform(target.copy(approved = setOf(wifi, camera))).apply(original())
        assertTrue(withCamera.root.children.any { it[attr.name]?.text == camera })
        assertThrows(IllegalArgumentException::class.java) {
            ManifestTransform(target.copy(approved = setOf("android.permission.RECORD_AUDIO"))).apply(original())
        }
    }

    @Test fun unsupportedBindingsAndImpersonatedEngineMarkersAreNotCopied() {
        val protected = XmlNode("service", listOf(name(".Admin"),
            XmlAttr("permission", attr.permission, 3, text = "android.permission.BIND_ACCESSIBILITY_SERVICE")))
        val extra = listOf(protected, named("meta-data", SOURCE), named("meta-data", ENGINE_MARKER))
        val result = ManifestTransform(target).apply(original(app.copy(children = app.children + extra)))
        assertEquals(1, result.omitted.size)
        assertFalse(result.components.any { it[attr.name]?.text?.endsWith(".Admin") == true })
        assertEquals(ENGINE_VERSION, result.app.children.single { it[attr.name]?.text == ENGINE_MARKER }[attr.value]?.data)
        assertEquals(target.source, result.app.children.single { it[attr.name]?.text == SOURCE }[attr.value]?.text)
    }

    @Test fun rejectsInvalidManifestOrUnresolvedLauncherAndAcceptsConfigOnly() {
        val encoded = CopyManifest().encodeTree(original())
        assertThrows(IllegalArgumentException::class.java) { BinaryManifest(encoded.copyOf(12)).parse() }
        assertThrows(IllegalArgumentException::class.java) {
            ManifestTransform(target).apply(original(app.copy(children = listOf(entry))))
        }
        val split = XmlNode("manifest", original().attrs + XmlAttr("split", 0, 3, text = "config.es"),
            listOf(XmlNode("application", children = listOf(XmlNode("meta-data",
                listOf(name("com.android.vending.derived.apk.id"), XmlAttr("value", attr.value, 16, 4)))))))
        val config = ManifestTransform(target).apply(split, "config.es")
        assertEquals(0, config.app[attr.hasCode]?.data)
        assertEquals("com.android.vending.derived.apk.id", config.app.children.single()[attr.name]?.text)
        config.encode()
        assertThrows(IllegalArgumentException::class.java) { ManifestTransform(target).apply(split, "config.en") }
        assertThrows(IllegalArgumentException::class.java) {
            ManifestTransform(target).apply(split.copy(children = listOf(app)), "config.es")
        }
    }
}
