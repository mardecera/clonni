package dev.clonni.app.local

import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle

// Solo permisos normales explícitamente admitidos. Nunca importar permisos de firma,
// del administrador, de cuentas ni de acceso a los datos personales del dispositivo.
internal val BASIC_PERMISSIONS = setOf(
    "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.VIBRATE", "android.permission.WAKE_LOCK",
    "android.permission.FOREGROUND_SERVICE", "android.permission.MODIFY_AUDIO_SETTINGS",
)

internal val CALENDARS = setOf("com.android.calendar", "com.google.android.calendar", "com.samsung.android.calendar")
internal val CALENDAR_ACCESS = setOf(
    "android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR",
    "android.permission.READ_SYNC_SETTINGS",
)

// Formato v1: estas excepciones solo reproducen el manifiesto antiguo para verificarlo
// byte a byte. Nunca intervienen en el análisis o la escritura de una nueva copia.
internal fun legacyManifest(original: PackageInfo, installed: PackageInfo, target: ManifestTarget): ByteArray {
    val app = requireNotNull(installed.applicationInfo)
    val calendar = installed.requestedPermissions.orEmpty().any { it in CALENDAR_ACCESS }
    val base = original.spec(target.launcher, calendar, app.icon, installed.extraPermissions(target.source))
    val previous = base.copy(apacheHttp = installed.usesApacheHttp(target.source),
        components = if (installed.privateJobs().isEmpty()) base.components.filterNot { it.jobService } else base.components)
    val oldLabel = app.nonLocalizedLabel?.any { it !in ' '..'~' } == true
    return CopyManifest().encode(target.pkg, target.label, previous, legacyLabel = oldLabel)
}

internal const val SPEEDTEST = "org.zwanoo.android.speedtest"
internal const val APACHE_HTTP = "org.apache.http.legacy"
internal fun PackageInfo.usesApacheHttp(source: String = packageName): Boolean =
    source == SPEEDTEST && applicationInfo?.sharedLibraryFiles.orEmpty().any { it.endsWith("/$APACHE_HTTP.jar") }

internal const val DATA_SYNC_PERMISSION = "android.permission.FOREGROUND_SERVICE_DATA_SYNC"
internal val SPEEDTEST_PERMISSIONS = setOf(
    "android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.READ_PHONE_STATE",
    "android.permission.ACCESS_WIFI_STATE", DATA_SYNC_PERMISSION,
)

internal fun allowedExtras(source: String, target: Int, declared: Set<String>): Set<String> = when {
    source == SPEEDTEST && target >= 23 -> SPEEDTEST_PERMISSIONS.intersect(declared)
    source == "com.authy.authy" -> setOf(android.Manifest.permission.ACCESS_WIFI_STATE).intersect(declared)
    else -> emptySet()
}

internal fun PackageInfo.extraPermissions(source: String = packageName): Set<String> =
    allowedExtras(source, applicationInfo?.targetSdkVersion ?: 0, requestedPermissions.orEmpty().toSet())

// Es un requisito del llamador (JobScheduler), no un permiso que reciba la copia.
internal const val BIND_JOB = "android.permission.BIND_JOB_SERVICE"
internal fun PackageInfo.privateJobs(): Set<String> = services.orEmpty()
    .filter { !it.exported && it.permission == BIND_JOB }.mapTo(mutableSetOf()) { it.name }

private val SYSTEM_UTILITIES = CALENDARS + setOf(
    "com.android.calculator2", "com.google.android.calculator", "com.miui.calculator",
    "com.sec.android.app.popupcalculator", "com.coloros.calculator", "com.oneplus.calculator",
    "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
)

internal data class Component(
    val tag: String,
    val name: String,
    val theme: Int = 0,
    val enabled: Boolean = true,
    val authorities: String? = null,
    val metadata: Map<String, Any> = emptyMap(),
    val process: String? = null,
    val initOrder: Int = 0,
    val grantUriPermissions: Boolean = false,
    val targetActivity: String? = null,
    val dataSync: Boolean = false,
    val jobService: Boolean = false,
)

internal data class CopySpec(
    val source: String,
    val launcher: String,
    val min: Int,
    val target: Int,
    val components: List<Component>,
    val permissions: Set<String> = emptySet(),
    val application: String? = null,
    val theme: Int = 0,
    val factory: String? = null,
    val metadata: Map<String, Any> = emptyMap(),
    val versionCode: Int = 1,
    val versionName: String = "1.0",
    val requestCalendar: Boolean = false,
    val launcherIcon: Int = 0,
    val apacheHttp: Boolean = false,
)

internal fun PackageInfo.basicPermissions() = requestedPermissions.orEmpty()
    .filterTo(sortedSetOf()) { it in BASIC_PERMISSIONS }

