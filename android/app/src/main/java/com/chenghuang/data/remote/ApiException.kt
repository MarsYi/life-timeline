package com.chenghuang.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

class ApiException(
    val userMessage: String,
    val code: Int? = null,
    cause: Throwable? = null,
) : Exception(userMessage, cause)

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

fun Throwable.toApiException(): ApiException {
    if (this is ApiException) return this
    return when (this) {
        is HttpException -> {
            val detail = parseDetail(runCatching { response()?.errorBody()?.string() }.getOrNull())
            val fallback = when {
                code() == 401 -> "登录状态已失效，请重新登录"
                code() == 403 -> "没有权限执行此操作"
                code() == 404 -> "请求的内容不存在"
                code() >= 500 -> "服务器错误（${code()}）"
                else -> "请求失败（${code()}）"
            }
            ApiException(detail ?: fallback, code(), this)
        }
        is SocketTimeoutException -> ApiException("请求超时，请稍后重试", cause = this)
        is IOException -> ApiException("网络异常，无法连接服务端", cause = this)
        else -> ApiException(message?.takeIf { it.isNotBlank() } ?: "未知错误", cause = this)
    }
}

private fun parseDetail(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val root = lenientJson.parseToJsonElement(raw)
        val detail = (root as? JsonObject)?.get("detail") ?: return null
        when (detail) {
            is JsonPrimitive -> detail.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> detail.mapNotNull { item ->
                when (item) {
                    is JsonObject -> (item["msg"] as? JsonPrimitive)?.contentOrNull
                    is JsonPrimitive -> item.contentOrNull
                    else -> null
                }
            }.filter { it.isNotBlank() }.joinToString("；").takeIf { it.isNotBlank() }
            else -> null
        }
    }.getOrNull()
}
