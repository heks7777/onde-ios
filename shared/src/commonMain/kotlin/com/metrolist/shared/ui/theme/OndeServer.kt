package com.metrolist.shared.ui.theme

import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import com.metrolist.shared.utils.openUrl
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.*

// Configure only the public API origin. Never embed a payment credential.
internal const val ONDE_API = "https://onde-club-production.up.railway.app"

@Serializable
private data class OndeSession(val alias: String, val token: String)

internal class OndeUnauthorized : Exception()

internal object OndeServer {
    internal var originOverrideForTest: String? = null
    private val origin get() = originOverrideForTest ?: ONDE_API
    val online get() = origin.isNotBlank()
    private val http by lazy { createHttpClient().config { followRedirects = false } }
    private var token = ""
    var approved: Set<String> = emptySet()
        private set
    fun clear() {
        token = ""
        approved = emptySet()
        Settings.shared.ondeSession = ""
    }

    fun savedAlias(): String? {
        val raw = Settings.shared.ondeSession
        if (raw.isBlank()) return null
        val saved = Json.decodeFromString<OndeSession>(raw)
        token = saved.token
        return saved.alias.takeIf { token.isNotBlank() }
    }

    suspend fun revoke() {
        if (token.isBlank()) return
        try {
            call("logout")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Local logout still proceeds if the device is offline.
        } finally {
            clear()
        }
    }
    private suspend fun call(path: String, data: JsonObject = buildJsonObject {}) : JsonObject {
        require(origin.startsWith("https://"))
        val response = http.post(origin.trimEnd('/') + "/" + path) {
            if (token.isNotEmpty()) bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(data.toString())
        }
        if (response.status == HttpStatusCode.Unauthorized) throw OndeUnauthorized()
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
        Settings.shared.ondeSession = Json.encodeToString(OndeSession.serializer(), OndeSession(name, token))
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
        require(url.startsWith("https://www.sandbox.paypal.com/"))
        openUrl(url)
    }
}
