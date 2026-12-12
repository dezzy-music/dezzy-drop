package com.mochyy.mochymusic.video.vault

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.mochyy.mochymusic.utils.SecretVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Whether the vault is unlocked. Lives in memory only: a new process always starts locked. */
internal object VaultSession {
    private val _unlocked = MutableStateFlow(false)
    val unlocked = _unlocked.asStateFlow()
    private var watching = false

    fun isUnlocked(): Boolean = _unlocked.value

    fun unlock() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }

    /** Locks again whenever the app goes to the background. Safe to call many times. */
    @Synchronized
    fun watchApp() {
        if (watching) return
        watching = true
        Handler(Looper.getMainLooper()).post {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) lock() },
            )
        }
    }
}

/** Stores only a salted PBKDF2 verifier, sealed with the existing Android Keystore. */
internal object VaultPin {
    private const val Iterations = 600_000
    private const val Domain = "video_vault_password"
    private const val Verifier = "password_verifier"
    private const val Biometrics = "strong_biometrics"

    fun exists(context: Context): Boolean = VideoVault.prefs(context).run {
        contains(Verifier) || contains("pin_hash")
    }

    fun isValid(password: String): Boolean = password.length in 4..128 && password.isNotBlank()

    fun biometricsEnabled(context: Context): Boolean = VideoVault.prefs(context).getBoolean(Biometrics, false)

    fun set(context: Context, password: String, biometrics: Boolean): Boolean {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val verifier = SecretVault.seal(encode(salt) + ":" + encode(hash(password, salt, Iterations)), Domain)
        if (!SecretVault.isSealed(verifier)) return false
        return VideoVault.prefs(context).edit().putString(Verifier, verifier)
            .putBoolean(Biometrics, biometrics).remove("pin_salt").remove("pin_hash").commit()
    }

    fun check(context: Context, password: String): Boolean {
        val prefs = VideoVault.prefs(context)
        prefs.getString(Verifier, null)?.let { verifier ->
            val fields = SecretVault.open(verifier, Domain)?.split(':') ?: return false
            if (fields.size != 2) return false
            return MessageDigest.isEqual(decode(fields[1]), hash(password, decode(fields[0]), Iterations))
        }
        // Keep an existing vault PIN. Upgrade its storage after the first successful unlock.
        val salt = prefs.getString("pin_salt", null)?.let(::decode) ?: return false
        val stored = prefs.getString("pin_hash", null)?.let(::decode) ?: return false
        if (!MessageDigest.isEqual(stored, hash(password, salt, 120_000))) return false
        return set(context, password, biometrics = false)
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)

    private fun hash(password: String, salt: ByteArray, iterations: Int): ByteArray {
        return if (android.os.Build.VERSION.SDK_INT >= 26) {
            val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        } else {
            // PBKDF2WithHmacSHA256 was added in API 26. One block is enough for a 256-bit verifier.
            val bytes = password.toByteArray(Charsets.UTF_8)
            try {
                val mac = javax.crypto.Mac.getInstance("HmacSHA256")
                mac.init(javax.crypto.spec.SecretKeySpec(bytes, "HmacSHA256"))
                var block = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
                val result = block.copyOf()
                repeat(iterations - 1) {
                    block = mac.doFinal(block)
                    for (index in result.indices) result[index] = (result[index].toInt() xor block[index].toInt()).toByte()
                }
                result
            } finally {
                bytes.fill(0)
            }
        }
    }
}

/** The system accepts only strong fingerprint or face authentication here. */
internal object VaultAuth {
    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cancel: String,
        onResult: (Boolean) -> Unit,
    ): BiometricPrompt {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setNegativeButtonText(cancel)
            .build()
        prompt.authenticate(info)
        return prompt
    }
}
