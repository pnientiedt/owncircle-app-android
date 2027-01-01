package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlacesCause
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable

/** The types of the interface between app and backend. */
@Serializable
data class ReportDto(
    val id: String,
    val ts: Long,
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val battery: Int,
    val placeIds: List<String>,
    val sharing: Boolean,
    // Left out, not sent as null, if unknown.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val placesSince: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val placesCause: PlacesCause? = null,
    // For the suggestions of a place without wifi; the server keeps it out of the history.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val wifi: WifiId? = null,
)

@Serializable data class ReportsBody(val reports: List<ReportDto>)
@Serializable data class PositionsReply(val placesVersion: String)
@Serializable data class DevicePlaces(val placesVersion: String, val places: List<Place>)
@Serializable data class BssidBody(val ssid: String, val bssid: String)
@Serializable
data class Config(
    val region: String,
    val cognitoDomain: String,
    val clientId: String,
    val userPoolId: String = "",
    /** Where the web app is; only there the server knows the country of a request. */
    val webUrl: String = "",
    val mapStyles: MapStyles? = null,
    /** null as long as push is not set up on the server. */
    val firebase: FirebaseConfig? = null,
)

/** [appIds] by package name. */
@Serializable
data class FirebaseConfig(
    val projectId: String,
    val senderId: String,
    val apiKey: String,
    val appIds: Map<String, String> = emptyMap(),
)

@Serializable data class MapStyles(val light: String, val dark: String)

@Serializable data class Locale(val language: String? = null)

@Serializable
data class MemberState(
    val personId: String,
    val name: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Float? = null,
    /** The name of the place. */
    val place: String? = null,
    val distanceHome: Int? = null,
    val lastSeen: Long? = null,
    val battery: Int? = null,
    val sharing: Boolean = true,
    val placeSince: Long? = null,
    val heading: Double? = null,
)

@Serializable data class CircleRef(val id: String, val name: String, val owner: Boolean = false)
@Serializable data class Invitation(val circleId: String, val circleName: String, val invitedBy: String)

@Serializable
data class Me(
    val personId: String,
    val name: String,
    val email: String,
    val circles: List<CircleRef> = emptyList(),
    val invitations: List<Invitation> = emptyList(),
    /** false: [name] is only a suggestion. null: the backend does not say. */
    val nameChosen: Boolean? = null,
    /** Whether others may see the history; null as long as the person was not asked. */
    val consent: Boolean? = null,
    val admin: Boolean = false,
)

@Serializable data class Person(val personId: String, val name: String, val nameChosen: Boolean, val email: String)

/** [color]: the number in the palette of the design system. [history]: whether others may see it. */
@Serializable data class Member(val personId: String, val name: String, val color: Int = 0, val history: Boolean = false)

@Serializable data class StateReply(val members: List<MemberState>)

/** A message of the live connection: "member" with [member], or "removed" with [personId]. */
@Serializable
data class StreamMessage(val type: String, val member: MemberState? = null, val personId: String? = null)

/** The access to the live connection of a circle. */
@Serializable
data class Stream(
    val host: String,
    val authorizer: String,
    val topic: String,
    val clientId: String,
    val username: String,
    val password: String,
    val expiresAt: Long,
)

/** A stay, a trip or a time without data ("gap"). */
@Serializable
data class Segment(
    val kind: String,
    val from: Long,
    val to: Long,
    val placeId: String? = null,
    val name: String? = null,
    val meters: Int? = null,
    /** Only of a stay outside of the places, and only in a [Day]. */
    val address: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)

@Serializable data class MemberDay(val personId: String, val segments: List<Segment>)

@Serializable data class Today(val from: Long, val to: Long, val members: List<MemberDay>)

/** One day of a person; [track] holds [timestamp, latitude, longitude]. */
@Serializable
data class Day(
    val personId: String,
    val date: String,
    val from: Long,
    val to: Long,
    val segments: List<Segment> = emptyList(),
    val track: List<List<Double>> = emptyList(),
    val addressesPending: Boolean = false,
)

@Serializable data class FoundAddress(val from: Long, val address: String? = null)

@Serializable data class Addresses(val addresses: List<FoundAddress>, val pending: Boolean)

@Serializable data class ConsentBody(val granted: Boolean)

/** [on]: "arrive" or "leave". */
@Serializable data class Muted(val personId: String, val placeId: String, val on: String)

/** Everything is on that is not in [muted]. */
@Serializable data class NotificationSettings(val enabled: Boolean, val muted: List<Muted> = emptyList())

@Serializable data class PushTokenBody(val token: String)

/** Amounts in millionths of a US dollar. */
@Serializable data class CostService(val name: String, val micros: Long)

@Serializable data class Costs(val asOf: String, val totalMicros: Long, val services: List<CostService> = emptyList())

/** [personId] null: deleted accounts. */
@Serializable
data class PersonUsage(
    val personId: String? = null,
    val name: String? = null,
    val circles: List<String> = emptyList(),
    val calls: Long = 0,
    val positions: Long = 0,
    val messages: Long = 0,
    val pushes: Long = 0,
    val share: Double = 0.0,
    val costMicros: Long = 0,
    val lastActive: String? = null,
)

@Serializable
data class CircleUsage(
    val id: String,
    val name: String,
    val owner: String = "",
    val members: List<String> = emptyList(),
    val calls: Long = 0,
    val positions: Long = 0,
    val messages: Long = 0,
    val pushes: Long = 0,
    val costMicros: Long = 0,
)

@Serializable data class AdapterUsage(val circleId: String, val name: String, val calls: Long)

/** The statistics of a month; only for the admin and without any location. */
@Serializable
data class UsageReport(
    val month: String,
    /** The last day counted, UTC. */
    val until: String? = null,
    val costs: Costs? = null,
    val people: List<PersonUsage> = emptyList(),
    val circles: List<CircleUsage> = emptyList(),
    val adapters: List<AdapterUsage> = emptyList(),
    val unassigned: Long = 0,
)

@Serializable data class DayCalls(val date: String, val calls: Long, val byRoute: Map<String, Long> = emptyMap())

@Serializable data class PersonUsageReply(val days: List<DayCalls>)

/** A device or adapter key as listed; the secret itself is only in [NewKey]. */
@Serializable data class KeyInfo(val keyId: String, val label: String, val createdAt: Long)

@Serializable
data class Circle(
    val id: String,
    val name: String,
    val ownerId: String,
    val members: List<Member> = emptyList(),
    val invitations: List<String> = emptyList(),
    val places: List<Place> = emptyList(),
    val adapterKeys: List<KeyInfo> = emptyList(),
)

@Serializable data class NewKey(val keyId: String, val key: String)

@Serializable
data class PlaceInput(
    val name: String,
    val lat: Double,
    val lon: Double,
    val radius: Double,
    val home: Boolean,
    val wifis: List<PlaceWifi>,
    // Left out unless newly chosen: the server keeps the one it has.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val icon: String? = null,
    /** Suggested networks nobody wants to be offered for this place again. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val ignoreWifis: List<String> = emptyList(),
)

@Serializable data class SearchBody(val query: String, val language: String)

/** A hit of the address search: [detail] is the town and the part of it. */
@Serializable data class SearchHit(val name: String, val detail: String, val lat: Double, val lon: Double)

@Serializable data class SearchReply(val results: List<SearchHit> = emptyList())

@Serializable data class NameBody(val name: String)
@Serializable data class EmailBody(val email: String)
@Serializable data class LabelBody(val label: String)
@Serializable data class DeleteReply(val done: Boolean)

@Serializable data class ErrorBody(val error: String)
