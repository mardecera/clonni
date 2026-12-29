package dev.clonni.app.local

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.android.apksig.KeyConfig
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal data class LocalApp(
    val pkg: String, val label: String, val problem: String?, val system: Boolean = false,
    val policy: PermissionPolicy = PermissionPolicy(emptySet(), 0), val icon: Int = 0,
)
internal data class LocalCopy(
    val pkg: String, val label: String, val source: String, val engine: Int, val permissions: Set<String>,
)
internal data class Inventory(val apps: List<LocalApp>, val copies: List<LocalCopy>)
internal data class Preview(val summary: String, val warnings: List<String>, val changedAt: Long)

// Android ya ha seleccionado la variante del dispositivo y resuelto el icono del alias, si existe.
private val ResolveInfo.launcherIcon: Int
    get() = iconResource.takeIf { it != 0 } ?: activityInfo.iconResource

private const val KEY = "clonador-local-v1"
private const val LIMIT = 256L * 1024 * 1024
private const val DETAILS = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
    PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS or
    PackageManager.GET_INSTRUMENTATION or PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS or
    PackageManager.GET_URI_PERMISSION_PATTERNS or PackageManager.GET_SHARED_LIBRARY_FILES

internal data class BuiltCopy(val pkg: String, val files: List<File>)

private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

internal class LocalPackages(private val context: Context) {
    private val pm = context.packageManager
    private val directory = File(context.cacheDir, "copies")

