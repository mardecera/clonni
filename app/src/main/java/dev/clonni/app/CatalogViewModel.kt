package dev.clonni.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.IOException

data class CatalogUi(
    val catalog: Catalog? = null,
    val selectedId: String? = null,
    val name: String = "",
    val connectionError: String? = null,
    val actionError: String? = null,
    val busy: Boolean = false,
) {
    val selected: Apk?
        get() = catalog?.apps?.find { it.id == selectedId } ?: catalog?.apps?.firstOrNull()
    val connected: Boolean get() = catalog != null && connectionError == null
    val canCreate: Boolean get() = connected && !busy && selected != null && name.isNotBlank()
}

class CatalogViewModel : ViewModel() {
    var ui by mutableStateOf(CatalogUi())
        private set

    private var api: LocalApi? = null
    // Evita que una lectura anterior a un POST sustituya el catálogo actualizado.
    private val requests = Mutex()

    suspend fun refreshWhileVisible(filesDir: File) {
        val session = withContext(Dispatchers.IO) {
            if (BuildConfig.DEBUG) readSession(File(filesDir, "session.txt")) else null
        }
        api = session
        if (session == null) {
            ui = CatalogUi(connectionError = "No hay una sesión válida. Configura la sesión local y vuelve a la app.")
            return
        }
        try {
            while (true) {
                requests.withLock { refresh(session) }
                delay(2_000)
            }
        } finally {
            api = null
        }
    }

    fun select(app: Apk) {
        ui = ui.copy(selectedId = app.id, actionError = null)
    }

    fun editName(name: String) {
        ui = ui.copy(name = name, actionError = null)
    }

    fun create() {
        if (!ui.canCreate) return
        val app = ui.selected ?: return
        val name = ui.name.trim()
        submit(clearName = true) { create(app.id, name) }
    }

    fun open(instance: Instance) = submit { open(instance.id) }

    fun stop(instance: Instance) = submit { stop(instance.id) }

    private fun submit(clearName: Boolean = false, action: LocalApi.() -> Unit) {
        val session = api ?: return
        if (ui.busy || !ui.connected) return
        ui = ui.copy(busy = true, actionError = null)
        viewModelScope.launch {
            try {
                requests.withLock {
                    withContext(Dispatchers.IO) { session.action() }
                    if (clearName) ui = ui.copy(name = "")
                    refresh(session)
                }
            } catch (error: IOException) {
                ui = ui.copy(actionError = error.userMessage())
            } finally {
                ui = ui.copy(busy = false)
            }
        }
    }

    private suspend fun refresh(session: LocalApi) {
        try {
            val catalog = withContext(Dispatchers.IO) { session.state() }
            val selected = catalog.apps.find { it.id == ui.selectedId } ?: catalog.apps.firstOrNull()
            ui = ui.copy(catalog = catalog, selectedId = selected?.id, connectionError = null)
        } catch (error: IOException) {
            ui = ui.copy(connectionError = error.userMessage())
        } catch (_: JSONException) {
            ui = ui.copy(connectionError = "El servicio devolvió un catálogo no válido.")
        }
    }

    private fun IOException.userMessage() = when (this) {
        is ServiceError -> message ?: "Error HTTP $code"
        else -> "No se pudo conectar con el servicio local."
    }

    private fun readSession(file: File): LocalApi? = try {
        LocalApi(file.readText().trim())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
