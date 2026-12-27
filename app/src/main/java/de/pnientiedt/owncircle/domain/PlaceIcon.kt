package de.pnientiedt.owncircle.domain

/** The symbols a place can have, in the order of the choice; [id] is what the server knows. */
enum class PlaceIcon(val id: String) {
    PIN("pin"),
    HOME("home"),
    WORK("work"),
    SCHOOL("school"),
    KITA("kita"),
    FAMILY("family"),
    SHOPPING("shopping"),
    SPORT("sport"),
    DOCTOR("doctor"),
    RESTAURANT("restaurant"),
    CAFE("cafe"),
    GARDEN("garden"),
    STATION("station"),
    CAR("car"),
    MUSIC("music"),
    HEART("heart"),
    ;

    companion object {
        /** Without a choice home has the house, others the pin; an unknown one is a pin. */
        fun of(id: String?, home: Boolean): PlaceIcon = when (id) {
            null -> if (home) HOME else PIN
            else -> entries.firstOrNull { it.id == id } ?: PIN
        }
    }
}
