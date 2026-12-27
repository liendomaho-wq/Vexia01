package com.nova.asistente.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Autenticación biométrica real del sistema Android (sin librerías externas pesadas).
 * Compatible con huella, rostro o PIN/patrón del dispositivo cuando está configurado.
 */
object BiometricHelper {
    fun canAuthenticate(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val km = ctx.getSystemService(KeyguardManager::class.java)
        if (km?.isDeviceSecure == true) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = ctx.getSystemService(BiometricManager::class.java)
            bm?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            km?.isKeyguardSecure == true
        }
    }

    fun authenticate(
        activity: Activity,
        title: String = "Confirmación de seguridad",
        subtitle: String = "Verifica tu identidad para continuar con Vexia",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onSuccess()
            return
        }
        if (!canAuthenticate(activity)) {
            onError("Configura huella, rostro o PIN en Ajustes de Android primero.")
            return
        }
        val cancelSignal = CancellationSignal()
        val builder = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onError(errString?.toString().orEmpty().ifBlank { "Autenticación cancelada" })
            }

            override fun onAuthenticationFailed() {
                // El usuario puede reintentar en el diálogo nativo
            }
        }
        runCatching {
            builder.build().authenticate(cancelSignal, ContextCompat.getMainExecutor(activity), callback)
        }.onFailure {
            onError("No se pudo abrir el verificador biométrico.")
        }
    }
}
