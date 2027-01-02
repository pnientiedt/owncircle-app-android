package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** The backend answered with an error. No answer at all is an [IOException]. */
class ApiException(val status: Int, val code: String) : Exception("$status $code")

/** One call per endpoint of the interface. */
class ApiClient(val serverUrl: String, private val http: OkHttpClient) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun config(): Config = read(call("GET", null, "config"))

    suspend fun locale(): Locale = read(call("GET", null, "locale"))

    suspend fun positions(key: String, reports: List<ReportDto>): PositionsReply =
        read(call("POST", device(key), "positions", body = write(ReportsBody(reports))))

    suspend fun devicePlaces(key: String): DevicePlaces = read(call("GET", device(key), "device", "places"))

    suspend fun learnBssid(key: String, circleId: String, placeId: String, wifi: WifiId) {
        val body = write(BssidBody(wifi.ssid, wifi.bssid))
        call("POST", device(key), "device", "places", circleId, placeId, "bssids", body = body)
    }

    /** A part of the diagnosis recording, packed with gzip. */
    suspend fun diagnosis(key: String, packed: ByteArray) {
        val content = packed.toRequestBody("application/gzip".toMediaType())
        call("POST", device(key), "device", "diagnostics", content = content)
    }

    suspend fun me(token: String): Me = read(call("GET", bearer(token), "me"))

    suspend fun rename(token: String, name: String): Person =
        read(call("PUT", bearer(token), "me", body = write(NameBody(name))))

    suspend fun deleteMe(token: String): DeleteReply = read(call("DELETE", bearer(token), "me"))

    suspend fun createCircle(token: String, name: String): CircleRef =
        read(call("POST", bearer(token), "circles", body = write(NameBody(name))))

    suspend fun circle(token: String, id: String): Circle = read(call("GET", bearer(token), "circles", id))

    suspend fun state(token: String, circleId: String): StateReply =
        read(call("GET", bearer(token), "circles", circleId, "state"))

    suspend fun live(token: String, circleId: String): Stream =
        read(call("POST", bearer(token), "circles", circleId, "live"))

    suspend fun today(token: String, circleId: String, zone: String): Today =
        read(call("GET", bearer(token), "circles", circleId, "today", query = "tz" to zone))

    suspend fun usage(token: String, month: String): UsageReport =
        read(call("GET", bearer(token), "admin", "usage", query = "month" to month))

    suspend fun personUsage(token: String, personId: String, month: String): PersonUsageReply =
        read(call("GET", bearer(token), "admin", "usage", personId, query = "month" to month))

    suspend fun pushToken(key: String, token: String) {
        call("PUT", device(key), "device", "push-token", body = write(PushTokenBody(token)))
    }

    suspend fun notifications(token: String): NotificationSettings =
        read(call("GET", bearer(token), "me", "notifications"))

    suspend fun saveNotifications(token: String, settings: NotificationSettings): NotificationSettings =
        read(call("PUT", bearer(token), "me", "notifications", body = write(settings)))

    suspend fun consent(token: String, granted: Boolean) {
        call("PUT", bearer(token), "me", "consent", body = write(ConsentBody(granted)))
    }

    suspend fun day(token: String, circleId: String, personId: String, date: String, zone: String): Day = read(
        call("GET", bearer(token), "circles", circleId, "members", personId, "days", date, query = "tz" to zone),
    )

    suspend fun addresses(token: String, circleId: String, personId: String, date: String, zone: String): Addresses =
        read(
            call(
                "POST", bearer(token), "circles", circleId, "members", personId, "days", date, "addresses",
                query = "tz" to zone,
            ),
        )

    suspend fun invite(token: String, circleId: String, email: String) {
        call("POST", bearer(token), "circles", circleId, "invitations", body = write(EmailBody(email)))
    }

    suspend fun revokeInvitation(token: String, circleId: String, email: String) {
        call("DELETE", bearer(token), "circles", circleId, "invitations", email)
    }

    suspend fun acceptInvitation(token: String, circleId: String) {
        call("POST", bearer(token), "invitations", circleId, "accept")
    }

    suspend fun declineInvitation(token: String, circleId: String) {
        call("POST", bearer(token), "invitations", circleId, "decline")
    }

    suspend fun leave(token: String, circleId: String) {
        call("POST", bearer(token), "circles", circleId, "leave")
    }

    suspend fun putPlace(token: String, circleId: String, placeId: String, place: PlaceInput): Place =
        read(call("PUT", bearer(token), "circles", circleId, "places", placeId, body = write(place)))

    suspend fun searchAddress(token: String, query: String, language: String): List<SearchHit> =
        read<SearchReply>(
            call("POST", bearer(token), "geocode", "search", body = write(SearchBody(query, language))),
        ).results

    suspend fun deletePlace(token: String, circleId: String, placeId: String) {
        call("DELETE", bearer(token), "circles", circleId, "places", placeId)
    }

    suspend fun createAdapterKey(token: String, circleId: String, label: String): NewKey =
        read(call("POST", bearer(token), "circles", circleId, "adapter-keys", body = write(LabelBody(label))))

    suspend fun revokeAdapterKey(token: String, circleId: String, keyId: String) {
        call("DELETE", bearer(token), "circles", circleId, "adapter-keys", keyId)
    }

    suspend fun createDevice(token: String, label: String): NewKey =
        read(call("POST", bearer(token), "devices", body = write(LabelBody(label))))

    suspend fun devices(token: String): List<KeyInfo> = read(call("GET", bearer(token), "devices"))

    suspend fun revokeDevice(token: String, keyId: String) {
        call("DELETE", bearer(token), "devices", keyId)
    }

    private fun device(key: String) = "Device $key"
    private fun bearer(token: String) = "Bearer $token"

    private inline fun <reified T> write(value: T): String = json.encodeToString(value)
    private inline fun <reified T> read(text: String): T = json.decodeFromString(text)

    private suspend fun call(
        method: String,
        authorization: String?,
        vararg path: String,
        body: String? = null,
        query: Pair<String, String>? = null,
        content: RequestBody? = null,
    ): String = withContext(Dispatchers.IO) {
        // A build without a server address behaves like one without network.
        val base = serverUrl.toHttpUrlOrNull() ?: throw IOException("no server address")
        val url = base.newBuilder().addPathSegment("v1").apply {
            path.forEach { addPathSegment(it) }
            query?.let { addQueryParameter(it.first, it.second) }
        }.build()
        // OkHttp insists on a body for POST and PUT.
        val sent = content
            ?: body?.toRequestBody("application/json".toMediaType())
            ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null
        val request = Request.Builder().url(url).method(method, sent)
        authorization?.let { request.header("Authorization", it) }
        http.newCall(request.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val code = runCatching { json.decodeFromString<ErrorBody>(text).error }.getOrDefault("unknown")
                throw ApiException(response.code, code)
            }
            text
        }
    }
}
