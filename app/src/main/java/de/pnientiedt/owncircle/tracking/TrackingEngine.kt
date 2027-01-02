package de.pnientiedt.owncircle.tracking

private const val DAY_MILLIS = 24 * 60 * 60_000L

/**
 * Takes all decisions of the tracking: an event goes in, the new state and the orders come out.
 *
 * Three situations exist while sharing: a known wifi proves the places (gps off), the device moves
 * (FOOT, VEHICLE or a CHECK) or it rests (gps off). While it rests without a known wifi, the
 * sensor for significant motion may ask for a check.
 */
class TrackingEngine(private val config: TrackingConfig) {

    fun handle(state: TrackingState, event: Event): Pair<TrackingState, List<Effect>> {
        val step = Step(state)
        step.apply(event)
        if (step.s.sharing) step.schedule(consumed = event is Event.TimerFired)
        // The sensor tells only once; every way back to waiting for it passes through here.
        val waits = waitsForMotion(step.s)
        if (waits != waitsForMotion(state)) step.out += Effect.SetSensor(waits)
        return step.s to step.out
    }

    /** The orders that bring a fresh process back in line with a stored state. */
    fun resume(state: TrackingState): List<Effect> {
        if (!state.sharing) return emptyList()
        val step = Step(state)
        step.out += Effect.SetGps(state.gps)
        step.out += Effect.SetTimer(state.timerAt)
        if (state.gps == Gps.OFF) step.watchArea()
        step.out += Effect.SetSensor(waitsForMotion(state))
        return step.out
    }

    private fun waitsForMotion(s: TrackingState) =
        s.sharing && s.gps == Gps.OFF && s.wifiPlaceIds.isEmpty() && s.sensorDueAt == null

