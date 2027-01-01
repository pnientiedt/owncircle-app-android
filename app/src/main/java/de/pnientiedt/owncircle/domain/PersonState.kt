package de.pnientiedt.owncircle.domain

import de.pnientiedt.owncircle.api.MemberState

enum class PersonState { PLACE, MOVING, STALE, OFF }

/** The alarm at rest runs 30 minutes and Android may delay it by 75 %: up to 52.5 minutes are normal. */
private const val STALE_MILLIS = 60 * 60_000L

/** The rules of the design system, checked from the bottom up. */
fun personState(member: MemberState, now: Long): PersonState = when {
    !member.sharing -> PersonState.OFF
    member.lastSeen == null || now - member.lastSeen > STALE_MILLIS -> PersonState.STALE
    member.place == null -> PersonState.MOVING
    else -> PersonState.PLACE
}
