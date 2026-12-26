package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlacesCause
import de.pnientiedt.owncircle.tracking.PlaceWifi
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
)

@Serializable data class Person(val personId: String, val name: String, val nameChosen: Boolean, val email: String)

@Serializable data class Member(val personId: String, val name: String)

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
)

@Serializable data class NameBody(val name: String)
@Serializable data class EmailBody(val email: String)
@Serializable data class LabelBody(val label: String)
@Serializable data class DeleteReply(val done: Boolean)

@Serializable data class ErrorBody(val error: String)
