package dev.clonni.app.local

import com.android.apksig.apk.ApkUtils
import com.android.apksig.internal.apk.AndroidBinXmlParser
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer

class CopyManifestTest {
    private val launcher = "org.example.calculo.MainActivity"
    private val spec = CopySpec("org.example.calculo", launcher, 24, 36,
        listOf(Component("activity", launcher)))
    private fun manifest(pkg: String, min: Int = 24) =
        CopyManifest().encode(pkg, "Copia 1 · Cálculo", spec.copy(min = min))

    private fun labels(bytes: ByteArray): Map<String, String> {
        val xml = AndroidBinXmlParser(ByteBuffer.wrap(bytes))
        val labels = mutableMapOf<String, String>()
        while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (xml.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            for (i in 0 until xml.attributeCount) {
                if (xml.getAttributeNameResourceId(i) == android.R.attr.label) {
                    labels[xml.name] = xml.getAttributeStringValue(i)
                }
            }
        }
        return labels
    }

    @Test fun plutoUserAgentAcceptsInternalLabelWithoutRenamingLauncher() {
        val label = "Copia 1 · Pluto TV"
        val pkg = "${COPY_PREFIX}c1"
        val previous = labels(CopyManifest().encode(pkg, label, spec, legacyLabel = true))
        assertEquals(mapOf("application" to label), previous)
        fun userAgent(name: String) = Request.Builder().header("User-Agent", "$name/17.6.0")
        assertThrows(IllegalArgumentException::class.java) { userAgent(previous.getValue("application")) }
        val updated = labels(CopyManifest().encode(pkg, label, spec))
        assertEquals("Copia 1 - Pluto TV", updated["application"])
        assertEquals(label, updated["activity"])
        userAgent(updated.getValue("application"))
    }

    @Test fun nonAsciiAliasRetainsDisplayLabelAndHasSafeApplicationName() {
        val alias = "org.example.calculo.Shortcut"
        val shortcut = spec.copy(launcher = alias,
            components = spec.components + Component("activity-alias", alias, targetActivity = launcher))
        val title = "Copia 10 · Cálculo 📱"
        val names = labels(CopyManifest().encode("${COPY_PREFIX}c1", title, shortcut))
        assertEquals(mapOf("application" to "Copia 10 - Calculo", "activity-alias" to title), names)
        assertEquals("Copia 2", applicationLabel("Copia 2 · 中文"))
        assertEquals("AB", applicationLabel("A\r\nB"))
    }

    private fun iconReferences(bytes: ByteArray): List<Pair<String, Int>> {
        val xml = AndroidBinXmlParser(ByteBuffer.wrap(bytes))
        val icons = mutableListOf<Pair<String, Int>>()
        while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (xml.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            for (index in 0 until xml.attributeCount) {
                if (xml.getAttributeName(index) != "icon") continue
                assertEquals(android.R.attr.icon, xml.getAttributeNameResourceId(index))
                assertEquals(AndroidBinXmlParser.VALUE_TYPE_REFERENCE, xml.getAttributeValueType(index))
                icons.add(xml.name to xml.getAttributeIntValue(index))
            }
        }
        return icons
    }

    @Test fun launcherAndAliasInheritOriginalResourceOnlyInBaseApk() {
        val pkg = "${COPY_PREFIX}c1"
        val icon = 0x7f110001
        val alias = "org.example.calculo.Shortcut"
        val direct = spec.copy(launcherIcon = icon)
        val shortcut = direct.copy(launcher = alias,
            components = spec.components + Component("activity-alias", alias, targetActivity = launcher))
        for (copy in listOf(direct, shortcut)) {
            val bytes = CopyManifest().encode(pkg, "Copia 1 · Cálculo", copy)
            assertEquals(listOf("application" to icon), iconReferences(bytes))
            val split = CopyManifest().encode(pkg, "Copia 1 · Cálculo", copy, "config.xxhdpi")
            assertEquals(emptyList<Pair<String, Int>>(), iconReferences(split))
        }
        assertEquals(emptyList<Pair<String, Int>>(), iconReferences(manifest(pkg)))
    }

    @Test fun largeMultiActivityManifestAndConfigSplit() {
        val pkg = "${COPY_PREFIX}c1"
        val components = spec.components + (1..500).map { Component("activity", "org.example.Screen$it") } +
            Component("provider", "org.example.Data", authorities = "${spec.source}.db") +
            Component("service", "org.example.Sync")
        val copy = spec.copy(components = components, permissions = setOf("android.permission.INTERNET"))
        val bytes = CopyManifest().encode(pkg, "Gastos", copy)
        assertEquals(pkg, ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
        val split = CopyManifest().encode(pkg, "Gastos", copy, "config.x86_64")
        assertEquals(pkg, ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(split)))
        assertThrows(IllegalArgumentException::class.java) {
            CopyManifest().encode(pkg, "Gastos", copy, "feature.payment")
        }
    }