    @Suppress("DEPRECATION")
    fun inventory(): Inventory {
        val apps = mutableListOf<LocalApp>()
        val copies = mutableListOf<LocalCopy>()
        val signingCert = keyStore().getCertificate(KEY)?.encoded
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, 0).distinctBy { it.activityInfo.packageName }.forEach {
            val pkg = it.activityInfo.packageName
            if (pkg == context.packageName) return@forEach
            try {
                val label = it.loadLabel(pm).toString().take(60)
                if (pkg.startsWith(COPY_PREFIX)) {
                    val copy = pm.getPackageInfo(pkg, PackageManager.GET_META_DATA or PackageManager.GET_SIGNATURES or
                        PackageManager.GET_PERMISSIONS)
                    val source = copy.applicationInfo?.metaData?.getString(SOURCE)
                    if (source != null && signingCert != null &&
                        copy.signatures?.singleOrNull()?.toByteArray()?.contentEquals(signingCert) == true
                    ) {
                        copies.add(LocalCopy(pkg, label, source, copy.applicationInfo?.metaData?.getInt(ENGINE_MARKER) ?: 0,
                            copy.requestedPermissions.orEmpty().toSet()))
                    }
                } else {
                    val info = pm.getPackageInfo(pkg, DETAILS)
                    val problem = info.incompatibility(it.activityInfo.name)
                    val system = it.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
                    apps.add(LocalApp(pkg, label, problem, system, info.policy(pm), it.launcherIcon))
                }
            } catch (_: PackageManager.NameNotFoundException) {
                // Una desinstalación puede coincidir con el refresco del catálogo.
            }
        }
        return Inventory(apps.sortedWith(compareBy({ it.problem != null }, { it.system }, { it.label.lowercase() })),
            copies.sortedBy { it.label })
    }

    private fun launcher(source: String): ResolveInfo {
        require(source != context.packageName && !source.startsWith(COPY_PREFIX))
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(source)
        return requireNotNull(pm.queryIntentActivities(launcher, 0).firstOrNull()) { "No hay lanzador." }
    }

    private fun target(info: PackageInfo, pkg: String, label: String, approved: Set<String>): ManifestTarget {
        val entry = launcher(info.packageName)
        val app = requireNotNull(info.applicationInfo)
        info.incompatibility(entry.activityInfo.name)?.let { error(it) }
        info.policy(pm).validate(approved)
        return ManifestTarget(info.packageName, pkg, label, entry.activityInfo.name, entry.launcherIcon,
            app.minSdkVersion, app.targetSdkVersion, approved)
    }

    private fun transform(info: PackageInfo, target: ManifestTarget): List<Transformed> {
        val app = requireNotNull(info.applicationInfo)
        val names = info.splitNames.orEmpty()
        val paths = app.splitPublicSourceDirs.orEmpty()
        require(names.size == paths.size) { "No se pudieron leer los módulos de configuración." }
        val base = ManifestTransform(target).apply(readManifest(app.publicSourceDir))
        val available = pm.systemSharedLibraryNames.orEmpty().toSet() +
            app.sharedLibraryFiles.orEmpty().map { File(it).nameWithoutExtension }
        for (lib in base.libraries) {
            val name = lib[android.R.attr.name]?.text
            require(lib[android.R.attr.required]?.data == 0 || name in available) {
                "El dispositivo no ofrece la biblioteca obligatoria $name."
            }
        }
        return listOf(base) + paths.mapIndexed { i, path ->
            ManifestTransform(target).apply(readManifest(path), names[i])
        }
    }

    fun preview(source: String): Preview {
        val info = pm.getPackageInfo(source, DETAILS)
        val policy = info.policy(pm)
        val manifests = transform(info, target(info, "${COPY_PREFIX}preview", "Copia", policy.normal))
        val base = manifests.first()
        val warnings = base.omitted.toMutableList()
        if (policy.excluded.isNotEmpty()) {
            val excluded = policy.excluded.sorted().joinToString(limit = 4, truncated = "…") { it.substringAfterLast('.') }
            warnings.add("permisos excluidos (${policy.excluded.size}): $excluded")
        }
        val external = info.activities.orEmpty().count { it.exported } + info.services.orEmpty().count { it.exported } +
            info.receivers.orEmpty().count { it.exported } + info.providers.orEmpty().count { it.exported }
        if (external > 1) warnings.add("solo se expone el lanzador; algunas integraciones pueden fallar")
        return Preview("Componentes: ${base.components.size} · Bibliotecas: ${base.libraries.size} · " +
            "APK: ${manifests.size}", warnings, info.lastUpdateTime)
    }

    fun buildCopy(source: String, number: Int, approved: Set<String>, reviewed: Long): BuiltCopy {
        val info = pm.getPackageInfo(source, DETAILS)
        require(info.lastUpdateTime == reviewed) { "La original cambió. Vuelve a revisar la copia." }
        val pkg = COPY_PREFIX + "c" + UUID.randomUUID().toString().replace("-", "")
        val label = "Copia $number · ${launcher(source).loadLabel(pm).toString().take(48)}"
        val target = target(info, pkg, label, approved)
        return buildPackage(info, target, transform(info, target))
    }

    fun repairCopy(pkg: String, approved: Set<String>, reviewed: Long): BuiltCopy {
        val copy = requireNotNull(inventory().copies.singleOrNull { it.pkg == pkg }) {
            "La copia no pertenece a este clonador."
        }
        val installed = pm.getPackageInfo(pkg, DETAILS)
        val original = pm.getPackageInfo(copy.source, DETAILS)
        require(original.lastUpdateTime == reviewed && original.splitNames.orEmpty().toList() ==
            installed.splitNames.orEmpty().toList() &&
            approved.containsAll(copy.permissions.filterNot { it.startsWith("$pkg.") })) {
            "La original o los permisos cambiaron. Se conserva la copia sin modificar."
        }
        val updated = target(original, pkg, copy.label, approved)
        val installedApp = requireNotNull(installed.applicationInfo)
        val oldManifest = when (copy.engine) {
            0 -> legacyManifest(original, installed, updated)
            ENGINE_VERSION -> transform(original, updated.copy(
                approved = copy.permissions.filterNot { it.startsWith("$pkg.") }.toSet())).first().encode()
            else -> error("Versión de motor no admitida.")
        }
        ZipFile(installedApp.publicSourceDir).use { apk ->
            val manifest = apk.getEntry("AndroidManifest.xml")
            require(manifest.size == oldManifest.size.toLong() &&
                apk.getInputStream(manifest).use { it.readBytes() }.contentEquals(oldManifest)) {
                "La original cambió desde la clonación. Se conserva la copia sin modificar."
            }
        }
        // Reutilizar código, recursos y splits de la copia, nunca actualizar su contenido desde otra APK.
        if (installedApp.icon != updated.icon && updated.icon != 0) {
            val resources = pm.getResourcesForApplication(pkg)
            require(resources.getResourceTypeName(updated.icon) in setOf("mipmap", "drawable", "color")) {
                "El icono no está disponible en esta versión de la copia."
            }
        }
        return buildPackage(installed, updated, transform(original, updated))
    }

    private fun buildPackage(info: PackageInfo, spec: ManifestTarget, manifests: List<Transformed>): BuiltCopy {
        val pkg = spec.pkg
        val app = requireNotNull(info.applicationInfo)
        val names = info.splitNames.orEmpty()
        val paths = app.splitPublicSourceDirs.orEmpty()
        require(names.size == paths.size) { "No se pudieron leer todas las APK de configuración." }
        val folder = pending(pkg)
        check(folder.mkdirs()) { "No se pudo preparar la carpeta de instalación." }
        try {
            var remaining = LIMIT
            val files = (listOf(app.publicSourceDir) + paths).mapIndexed { i, path ->
                val manifest = manifests[i].encode()
                val unsigned = File(folder, "unsigned.zip")
                val apk = File(folder, if (i == 0) "base.apk" else "part$i.apk")
                remaining = assemble(File(path), manifest, unsigned, remaining, i == 0)
                sign(unsigned, apk)
                unsigned.delete()
                apk
            }
            val generated = requireNotNull(pm.getPackageArchiveInfo(files.first().path, DETAILS)) {
                "Android no reconoce la APK transformada."
            }
            verifyGenerated(generated, spec, manifests.first())
            return BuiltCopy(pkg, files)
        } catch (failure: Throwable) {
            folder.deleteRecursively()
            throw failure
        }
    }

    fun pending(pkg: String): File {
        require(pkg.startsWith(COPY_PREFIX) && pkg.removePrefix(COPY_PREFIX).matches(Regex("c[0-9a-f]{32}")))
        return File(directory, pkg)
    }
}

