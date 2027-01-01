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
    /** A fix with this accuracy or worse is coarse: it moves nobody and proves no arrival. */
    val sufficientAccuracy: Float = 100f,
    val vehicleSpeed: Float = 7f,
    val defaultRadius: Double = 100.0,
    /** A last fix up to this age still says where a new wifi is. */
    val freshFixMillis: Long = 30_000,
    val queueLimit: Int = 10_000,
)
