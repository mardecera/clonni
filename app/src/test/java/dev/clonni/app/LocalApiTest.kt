package dev.clonni.app

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONException
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class LocalApiTest {
    private val server = MockWebServer()
    private lateinit var api: LocalApi

    @Before
    fun setup() {
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        api = LocalApi("sesion-simulada", server.port)
    }

    @After
    fun close() = server.shutdown()

    @Test
    fun stateReadsCatalogAndAllStatuses() {
        val instances = listOf("stopped", "starting", "running", "stopping", "error")
            .mapIndexed { index, status ->
                """{"id":"id$index","appId":"abc","name":"A$index","status":"$status",
                    "serial":${if (status == "running") "\"local-1\"" else "null"},
                    "error":${if (status == "error") "\"Sin espacio\"" else "null"}}"""
            }
        server.enqueue(MockResponse().setBody(
            """{"apps":[{"id":"abc","name":"Calculadora","package":"dev.xxx"}],
                "instances":[${instances.joinToString()}]}"""
        ))
        val state = api.state()
        assertEquals(listOf(Apk("abc", "Calculadora", "dev.xxx")), state.apps)
        assertEquals(Status.entries, state.instances.map { it.status })
        assertEquals(Instance("id0", "abc", "A0", Status.STOPPED, null, null), state.instances.first())
        assertEquals("local-1", state.instances[2].serial)
        assertEquals("Sin espacio", state.instances.last().error)
        expectRequest("GET", "/v1/state")
    }

    @Test
    fun createOpenAndStopSendAuthenticatedJson() {
        server.enqueue(MockResponse().setResponseCode(201).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(202).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(204))
        val name = "Copia \"Á\""
        api.create("abc", name)
        api.open("id-1")
        api.stop("id-1")
        val create = JSONObject(expectRequest("POST", "/v1/instances"))
        assertEquals(2, create.length())
        assertEquals("abc", create.getString("appId"))
        assertEquals(name, create.getString("name"))
        assertEquals("{}", expectRequest("POST", "/v1/instances/id-1/open"))
        assertEquals("{}", expectRequest("POST", "/v1/instances/id-1/stop"))
    }

    @Test
    fun serviceErrorPreservesHttpCodeAndMessage() {
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"Nombre repetido"}"""))
        val error = assertThrows(ServiceError::class.java) { api.create("abc", "A") }
        assertEquals(409, error.code)
        assertEquals("Nombre repetido", error.message)
    }

    @Test
    fun refusesRedirectEvenWithinLoopback() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/otro"))
        server.enqueue(MockResponse().setBody("{}"))
        val error = assertThrows(ServiceError::class.java) { api.state() }
        assertEquals(302, error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun invalidSessionDoesNotSendRequests() {
        for (token in listOf("", " ", "dos\nlineas")) {
            assertThrows(IllegalArgumentException::class.java) { LocalApi(token, server.port) }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun malformedStateIsNotAnEmptyCatalog() {
        server.enqueue(MockResponse().setBody("""{"apps":[]}"""))
        assertThrows(JSONException::class.java) { api.state() }
    }

    private fun expectRequest(method: String, path: String): String {
        val received = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals(method, received.method)
        assertEquals(path, received.path)
        assertEquals("Bearer sesion-simulada", received.getHeader("Authorization"))
        if (method == "POST") {
            assertTrue(received.getHeader("Content-Type")!!.startsWith("application/json"))
        }
        return received.body.readUtf8()
    }
}
