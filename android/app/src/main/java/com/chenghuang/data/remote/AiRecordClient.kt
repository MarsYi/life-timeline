package com.chenghuang.data.remote

import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.model.Category
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.util.AiRecordParser
import com.chenghuang.util.weekdayOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate

class AiException(val userMessage: String) : Exception(userMessage)

class AiRecordClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val prefs: AppPrefs,
) {
    fun isConfigured(): Boolean =
        !prefs.aiBaseUrl.isNullOrBlank() && !prefs.aiApiKey.isNullOrBlank() && !prefs.aiModel.isNullOrBlank()

    suspend fun parse(input: String, categories: List<Category>): AiEventDraft {
        val text = input.trim()
        if (text.isEmpty()) throw AiException("请输入要记录的内容")
        val baseUrl = prefs.aiBaseUrl?.trim().orEmpty()
        val apiKey = prefs.aiApiKey?.trim().orEmpty()
        val model = prefs.aiModel?.trim().orEmpty()
        if (baseUrl.isBlank() || apiKey.isBlank() || model.isBlank()) {
            throw AiException("请先在设置中配置 AI 接口")
        }
        val endpoint = aiChatEndpoint(baseUrl)
        val today = LocalDate.now()
        val body = buildJsonObject {
            put("model", model)
            put("temperature", 0.1)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt(today, categories))
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", text)
                })
            })
        }.toString()

        val raw = withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val detail = extractErrorDetail(responseBody)
                        throw AiException(formatHttpError(response.code, detail))
                    }
                    responseBody
                }
            } catch (e: AiException) {
                throw e
            } catch (e: SocketTimeoutException) {
                throw AiException("AI 请求超时，请稍后重试")
            } catch (e: IOException) {
                throw AiException("AI 网络请求失败：${e.message ?: "请检查网络或 Base URL"}")
            } catch (e: IllegalArgumentException) {
                throw AiException("AI Base URL 格式不正确")
            }
        }

        val content = extractContent(raw) ?: throw AiException("AI 返回内容为空，请稍后重试")
        val draft = try {
            AiRecordParser.parse(content, categories, today)
        } catch (e: Exception) {
            throw AiException("AI 返回格式无法解析：${e.message ?: "请重试"}")
        }
        val refined = AiRecordParser.refineDraft(draft, text, today)
        return if (refined.title.isBlank()) refined.copy(title = text.take(30)) else refined
    }

    private fun systemPrompt(today: LocalDate, categories: List<Category>): String = buildString {
        appendLine("你是个人时间线 App 的事件录入助手。请把用户的一句话解析成一个 JSON 对象，只输出 JSON，不要 Markdown 代码块，也不要任何解释。")
        appendLine("今天是 $today（${weekdayOf(today.toString())}）。")
        appendLine("事件模式说明：")
        appendLine("- record：已经发生的一次性事件，例如更换滤芯、补牙、维修、体检、购物、缴费等。record 的 date 是发生日期，不能晚于今天，lead_days 固定 0，repeat_unit 固定 none，repeat_interval 固定 1，repeat_mode 固定 fixed_schedule。")
        appendLine("- reminder：需要提醒或周期性重复的事件，例如生日、纪念日、证件到期、保养计划、缴费截止日等。生日/纪念日即使使用者说“记录/记一下”，也必须用 reminder。")
        appendLine("公历与农历规则：")
        appendLine("- 用户明确说“农历/阴历/旧历”，或说“正月初一、七月初二、腊月廿三”等日期时，必须设置 calendar_type=\"lunar\"，并填写 lunar_month（1-12：正月=1、冬月=11、腊月=12）、lunar_day（1-30）、lunar_is_leap（是否有闰月，没有为 false）。农历日期不要尝试换算成公历，date 填今天即可，repeat_unit 固定 year，repeat_interval 固定 1，repeat_mode 固定 fixed_schedule。")
        appendLine("- 用户说“公历/阳历”，或给出 2027-03-15 这类日期时，calendar_type=\"solar\"，date 填该公历日期。生日未说明农历时默认 solar。")
        if (categories.isEmpty()) {
            appendLine("分类列表为空，category_id 输出空字符串。")
        } else {
            appendLine("分类列表（category_id 必须从以下列表中选择最匹配的一项）：")
            categories.forEach { appendLine("- ${it.id}: ${it.name}") }
        }
        appendLine("请严格输出包含以下字段的 JSON：")
        appendLine("{")
        appendLine("  \"mode\": \"record 或 reminder\",")
        appendLine("  \"title\": \"简洁中文标题，不超过 20 个字\",")
        appendLine("  \"category_id\": \"最匹配的分类 id\",")
        appendLine("  \"calendar_type\": \"solar 或 lunar\",")
        appendLine("  \"lunar_month\": 7,")
        appendLine("  \"lunar_day\": 2,")
        appendLine("  \"lunar_is_leap\": false,")
        appendLine("  \"date\": \"YYYY-MM-DD，公历日期；农历事件填今天即可\",")
        appendLine("  \"lead_days\": 7,")
        appendLine("  \"repeat_unit\": \"none 或 day 或 month 或 year\",")
        appendLine("  \"repeat_interval\": 1,")
        appendLine("  \"repeat_mode\": \"fixed_schedule 或 after_completion\",")
        appendLine("  \"note\": \"补充信息，如型号、地点、金额、原因等，没有则为空字符串\"")
        appendLine("}")
        appendLine("示例：用户说“我爸农历生日七月初二”时，应输出 mode=reminder、title=爸爸生日、calendar_type=lunar、lunar_month=7、lunar_day=2、lunar_is_leap=false、repeat_unit=year、repeat_mode=fixed_schedule、lead_days=7。")
        appendLine("规则：用户没提年份时，reminder 的公历日期选择今天或未来最近的合适日期；record 选择今天或过去最近的合适日期。不要编造用户没有提到的型号、金额等信息。只输出 JSON。")
    }

    private fun extractContent(raw: String): String? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val choices = (root["choices"] as? JsonArray) ?: return null
        val message = (choices.firstOrNull() as? JsonObject)?.get("message") as? JsonObject ?: return null
        val content = message["content"] ?: return null
        if (content is JsonNull) return null
        return when (content) {
            is JsonPrimitive -> content.contentOrNull
            is JsonArray -> content.mapNotNull { item ->
                ((item as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
            }.joinToString("")
            else -> null
        }
    }

    private fun extractErrorDetail(raw: String): String? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val error = root["error"]
        val message = when (error) {
            is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
            is JsonPrimitive -> error.contentOrNull
            else -> null
        } ?: (root["message"] as? JsonPrimitive)?.contentOrNull
        return message?.trim()?.take(200)
    }

    private fun formatHttpError(code: Int, detail: String?): String {
        val base = when (code) {
            401 -> "API Key 无效或已过期（401）"
            403 -> "没有权限访问该模型或接口（403）"
            404 -> "接口地址或模型不存在（404），请检查 Base URL 和模型名称"
            429 -> "请求过于频繁或额度不足（429）"
            in 500..599 -> "AI 服务暂时不可用（$code）"
            else -> "AI 接口请求失败（$code）"
        }
        return if (detail.isNullOrBlank()) base else "$base：$detail"
    }
}

fun normalizeAiBaseUrl(raw: String): String? {
    val folded = buildString(raw.length) {
        for (ch in raw) {
            append(
                when {
                    ch == '\u3000' -> ' '
                    ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                    else -> ch
                },
            )
        }
    }.trim().trimEnd('/')
    if (folded.isEmpty()) return null
    val withScheme = if (folded.startsWith("http://", ignoreCase = true) || folded.startsWith("https://", ignoreCase = true)) {
        folded
    } else {
        "https://$folded"
    }
    val url = withScheme.toHttpUrlOrNull() ?: return null
    return url.newBuilder().query(null).fragment(null).build().toString().trimEnd('/')
}

fun aiChatEndpoint(baseUrl: String): String {
    val base = baseUrl.trim().trimEnd('/')
    return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
}
