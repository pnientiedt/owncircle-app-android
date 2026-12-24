package de.pnientiedt.owncircle.status

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.PowerManager
import android.provider.Settings
import de.pnientiedt.owncircle.R

/** What Android currently allows the app to do. */
data class DeviceState(
    val fineLocation: Boolean,
    val backgroundLocation: Boolean,
    val locationOn: Boolean,
    val activity: Boolean,
    val notifications: Boolean,
    val batteryExempt: Boolean,
)

fun deviceState(context: Context): DeviceState {
    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    return DeviceState(
        fineLocation = granted(Manifest.permission.ACCESS_FINE_LOCATION),
        backgroundLocation = granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
        locationOn = context.getSystemService(LocationManager::class.java).isLocationEnabled,
        activity = granted(Manifest.permission.ACTIVITY_RECOGNITION),
        // Notifications became a permission with Android 13.
        notifications = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
            granted(Manifest.permission.POST_NOTIFICATIONS),
        batteryExempt = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
    )
}

/** Everything that keeps sharing from working as it should. */
enum class StatusProblem(val text: Int) {
    NO_BACKGROUND_LOCATION(R.string.problem_background_location),
    NO_PRECISE_LOCATION(R.string.problem_precise_location),
    LOCATION_OFF(R.string.problem_location_off),
    NO_ACTIVITY_PERMISSION(R.string.problem_activity),
    NO_NOTIFICATIONS(R.string.problem_notifications),
    BATTERY_RESTRICTED(R.string.problem_battery),
    DEVICE_BLOCKED(R.string.problem_device_blocked),
}

fun problems(device: DeviceState, blocked: Boolean): List<StatusProblem> = listOfNotNull(
    StatusProblem.NO_PRECISE_LOCATION.takeUnless { device.fineLocation },
    StatusProblem.NO_BACKGROUND_LOCATION.takeUnless { device.backgroundLocation },
    StatusProblem.LOCATION_OFF.takeUnless { device.locationOn },
    StatusProblem.NO_ACTIVITY_PERMISSION.takeUnless { device.activity },
    StatusProblem.NO_NOTIFICATIONS.takeUnless { device.notifications },
    StatusProblem.BATTERY_RESTRICTED.takeUnless { device.batteryExempt },
    StatusProblem.DEVICE_BLOCKED.takeIf { blocked },
)

/** The way out of a problem. */
sealed interface ProblemFix {
    data class Permission(val permissions: List<String>) : ProblemFix
    data class Open(val action: String) : ProblemFix
    data object RegisterAgain : ProblemFix
}

fun fixFor(problem: StatusProblem): ProblemFix = when (problem) {
    StatusProblem.NO_PRECISE_LOCATION -> ProblemFix.Permission(
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
    )
    StatusProblem.NO_BACKGROUND_LOCATION ->
        ProblemFix.Permission(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    StatusProblem.LOCATION_OFF -> ProblemFix.Open(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    StatusProblem.NO_ACTIVITY_PERMISSION -> ProblemFix.Permission(listOf(Manifest.permission.ACTIVITY_RECOGNITION))
    // Also covers notifications switched off in the settings.
    StatusProblem.NO_NOTIFICATIONS -> ProblemFix.Open(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    StatusProblem.BATTERY_RESTRICTED -> ProblemFix.Open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    StatusProblem.DEVICE_BLOCKED -> ProblemFix.RegisterAgain
}
