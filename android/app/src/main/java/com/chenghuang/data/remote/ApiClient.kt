package com.chenghuang.data.remote

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.net.Proxy
import java.util.concurrent.TimeUnit

class PersistentCookieJar(context: Context) : CookieJar {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("lt_cookies", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val domain: String,
        val path: String,
        val expiresAt: Long,
        val secure: Boolean,
        val httpOnly: Boolean,
    )

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        synchronized(lock) {
            val all = load().toMutableList()
            val now = System.currentTimeMillis()
            for (c in cookies) {
                all.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                if (c.expiresAt > now) {
                    all.add(
                        StoredCookie(
                            name = c.name,
                            value = c.value,
                            domain = c.domain,
                            path = c.path,
                            expiresAt = c.expiresAt,
                            secure = c.secure,
                            httpOnly = c.httpOnly,
                        ),
                    )
                }
            }
            persist(all)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            return load()
                .filter { it.expiresAt > now }
                .filter { domainMatches(url.host, it.domain) }
                .filter { pathMatches(url, it.path) }
                .filter { !it.secure || url.isHttps }
                .mapNotNull { it.toCookie() }
        }
    }

    fun hasCookies(): Boolean = synchronized(lock) {
        val now = System.currentTimeMillis()
        load().any { it.expiresAt > now }
    }

    fun clear() {
        synchronized(lock) { prefs.edit().remove(KEY).apply() }
    }

    private fun load(): List<StoredCookie> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<StoredCookie>>(raw) }.getOrDefault(emptyList())
    }

    private fun persist(items: List<StoredCookie>) {
        prefs.edit().putString(KEY, json.encodeToString(items)).apply()
    }

    private fun domainMatches(host: String, cookieDomain: String): Boolean {
        val domain = cookieDomain.trimStart('.')
        return host.equals(domain, ignoreCase = true) || host.endsWith(".$domain", ignoreCase = true)
    }

    private fun pathMatches(url: HttpUrl, cookiePath: String): Boolean {
        val path = url.encodedPath
        if (path == cookiePath) return true
        if (!path.startsWith(cookiePath)) return false
        return cookiePath.endsWith("/") || path.getOrNull(cookiePath.length) == '/'
    }

    private fun StoredCookie.toCookie(): Cookie? = runCatching {
        Cookie.Builder()
            .name(name)
            .value(value)
            .domain(domain)
            .path(path)
            .apply {
                if (secure) secure()
                if (httpOnly) httpOnly()
                if (expiresAt != Long.MAX_VALUE) expiresAt(expiresAt)
            }
            .build()
    }.getOrNull()

    private companion object {
        const val KEY = "cookies"
    }
}

fun buildOkHttpClient(context: Context, cookieJar: CookieJar): OkHttpClient {
    val appContext = context.applicationContext
    return OkHttpClient.Builder()
        .cookieJar(cookieJar)
        // 局域网自建服务直连：绕过系统 HTTP 代理（如 VPN/Clash 的本地代理），VPN 的 TUN 路由本身不受影响
        .proxy(Proxy.NO_PROXY)
        .cache(Cache(File(appContext.cacheDir, "http_cache"), 20L * 1024 * 1024))
        .addInterceptor(
            Interceptor { chain ->
                val request = chain.request()
                if (request.method != "GET" && request.method != "HEAD") {
                    val builder = request.newBuilder()
                    builder.header("X-Requested-With", "life-timeline")
                    builder.header("Accept", "application/json")
                    chain.proceed(builder.build())
                } else {
                    chain.proceed(request)
                }
            },
        )
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
}

fun buildApi(baseUrl: String, client: OkHttpClient, json: Json): ApiService {
    val retrofit = Retrofit.Builder()
        .baseUrl("$baseUrl/api/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
    return retrofit.create(ApiService::class.java)
}

/** 把服务端返回的相对路径（/api/attachments/...）拼成可加载的绝对地址。 */
fun resolveUrl(baseUrl: String?, relative: String?): String? {
    if (relative.isNullOrBlank()) return null
    if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
    if (baseUrl.isNullOrBlank()) return null
    return baseUrl.trimEnd('/') + "/" + relative.trimStart('/')
}

/** 规范化用户输入的服务器地址：补 scheme、去尾部斜杠与路径，仅保留 scheme://host[:port]。 */
fun normalizeServerUrl(raw: String): String? {
    val trimmed = foldFullWidth(raw).trim()
    if (trimmed.isEmpty()) return null
    val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
    } else {
        "http://$trimmed"
    }
    val url = withScheme.toHttpUrlOrNull() ?: return null
    val builder = url.newBuilder()
        .encodedPath("/")
        .query(null)
        .fragment(null)
    return builder.build().toString().trimEnd('/')
}

/** 中文输入法常把 http:// 里的标点打成全角，这里统一折叠为半角 ASCII。 */
private fun foldFullWidth(s: String): String = buildString(s.length) {
    for (ch in s) {
        append(
            when {
                ch == '\u3000' -> ' '
                ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                else -> ch
            },
        )
    }
}
