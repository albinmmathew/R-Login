package com.rlogin.rlogin;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Prompts for the device's built-in lockscreen authentication
 * (Biometrics with PIN / Pattern / Password fallback).
 * If no screen lock is configured on the device, allows access gracefully.
 */
public class DeviceAuth {

    public interface AuthCallback {
        void onResult(boolean authenticated, String status, String error);
    }

    public static void authenticate(
            @NonNull FragmentActivity activity,
            String reason,
            @NonNull AuthCallback callback
    ) {
        activity.runOnUiThread(() -> {
            int authenticators = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? (BiometricManager.Authenticators.BIOMETRIC_STRONG
                            | BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    : (BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL);

            BiometricManager biometricManager = BiometricManager.from(activity);
            int canAuth = biometricManager.canAuthenticate(authenticators);

            KeyguardManager km = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            boolean isDeviceSecure = km != null && km.isDeviceSecure();

            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS && !isDeviceSecure) {
                callback.onResult(true, "no_device_lock", null);
                return;
            }

            AtomicBoolean settled = new AtomicBoolean(false);
            Executor executor = ContextCompat.getMainExecutor(activity);

            BiometricPrompt.AuthenticationCallback promptCallback =
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                @NonNull BiometricPrompt.AuthenticationResult result) {
                            super.onAuthenticationSucceeded(result);
                            if (settled.compareAndSet(false, true)) {
                                callback.onResult(true, "authenticated", null);
                            }
                        }

                        @Override
                        public void onAuthenticationError(
                                int errorCode, @NonNull CharSequence errString) {
                            super.onAuthenticationError(errorCode, errString);
                            if (settled.compareAndSet(false, true)) {
                                if (errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL
                                        || errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS) {
                                    KeyguardManager keyguard = (KeyguardManager)
                                            activity.getSystemService(Context.KEYGUARD_SERVICE);
                                    if (keyguard == null || !keyguard.isDeviceSecure()) {
                                        callback.onResult(true, "no_device_lock", null);
                                        return;
                                    }
                                }
                                callback.onResult(false, "cancelled_or_error", errString.toString());
                            }
                        }
                    };

            try {
                BiometricPrompt prompt = new BiometricPrompt(activity, executor, promptCallback);
                String title = (reason != null && !reason.trim().isEmpty())
                        ? reason.trim()
                        : "Verify your identity";

                BiometricPrompt.PromptInfo.Builder builder = new BiometricPrompt.PromptInfo.Builder()
                        .setTitle(title)
                        .setSubtitle("Use your device lockscreen to continue");

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(authenticators);
                } else {
                    // On API 24-29, setDeviceCredentialAllowed(true) avoids IllegalArgumentException
                    // when biometrics are not enrolled but a PIN/Pattern/Password is set.
                    builder.setDeviceCredentialAllowed(true);
                }

                prompt.authenticate(builder.build());
            } catch (Exception e) {
                if (settled.compareAndSet(false, true)) {
                    callback.onResult(false, "error",
                            e.getMessage() != null ? e.getMessage() : "Authentication failed");
                }
            }
        });
    }
}
