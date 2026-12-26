package de.pnientiedt.owncircle.domain

import de.pnientiedt.owncircle.api.MemberState

enum class PersonState { PLACE, MOVING, STALE, OFF }

private const val STALE_MILLIS = 45 * 60_000L

/** The rules of the design system, checked from the bottom up. */
fun personState(member: MemberState, now: Long): PersonState = when {
    !member.sharing -> PersonState.OFF
    member.lastSeen == null || now - member.lastSeen > STALE_MILLIS -> PersonState.STALE
    member.place == null -> PersonState.MOVING
    else -> PersonState.PLACE
}
