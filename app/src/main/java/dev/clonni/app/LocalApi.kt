package dev.clonni.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class Apk(val id: String, val name: String, val packageName: String)

enum class Status(val label: String) {
    STOPPED("Detenida"),
    STARTING("Iniciando"),
    RUNNING("En ejecución"),
    STOPPING("Deteniendo"),
    ERROR("Error"),
}

data class Instance(
    val id: String,
    val appId: String,
    val name: String,
    val status: Status,
    val serial: String?,
    val error: String?,
)

data class Catalog(val apps: List<Apk>, val instances: List<Instance>)

class ServiceError(val code: Int, message: String) : IOException(message)

internal class LocalApi(private val token: String, port: Int = 8765) {
    init {
        require(token.isNotBlank() && token.all { it.code in 33..126 }) {
            "La sesión no es válida."
        }
    }

    private val base = "http://127.0.0.1:$port/v1/".toHttpUrl()

    fun state(): Catalog {
        val json = JSONObject(request("state"))
        val apps = json.getJSONArray("apps")
        val instances = json.getJSONArray("instances")
        return Catalog(
            apps = List(apps.length()) { i ->
                with(apps.getJSONObject(i)) {
                    Apk(getString("id"), getString("name"), getString("package"))
                }
            },
            instances = List(instances.length()) { i ->
                with(instances.getJSONObject(i)) {
                    val status = getString("status")
                    Instance(
                        id = getString("id"),
                        appId = getString("appId"),
                        name = getString("name"),
                        status = Status.entries.firstOrNull { it.name.equals(status, ignoreCase = true) }
                            ?: throw JSONException("Estado de copia desconocido."),
                        serial = if (isNull("serial")) null else getString("serial"),
                        error = if (isNull("error")) null else getString("error"),
                    )
                }
            },
        )
    }

    fun create(appId: String, name: String) {
        request("instances", body = JSONObject().put("appId", appId).put("name", name))
    }

    fun open(id: String) {
        request("instances", id, "open", body = JSONObject())
    }

    fun stop(id: String) {
        request("instances", id, "stop", body = JSONObject())
    }

    private fun request(vararg path: String, body: JSONObject? = null): String {
        val url = base.newBuilder().apply { path.forEach { addPathSegment(it) } }.build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .apply { if (body != null) post(body.toString().toRequestBody(jsonType)) }
            .build()
        return client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val reason = try {
                    JSONObject(text).optString("error").takeIf { it.isNotBlank() }
                } catch (_: JSONException) {
                    null
                }
                throw ServiceError(response.code, reason ?: "Error HTTP ${response.code}")
            }
            text
        }
    }

    private companion object {
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(3, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
