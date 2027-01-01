package de.pnientiedt.owncircle.tracking

/** All times and thresholds of the tracking, in one place. */
data class TrackingConfig(
    val heartbeatMillis: Long = 30 * 60_000,
    /** How long to look for a position after a known wifi was lost. */
    val checkMillis: Long = 2 * 60_000,
    val checkIntervalMillis: Long = 5_000,
    val vehicleIntervalMillis: Long = 10_000,
    val footIntervalMillis: Long = 30_000,
    val standstillMillis: Long = 5 * 60_000,
    val movementRadius: Double = 50.0,
    /**
     * A position faster than this, in m/s, is movement even within [movementRadius]: above the
     * noise of a phone that lies still, and about walking pace, so that setting off does not rest.
     */
    val movingSpeed: Float = 1.5f,
    /**
     * After a check asked for by the motion sensor, the next one waits this long. Walking about in
     * a building so costs at most 2 of every 7 minutes of locating, as long as the checks find no
     * departure; a real departure in the pause is found at its end.
     */
    val sensorPauseMillis: Long = 5 * 60_000,
    /** A fix with this accuracy or worse is coarse: it moves nobody and proves no arrival. */
    val sufficientAccuracy: Float = 100f,
    val vehicleSpeed: Float = 7f,
    val defaultRadius: Double = 100.0,
    /** A last fix up to this age still says where a new wifi is. */
    val freshFixMillis: Long = 30_000,
    val queueLimit: Int = 10_000,
)
