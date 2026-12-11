package com.mochyy.mochymusic.video.vault

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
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

/** The vault's own PIN, for phones with no screen lock. Only a salted PBKDF2 hash is stored. */
internal object VaultPin {
    private const val Iterations = 120_000
    private const val MinLength = 4

    fun exists(context: Context): Boolean = VideoVault.prefs(context).contains("pin_hash")

    fun isValid(pin: String): Boolean = pin.length >= MinLength && pin.all(Char::isDigit)

    fun set(context: Context, pin: String) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        VideoVault.prefs(context).edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .apply()
    }

    fun check(context: Context, pin: String): Boolean {
        val prefs = VideoVault.prefs(context)
        val salt = prefs.getString("pin_salt", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val stored = prefs.getString("pin_hash", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        return MessageDigest.isEqual(stored, hash(pin, salt))
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, Iterations, 256)).encoded
}

/** Fingerprint, face or the phone's screen lock, through the system prompt. */
internal object VaultAuth {
    /** The strongest combination this phone can answer, or null when it has no lock at all. */
    fun authenticators(context: Context): Int? {
        val manager = BiometricManager.from(context)
        return listOf(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, DEVICE_CREDENTIAL, BIOMETRIC_STRONG)
            .firstOrNull { manager.canAuthenticate(it) == BiometricManager.BIOMETRIC_SUCCESS }
    }

    /** Shows the prompt; false when this phone offers no way to ask. */
    fun prompt(
        activity: FragmentActivity,
        authenticators: Int,
        title: String,
        subtitle: String,
        cancel: String,
        onResult: (Boolean) -> Unit,
    ) {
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
            .setAllowedAuthenticators(authenticators)
            .apply { if (authenticators and DEVICE_CREDENTIAL == 0) setNegativeButtonText(cancel) }
            .build()
        prompt.authenticate(info)
    }
}
