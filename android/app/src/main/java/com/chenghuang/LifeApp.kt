package com.chenghuang

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.chenghuang.data.cache.CacheStore
import com.chenghuang.data.local.LocalStore
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.data.remote.AiRecordClient
import com.chenghuang.data.remote.PersistentCookieJar
import com.chenghuang.data.remote.buildOkHttpClient
import com.chenghuang.data.repo.LifeRepository
import com.chenghuang.util.Notifications
import com.chenghuang.util.ReminderScheduler
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val app = context.applicationContext

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
    }
    val prefs = AppPrefs(app)
    val cookieJar = PersistentCookieJar(app)
    val okHttpClient = buildOkHttpClient(app, cookieJar)
    private val aiOkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    val aiRecordClient = AiRecordClient(aiOkHttpClient, json, prefs)
    val cacheStore = CacheStore(app)
    val localStore = LocalStore(app, json)
    val repository = LifeRepository(
        prefs = prefs,
        cookieJar = cookieJar,
        cache = cacheStore,
        local = localStore,
        filesDir = app.filesDir,
        okHttpClient = okHttpClient,
        json = json,
    ).also { repo ->
        repo.onReminderEvents = { events -> ReminderScheduler.saveEventsAndReschedule(app, events) }
        repo.onRemindersCleared = { ReminderScheduler.clear(app) }
    }

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
        .crossfade(true)
        .build()
}

class LifeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SingletonImageLoader.setSafe { container.imageLoader }
        Notifications.ensureChannel(this)
        ReminderScheduler.reschedule(this)
    }
}
