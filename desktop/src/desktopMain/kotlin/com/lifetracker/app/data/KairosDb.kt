package com.lifetracker.app.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import kotlinx.coroutines.Dispatchers

object KairosDb {
    fun open(file: File): KairosDatabase {
        file.absoluteFile.parentFile?.mkdirs()
        return Room.databaseBuilder<KairosDatabase>(name = file.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
}
