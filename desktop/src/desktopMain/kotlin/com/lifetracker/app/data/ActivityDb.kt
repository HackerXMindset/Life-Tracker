package com.lifetracker.app.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import kotlinx.coroutines.Dispatchers

object ActivityDb {
    fun open(file: File): ActivityDatabase {
        file.absoluteFile.parentFile?.mkdirs()
        return Room.databaseBuilder<ActivityDatabase>(name = file.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
}
