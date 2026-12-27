package de.pnientiedt.owncircle.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.LocaleList
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.ui.Language
import de.pnientiedt.owncircle.ui.MainActivity
import de.pnientiedt.owncircle.ui.clockText
import java.util.Locale

/** The circle whose map a tapped notification opens. */
const val EXTRA_CIRCLE = "circle"

private const val CHANNEL = "arrivals"
private const val ID = 10
private const val TOO_OLD_MILLIS = 30 * 60_000L

/** An arrival or departure as the server sends it. */
data class Arrival(
    val arrived: Boolean,
    val personId: String,
    val personName: String,
    val placeId: String,
    val placeName: String,
    val circleId: String,
    val circleName: String,
    val at: Long,
)

/** null for what this version does not know or what is incomplete. */
fun readArrival(data: Map<String, String>): Arrival? {
    val arrived = when (data["type"]) {
        "arrive" -> true
        "leave" -> false
        else -> return null
    }
    return Arrival(
        arrived,
        data["personId"] ?: return null,
        data["personName"] ?: return null,
        data["placeId"] ?: return null,
        data["placeName"] ?: return null,
        data["circleId"] ?: return null,
        data["circleName"] ?: return null,
        data["at"]?.toLongOrNull() ?: return null,
    )
}

/** Turns a data message into a notification in the language chosen in the app. */
class ArrivalNotifier(
    private val context: Context,
    private val language: Language,
    private val accepts: (at: Long) -> Boolean,
    private val now: () -> Long,
) {
    fun receive(data: Map<String, String>) {
        val arrival = readArrival(data) ?: return
        if (now() - arrival.at > TOO_OLD_MILLIS || !accepts(arrival.at)) return
        val texts = localized()
        createArrivalChannel(context, texts.getString(R.string.channel_arrivals))
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_CIRCLE, arrival.circleId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val title = if (arrival.arrived) R.string.push_arrived else R.string.push_left
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(texts.getString(title, arrival.personName, arrival.placeName))
            .setContentText("${arrival.circleName} · ${clockText(texts, arrival.at)}")
            .setWhen(arrival.at)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, arrival.circleId.hashCode(), open,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        val tag = "${arrival.circleId}/${arrival.personId}/${arrival.placeId}/${arrival.arrived}"
        context.getSystemService(NotificationManager::class.java).notify(tag, ID, notification)
    }

    /** Also when the app is not running and whatever Android has set for this context. */
    private fun localized(): Context {
        val tag = language.current
        val configuration = Configuration(context.resources.configuration)
        if (configuration.locales[0].language != tag) {
            configuration.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        }
        return context.createConfigurationContext(configuration)
    }

    companion object {
        /** Takes away what is shown, for a person who is not on this phone any more. */
        fun clear(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.activeNotifications.filter { it.notification.channelId == CHANNEL }
                .forEach { manager.cancel(it.tag, it.id) }
        }
    }
}

fun createArrivalChannel(context: Context, name: String) =
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_DEFAULT),
    )

/** false if Android shows none of these notifications. */
fun arrivalsAllowed(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}