internal fun PackageInfo.calendarOption(): Set<String> {
    val app = applicationInfo ?: return emptySet()
    if (packageName !in CALENDARS || app.flags and ApplicationInfo.FLAG_SYSTEM == 0) return emptySet()
    return requestedPermissions.orEmpty().filterTo(sortedSetOf()) { it in CALENDAR_ACCESS }
}

internal fun PackageInfo.incompatibility(launcher: String?): String? {
    val app = requireNotNull(applicationInfo)
    val main = activities.orEmpty().find { it.name == launcher }
    return when {
        app.flags and ApplicationInfo.FLAG_SYSTEM != 0 && packageName !in SYSTEM_UTILITIES ->
            "Aplicación del sistema no admitida"
        // Algunas utilidades declaran un UID compartido. Su copia se ejecuta
        // siempre con UID propio y sin acceso a los paquetes del grupo original.
        (sharedUserId != null && packageName !in SYSTEM_UTILITIES) || !instrumentation.isNullOrEmpty() ->
            "Requiere identidad compartida o instrumentación"
        app.targetSdkVersion > Build.VERSION.SDK_INT -> "Requiere otra versión del sistema"
        main == null || !main.exported || main.permission != null ->
            "Actividad de inicio no disponible o protegida"
        splitNames.orEmpty().any { !it.startsWith("config.") } ->
            "Módulos de funciones adicionales no admitidos"
        else -> null
    }
}

@Suppress("DEPRECATION")
private fun Bundle?.entries(): Map<String, Any> {
    if (this == null) return emptyMap()
    return keySet().filterNot { it == SOURCE }.associateWith { get(it) }
        .filterValues { it is String || it is Int || it is Boolean || it is Float }
        .mapValues { requireNotNull(it.value) }
}

// El único componente exportado es la actividad de inicio. Las autoridades y
// los procesos privados pertenecen a la copia, no a la instalación original.
@Suppress("DEPRECATION")
internal fun PackageInfo.spec(
    launcher: String, requestCalendar: Boolean, launcherIcon: Int, extra: Set<String> = emptySet(),
): CopySpec {
    incompatibility(launcher)?.let { error(it) }
    require(extraPermissions().containsAll(extra)) { "La aplicación original ha cambiado sus permisos." }
    val app = requireNotNull(applicationInfo)
    val main = activities.orEmpty().first { it.name == launcher }
    val entry = main.targetActivity ?: main.name
    val screens = activities.orEmpty().filter { it.targetActivity == null }
    require(screens.any { it.name == entry && it.permission == null }) {
        "El acceso directo apunta a una actividad protegida o ausente."
    }
    fun ComponentInfo.component(tag: String) = Component(
        tag, name, enabled = enabled, metadata = metaData.entries(),
        process = processName?.takeIf { it.startsWith("$packageName:") }?.removePrefix(packageName),
    )
    val jobs = privateJobs()
    val components = buildList {
        for (activity in screens) add(activity.component("activity").copy(
            theme = activity.theme, enabled = activity.enabled || activity.name == entry,
        ))
        for (alias in activities.orEmpty().filter { it.targetActivity != null }) {
            add(alias.component("activity-alias").copy(targetActivity = alias.targetActivity))
        }
        fun ServiceInfo.asService(job: Boolean = false): Component {
            val dataSync = DATA_SYNC_PERMISSION in extra && Build.VERSION.SDK_INT >= 29 &&
                foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC != 0
            return component("service").copy(dataSync = dataSync, jobService = job)
        }
        for (service in services.orEmpty()) {
            if (!service.permission.orEmpty().startsWith("android.permission.BIND_")) add(service.asService())
        }
        for (receiver in receivers.orEmpty()) add(receiver.component("receiver"))
        for (provider in providers.orEmpty()) {
            add(provider.component("provider").copy(
                authorities = provider.authority, initOrder = provider.initOrder,
                grantUriPermissions = provider.grantUriPermissions && provider.uriPermissionPatterns.isNullOrEmpty(),
            ))
        }
        // Al final para que no cambien los índices usados en las autoridades de proveedores.
        for (service in services.orEmpty()) if (service.name in jobs) add(service.asService(job = true))
    }
    val optional = if (requestCalendar) calendarOption() else emptySet()
    return CopySpec(packageName, launcher, app.minSdkVersion, app.targetSdkVersion,
        components, basicPermissions() + optional + extra, app.className, app.theme,
        if (Build.VERSION.SDK_INT >= 28) app.appComponentFactory else null, app.metaData.entries(),
        versionCode, versionName ?: versionCode.toString(), optional.isNotEmpty(), launcherIcon, usesApacheHttp())
}
