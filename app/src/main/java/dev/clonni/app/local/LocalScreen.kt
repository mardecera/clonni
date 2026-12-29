package dev.clonni.app.local

import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LocalScreen(onPc: (() -> Unit)?) {
    val context = LocalContext.current
    val pm = context.packageManager
    val packages = remember(context) { LocalPackages(context.applicationContext) }
    var inventory by remember { mutableStateOf<Inventory?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val search = rememberTextFieldState()
    var picking by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var repairTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var approved by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var reviewed by rememberSaveable { mutableLongStateOf(0L) }
    var building by remember { mutableStateOf<String?>(null) }
    var installing by rememberSaveable { mutableStateOf<String?>(null) }
    var finished by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = building != null || installing != null
    fun goHome() {
        picking = false
        search.clearText()
    }
    fun open(pkg: String) {
        message = null
        runCatching {
            val intent = checkNotNull(pm.getLaunchIntentForPackage(pkg))
            context.startActivity(intent)
        }.onFailure {
            message = "No se pudo abrir la aplicación. Comprueba que siga instalada."
            revision++
        }
    }
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !keyboardVisible && (picking || search.text.isNotEmpty())) {
        if (search.text.isNotEmpty()) search.clearText() else goHome()
    }

    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finished = installing
        installing = null
        revision++
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (pm.canRequestPackageInstalls()) building = repairTarget ?: selected
        else {
            repairTarget = null
            message = "Sin autorización para instalar copias."
        }
        selected = null
    }
    fun prepareInstallation() {
        if (pm.canRequestPackageInstalls()) {
            building = repairTarget ?: selected
            selected = null
        } else {
            runCatching {
                settings.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".toUri()))
            }.onFailure {
                selected = null
                repairTarget = null
                message = "Android no permite autorizar la instalación en este dispositivo."
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        revision++
        onPauseOrDispose {}
    }
    LaunchedEffect(revision) {
        try {
            val data = withContext(Dispatchers.IO) { packages.inventory() }
            inventory = data
            finished?.let { pkg ->
                packages.pending(pkg).deleteRecursively()
                val copy = data.copies.find { it.pkg == pkg }
                val repair = repairTarget == pkg
                if (repair) repairTarget = null
                val expected = approved.toSet()
                val extras = copy?.permissions.orEmpty() - expected
                if (copy == null || copy.engine != ENGINE_VERSION || !copy.permissions.containsAll(expected) ||
                    extras.any { !it.startsWith("${copy.pkg}.") }) {
                    message = if (repair) "No se actualizó la copia." else "La copia no se instaló."
                } else {
                    if (picking) goHome()
                    scope.launch {
                        val status = if (repair) "Actualizada" else "Instalada"
                        val action = snackbar.showSnackbar("$status: ${copy.label}", actionLabel = "Abrir",
                            duration = SnackbarDuration.Short)
                        if (action == SnackbarResult.ActionPerformed) open(pkg)
                    }
                }
                finished = null
            }
            if (refreshing) scope.launch { snackbar.showSnackbar("Lista actualizada") }
        } catch (ex: Exception) {
            if (ex is CancellationException) throw ex
            message = "No se pudo consultar el catálogo: ${ex.message}"
        } finally {
            refreshing = false
        }
    }
    LaunchedEffect(building) {
        val source = building ?: return@LaunchedEffect
        try {
            val copy = withContext(Dispatchers.IO) {
                if (source == repairTarget) return@withContext packages.repairCopy(source, approved.toSet(), reviewed)
                val copies = packages.inventory().copies.filter { it.source == source }
                val next = generateSequence(1) { it + 1 }.first { i ->
                    copies.none { it.label.startsWith("Copia $i · ") }
                }
                packages.buildCopy(source, next, approved.toSet(), reviewed)
            }
            if (copy.files.size > 1) {
                try {
                    installSplits(context, copy)
                    finished = copy.pkg
                    revision++
                } finally {
                    packages.pending(copy.pkg).deleteRecursively()
                }
                return@LaunchedEffect
            }
            installing = copy.pkg
            val apk = copy.files.single()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.copies", apk)
            installer.launch(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
            })
        } catch (ex: Exception) {
            if (ex is CancellationException) throw ex
            val failure = if (source == repairTarget) "No se pudo actualizar la copia" else "No se pudo crear la copia"
            Log.e("LocalPackages", failure, ex)
            installing?.let { packages.pending(it).deleteRecursively() }
            installing = null
            repairTarget = null
            message = "$failure: ${ex.message ?: ex.javaClass.simpleName}"
        } finally {
            building = null
        }
    }
    if (help) AlertDialog(
        onDismissRequest = { help = false },
        title = { Text("Cómo funciona") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Elige «Nueva copia», selecciona una aplicación y confirma la instalación en Android.")
                Text("Toca una copia para abrirla. Cada una empieza sin datos. Para crear otra, usa «Duplicar».")
                Text("«Actualizar copia» aplica el motor nuevo sin desinstalar. Usa «Revisar permisos» para habilitar solicitudes opcionales.")
                Text("Algunas apps no funcionan con una firma distinta. En «No disponibles» puedes consultar las restricciones detectadas.")
                Text("Para eliminar una copia, desinstálala desde los ajustes de Android. Perderás los datos de esa copia.")
            }
        },
        confirmButton = { TextButton(onClick = { help = false }) { Text("Entendido") } },
    )
    selected?.let { source ->
        val app = inventory?.apps?.find { it.pkg == source }
        val copy = inventory?.copies?.find { it.pkg == repairTarget }
        var preview by remember(source) { mutableStateOf<Preview?>(null) }
        var problem by remember(source) { mutableStateOf<String?>(null) }
        LaunchedEffect(source) {
            try {
                preview = withContext(Dispatchers.IO) { packages.preview(source) }
            } catch (ex: Exception) {
                if (ex is CancellationException) throw ex
                problem = ex.message ?: "No se pudo verificar el manifiesto."
            }
        }
        fun cancel() {
            selected = null
            repairTarget = null
        }
        AlertDialog(
            onDismissRequest = ::cancel,
            title = { Text(if (repairTarget == null) "Crear copia" else "Actualizar copia") },
            text = {
                val permissions = approved.filter { it in NORMAL_ACCESS }
                    .joinToString { permission ->
                        when (permission) {
                            android.Manifest.permission.INTERNET -> "Internet"
                            android.Manifest.permission.ACCESS_NETWORK_STATE -> "estado de la red"
                            android.Manifest.permission.VIBRATE -> "vibración"
                            android.Manifest.permission.WAKE_LOCK -> "mantener activo el dispositivo"
                            android.Manifest.permission.FOREGROUND_SERVICE -> "servicios en primer plano"
                            android.Manifest.permission.MODIFY_AUDIO_SETTINGS -> "cambiar ajustes de audio"
                            android.Manifest.permission.ACCESS_WIFI_STATE -> "estado del Wi‑Fi"
                            android.Manifest.permission.USE_BIOMETRIC, android.Manifest.permission.USE_FINGERPRINT -> "biometría"
                            "android.permission.FOREGROUND_SERVICE_DATA_SYNC" -> "sincronización de datos"
                            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" -> "reproducción multimedia"
                            "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" -> "procesamiento multimedia"
                            "android.permission.FOREGROUND_SERVICE_LOCATION" -> "servicio de ubicación"
                            "android.permission.FOREGROUND_SERVICE_MICROPHONE" -> "servicio de micrófono"
                            "android.permission.FOREGROUND_SERVICE_CAMERA" -> "servicio de cámara"
                            else -> permission.substringAfterLast('.')
                        }
                    }.ifEmpty { "ninguno" }
                val optional = app?.policy?.options.orEmpty()
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (app != null) AppIcon(app)
                        Column {
                            if (app != null) Text(app.label, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold)
                            Text(source, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(if (copy == null) "La copia tendrá firma local y empezará sin datos. La original no cambiará."
                        else "Se actualizará ${copy.label} sin desinstalarla ni reemplazar su código.")
                    val review = preview
                    when {
                        problem != null -> Text("No compatible: $problem", color = MaterialTheme.colorScheme.error)
                        review == null -> Text("Verificando compatibilidad…")
                        else -> {
                            Text(review.summary, style = MaterialTheme.typography.labelLarge)
                            if (review.warnings.isNotEmpty()) Text("Limitaciones: " + review.warnings.joinToString("; "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (app?.system == true) Text("Compatibilidad experimental. La copia no hereda privilegios del sistema.",
                        color = MaterialTheme.colorScheme.primary)
                    Text("Permisos básicos: $permissions.")
                    if (optional.isNotEmpty()) {
                        Text("Permisos opcionales", fontWeight = FontWeight.SemiBold)
                        Text("Marca lo que la copia podrá pedir a Android. Esto no concede acceso. " +
                            "Sin estas solicitudes algunas apps no avanzan. Gestiona los permisos ya concedidos en Ajustes.",
                            style = MaterialTheme.typography.bodySmall)
                        for ((title, group) in optional) {
                            val checked = approved.containsAll(group)
                            val editable = copy?.permissions?.containsAll(group) != true
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = editable,
                                role = Role.Checkbox) { enable ->
                                val next = approved.toMutableSet()
                                if (enable) next.addAll(group) else next.removeAll(group)
                                approved = ArrayList(next)
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null, enabled = editable)
                                Text(title, Modifier.padding(start = 8.dp))
                            }
                        }
                        if (optional.values.any { it.any(CALENDAR_ACCESS::contains) }) Text(
                            "Esta opción puede permitir leer ajustes de sincronización. Los eventos autorizados son compartidos.")
                    }
                    Text("Usa solo aplicaciones autorizadas. Android pedirá confirmar la instalación.")
                    if (!pm.canRequestPackageInstalls()) {
                        Text("Para continuar, permite que clonni instale apps y vuelve aquí.")
                    }
                }
            },
            confirmButton = {
                val declared = copy?.permissions.orEmpty().filterNot { copy != null && it.startsWith("${copy.pkg}.") }.toSet()
                val ready = preview != null && app != null && app.problem == null &&
                    (repairTarget == null || (copy != null && (copy.engine != ENGINE_VERSION || declared != approved.toSet())))
                Button(enabled = ready, onClick = {
                    reviewed = requireNotNull(preview).changedAt
                    prepareInstallation()
                }) {
                    Text("Continuar")
                }
            },
            dismissButton = { TextButton(onClick = ::cancel) { Text("Cancelar") } },
        )
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                BrandBar(picking, ::goHome, onRefresh = { refreshing = true; revision++; message = null },
                    onHelp = { help = true }, onPc = onPc.takeUnless { busy || picking })
                message?.let { error ->
                    Surface(Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(error, Modifier.weight(1f).heightIn(max = 160.dp)
                                .verticalScroll(rememberScrollState()).padding(14.dp))
                            IconButton(onClick = { message = null }) { Icon(Icons.Rounded.Close, "Cerrar aviso") }
                        }
                    }
                }
                if (busy || refreshing || (inventory == null && message == null)) {
                    if (busy) Text(when {
                        installing != null -> "Esperando confirmación de Android…"
                        repairTarget != null -> "Preparando actualización de la copia…"
                        else -> "Preparando copia…"
                    },
                        Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                inventory?.let { data ->
                    Catalog(data, picking, search, busy,
                        onCreate = { picking = true },
                        onRepair = { copy ->
                            message = null
                            val policy = data.apps.single { it.pkg == copy.source }.policy
                            approved = ArrayList(policy.normal + copy.permissions)
                            repairTarget = copy.pkg
                            selected = copy.source
                        },
                        onSelect = {
                            message = null
                            repairTarget = null
                            approved = ArrayList(it.policy.normal)
                            selected = it.pkg
                        }, onOpen = ::open)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
