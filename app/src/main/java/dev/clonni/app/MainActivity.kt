package dev.clonni.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.clonni.app.local.LocalScreen
import java.io.File

class MainActivity : ComponentActivity() {
    private val model by viewModels<CatalogViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pcSession = BuildConfig.DEBUG && File(filesDir, "session.txt").isFile
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) night else day) {
                var local by rememberSaveable { mutableStateOf(!pcSession) }
                if (local) {
                    LocalScreen(if (pcSession) ({ local = false }) else null)
                } else {
                    LaunchedEffect(Unit) {
                        repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            model.refreshWhileVisible(filesDir)
                        }
                    }
                    CatalogScreen(model) { local = true }
                }
            }
        }
    }
}

private val day = lightColorScheme(
    primary = Color(0xFF513BCB),
    secondaryContainer = Color(0xFFEFECFF),
    onSecondaryContainer = Color(0xFF4934BD),
    background = Color(0xFFF5F6FB),
    surface = Color.White,
    surfaceContainer = Color.White,
    onBackground = Color(0xFF171931),
    onSurface = Color(0xFF171931),
    onSurfaceVariant = Color(0xFF5C627A),
    outlineVariant = Color(0xFFE4E6F0),
)
private val night = darkColorScheme(
    primary = Color(0xFFC1B8FF),
    onPrimary = Color(0xFF261376),
    secondaryContainer = Color(0xFF353056),
    onSecondaryContainer = Color(0xFFD8D2FF),
    background = Color(0xFF10121D),
    surface = Color(0xFF1B1E2D),
    surfaceContainer = Color(0xFF222538),
    onBackground = Color(0xFFF4F3FF),
    onSurface = Color(0xFFF4F3FF),
    onSurfaceVariant = Color(0xFFB9BBD1),
    outlineVariant = Color(0xFF32364A),
)
private val palette @Composable get() = MaterialTheme.colorScheme
private val green @Composable get() = if (isSystemInDarkTheme()) Color(0xFF71E3CE) else Color(0xFF007455)
private val panel = RoundedCornerShape(20.dp)

@Composable
private fun CatalogScreen(model: CatalogViewModel, onLocal: () -> Unit) {
    val ui = model.ui
    val catalog = ui.catalog
    Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.safeDrawingPadding().widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.brand_mark), null, Modifier.size(36.dp))
                    Text(
                        "Modo PC",
                        Modifier.weight(1f).padding(start = 10.dp),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = palette.onSurface,
                    )
                    TextButton(onClick = onLocal) { Text("Local") }
                    val (text, color) = when {
                        ui.connected -> "Conectado" to green
                        ui.connectionError != null -> "Sin conexión" to palette.error
                        else -> "Conectando" to palette.onSurfaceVariant
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).background(color, CircleShape))
                        Text(text, color = color, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            val error = ui.connectionError ?: ui.actionError
            if (error != null) {
                item {
                    Surface(shape = panel, color = palette.errorContainer) {
                        Text(error, Modifier.fillMaxWidth().padding(14.dp), color = palette.onErrorContainer)
                    }
                }
            }
            if (catalog == null) {
                if (error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                return@LazyColumn
            }
            item { CreatePanel(ui, model) }
            item {
                Text(
                    "Mis copias · ${catalog.instances.size}",
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.onSurface,
                )
            }
            if (catalog.instances.isEmpty()) {
                item {
                    Text("Aquí aparecerán tus copias.", color = palette.onSurfaceVariant)
                }
            }
            items(catalog.instances, key = { it.id }) { instance ->
                InstancePanel(
                    instance = instance,
                    appName = catalog.apps.find { it.id == instance.appId }?.name,
                    enabled = ui.connected && !ui.busy,
                    onOpen = { model.open(instance) },
                    onStop = { model.stop(instance) },
                )
            }
        }
    }
}

@Composable
private fun CreatePanel(ui: CatalogUi, model: CatalogViewModel) {
    val focus = LocalFocusManager.current
    val create = {
        focus.clearFocus()
        model.create()
    }
    Surface(shape = panel) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "APK DE ORIGEN",
                style = MaterialTheme.typography.labelSmall,
                color = palette.primary,
                fontWeight = FontWeight.Bold,
            )
            val app = ui.selected
            if (app == null) {
                Text("No hay APK disponibles en el catálogo local.")
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { ApkLabel(app) }
                val apps = ui.catalog?.apps.orEmpty()
                if (apps.size > 1) {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { expanded = true }, enabled = !ui.busy) { Text("Cambiar") }
                        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                            apps.forEach { option ->
                                DropdownMenuItem(
                                    text = { Column { ApkLabel(option) } },
                                    onClick = {
                                        model.select(option)
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = ui.name,
                    onValueChange = model::editName,
                    modifier = Modifier.weight(1f),
                    label = { Text("Nombre de copia") },
                    singleLine = true,
                    enabled = !ui.busy,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { create() }),
                )
                Button(onClick = create, enabled = ui.canCreate) { Text("Crear") }
            }
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ApkLabel(app: Apk) {
    Text(app.name, fontWeight = FontWeight.SemiBold)
    Text(
        app.packageName,
        color = palette.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun InstancePanel(
    instance: Instance,
    appName: String?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onStop: () -> Unit,
) {
    val color = when (instance.status) {
        Status.STOPPED -> palette.onSurfaceVariant
        Status.RUNNING -> green
        Status.ERROR -> palette.error
        Status.STARTING, Status.STOPPING -> palette.primary
    }
    Surface(shape = panel) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(instance.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(instance.status.label, color = color, style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onOpen,
                    modifier = Modifier.semantics { contentDescription = "Abrir ${instance.name}" },
                    enabled = enabled && instance.status in listOf(Status.STOPPED, Status.ERROR, Status.RUNNING),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) { Text("Abrir") }
                TextButton(
                    onClick = onStop,
                    modifier = Modifier.semantics { contentDescription = "Detener ${instance.name}" },
                    enabled = enabled && instance.status in listOf(Status.RUNNING, Status.ERROR),
                ) { Text("Detener") }
            }
            val detail = listOfNotNull(appName, instance.serial).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(detail, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (!instance.error.isNullOrBlank()) {
                Text(instance.error, color = palette.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
