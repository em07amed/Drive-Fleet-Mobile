package io.github.em07amed.drivefleet.store

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Everything the phone records, kept until the server has it (DRIVE-18 "Offline storage"). */
@Database(
    entities = [ShiftRow::class, TripRow::class, GpsPointRow::class, ObdSampleRow::class, EventRow::class, OutboxRow::class],
    version = 1,
    exportSchema = false,
)
abstract class FleetDb : RoomDatabase() {
    abstract fun dao(): FleetDao

    companion object {
        @Volatile private var db: FleetDb? = null

        fun get(ctx: Context): FleetDb = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(ctx.applicationContext, FleetDb::class.java, "fleet.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build().also { db = it }
        }
    }
}
