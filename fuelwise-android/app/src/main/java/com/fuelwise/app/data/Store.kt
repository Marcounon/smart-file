package com.fuelwise.app.data

import android.content.Context
import com.fuelwise.app.core.AppData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Keeps everything the app owns in one private JSON file. Nothing leaves the device. */
class Store(context: Context) {
    private val file = File(context.filesDir, "state.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun load(): AppData = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext AppData()
        // A file from an incompatible build is replaced rather than crashing on start.
        runCatching { json.decodeFromString<AppData>(file.readText()) }.getOrElse { AppData() }
    }

    suspend fun save(data: AppData) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, "state.json.tmp")
        tmp.writeText(json.encodeToString(AppData.serializer(), data))
        tmp.renameTo(file)
        Unit
    }
}
