package com.vfast.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The portal token is the key to the account. Neko seals it for the current user (DPAPI); on Android
 * the same job is done by a hardware-backed AES-GCM key in the Android keystore. There is no plain
 * fallback, so a token that cannot be sealed is never written to the data file.
 */
object NekoSeal {
    private const val ALIAS = "vfast.neko.token"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(STORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun seal(plain: String): String? {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "v1:" + Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(body, Base64.NO_WRAP)
        } catch (_: Throwable) {
            null
        }
    }

    fun unseal(sealed: String): String? {
        if (sealed.isEmpty()) return null
        return try {
            val parts = sealed.split(':')
            if (parts.size != 3 || parts[0] != "v1") return null
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val body = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }
}

/** What the window learns of the account. The token stays inside AppState. */
data class AccountView(
    val user: String = "",
    val name: String = "",
    val syncedMs: Long = 0L,
    val ended: Boolean = true,
    val message: String = "",
    val seed: String = "",
    val image: String = "",
    val link: String = "",
    val cat: String = "",
    val unusable: List<Ended> = emptyList(),
)

/** What a sign-in or sync changed. */
data class Synced(
    val otp: Boolean = false,
    val message: String = "",
    val added: Int = 0,
    val gone: Int = 0,
    val plans: Int = 0,
)

class NekoException(message: String) : Exception(message)

/** The result of measuring the selected server without and with mux. */
data class Tuning(val plain: Long = 0, val mux: Long = 0, val useIt: Boolean = false, val possible: Boolean = false)
