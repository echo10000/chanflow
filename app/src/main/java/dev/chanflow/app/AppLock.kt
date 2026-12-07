package dev.chanflow.app

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

internal fun deviceLockAvailable(activity: FragmentActivity): Boolean {
    val authenticators = if (Build.VERSION.SDK_INT >= 30)
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    else BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    return BiometricManager.from(activity).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
}

internal fun unlockChanFlow(activity: FragmentActivity, onSuccess: () -> Unit, onUnavailable: () -> Unit) {
    if (!deviceLockAvailable(activity)) { onUnavailable(); return }
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS || errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL || errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT)
                onUnavailable()
        }
    })
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock ChanFlow")
        .setSubtitle("Your saved files stay on this device either way.")
    if (Build.VERSION.SDK_INT >= 30) {
        info.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    } else {
        @Suppress("DEPRECATION")
        info.setDeviceCredentialAllowed(true)
    }
    prompt.authenticate(info.build())
}

@Composable
internal fun LockScreen(onUnlock: () -> Unit, onUnavailable: () -> Unit) {
    val activity = androidx.activity.compose.LocalActivity.current as? FragmentActivity
    Column(Modifier.fillMaxSize().safeControls().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("ChanFlow is locked", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text("Confirm it's you with biometrics or your device PIN. Saved files are not deleted if you can't unlock.", color = Gray, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
        Button(onClick = { if (activity != null) unlockChanFlow(activity, onUnlock, onUnavailable) else onUnavailable() }) { Text("Unlock") }
    }
}
