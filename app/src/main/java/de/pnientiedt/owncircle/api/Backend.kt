package de.pnientiedt.owncircle.api

import de.pnientiedt.owncircle.account.Auth
import de.pnientiedt.owncircle.tracking.Place

/** The management calls as the signed in person. Fails with SignInRequired once the sign in has expired. */
interface Backend {
    suspend fun me(): Me
    suspend fun rename(name: String): Person
    suspend fun createCircle(name: String): CircleRef
    suspend fun circle(id: String): Circle
    suspend fun state(circleId: String): List<MemberState>
    suspend fun live(circleId: String): Stream
    suspend fun today(circleId: String, zone: String): Today
    suspend fun consent(granted: Boolean)
    suspend fun usage(month: String): UsageReport
    suspend fun personUsage(personId: String, month: String): PersonUsageReply
    suspend fun notifications(): NotificationSettings
    suspend fun saveNotifications(settings: NotificationSettings): NotificationSettings
    suspend fun day(circleId: String, personId: String, date: String, zone: String): Day
    suspend fun addresses(circleId: String, personId: String, date: String, zone: String): Addresses
    suspend fun invite(circleId: String, email: String)
    suspend fun revokeInvitation(circleId: String, email: String)
    suspend fun acceptInvitation(circleId: String)
    suspend fun declineInvitation(circleId: String)
    suspend fun leave(circleId: String)
    suspend fun putPlace(circleId: String, placeId: String, place: PlaceInput): Place
    suspend fun searchAddress(query: String, language: String): List<SearchHit>
    suspend fun deletePlace(circleId: String, placeId: String)
    suspend fun createAdapterKey(circleId: String, label: String): NewKey
    suspend fun revokeAdapterKey(circleId: String, keyId: String)
    suspend fun createDevice(label: String): NewKey
    suspend fun devices(): List<KeyInfo>
    suspend fun revokeDevice(keyId: String)
    suspend fun deleteMe(): DeleteReply
}

class SignedInBackend(private val api: ApiClient, private val auth: Auth) : Backend {
    override suspend fun me() = api.me(auth.idToken())
    override suspend fun rename(name: String) = api.rename(auth.idToken(), name)
    override suspend fun createCircle(name: String) = api.createCircle(auth.idToken(), name)
    override suspend fun circle(id: String) = api.circle(auth.idToken(), id)
    override suspend fun state(circleId: String) = api.state(auth.idToken(), circleId).members
    override suspend fun live(circleId: String) = api.live(auth.idToken(), circleId)
    override suspend fun today(circleId: String, zone: String) = api.today(auth.idToken(), circleId, zone)
    override suspend fun consent(granted: Boolean) = api.consent(auth.idToken(), granted)
    override suspend fun usage(month: String) = api.usage(auth.idToken(), month)
    override suspend fun personUsage(personId: String, month: String) =
        api.personUsage(auth.idToken(), personId, month)
    override suspend fun notifications() = api.notifications(auth.idToken())
    override suspend fun saveNotifications(settings: NotificationSettings) =
        api.saveNotifications(auth.idToken(), settings)
    override suspend fun day(circleId: String, personId: String, date: String, zone: String) =
        api.day(auth.idToken(), circleId, personId, date, zone)
    override suspend fun addresses(circleId: String, personId: String, date: String, zone: String) =
        api.addresses(auth.idToken(), circleId, personId, date, zone)
    override suspend fun invite(circleId: String, email: String) = api.invite(auth.idToken(), circleId, email)
    override suspend fun revokeInvitation(circleId: String, email: String) =
        api.revokeInvitation(auth.idToken(), circleId, email)
    override suspend fun acceptInvitation(circleId: String) = api.acceptInvitation(auth.idToken(), circleId)
    override suspend fun declineInvitation(circleId: String) = api.declineInvitation(auth.idToken(), circleId)
    override suspend fun leave(circleId: String) = api.leave(auth.idToken(), circleId)
    override suspend fun putPlace(circleId: String, placeId: String, place: PlaceInput) =
        api.putPlace(auth.idToken(), circleId, placeId, place)
    override suspend fun searchAddress(query: String, language: String) =
        api.searchAddress(auth.idToken(), query, language)
    override suspend fun deletePlace(circleId: String, placeId: String) =
        api.deletePlace(auth.idToken(), circleId, placeId)
    override suspend fun createAdapterKey(circleId: String, label: String) =
        api.createAdapterKey(auth.idToken(), circleId, label)
    override suspend fun revokeAdapterKey(circleId: String, keyId: String) =
        api.revokeAdapterKey(auth.idToken(), circleId, keyId)
    override suspend fun createDevice(label: String) = api.createDevice(auth.idToken(), label)
    override suspend fun devices() = api.devices(auth.idToken())
    override suspend fun revokeDevice(keyId: String) = api.revokeDevice(auth.idToken(), keyId)
    override suspend fun deleteMe() = api.deleteMe(auth.idToken())
}
