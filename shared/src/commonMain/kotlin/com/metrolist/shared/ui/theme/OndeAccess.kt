package com.metrolist.shared.ui.theme

import androidx.compose.runtime.*
import com.metrolist.shared.settings.Settings
import kotlin.uuid.Uuid
import kotlin.time.Clock
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString

internal expect fun ondeVerifier(password: String, salt: String): ByteArray

@Serializable
internal data class OndeProfile(val alias: String, val salt: String, val verifier: String) {
    fun matches(name: String, password: String): Boolean {
        val candidate = ondeVerifier(password,salt).toByteString().hex()
        var difference = candidate.length xor verifier.length
        for (i in candidate.indices) {
            difference = difference or (candidate[i].code xor (verifier.getOrNull(i)?.code ?: 0))
        }
        return difference == 0 && name.equals(alias, ignoreCase = true)
    }
}

internal enum class Pass(val label: String) { Free("Free · 0 €"), Monthly("Premium · 4,99 € par mois"), Annual("Premium · 49,99 € par an") }

// This distribution only previews paid features. No payment or purchase receipt is created.
internal object OndeAccess {
    var enabled by mutableStateOf(false)
    var alias by mutableStateOf("")
        private set
    var offer by mutableStateOf(false)
    var plan by mutableStateOf(Pass.Free)
        private set
    val premium get() = !enabled || plan != Pass.Free
    private var failures = 0
    private var retryAt = 0L
    fun select(value: Pass) {
        if (alias.isBlank() || OndeServer.online) return
        plan = value
        offer = false
    }
    fun logout() {
        OndeServer.clear()
        OndeRules.message = ""
        OndeRules.seconds = 0
        plan = Pass.Free
        alias = ""
        offer = false
    }
    suspend fun resumeSaved() {
        if (!OndeServer.online || alias.isNotEmpty()) return
        val saved = OndeServer.savedAlias() ?: return
        plan = Pass.Free
        alias = saved
        offer = false
        restore()
    }

    suspend fun restore() {
        if (!OndeServer.online || alias.isEmpty()) return
        try {
            plan = OndeServer.status()
        } catch (e: OndeUnauthorized) {
            logout()
            throw e
        }
    }

    suspend fun disconnect() {
        try {
            OndeServer.revoke()
        } finally {
            logout()
        }
    }
    fun expire() { if (OndeServer.online) plan = Pass.Free }
    suspend fun authenticate(input: String, password: String, signup: Boolean): String? {
        val aliasInput = input.trim()
        if (aliasInput.length !in 3..32 || aliasInput.any { !it.isLetterOrDigit() && it !in "._-" })
            return "Choisis un pseudo de 3 à 32 caractères, sans espace."
        if (password.length !in 10..128 || password.isBlank() || '\u0000' in password)
            return "Utilise un mot de passe de 10 à 128 caractères."
        if (Clock.System.now().toEpochMilliseconds() < retryAt) return "Patiente 30 secondes avant de réessayer."
        if (OndeServer.online) {
            OndeServer.login(aliasInput,password,signup)
            plan = Pass.Free
            offer = true
            alias = aliasInput
            return null
        }
        val raw = Settings.shared.ondeLocalProfile
        if (signup && raw.isNotEmpty()) return "Un profil existe déjà sur cet appareil."
        if (!signup && raw.isEmpty()) return "Crée d’abord un profil sur cet appareil."
        val profile = withContext(Dispatchers.Default) {
            if (signup) {
                val salt = Uuid.random().toString()
                OndeProfile(aliasInput, salt, ondeVerifier(password,salt).toByteString().hex())
            } else Json.decodeFromString<OndeProfile>(raw).takeIf { it.matches(aliasInput,password) }
        }
        if (profile == null) {
            if (++failures >= 5) {
                retryAt = Clock.System.now().toEpochMilliseconds() + 30000
                failures = 0
            }
            return "Pseudo ou mot de passe incorrect."
        }
        if (signup) Settings.shared.ondeLocalProfile = Json.encodeToString(OndeProfile.serializer(),profile)
        failures = 0
        offer = true
        alias = profile.alias
        return null
    }
}