    private inner class Step(var s: TrackingState) {
        val out = mutableListOf<Effect>()

        private val moving get() = s.gps == Gps.FOOT || s.gps == Gps.VEHICLE
        private val atWifiPlace get() = s.wifiPlaceIds.isNotEmpty()
        private val sensorCheck get() = s.gps == Gps.CHECK && s.bySensor

        fun apply(event: Event) {
            if (event is Event.PlacesChanged) return placesChanged(event)
            if (event is Event.SharingOn) return sharingOn(event.at)
            if (!s.sharing) {
                // The wifi is remembered so that switching sharing on knows where it is.
                if (event is Event.WifiConnected) s = s.copy(wifi = event.wifi)
                if (event is Event.WifiLost) s = s.copy(wifi = null)
                return
            }
            when (event) {
                is Event.SharingOff -> sharingOff(event.at)
                is Event.WifiConnected -> wifiConnected(event.wifi, event.at)
                is Event.WifiLost -> {
                    val check = leavingCouldGoUnnoticed()
                    s = s.copy(wifi = null)
                    if (check) {
                        s = s.copy(lostAt = s.lostAt ?: event.at)
                        startCheck(event.at)
                    }
                }
                is Event.NewFix -> newFix(event.fix)
                is Event.MotionStarted -> motion(event.vehicle, event.at)
                is Event.LeftGeofence -> if (!atWifiPlace && (s.gps == Gps.OFF || sensorCheck)) startMoving(false, event.at)
                is Event.TimerFired -> timerFired(event.at)
                is Event.SignificantMotion -> significantMotion(event.at)
                is Event.SharingOn, is Event.PlacesChanged -> Unit
            }
        }

        private fun sharingOn(at: Long) {
            if (s.sharing) return
            val wifi = s.wifi
            s = TrackingState(
                sharing = true,
                places = s.places,
                sentWifis = s.sentWifis,
                sentDay = s.sentDay,
                placesSince = at,
                placesCause = PlacesCause.STARTED,
                starting = true,
            )
            startMoving(false, at)
            if (wifi != null) wifiConnected(wifi, at)
        }

        private fun sharingOff(at: Long) {
            s = s.copy(sharing = false)
            report(at)
            out += Effect.SetGps(Gps.OFF)
            out += Effect.SetTimer(null)
            // Nothing watches the wifi while sharing is off, so it must not be assumed later.
            s = TrackingState(places = s.places, sentWifis = s.sentWifis, sentDay = s.sentDay)
        }

        /**
         * True if losing the connected wifi may mean that a place is left while gps is not following:
         * the wifi proves the place, or is named like one of its networks (a roam not yet confirmed).
         */
        private fun leavingCouldGoUnnoticed(): Boolean {
            if (atWifiPlace) return true
            val ssid = s.wifi?.ssid ?: return false
            return !moving && s.places.any { place -> place.id in s.placeIds && place.wifis.any { it.ssid == ssid } }
        }

        private fun wifiConnected(wifi: WifiId, at: Long) {
            val check = leavingCouldGoUnnoticed()
            s = s.copy(wifi = wifi)
            when (val match = PlaceMatcher.byWifi(s.places, wifi)) {
                is WifiMatch.Known -> arrive(match.placeIds, wifi, at, before = s.placeIds)
                is WifiMatch.SsidOnly -> {
                    val fix = s.lastFix?.takeIf { at - it.at <= config.freshFixMillis }
                    if (fix != null && learn(fix, at)) return
                    if (atWifiPlace || s.gps == Gps.OFF) startCheck(at)
                }
                WifiMatch.None -> if (check) {
                    s = s.copy(lostAt = s.lostAt ?: at)
                    startCheck(at)
                }
            }
        }

        /** Learns the connected access point for every place with its network name that the fix is in. */
        private fun learn(fix: Fix, at: Long): Boolean {
            val wifi = s.wifi ?: return false
            val match = PlaceMatcher.byWifi(s.places, wifi) as? WifiMatch.SsidOnly ?: return false
            val here = match.places.filter { PlaceMatcher.inside(it, fix, config.sufficientAccuracy) }
            if (here.isEmpty()) return false
            here.forEach { addBssid(it, wifi) }
            arrive(here.map { it.id }.toSet(), wifi, at, before = s.placeIds)
            return true
        }

        private fun addBssid(place: Place, wifi: WifiId) {
            out += Effect.LearnBssid(place, wifi)
            val learned = place.copy(
                wifis = place.wifis.map {
                    if (it.ssid == wifi.ssid) it.copy(bssids = it.bssids + wifi.bssid.lowercase()) else it
                },
            )
            s = s.copy(places = s.places.map { if (it.id == place.id && it.circleId == place.circleId) learned else it })
        }

        private fun arrive(ids: Set<String>, wifi: WifiId, at: Long, before: Set<String>, edited: Boolean = false) {
            val main = s.places.filter { it.id in ids }.minBy { it.radius }
            val centre = Fix(main.lat, main.lon, main.radius.toFloat(), null, at)
            // The same network in another circle's place at the same spot is learned right away.
            val twins = s.places.filter { place ->
                place.id !in ids && place.wifis.any { it.ssid == wifi.ssid } &&
                    !PlaceMatcher.knows(place, wifi) &&
                    PlaceMatcher.distance(place.lat, place.lon, centre.lat, centre.lon) <= place.radius
            }
            twins.forEach { addBssid(it, wifi) }
            val proven = ids + twins.map { it.id }
            val kept = s.places.filter { it.id in s.placeIds && !PlaceMatcher.surelyOutside(it, centre) }.map { it.id }
            val now = proven + kept
            val changed = now != before
            val gpsChanged = s.gps != Gps.OFF
            s = s.copy(
                placeIds = now,
                wifiPlaceIds = proven,
                position = centre.position,
                checkUntil = null,
                anchor = null,
                lostAt = null,
                bySensor = false,
                sensorDueAt = null,
            )
            stamp(before, at, edited)
            setGps(Gps.OFF)
            if (changed) report(at)
            // The geofence is the second line of defence if the loss of the wifi is noticed late.
            if (changed || gpsChanged) watchArea()
        }

        /**
         * A coarse fix (from cells or wifis, in a building or tunnel) is not where one is: it is
         * neither sent nor taken as the own position. It still leaves a place if it is surely
         * outside, and while there is no position at all it is better than none.
         */
        private fun newFix(fix: Fix) {
            val coarse = fix.accuracy >= config.sufficientAccuracy
            if (!coarse) s = s.copy(lastFix = fix)
            if (atWifiPlace || s.gps == Gps.OFF) return
            if (!coarse && learn(fix, fix.at)) return

            val left = s.places.filter { it.id in s.placeIds && PlaceMatcher.surelyOutside(it, fix) }.map { it.id }
            val entered = s.places
                .filter { !coarse && PlaceMatcher.inside(it, fix, config.sufficientAccuracy) }
                .map { it.id }
            val now = s.placeIds - left.toSet() + entered
            val before = s.placeIds
            val changed = now != before
            // The sensor asked: away from where the device rested, also where no place is.
            val departed = sensorCheck && before.isEmpty() && s.position?.let { awayFrom(it, fix) } == true
            // Leaving is noticed some time after the wifi was lost, but happened then.
            val since = s.lostAt?.takeIf { entered.all { it in before } } ?: fix.at
            // Nowhere for certain: whatever comes next is an arrival, not part of the start.
            if (now.isEmpty() && !coarse) s = s.copy(starting = false)
            val first = s.position == null
            val position = s.position?.takeIf { coarse } ?: fix.position

            if (moving) {
                s = s.copy(placeIds = now, position = position)
                stamp(before, since)
                // Otherwise the alarm reports the last good position when the next one is due.
                if (!coarse || first || changed) report(fix.at)
                if ((fix.speed ?: 0f) >= config.vehicleSpeed) setGps(Gps.VEHICLE)
                if (!coarse) followStandstill(fix)
                return
            }

            // Checking: only changes matter.
            // As on the way, a coarse departure alone does not send the old position as a new one.
            if (changed || departed && !coarse) {
                s = s.copy(placeIds = now, position = position)
                stamp(before, since)
                report(fix.at)
            }
            // Without any position so far, the first one of a sensor check is where it rested.
            if (s.bySensor && s.position == null) s = s.copy(position = fix.position)
            if (departed || left.isNotEmpty() && now.all { it in entered }) {
                startMoving((fix.speed ?: 0f) >= config.vehicleSpeed, fix.at)
            } else if (s.checkUntil?.let { fix.at >= it } == true) {
                endCheck(fix.at)
            }
        }

        /** Surely away from where the device rested, also if that position is only a coarse one. */
        private fun awayFrom(rest: Position, fix: Fix): Boolean {
            val vague = if (rest.accuracy >= config.sufficientAccuracy) rest.accuracy else 0f
            return PlaceMatcher.distance(rest.lat, rest.lon, fix.lat, fix.lon) - fix.accuracy - vague > config.defaultRadius
        }

        /** A check does not end in rest while the last good position shows that the device moves. */
        private fun endCheck(at: Long) {
            val started = (s.checkUntil ?: at) - config.checkMillis
            val fix = s.lastFix?.takeIf { it.at >= started }
            if (fix != null && movingAt(fix)) {
                startMoving((fix.speed ?: 0f) >= config.vehicleSpeed, at)
            } else {
                // A good fix says better where the device rests than a coarse one; nothing is sent for it.
                if (fix != null && s.position?.let { it.accuracy >= config.sufficientAccuracy } == true) {
                    s = s.copy(position = fix.position)
                }
                rest(at)
            }
        }

        private fun movingAt(fix: Fix) = (fix.speed ?: 0f) > config.movingSpeed

        private fun followStandstill(fix: Fix) {
            val anchor = s.anchor
            // Speed is movement too, also before the device is far from where it stood. It counts
            // like any movement for the standstill time, so one wrong reading does not keep gps on.
            if (anchor == null || movingAt(fix) ||
                PlaceMatcher.distance(anchor.lat, anchor.lon, fix.lat, fix.lon) > config.movementRadius
            ) {
                s = s.copy(anchor = fix.position, stillSince = fix.at)
            } else if (fix.at - s.stillSince >= config.standstillMillis) {
                rest(fix.at)
            }
        }

        private fun motion(vehicle: Boolean, at: Long) {
            if (atWifiPlace || (s.gps == Gps.CHECK && !s.bySensor)) return
            startMoving(vehicle, at)
        }

        private fun significantMotion(at: Long) {
            if (atWifiPlace || s.gps != Gps.OFF) return
            val allowed = s.sensorCheckedAt?.let { it + config.checkMillis + config.sensorPauseMillis }
            if (allowed != null && at < allowed) s = s.copy(sensorDueAt = allowed) else checkForSensor(at)
        }

        private fun checkForSensor(at: Long) {
            startCheck(at)
            s = s.copy(bySensor = true, sensorCheckedAt = at)
        }

        private fun timerFired(at: Long) {
            val checkOver = s.checkUntil?.let { at >= it } == true
            val stoodStill = moving && at - s.stillSince >= config.standstillMillis
            if (checkOver) endCheck(at) else if (stoodStill) rest(at)
            if (s.sensorDueAt?.let { at >= it } == true) checkForSensor(at)
            if (s.heartbeatAt?.let { at >= it } == true) report(at)
        }

        private fun placesChanged(event: Event.PlacesChanged) {
            s = s.copy(places = event.places)
            if (!s.sharing) return
            val before = s.placeIds
            val proven = s.wifiPlaceIds
            val position = s.position?.let { Fix(it.lat, it.lon, it.accuracy, null, event.at) }
            val kept = event.places
                .filter { it.id in before && (position == null || !PlaceMatcher.surelyOutside(it, position)) }
                .map { it.id }
                .toSet()
            s = s.copy(placeIds = kept, wifiPlaceIds = emptySet())

            val wifi = s.wifi
            val match = wifi?.let { PlaceMatcher.byWifi(event.places, it) }
            if (wifi != null && match is WifiMatch.Known) return arrive(match.placeIds, wifi, event.at, before, edited = true)

            if (position != null) {
                val here = event.places.filter { PlaceMatcher.inside(it, position, config.sufficientAccuracy) }
                s = s.copy(placeIds = kept + here.map { it.id })
            }
            stamp(before, event.at, edited = true)
            if (s.placeIds != before) report(event.at)
            // A place that loses its proof by wifi has to be confirmed by a position.
            if (s.placeIds.any { it in proven }) {
                startCheck(event.at)
            } else if (s.gps == Gps.OFF) {
                watchArea()
            }
        }

        /** Notes since when the places apply, if they are not the ones of [before] any more. */
        private fun stamp(before: Set<String>, at: Long, edited: Boolean = false) {
            if (s.placeIds == before) return
            val cause = when {
                edited -> PlacesCause.EDITED
                s.starting -> PlacesCause.STARTED
                else -> PlacesCause.MOVED
            }
            s = s.copy(placesSince = at, placesCause = cause, starting = s.starting && s.placeIds.isEmpty())
        }

        private fun startMoving(vehicle: Boolean, at: Long) {
            setGps(if (vehicle) Gps.VEHICLE else Gps.FOOT)
            s = s.copy(checkUntil = null, anchor = null, stillSince = at, lostAt = null, bySensor = false, sensorDueAt = null)
        }

        private fun startCheck(at: Long) {
            val running = s.checkUntil.takeIf { s.gps == Gps.CHECK }
            s = s.copy(
                wifiPlaceIds = emptySet(),
                checkUntil = running ?: (at + config.checkMillis),
                anchor = null,
                bySensor = running != null && s.bySensor,
                sensorDueAt = null,
            )
            setGps(Gps.CHECK)
        }

        private fun rest(at: Long) {
            setGps(Gps.OFF)
            s = s.copy(checkUntil = null, anchor = null, lostAt = null, bySensor = false, heartbeatAt = s.heartbeatAt ?: (at + config.heartbeatMillis))
            watchArea()
        }

        private fun setGps(mode: Gps) {
            if (s.gps == mode) return
            s = s.copy(gps = mode)
            out += Effect.SetGps(mode)
        }

        /** Without any known position there is nothing to report, only the next heartbeat. */
        private fun report(at: Long) {
            s = s.copy(heartbeatAt = at + config.heartbeatMillis)
            val position = s.position ?: return
            out += Effect.Report(position, s.placeIds, s.sharing, at, s.placesSince, s.placesCause, wifiToSuggest(at))
        }

        /**
         * The connected wifi if a place one is at has none: once a day for each wifi and place. It
         * only rides on a report that goes out anyway, and nothing is scanned for it.
         */
        private fun wifiToSuggest(at: Long): WifiId? {
            val wifi = s.wifi?.takeIf { s.sharing } ?: return null
            val day = at / DAY_MILLIS
            val sent = s.sentWifis.takeIf { s.sentDay == day }.orEmpty()
            val due = s.places.filter { it.id in s.placeIds && it.wifis.isEmpty() }
                .map { "${it.id}\n${wifi.ssid}" }
                .filter { it !in sent }
            if (due.isEmpty()) return null
            s = s.copy(sentWifis = sent + due, sentDay = day)
            return wifi
        }

        fun watchArea() {
            val place = s.places.filter { it.id in s.placeIds }.minByOrNull { it.radius }
            val position = s.position
            if (place != null) {
                out += Effect.WatchArea(place.lat, place.lon, place.radius)
            } else if (position != null) {
                out += Effect.WatchArea(position.lat, position.lon, config.defaultRadius)
            }
        }

        /** There is one alarm; it is set to whatever is due first. */
        fun schedule(consumed: Boolean) {
            val standstill = if (moving) s.stillSince + config.standstillMillis else null
            val next = listOfNotNull(s.checkUntil, standstill, s.sensorDueAt, s.heartbeatAt).minOrNull()
            if (!consumed) {
                if (next == s.timerAt) return
                // While moving the deadline moves later with almost every fix. The alarm that is set
                // fires first and the next one is set then, instead of setting it anew each time.
                val set = s.timerAt
                if (moving && set != null && next != null && next > set) return
            }
            s = s.copy(timerAt = next)
            out += Effect.SetTimer(next)
        }
    }
}