    @Test fun timeSyncJobRequiresSystemBindingWithoutRequestingAPermission() {
        val pkg = "${COPY_PREFIX}c1"
        val job = Component("service", "com.authy.authy.services.TimeSyncService", jobService = true)
        val copy = spec.copy(components = spec.components + Component("service", "Other") + job)
        fun encode(value: CopySpec) = CopyManifest().encode(pkg, "Test", value)
        val xml = AndroidBinXmlParser(ByteBuffer.wrap(encode(copy)))
        val protected = mutableListOf<String>()
        while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (xml.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            assertFalse(xml.name == "uses-permission")
            if (xml.name != "service") continue
            val attrs = (0 until xml.attributeCount).associateBy { xml.getAttributeNameResourceId(it) }
            assertEquals(0, xml.getAttributeIntValue(attrs.getValue(android.R.attr.exported)))
            val permission = attrs[android.R.attr.permission] ?: continue
            assertEquals("android.permission.BIND_JOB_SERVICE", xml.getAttributeStringValue(permission))
            protected.add(xml.getAttributeStringValue(attrs.getValue(android.R.attr.name)))
        }
        assertEquals(listOf(job.name), protected)
        assertThrows(IllegalArgumentException::class.java) { encode(copy.copy(permissions = setOf(BIND_JOB))) }
        assertThrows(IllegalArgumentException::class.java) {
            encode(spec.copy(components = spec.components + job.copy(tag = "receiver")))
        }
    }

