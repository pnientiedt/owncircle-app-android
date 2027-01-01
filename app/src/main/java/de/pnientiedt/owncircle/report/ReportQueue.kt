package de.pnientiedt.owncircle.report

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import de.pnientiedt.owncircle.api.ReportDto
import de.pnientiedt.owncircle.service.ReportSink
import de.pnientiedt.owncircle.tracking.Effect
import kotlinx.serialization.json.Json
import java.util.UUID

/** Reports waiting for the backend, kept on the device across restarts. Holds at most [limit]. */
class ReportQueue(context: Context, private val limit: Int, private val battery: () -> Int) :
    SQLiteOpenHelper(context, "reports.db", null, 1), ReportSink {

    /** Called after a new report was stored. */
    var onAdded: () -> Unit = {}

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE reports (seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT UNIQUE, ts INTEGER, json TEXT)")
        db.execSQL("CREATE INDEX reports_ts ON reports (ts, seq)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun add(report: Effect.Report) {
        val dto = ReportDto(
            id = UUID.randomUUID().toString(),
            ts = report.at,
            lat = report.position.lat,
            lon = report.position.lon,
            accuracy = report.position.accuracy.coerceAtLeast(0f),
            battery = battery().coerceIn(0, 100),
            placeIds = report.placeIds.toList(),
            sharing = report.sharing,
            placesSince = report.placesSince.takeIf { report.placesCause != null },
            placesCause = report.placesCause.takeIf { report.placesSince != null },
            wifi = report.wifi,
        )
        val values = ContentValues().apply {
            put("id", dto.id)
            put("ts", dto.ts)
            put("json", Json.encodeToString(dto))
        }
        writableDatabase.insert("reports", null, values)
        // The oldest fall out once the queue is full.
        writableDatabase.execSQL(
            "DELETE FROM reports WHERE seq IN (SELECT seq FROM reports ORDER BY ts, seq " +
                "LIMIT MAX(0, (SELECT COUNT(*) FROM reports) - $limit))",
        )
        onAdded()
    }

    fun newest(): ReportDto? = read("ts DESC, seq DESC", 1).firstOrNull()

    fun oldest(limit: Int): List<ReportDto> = read("ts, seq", limit)

    fun remove(ids: List<String>) {
        if (ids.isEmpty()) return
        val marks = ids.joinToString(",") { "?" }
        writableDatabase.delete("reports", "id IN ($marks)", ids.toTypedArray())
    }

    fun clear() {
        writableDatabase.delete("reports", null, null)
    }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM reports", null).use {
        it.moveToFirst()
        it.getInt(0)
    }

    private fun read(order: String, limit: Int): List<ReportDto> =
        readableDatabase.rawQuery("SELECT json FROM reports ORDER BY $order LIMIT $limit", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(Json.decodeFromString<ReportDto>(cursor.getString(0))) }
        }
}
