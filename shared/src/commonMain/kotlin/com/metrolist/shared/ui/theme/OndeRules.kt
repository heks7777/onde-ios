package com.metrolist.shared.ui.theme

import androidx.compose.runtime.*
import androidx.compose.material3.*
import com.metrolist.shared.settings.Settings
import kotlin.time.Clock
import kotlinx.coroutines.delay

internal const val FREE_SKIPS = 6
internal const val AD_INTERVAL = 4
internal const val AD_DURATION = 10

internal fun remainingWindow(raw: String, now: Long) =
    raw.split(',').mapNotNull { it.toLongOrNull() }.filter { it > now - 3600000L && it <= now }

object OndeRules {
    var message by mutableStateOf("")
    var seconds by mutableStateOf(0)
    private var lastId: String? = null

    fun order() = allow("Le choix de l’ordre de lecture est réservé à Premium.")
    fun download(manual: Boolean, ids: List<String>): Boolean {
        if (OndeAccess.alias.isEmpty()) return false
        if (OndeAccess.premium && !ids.all { it in OndeServer.approved }) {
            if (manual) message = "Téléchargement indisponible pour ce titre ou cette sélection."
            return false
        }
        if (!manual) return OndeAccess.premium
        return allow("Le hors connexion est réservé à Premium pour les titres autorisés.")
    }
    private fun allow(reason: String): Boolean {
        if (!OndeAccess.enabled || OndeAccess.alias.isEmpty()) return false
        if (OndeAccess.premium) return true
        message = reason
        return false
    }
    fun skip(): Boolean {
        if (!OndeAccess.enabled || OndeAccess.alias.isEmpty() || seconds > 0) return false
        if (OndeAccess.premium) return true
        val now = Clock.System.now().toEpochMilliseconds()
        val window = remainingWindow(Settings.shared.ondeSkipTimes, now)
        if (window.size >= FREE_SKIPS) {
            val minutes = ((window.min() + 3600000L - now + 59999L) / 60000L).coerceAtLeast(1)
            message = "Tes $FREE_SKIPS sauts sont utilisés. Prochain saut dans $minutes min."
            return false
        }
        Settings.shared.ondeSkipTimes = (window + now).joinToString(",")
        return true
    }

    fun started(id: String) {
        if (lastId == id || seconds > 0 || !OndeAccess.enabled || OndeAccess.alias.isEmpty()) return
        lastId = id
        if (OndeAccess.premium) return
        val settings = Settings.shared
        if (settings.ondeTracksSinceBreak >= AD_INTERVAL) {
            seconds = AD_DURATION
            settings.ondeTracksSinceBreak = 1
        } else settings.ondeTracksSinceBreak++
    }
}

@Composable
fun OndeBreaks(id: String?, playing: Boolean, pause: () -> Unit, resume: () -> Unit) {
    val rules = OndeRules
    val currentResume by rememberUpdatedState(resume)
    val currentPause by rememberUpdatedState(pause)
    LaunchedEffect(id,playing,rules.seconds > 0) {
        if (playing && id != null) {
            rules.started(id)
            if (rules.seconds > 0) currentPause()
        }
    }
    if (rules.seconds > 0) {
        LaunchedEffect(Unit) {
            while (rules.seconds > 0) {
                delay(1000)
                rules.seconds--
            }
            if (OndeAccess.alias.isNotEmpty()) currentResume()
        }
        AlertDialog(onDismissRequest = {}, title = { Text("Publicité · Onde Premium") },
            text = { Text("Garde le rythme sans coupures, choisis l’ordre de tes titres et écoute hors connexion les morceaux autorisés.") },
            confirmButton = { Text("Reprise dans ${rules.seconds} s") })
    } else if (rules.message.isNotEmpty()) {
        AlertDialog(onDismissRequest = { rules.message = "" },title = { Text("Onde Free") },
            text = { Text(rules.message) },
            confirmButton = { TextButton(onClick = { rules.message = ""; OndeAccess.offer = true }) { Text("Voir Premium") } },
            dismissButton = { TextButton(onClick = { rules.message = "" }) { Text("Fermer") } })
    }
}
