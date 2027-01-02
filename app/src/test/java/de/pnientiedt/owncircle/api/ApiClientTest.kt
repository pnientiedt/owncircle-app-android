package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.tracking.PlacesCause
import de.pnientiedt.owncircle.tracking.WifiSuggestion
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
    fun `suggestions, ignored wifis and the address search are as the interface says`() {
        expect(
            "GET /v1/circles/c",
            reply = """{"id":"c","name":"n","ownerId":"p","members":[{"personId":"p","name":"n","history":true}],
                "places":[{"id":"w","circleId":"c","name":"Work","lat":10,"lon":20,"radius":100,
                "suggestions":[{"ssid":"Guest-Net","bssids":["cc:00"],"days":3,"lastSeen":5}]}]}""",
        ) {
            val read = circle("t", "c")
            assertEquals(WifiSuggestion("Guest-Net", listOf("cc:00"), 3, 5), read.places.single().suggestions.single())
            assertEquals(true, read.members.single().history)
        }
        expect(
            "PUT /v1/circles/c/places/w",
            """{"name":"Work","lat":10.0,"lon":20.0,"radius":100.0,"home":false,"wifis":[],"ignoreWifis":["Hotspot"]}""",
            """{"id":"w","circleId":"c","name":"Work","lat":10,"lon":20,"radius":100,"home":false,"wifis":[]}""",
        ) { putPlace("t", "c", "w", PlaceInput("Work", 10.0, 20.0, 100.0, false, emptyList(), ignoreWifis = listOf("Hotspot"))) }
        expect(
            "POST /v1/geocode/search",
            """{"query":"Sample Street 12","language":"en"}""",
            """{"results":[{"name":"Sample Street 12","detail":"12345 Sampletown","lat":10.5,"lon":20.5}]}""",
        ) {
            assertEquals(
                listOf(SearchHit("Sample Street 12", "12345 Sampletown", 10.5, 20.5)),
                searchAddress("t", "Sample Street 12", "en"),
            )
        }
    }

    @Test
    fun `history and consent have the path and body of the interface`() {
        expect("PUT /v1/me/consent", """{"granted":false}""") { consent("t", false) }
        val day = """{"personId":"p","date":"2026-12-15","from":0,"to":9,"addressesPending":true,
            "segments":[{"kind":"stay","from":0,"to":9,"placeId":null,"name":null,"address":"Street 1","lat":1.5,"lon":2.5}],
            "track":[[0,1.5,2.5]]}"""
        expect("GET /v1/circles/c/members/p/days/2026-12-15?tz=Europe%2FBerlin", reply = day) {
            val read = day("t", "c", "p", "2026-12-15", "Europe/Berlin")
            assertEquals("Street 1", read.segments.single().address)
            assertEquals(2.5, read.segments.single().lon!!, 0.0)
            assertEquals(listOf(listOf(0.0, 1.5, 2.5)), read.track)
            assertEquals(true, read.addressesPending)
        }
        expect(
            "POST /v1/circles/c/members/p/days/2026-12-15/addresses?tz=Europe%2FBerlin",
            reply = """{"addresses":[{"from":0,"address":null}],"pending":false}""",
        ) { assertEquals(listOf(null), addresses("t", "c", "p", "2026-12-15", "Europe/Berlin").addresses.map { it.address }) }
        expect("GET /v1/me", reply = """{"personId":"p","name":"n","email":"e","consent":null,"admin":true}""") {
            val me = me("t")
            assertEquals(null, me.consent)
            assertEquals(true, me.admin)
        }
    }

    @Test
    fun `notifications and the push token have the path and body of the interface`() {
        val settings = """{"enabled":true,"muted":[{"personId":"a","placeId":"p","on":"leave"}]}"""
        expect("GET /v1/me/notifications", reply = settings) {
            assertEquals(listOf(Muted("a", "p", "leave")), notifications("t").muted)
        }
        expect("PUT /v1/me/notifications", settings, settings) {
            saveNotifications("t", NotificationSettings(true, listOf(Muted("a", "p", "leave"))))
        }
        expect("PUT /v1/device/push-token", """{"token":"abc"}""") { pushToken("key", "abc") }
    }

    @Test
    fun `the statistics have the paths of the interface`() {
        val report = """{"month":"2026-12","until":null,"costs":null,"circles":[{"id":"c","name":"Family",
            "owner":"Alex","members":["Alex"],"calls":1,"positions":0,"messages":0,"pushes":0,"costMicros":0}],
            "adapters":[{"circleId":"c","name":"Family","calls":3}],"unassigned":2,
            "people":[{"personId":null,"name":null,"circles":[],"calls":5,"positions":1,"messages":2,"pushes":3,
            "share":0.5,"costMicros":7,"lastActive":null}]}"""
        expect("GET /v1/admin/usage?month=2026-12", reply = report) {
            val read = usage("t", "2026-12")
            assertEquals(null, read.people.single().name)
            assertEquals(3L, read.adapters.single().calls)
        }
        expect(
            "GET /v1/admin/usage/p?month=2026-12",
            reply = """{"days":[{"date":"2026-12-01","calls":4,"byRoute":{"GET /v1/me":4}}]}""",
        ) { assertEquals(4L, personUsage("t", "p", "2026-12").days.single().calls) }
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

    @Test
    fun `the symbol of a place is sent only if chosen and read also if unknown`() {
        val reply = """{"id":"p","circleId":"c","name":"Home","lat":10,"lon":20,"radius":100,"home":false,"icon":"rocket","wifis":[]}"""
        expect(
            "PUT /v1/circles/c/places/p",
            """{"name":"Home","lat":10.0,"lon":20.0,"radius":100.0,"home":false,"wifis":[],"icon":"work"}""",
            reply,
        ) {
            val place = putPlace("t", "c", "p", PlaceInput("Home", 10.0, 20.0, 100.0, false, emptyList(), "work"))
            assertEquals("rocket", place.icon)
        }
    }
}
