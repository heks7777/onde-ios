package com.metrolist.shared.ui.theme

import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.utils.openUrl
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.*

// Configure only the public API origin. Never embed a Stripe key.
internal const val ONDE_API = ""

internal object OndeServer {
    val online get() = ONDE_API.isNotBlank()
    private val http by lazy { createHttpClient().config { followRedirects = false } }
    private var token = ""
    var approved: Set<String> = emptySet()
        private set
    fun clear() { token = ""; approved = emptySet() }
    private suspend fun call(path: String, data: JsonObject = buildJsonObject {}) : JsonObject {
        require(ONDE_API.startsWith("https://"))
        val response = http.post(ONDE_API.trimEnd('/') + "/" + path) {
            if (token.isNotEmpty()) bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(data.toString())
        }
        check(response.status.isSuccess())
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    suspend fun login(name: String, password: String, signup: Boolean) {
        clear()
        val account = call(if (signup) "register" else "login", buildJsonObject {
            put("alias",name)
            put("password",password)
        })
        token = account.getValue("token").jsonPrimitive.content
    }

    suspend fun status(): Pass {
        val auth = token
        val account = call("status")
        check(token.isNotBlank() && token == auth)
        approved = account["offline"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
        return Pass.valueOf(account.getValue("plan").jsonPrimitive.content)
    }

    suspend fun checkout(value: Pass, manage: Boolean) {
        val account = if (manage) call("portal") else call("checkout",buildJsonObject { put("plan",value.name) })
        val url = account.getValue("url").jsonPrimitive.content
        require(url.startsWith("https://checkout.stripe.com/") || url.startsWith("https://billing.stripe.com/"))
        openUrl(url)
    }
}
