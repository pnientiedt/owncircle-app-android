package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.tracking.PlacesCause
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The management calls against the interface document. */
@RunWith(RobolectricTestRunner::class)
class ApiClientTest {
    private val server = MockWebServer()
    private val api by lazy { ApiClient(server.url("/").newBuilder().host("127.0.0.1").build().toString(), OkHttpClient()) }

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private fun expect(line: String, body: String = "", reply: String = "", call: suspend ApiClient.() -> Unit) {
        server.enqueue(MockResponse().setResponseCode(if (reply.isEmpty()) 204 else 200).setBody(reply))
        runBlocking { api.call() }
        val request = server.takeRequest()
        assertEquals(line, "${request.method} ${request.path}")
        assertEquals(body, request.body.readUtf8())
    }

    private val key = """{"keyId":"k","key":"secret"}"""

    @Test
    fun `every management call has the path and body of the interface`() {
        expect("GET /v1/me", reply = """{"personId":"p","name":"n","email":"e","circles":[],"invitations":[]}""") { me("t") }
        expect("DELETE /v1/me", reply = """{"done":true}""") { deleteMe("t") }
        expect(
            "PUT /v1/me",
            """{"name":"Phil"}""",
            """{"personId":"p","name":"Phil","nameChosen":true,"email":"e"}""",
        ) { rename("t", "Phil") }
        expect("POST /v1/circles", """{"name":"Family"}""", """{"id":"c","name":"Family"}""") { createCircle("t", "Family") }
        expect("GET /v1/circles/c", reply = """{"id":"c","name":"n","ownerId":"p"}""") { circle("t", "c") }
        expect("POST /v1/circles/c/invitations", """{"email":"a@example.org"}""") { invite("t", "c", "a@example.org") }
        expect("DELETE /v1/circles/c/invitations/a%2Fb@example.org") { revokeInvitation("t", "c", "a/b@example.org") }
        expect("POST /v1/invitations/c/accept") { acceptInvitation("t", "c") }
        expect("POST /v1/invitations/c/decline") { declineInvitation("t", "c") }
        expect("POST /v1/circles/c/leave") { leave("t", "c") }
        expect(
            "PUT /v1/circles/c/places/p",
            """{"name":"Home","lat":10.0,"lon":20.0,"radius":100.0,"home":false,"wifis":[]}""",
            """{"id":"p","circleId":"c","name":"Home","lat":10,"lon":20,"radius":100,"home":false,"wifis":[]}""",
        ) { putPlace("t", "c", "p", PlaceInput("Home", 10.0, 20.0, 100.0, false, emptyList())) }
        expect("DELETE /v1/circles/c/places/p") { deletePlace("t", "c", "p") }
        expect("POST /v1/circles/c/adapter-keys", """{"label":"ioBroker"}""", key) { createAdapterKey("t", "c", "ioBroker") }
        expect("DELETE /v1/circles/c/adapter-keys/k") { revokeAdapterKey("t", "c", "k") }
        expect("POST /v1/devices", """{"label":"Phone"}""", key) { createDevice("t", "Phone") }
        expect("GET /v1/devices", reply = "[]") { devices("t") }
        expect("DELETE /v1/devices/k") { revokeDevice("t", "k") }
    }

    @Test
    fun `whether the name was chosen is read, and unknown if the backend does not say`() {
        val person = """"personId":"p","name":"n","email":"e""""
        server.enqueue(MockResponse().setBody("{$person,\"nameChosen\":false}"))
        server.enqueue(MockResponse().setBody("{$person}"))

        assertEquals(false, runBlocking { api.me("t") }.nameChosen)
        assertEquals(null, runBlocking { api.me("t") }.nameChosen)
    }

    @Test
    fun `an error answer carries status and code`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"forbidden"}"""))

        val error = runCatching { runBlocking { api.me("t") } }.exceptionOrNull() as ApiException

        assertEquals(403 to "forbidden", error.status to error.code)
    }

    private val report = ReportDto("i", 1, 10.0, 20.0, 5f, 55, listOf("home"), true)
    private val sent = """{"id":"i","ts":1,"lat":10.0,"lon":20.0,"accuracy":5.0,"battery":55,"placeIds":["home"],"sharing":true"""

    @Test
    fun `positions carry since and cause, and leave them out if they are not known`() {
        val reply = """{"placesVersion":"v"}"""

        expect("POST /v1/positions", """{"reports":[$sent}]}""", reply) { positions("k", listOf(report)) }
        expect("POST /v1/positions", """{"reports":[$sent,"placesSince":1,"placesCause":"moved"}]}""", reply) {
            positions("k", listOf(report.copy(placesSince = 1, placesCause = PlacesCause.MOVED)))
        }
    }

    @Test
    fun `state, live access and today of a circle`() {
        expect(
            "GET /v1/circles/c/state",
            reply = """{"members":[{"personId":"p","name":"n","latitude":null,"longitude":null,"accuracy":null,""" +
                """"place":null,"distanceHome":null,"lastSeen":null,"battery":null,"sharing":false,""" +
                """"placeSince":null,"heading":null}]}""",
        ) { assertEquals(false, state("t", "c").members.single().sharing) }
        expect(
            "POST /v1/circles/c/live",
            reply = """{"host":"h","authorizer":"a","topic":"t","clientId":"i","username":"u","password":"w","expiresAt":9}""",
        ) { assertEquals(9L, live("t", "c").expiresAt) }
        expect(
            "GET /v1/circles/c/today?tz=Europe%2FBerlin",
            reply = """{"from":1,"to":2,"members":[{"personId":"p","segments":[{"kind":"trip","from":1,"to":2,"meters":5}]}]}""",
        ) { assertEquals("trip", today("t", "c", "Europe/Berlin").members.single().segments.single().kind) }
    }
}
