package dev.clonni.app.local

import android.R.attr
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build

// Segunda lectura independiente: comprobar lo que realmente registraría PackageManager.
internal fun verifyGenerated(info: PackageInfo, target: ManifestTarget, manifest: Transformed) {
    val app = requireNotNull(info.applicationInfo)
    check(info.packageName == target.pkg && info.sharedUserId == null && info.instrumentation.isNullOrEmpty() &&
        app.flags and (ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_ALLOW_BACKUP) == 0 &&
        app.metaData?.getString(SOURCE) == target.source && app.metaData?.getInt(ENGINE_MARKER) == ENGINE_VERSION &&
        app.icon == target.icon && app.nonLocalizedLabel?.toString() == applicationLabel(target.label)) {
        "La identidad o el aislamiento de la copia no coinciden."
    }
    val requested = info.requestedPermissions.orEmpty().toSet()
    check(requested.containsAll(target.approved) && requested - target.approved == manifest.selfPermissions) {
        "Los permisos generados no coinciden con los aprobados."
    }
    val activities = info.activities.orEmpty()
    val services = info.services.orEmpty()
    val receivers = info.receivers.orEmpty()
    val providers = info.providers.orEmpty()
    check(activities.filter { it.exported }.singleOrNull()?.let {
        it.name == target.launcher && it.permission == null && it.enabled
    } == true && services.none { it.exported } && receivers.none { it.exported } && providers.none { it.exported }) {
        "Solo debe estar expuesta la actividad de inicio."
    }
    val components = manifest.components.groupBy { it.tag }
    fun names(tag: String) = components[tag].orEmpty().map { it[attr.name]?.text }.toSet()
    check(activities.map { it.name }.toSet() == names("activity") + names("activity-alias") &&
        services.map { it.name }.toSet() == names("service") &&
        receivers.map { it.name }.toSet() == names("receiver") &&
        providers.map { it.name }.toSet() == names("provider")) {
        "Android no reconoce todos los componentes de la copia."
    }
    val authorities = providers.flatMap { it.authority.split(';') }
    check(authorities.all { it.startsWith("${target.pkg}.") } && authorities.distinct().size == authorities.size) {
        "Una autoridad de proveedor está repetida o no está aislada."
    }
    val byName = services.associateBy { it.name }
    for (service in components["service"].orEmpty()) {
        val actual = byName.getValue(requireNotNull(service[attr.name]?.text))
        check(actual.permission == service[attr.permission]?.text) { "La protección de ${actual.name} cambió." }
        if (Build.VERSION.SDK_INT >= 29) {
            val type = service[attr.foregroundServiceType]
            if (type != null && type.type in 16..17) check(actual.foregroundServiceType == type.data) {
                "Android no reconoció el tipo de servicio de ${actual.name}."
            }
        }
    }
}
