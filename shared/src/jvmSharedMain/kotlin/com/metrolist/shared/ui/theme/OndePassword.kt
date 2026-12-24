package com.metrolist.shared.ui.theme

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal actual fun ondeVerifier(password: String, salt: String): ByteArray {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(password.toCharArray(), salt.encodeToByteArray(), 600000, 256)
    return try { factory.generateSecret(spec).encoded } finally { spec.clearPassword() }
}
