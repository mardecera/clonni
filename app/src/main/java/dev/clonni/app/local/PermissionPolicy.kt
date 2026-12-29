package dev.clonni.app.local

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo

internal enum class Access { NORMAL, OPTIONAL, EXCLUDED }

// Permisos normales frecuentes. En el dispositivo, PackageManager completa la clasificación.
internal val NORMAL_ACCESS = BASIC_PERMISSIONS + setOf(
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.USE_BIOMETRIC", "android.permission.USE_FINGERPRINT",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC", "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
    "android.permission.FOREGROUND_SERVICE_LOCATION", "android.permission.FOREGROUND_SERVICE_CAMERA",
    "android.permission.FOREGROUND_SERVICE_MICROPHONE", "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING",
    "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.NFC",
    "android.permission.READ_BASIC_PHONE_STATE", "android.permission.HIGH_SAMPLING_RATE_SENSORS",
    "android.permission.ACCESS_ADSERVICES_AD_ID", "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
    "android.permission.ACCESS_ADSERVICES_TOPICS", "com.google.android.gms.permission.AD_ID",
)

internal val OPTIONAL_ACCESS = linkedMapOf(
    "Solicitar acceso al calendario" to CALENDAR_ACCESS,
    "Solicitar ubicación durante el uso" to setOf(
        "android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"),
    "Solicitar estado del teléfono" to setOf("android.permission.READ_PHONE_STATE"),
    "Solicitar acceso a la cámara" to setOf("android.permission.CAMERA"),
    "Solicitar acceso al micrófono" to setOf("android.permission.RECORD_AUDIO"),
    "Solicitar notificaciones" to setOf("android.permission.POST_NOTIFICATIONS"),
    "Solicitar acceso a contactos" to setOf(
        "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS", "android.permission.GET_ACCOUNTS"),
    "Solicitar acceso a archivos" to setOf(
        "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"),
)

private const val BACKGROUND_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"

internal fun fallbackAccess(permission: String): Access = when {
    permission == BACKGROUND_LOCATION -> Access.EXCLUDED
    permission in CALENDAR_ACCESS -> Access.OPTIONAL
    permission in NORMAL_ACCESS -> Access.NORMAL
    OPTIONAL_ACCESS.values.any { permission in it } -> Access.OPTIONAL
    else -> Access.EXCLUDED
}

internal fun PackageManager.access(permission: String): Access {
    val info = try {
        getPermissionInfo(permission, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        return fallbackAccess(permission)
    }
    val flags = info.protectionLevel and PermissionInfo.PROTECTION_MASK_FLAGS
    if (flags and (PermissionInfo.PROTECTION_FLAG_PRIVILEGED or PermissionInfo.PROTECTION_FLAG_SYSTEM) != 0) {
        return Access.EXCLUDED
    }
    return when (info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE) {
        PermissionInfo.PROTECTION_NORMAL -> Access.NORMAL
        PermissionInfo.PROTECTION_DANGEROUS -> Access.OPTIONAL
        else -> Access.EXCLUDED
    }
}

internal data class PermissionPolicy(
    val declared: Set<String>, val target: Int, val kinds: Map<String, Access> = emptyMap(),
) {
    private fun kind(permission: String) = kinds[permission] ?: fallbackAccess(permission)
    private val visible = declared.filterNot { it == BACKGROUND_LOCATION }.toSet()
    val normal = visible.filterTo(sortedSetOf()) {
        it !in CALENDAR_ACCESS && (kind(it) == Access.NORMAL || (target < 23 && kind(it) == Access.OPTIONAL))
    }
    val options = buildMap {
        for ((title, group) in OPTIONAL_ACCESS) {
            val present = group.intersect(declared)
            if (present.isEmpty()) continue
            if (title.startsWith("Solicitar acceso al calendario") || target >= 23) put(title, present)
        }
        if (target >= 23) {
            val grouped = OPTIONAL_ACCESS.values.flatten().toSet()
            for (permission in visible.filter { kind(it) == Access.OPTIONAL && it !in grouped }.sorted()) {
                put("Solicitar ${permission.substringAfterLast('.')}", setOf(permission))
            }
        }
    }
    val excluded = declared - normal - options.values.flatten().toSet()

    fun validate(approved: Set<String>) {
        require(approved.containsAll(normal) && (approved - normal).all { p -> options.values.any { p in it } } &&
            options.values.all { group -> group.none { it in approved } || approved.containsAll(group) }) {
            "Los permisos no coinciden con la original. Actualiza la lista y vuelve a confirmar."
        }
    }
}

internal fun PackageInfo.policy(pm: PackageManager): PermissionPolicy {
    val owned = permissions.orEmpty().mapTo(mutableSetOf()) { it.name }
    val declared = requestedPermissions.orEmpty().filterNot { it in owned }.toSet()
    return PermissionPolicy(declared, requireNotNull(applicationInfo).targetSdkVersion,
        declared.associateWith { pm.access(it) })
}
