package com.metrolist.shared.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private enum class Page { Login, Signup, Plans, App }

@Composable
fun OndeGate(onLogout: () -> Unit, content: @Composable () -> Unit) {
    val access = OndeAccess
    SideEffect { access.enabled = true }
    val registered = !OndeServer.online && Settings.shared.ondeLocalProfile.isNotEmpty()
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(OndeServer.online) }
    LaunchedEffect(Unit) {
        try {
            access.resumeSaved()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            access.expire()
        } finally {
            restoring = false
        }
    }
    if (restoring) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LaunchedEffect(access.alias) {
        if (OndeServer.online && access.alias.isNotEmpty()) {
            while (true) {
                try { access.restore() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { access.expire() }
                delay(180000)
            }
        }
    }
    var signup by remember(registered) { mutableStateOf(!registered && !OndeServer.online) }
    val page = when {
        access.alias.isEmpty() -> if (signup) Page.Signup else Page.Login
        access.offer -> Page.Plans
        else -> Page.App
    }
    val reduced = rememberReducedMotion()
    AnimatedContent(page, modifier = Modifier.fillMaxSize(), transitionSpec = {
        if (reduced) EnterTransition.None togetherWith ExitTransition.None
        else (fadeIn(tween(320)) + slideInVertically(tween(390)) { it / 14 } + scaleIn(tween(370), initialScale = .96f))
            .togetherWith(fadeOut(tween(160)) + scaleOut(tween(210),targetScale = 1.025f))
    }, label = "Onde") { screen ->
        if (screen == Page.App) {
            if (access.alias.isNotEmpty()) content()
        } else MaterialTheme(colorScheme = orbitPalette) {
            Box(Modifier.fillMaxSize().background(orbitSky).skyMotion().safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 490.dp).verticalScroll(rememberScrollState()).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OrbitMark()
                    if (screen == Page.Plans) {
                        Plans {
                            onLogout()
                            scope.launch { access.disconnect() }
                        }
                    } else Credentials(screen == Page.Signup, registered) { signup = !signup }
                }
            }
        }
    }
}

@Composable
private fun Credentials(create: Boolean, registered: Boolean, change: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text(if (create) "Créer mon profil" else "Bon retour",fontSize = 33.sp,
        fontWeight = FontWeight.Bold,color = Color.White)
    Text(if (OndeServer.online) "Ton compte Onde" else "Profil local · Un seul profil par appareil. Pas de récupération en ligne.", color = Color.White)
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name,{ name = it.take(32) }, Modifier.fillMaxWidth(), singleLine = true,
            enabled = !busy, label = { Text("Pseudo") })
        OutlinedTextField(pass,{ pass = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
            enabled = !busy, label = { Text("Mot de passe") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (create) {
            Text("10 caractères minimum. Utilise un mot de passe unique.",color = Color.White)
            OutlinedTextField(confirmation,{ confirmation = it.take(128) }, Modifier.fillMaxWidth(),
                enabled = !busy, singleLine = true, label = { Text("Confirmer") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        }
        error?.let { Text(it,color = Color.White,fontWeight = FontWeight.Bold) }
        Button(onClick = {
            if (create && pass != confirmation) error = "Les mots de passe diffèrent."
            else {
                busy = true
                scope.launch {
                    try {
                        error = OndeAccess.authenticate(name, pass, create)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = if (OndeServer.online) "Vérifie tes identifiants et ta connexion." else "Stockage sécurisé indisponible. Réessaie." }
                    finally { busy = false }
                }
            }
        },enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (busy) "Vérification…" else if (create) "Créer mon profil" else "Se connecter")
        }
        if (!registered) TextButton(onClick = change,enabled = !busy) {
            Text(if (create) "Se connecter" else "S’inscrire")
        }
    }
}

@Composable
private fun Plans(logout: () -> Unit) {
    val access = OndeAccess
    var choice by remember { mutableStateOf(access.plan) }
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun payment(checkOnly: Boolean) {
        if (waiting) return
        waiting = true
        scope.launch {
            try {
                access.restore()
                if (checkOnly) status = "Formule vérifiée · " + access.plan.label
                else {
                    OndeServer.checkout(choice,access.premium)
                    status = "Après le paiement, reviens ici et vérifie ta formule."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Service indisponible. Réessaie plus tard." }
            finally { waiting = false }
        }
    }
    Text("Ta formule",fontSize = 34.sp,fontWeight = FontWeight.Bold,color = Color.White)
    Text("@"+access.alias+"  ·  "+access.plan.label,color = Color.White)
    Text(if (OndeServer.online) "Mode test PayPal · Aucun débit réel. Résiliation dans Mon compte." else "Démo locale · Aucun paiement. Catalogue hors connexion non connecté.",color = Color.White)
    Pass.entries.forEach { option ->
        val selected = option == choice
        val description = if (option == Pass.Annual) "Économise 9,89 € par an" else null
        val glow by animateColorAsState(if (selected) orbitPalette.primary.copy(.23f) else Color.Transparent)
        val shape = RoundedCornerShape(23.dp)
        Column(Modifier.fillMaxWidth().background(glow,shape).glass(shape).clickable { choice = option }
            .animateContentSize().padding(16.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text((if (selected) "✓  " else "") + option.label, color = Color.White,
                fontSize = 20.sp,fontWeight = FontWeight.Bold)
            Text(if (option == Pass.Free) "Coupure après $AD_INTERVAL titres • $FREE_SKIPS sauts par heure • écoute en ligne"
                else "Sans coupures Onde • sauts illimités • ordre libre",color = Color.White)
            if (description != null) Text(description, color = Color.White, fontWeight = FontWeight.Bold)
            if (selected && option != Pass.Free)
                Text("Hors connexion sur le catalogue autorisé. Les quatre thèmes restent gratuits.",
                    color = Color.White,fontSize = 14.sp)
        }
    }
    if (status.isNotEmpty()) Text(status,color = Color.White)
    Button(onClick = {
        when {
            !OndeServer.online -> access.select(choice)
            choice == Pass.Free || access.premium -> access.offer = false
            else -> payment(false)
        }
    },enabled = !waiting,modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(when {
            waiting -> "Vérification…"
            OndeServer.online && access.premium -> "Continuer avec Premium"
            choice == Pass.Free -> "Continuer avec Free"
            OndeServer.online -> "Tester le tarif sur PayPal"
            else -> "Simuler Premium sans payer"
        })
    }
    if (OndeServer.online) {
        TextButton(onClick = { payment(true) },enabled = !waiting) { Text("Vérifier mon abonnement") }
        if (access.premium) TextButton(onClick = { payment(false) },enabled = !waiting) { Text("Gérer ou résilier") }
    }
    if (choice != Pass.Free && !(OndeServer.online && access.premium))
        TextButton(onClick = { if (OndeServer.online) access.offer = false else access.select(Pass.Free) }) { Text("Continuer gratuitement") }
    TextButton(onClick = logout,enabled = !waiting) { Text("Se déconnecter") }
}
