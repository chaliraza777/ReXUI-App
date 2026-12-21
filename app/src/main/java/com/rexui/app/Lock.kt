package com.rexui.app

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Optional app lock: fingerprint or the phone's screen lock. Asks again after 1 minute in the background. */
object Lock {
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    private var unlocked = false
    private var leftAt = 0L
    private var started = 0
    private var busy = false

    fun can(c: Context) = BiometricManager.from(c).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun onStart() { started++ }
    fun onStop() {
        started--
        if (started <= 0) { started = 0; leftAt = System.currentTimeMillis() }
    }
    fun markUnlocked() { unlocked = true; leftAt = 0 }

    fun check(a: FragmentActivity, ok: () -> Unit) {
        val view = a.window.decorView
        if (!Store.lockOn(a)) { view.alpha = 1f; ok(); return }
        if (!can(a)) {
            // lock is on but the phone has no screen lock any more: do not silently unlock
            view.alpha = 0f
            if (busy) return
            busy = true
            androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(R.string.app_lock)
                .setMessage("App lock is on, but this phone has no screen lock set. Set a phone screen lock, or turn app lock off.")
                .setCancelable(false)
                .setPositiveButton("Turn off app lock") { _, _ -> busy = false; Store.setLock(a, false); view.alpha = 1f; ok() }
                .setNegativeButton(R.string.cancel) { _, _ -> busy = false; a.finishAffinity() }
                .show()
            return
        }
        if (unlocked && (leftAt == 0L || System.currentTimeMillis() - leftAt < 60_000)) {
            leftAt = 0; view.alpha = 1f; ok(); return
        }
        unlocked = false
        view.alpha = 0f
        if (busy) return
        busy = true
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                busy = false; unlocked = true; leftAt = 0; view.alpha = 1f; ok()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                busy = false; a.finishAffinity()
            }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(a.getString(R.string.unlock)).setAllowedAuthenticators(AUTH).build())
    }
}
