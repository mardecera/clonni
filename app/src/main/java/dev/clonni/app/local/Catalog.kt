package dev.clonni.app.local

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val colors @Composable get() = MaterialTheme.colorScheme
private fun Modifier.accessible(label: String) = semantics { contentDescription = label }
private val LocalCopy.number get() = label.substringBefore(" · ").removePrefix("Copia ").toIntOrNull() ?: 0

@Composable
internal fun Catalog(
    data: Inventory, picking: Boolean, query: TextFieldState, busy: Boolean,
    onCreate: () -> Unit, onSelect: (LocalApp) -> Unit, onOpen: (String) -> Unit,
    onRepair: (LocalCopy) -> Unit,
) {
    val copies = remember(data) { data.copies.sortedBy { it.number }.groupBy { it.source } }
    val entries = remember(data) {
        val missing = copies.keys - data.apps.map { it.pkg }.toSet()
        data.apps + missing.map { pkg ->
            val name = copies.getValue(pkg).first().label.substringAfter(" · ", pkg)
            LocalApp(pkg, name, "La aplicación original ya no está instalada")
        }
    }
    val term = query.text.toString().trim()
    val home = !picking && term.isEmpty()
    val showLibrary = home && copies.isNotEmpty()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val visible = entries.filter { app ->
        when {
            showLibrary -> app.pkg in copies
            picking && filter == 1 && app.system -> false
            picking && filter == 2 && !app.system -> false
            else -> app.label.contains(term, true) || app.pkg.contains(term, true) ||
                (!picking && copies[app.pkg].orEmpty().any { it.label.contains(term, true) })
        }
    }
    val (available, unavailable) = visible.partition { it.problem == null || (!picking && it.pkg in copies) }
    var expanded by rememberSaveable(term, filter, picking) { mutableStateOf(available.isEmpty()) }
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    LaunchedEffect(term, picking, filter) { state.scrollToItem(0) }
    LazyColumn(
        state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Mantener el campo en la misma posición de la lista conserva la sesión del teclado.
        item("search") {
            if (home) {
                SummaryCard(data.copies.size, copies.size, !busy) {
                    focus.clearFocus()
                    filter = 0
                    onCreate()
                }
                Spacer(Modifier.height(14.dp))
            }
            TextField(
                state = query, modifier = Modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine,
                placeholder = { Text(if (picking) "Buscar aplicación" else "Buscar apps y copias") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.text.isEmpty()) null else ({
                    IconButton(onClick = { query.clearText(); focus.clearFocus() }) {
                        Icon(Icons.Rounded.Close, "Borrar búsqueda")
                    }
                }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { focus.clearFocus() },
                shape = RoundedCornerShape(18.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        if (picking) item("filters") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Todas", "Instaladas", "Del sistema").forEachIndexed { i, name ->
                    FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(name) },
                        shape = RoundedCornerShape(14.dp))
                }
            }
        }
        if (!showLibrary && available.isNotEmpty()) item("heading") {
            Text(if (term.isEmpty()) "Apps disponibles" else "Resultados", Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        items(available, key = { it.pkg }) { app ->
            val group = copies[app.pkg].orEmpty()
            val select = { focus.clearFocus(); onSelect(app) }
            if (picking) AppChoice(app, group.size, !busy, select)
            else AppGroup(app, group, !busy, select, onOpen, onRepair)
        }
        if (visible.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Search, null, Modifier.size(32.dp), tint = colors.primary)
                Text("Sin resultados", Modifier.padding(vertical = 8.dp), fontWeight = FontWeight.Bold)
                Text(if (picking && filter != 0) "Prueba con «Todas» o cambia la búsqueda."
                    else "Busca otra app por nombre o paquete.", color = colors.onSurfaceVariant)
            }
        }
        if (unavailable.isNotEmpty()) {
            item("unsupported") {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                    Text("No disponibles (${unavailable.size})")
                    Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
                }
            }
            if (expanded) items(unavailable, key = { it.pkg }) { app ->
                AppChoice(app, 0, false) {}
            }
        }
    }
}