// Las descripciones de servicios, traducciones y otros recursos META-INF no son firmas.
private val OLD_SIGNATURE = Regex("META-INF/(MANIFEST\\.MF|[^/]+\\.(SF|RSA|DSA|EC)|SIG-[^/]+)", RegexOption.IGNORE_CASE)

// No se leen los datos de la aplicación ni se ejecuta su código en el clonador.
private fun assemble(original: File, manifest: ByteArray, output: File, budget: Long, base: Boolean): Long {
    ZipFile(original).use { input ->
        val entries = input.entries().asSequence().toList()
        val dex = Regex("classes[0-9]*\\.dex")
        if (base) require(input.getEntry("classes.dex") != null) { "No hay código ejecutable en la APK base." }
        else require(entries.none { dex.matches(it.name) }) { "No se admiten módulos con código adicional." }
        val libraries = entries.filter { it.name.startsWith("lib/") && it.name.endsWith(".so") }
        val abi = Build.SUPPORTED_ABIS.firstOrNull { arch -> libraries.any { it.name.startsWith("lib/$arch/") } }
        require(libraries.isEmpty() || abi != null) { "No hay bibliotecas compatibles con este procesador." }
        val stream = FileOutputStream(output)
        var remaining = budget
        ZipOutputStream(stream).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(manifest)
            zip.closeEntry()
            for (entry in entries) {
                val name = entry.name
                if (entry.isDirectory || name == "AndroidManifest.xml" || OLD_SIGNATURE.matches(name)) continue
                require(!name.startsWith('/') && '\\' !in name && ".." !in name.split('/'))
                if (name.startsWith("lib/") && !(name.startsWith("lib/$abi/") && name.endsWith(".so"))) continue
                require(entry.size in 0..remaining) { "La copia supera el límite de 256 MiB." }
                remaining -= entry.size
                val copy = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = entry.size
                    crc = entry.crc
                    // Android 11+ exige resources.arsc sin compresión y alineado a 4 bytes.
                    val offset = stream.channel.position() + 30 + name.toByteArray().size
                    val padding = ((4 - offset % 4) % 4).toInt()
                    if (padding != 0) extra = byteArrayOf(0x35, 0x42, padding.toByte(), 0) + ByteArray(padding)
                }
                zip.putNextEntry(copy)
                input.getInputStream(entry).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return remaining
    }
}

private fun sign(unsigned: File, output: File) {
    val store = keyStore()
    if (!store.containsAlias(KEY)) {
        val spec = KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setKeySize(2048).build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(spec)
            generateKeyPair()
        }
    }
    val entry = store.getEntry(KEY, null) as KeyStore.PrivateKeyEntry
    val signer = ApkSigner.SignerConfig.Builder(KEY, KeyConfig.Jca(entry.privateKey),
        listOf(entry.certificate as X509Certificate)).build()
    ApkSigner.Builder(listOf(signer)).setInputApk(unsigned).setOutputApk(output)
        .setMinSdkVersion(26).setV1SigningEnabled(false).setV2SigningEnabled(true)
        .setV3SigningEnabled(false).setV4SigningEnabled(false).build().sign()
}
