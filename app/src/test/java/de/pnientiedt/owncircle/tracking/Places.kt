package de.pnientiedt.owncircle.tracking

/** Test data: made-up places around latitude 10, longitude 20. */
object Places {
    const val LAT = 10.0
    const val LON = 20.0
    private const val METERS_PER_DEGREE = 111_195.0

    val homeWifi = WifiId("HomeNet", "aa:00:00:00:00:01")
    val foreignBssid = WifiId("HomeNet", "bb:00:00:00:00:02")

    fun home(id: String = "home", circleId: String = "c1") = Place(
        id = id, circleId = circleId, name = "Home", lat = LAT, lon = LON, radius = 100.0,
        wifis = listOf(PlaceWifi("HomeNet", listOf("aa:00:00:00:00:01"))),
    )

    fun fix(metersNorth: Double, accuracy: Float = 10f, at: Long = 0, speed: Float? = null) =
        Fix(LAT + metersNorth / METERS_PER_DEGREE, LON, accuracy, speed, at)
}