@Composable
internal fun AppIcon(app: LocalApp) {
    val pm = LocalContext.current.packageManager
    val icon by produceState<ImageBitmap?>(null, app.pkg, app.icon) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (app.icon == 0) null else pm.getDrawable(app.pkg, app.icon, null)?.toBitmap(144, 144)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = icon
    if (bitmap != null) Image(bitmap, null, Modifier.size(46.dp))
    else Box(Modifier.size(46.dp).background(colors.secondaryContainer, RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center) {
        Text(app.label.take(1).uppercase(), fontSize = 22.sp, fontWeight = FontWeight.Bold,
            color = colors.onSecondaryContainer)
    }
}

@Composable
private fun AppName(app: LocalApp) {
    Text(app.label, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun AppChoice(app: LocalApp, count: Int, enabled: Boolean, select: () -> Unit) {
    val action = if (app.problem == null) Modifier.clickable(enabled, role = Role.Button, onClick = select)
        .accessible("Duplicar ${app.label}") else Modifier
    Surface(shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().then(action).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(app)
            Column(Modifier.weight(1f)) {
                AppName(app)
                val type = if (app.system) "Del sistema" else "Instalada"
                val status = when (count) {
                    0 -> type
                    1 -> "$type · 1 copia"
                    else -> "$type · $count copias"
                }
                Text(app.problem ?: status, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (app.problem == null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.primary)
        }
    }
}

@Composable
private fun AppGroup(
    app: LocalApp, copies: List<LocalCopy>, enabled: Boolean, select: () -> Unit, open: (String) -> Unit,
    repair: (LocalCopy) -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.25f
    Surface(shape = RoundedCornerShape(22.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.weight(1f).heightIn(min = 52.dp)
                    .clickable(enabled = app.problem == null, role = Role.Button) { open(app.pkg) }
                    .accessible("Original ${app.label}"), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIcon(app)
                    Column {
                        AppName(app)
                        Text(app.problem ?: "Abrir original", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
                if (app.problem == null) {
                    val action = Modifier.accessible("Duplicar ${app.label}")
                    if (largeText) {
                        FilledTonalIconButton(onClick = select, enabled = enabled, modifier = action) {
                            Icon(Icons.Rounded.Add, null)
                        }
                    } else FilledTonalButton(
                        onClick = select, enabled = enabled, modifier = action,
                        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 12.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Text("Duplicar", Modifier.padding(start = 4.dp), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            for (copy in copies) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(copy.pkg) }
                    .accessible("Abrir ${copy.label}").padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CopyBadge(copy.number)
                    Text(copy.label.substringBefore(" · "), Modifier.weight(1f).padding(horizontal = 16.dp),
                        fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    Text("Abrir", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.primary)
                }
                val upgrade = copy.engine < ENGINE_VERSION
                val missing = app.policy.options.values.any { !copy.permissions.containsAll(it) }
                if (app.problem == null && (upgrade || missing)) {
                    val action = if (upgrade) "Actualizar copia" else "Revisar permisos"
                    TextButton(
                        onClick = { repair(copy) }, enabled = enabled,
                        modifier = Modifier.padding(start = 12.dp).accessible("$action de ${copy.label}"),
                    ) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Text(action, Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyBadge(number: Int) {
    val dark = isSystemInDarkTheme()
    val tint = when (number % 3) {
        2 -> if (dark) Color(0xFF58E2C0) else Color(0xFF008677)
        0 -> if (dark) Color(0xFF90BFFF) else Color(0xFF2765CD)
        else -> colors.primary
    }
    Canvas(Modifier.size(36.dp).background(tint.copy(alpha = .11f), RoundedCornerShape(12.dp)).padding(9.dp)) {
        val side = size.width * .67f
        val corner = CornerRadius(size.width * .14f)
        drawRoundRect(tint, Offset(1.dp.toPx(), 1.dp.toPx()), Size(side, side), corner, Stroke(1.6.dp.toPx()))
        drawRoundRect(tint, Offset(size.width - side, size.width - side), Size(side, side), corner)
    }
}