    @Test fun rejectsSensitivePermissionsAndMissingLauncher() {
        for (unsafe in listOf("android.permission.READ_CALENDAR", "android.permission.READ_CONTACTS",
            "android.permission.INSTALL_PACKAGES")) {
            assertThrows(IllegalArgumentException::class.java) {
                CopyManifest().encode("${COPY_PREFIX}c1", "Test", spec.copy(permissions = setOf(unsafe)))
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            CopyManifest().encode("${COPY_PREFIX}c1", "Test", spec.copy(launcher = "unknown"))
        }
    }

    @Test fun authyOnlyAddsWifiStateIfDeclared() {
        val source = "com.authy.authy"
        val wifi = setOf("android.permission.ACCESS_WIFI_STATE")
        assertEquals(wifi, allowedExtras(source, 36, SPEEDTEST_PERMISSIONS))
        assertEquals(emptySet<String>(), allowedExtras(source, 36, SPEEDTEST_PERMISSIONS - wifi))
        val authy = spec.copy(source = source, permissions = wifi)
        CopyManifest().encode("${COPY_PREFIX}c1", "Test", authy)
        for (permission in SPEEDTEST_PERMISSIONS - wifi) {
            assertThrows(IllegalArgumentException::class.java) {
                CopyManifest().encode("${COPY_PREFIX}c1", "Test", authy.copy(permissions = wifi + permission))
            }
        }
    }

    @Test fun speedtestCanRequestOnlyTheForegroundPermissionsDeclaredByTheOriginal() {
        val declared = setOf("android.permission.ACCESS_COARSE_LOCATION", "android.permission.READ_PHONE_STATE")
        val background = "android.permission.ACCESS_BACKGROUND_LOCATION"
        assertEquals(declared, allowedExtras(SPEEDTEST, 36, declared + background))
        assertEquals(emptySet<String>(), allowedExtras(spec.source, 36, SPEEDTEST_PERMISSIONS))
        assertEquals(emptySet<String>(), allowedExtras(SPEEDTEST, 22, SPEEDTEST_PERMISSIONS))

        val speedtest = spec.copy(source = SPEEDTEST, permissions = SPEEDTEST_PERMISSIONS)
        val pkg = "${COPY_PREFIX}c1"
        val bytes = CopyManifest().encode(pkg, "Copia 1 · Speedtest", speedtest)
        val xml = AndroidBinXmlParser(ByteBuffer.wrap(bytes))
        val written = mutableSetOf<String>()
        while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (xml.eventType == AndroidBinXmlParser.EVENT_START_ELEMENT && xml.name == "uses-permission") {
                written.add(xml.getAttributeStringValue(0))
            }
        }
        assertEquals(declared + setOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_WIFI_STATE",
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC"), written)
        for (invalid in listOf(speedtest.copy(source = spec.source), speedtest.copy(target = 22),
            speedtest.copy(permissions = SPEEDTEST_PERMISSIONS + background))) {
            assertThrows(IllegalArgumentException::class.java) { CopyManifest().encode(pkg, "Test", invalid) }
        }
    }

    @Test fun speedtestDataSyncIsLimitedToTheDeclaredService() {
        val service = Component("service", "com.ookla.mobile4.app.fgs.SpeedtestForegroundService", dataSync = true)
        val copy = spec.copy(source = SPEEDTEST, permissions = SPEEDTEST_PERMISSIONS,
            components = spec.components + service + Component("service", "Other"))
        fun encode(value: CopySpec) = CopyManifest().encode("${COPY_PREFIX}c1", "Speedtest", value)
        val xml = AndroidBinXmlParser(ByteBuffer.wrap(encode(copy)))
        val services = mutableListOf<String>()
        while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
            if (xml.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            for (i in 0 until xml.attributeCount) {
                if (xml.getAttributeNameResourceId(i) != android.R.attr.foregroundServiceType) continue
                assertEquals("service", xml.name)
                assertEquals(1, xml.getAttributeIntValue(i))
                services.add(xml.getAttributeStringValue(0))
            }
        }
        assertEquals(listOf(service.name), services)
        assertThrows(IllegalArgumentException::class.java) {
            encode(copy.copy(permissions = SPEEDTEST_PERMISSIONS - DATA_SYNC_PERMISSION))
        }
        assertThrows(IllegalArgumentException::class.java) {
            encode(copy.copy(components = spec.components + service.copy(tag = "receiver")))
        }
    }

    @Test fun speedtestLoadsTheOptionalSystemHttpLibraryOnlyInBaseApk() {
        val pkg = "${COPY_PREFIX}c1"
        val speedtest = spec.copy(source = SPEEDTEST, apacheHttp = true)
        fun libraries(copy: CopySpec, split: String? = null): List<String> {
            val xml = AndroidBinXmlParser(ByteBuffer.wrap(CopyManifest().encode(pkg, "Test", copy, split)))
            val names = mutableListOf<String>()
            while (xml.next() != AndroidBinXmlParser.EVENT_END_DOCUMENT) {
                if (xml.eventType != AndroidBinXmlParser.EVENT_START_ELEMENT || xml.name != "uses-library") continue
                names.add(xml.getAttributeStringValue(0))
                assertEquals(android.R.attr.required, xml.getAttributeNameResourceId(1))
                assertEquals(0, xml.getAttributeIntValue(1))
            }
            return names
        }
        assertEquals(listOf("org.apache.http.legacy"), libraries(speedtest))
        assertEquals(emptyList<String>(), libraries(speedtest, "config.es"))
        assertEquals(emptyList<String>(), libraries(speedtest.copy(apacheHttp = false)))
        assertThrows(IllegalArgumentException::class.java) { libraries(spec.copy(apacheHttp = true)) }
    }

    @Test fun calendarAccessIsOptInAndLimitedToCalendarSources() {
        val calendar = spec.copy(source = "com.google.android.calendar", permissions = CALENDAR_ACCESS)
        val pkg = "${COPY_PREFIX}c1"
        assertThrows(IllegalArgumentException::class.java) {
            CopyManifest().encode(pkg, "Calendar", calendar)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CopyManifest().encode(pkg, "Otro", spec.copy(requestCalendar = true, permissions = CALENDAR_ACCESS))
        }
        val bytes = CopyManifest().encode(pkg, "Calendar", calendar.copy(requestCalendar = true))
        assertEquals(pkg, ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
    }

    @Test fun preservesVersionAndLauncherAlias() {
        val alias = "org.example.calculo.Shortcut"
        val copy = spec.copy(launcher = alias, versionCode = 22, versionName = "2.2",
            components = spec.components + Component("activity-alias", alias, targetActivity = launcher))
        val bytes = CopyManifest().encode("${COPY_PREFIX}c1", "Cálculo", copy)
        assertEquals(22, ApkUtils.getVersionCodeFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
    }

    @Test fun eachCopyHasItsOwnPackageAndIsNotDebuggable() {
        for (index in 1..3) {
            val pkg = "${COPY_PREFIX}c$index"
            val bytes = manifest(pkg)
            assertEquals(pkg, ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
            assertFalse(ApkUtils.getDebuggableFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
            assertEquals(1, ApkUtils.getVersionCodeFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
        }
    }

    @Test fun keepsTargetSdkAndDoesNotLowerMinimum() {
        for (min in listOf(24, 26, 33)) {
            val bytes = manifest("${COPY_PREFIX}c1", min)
            assertEquals(maxOf(26, min), ApkUtils.getMinSdkVersionFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
            assertEquals(36, ApkUtils.getTargetSdkVersionFromBinaryAndroidManifest(ByteBuffer.wrap(bytes)))
        }
    }

    @Test fun rejectsOriginalOrUnrelatedPackage() {
        assertThrows(IllegalArgumentException::class.java) { manifest("org.example.calculo") }
        assertThrows(IllegalArgumentException::class.java) { manifest("org.example.other") }
    }
}
