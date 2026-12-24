@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.metrolist.shared.ui.theme

import kotlinx.cinterop.*
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256

internal actual fun ondeVerifier(password: String, salt: String): ByteArray {
    val bytes = salt.encodeToByteArray()
    val result = ByteArray(32)
    bytes.usePinned { input ->
        result.usePinned { output ->
            check(CCKeyDerivationPBKDF(kCCPBKDF2.convert(), password,
                password.encodeToByteArray().size.convert(), input.addressOf(0).reinterpret(),
                bytes.size.convert(), kCCPRFHmacAlgSHA256.convert(), 600000u,
                output.addressOf(0).reinterpret(), result.size.convert()) == 0)
        }
    }
    return result
}
