package com.chenghuang.data.cache

import android.content.Context
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.File

@Serializable
data class CacheEnvelope<T>(val savedAt: Long, val data: T)

data class Cached<T>(val data: T, val savedAt: Long)

class CacheStore(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "cache").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun <T> put(key: String, serializer: KSerializer<T>, data: T) {
        runCatching {
            val text = json.encodeToString(CacheEnvelope.serializer(serializer), CacheEnvelope(System.currentTimeMillis(), data))
            File(dir, "$key.json").writeText(text)
        }
    }

    suspend fun <T> get(key: String, serializer: KSerializer<T>): Cached<T>? {
        return runCatching {
            val file = File(dir, "$key.json")
            if (!file.exists()) return@runCatching null
            val env = json.decodeFromString(CacheEnvelope.serializer(serializer), file.readText())
            Cached(env.data, env.savedAt)
        }.getOrNull()
    }

    suspend inline fun <reified T> putValue(key: String, data: T) = put(key, serializer<T>(), data)

    suspend inline fun <reified T> getValue(key: String): Cached<T>? = get(key, serializer<T>())

    fun remove(key: String) {
        runCatching { File(dir, "$key.json").delete() }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun hasData(): Boolean = (dir.listFiles()?.isNotEmpty() == true)
}
