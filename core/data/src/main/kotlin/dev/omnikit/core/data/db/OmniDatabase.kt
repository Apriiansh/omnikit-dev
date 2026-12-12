package dev.omnikit.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [JobEntity::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(OmniTypeConverters::class)
abstract class OmniDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
}
