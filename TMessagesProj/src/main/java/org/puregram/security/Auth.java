package org.puregram.security;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.util.TypedValue;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.FingerprintController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

public final class Auth {

    private static boolean running;
    private static long finishedAt;

    private Auth() {
    }

    static boolean isRunning() {
        return running || android.os.SystemClock.elapsedRealtime() - finishedAt < 1000;
    }

    private static boolean hasPasscode() {
        return SharedConfig.passcodeHash.length() > 0;
    }

    private static boolean has(Context context, int authenticators) {
        return BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public static void ask(Activity activity, String reason, Utilities.Callback<Boolean> done) {
        if (activity == null || activity.isFinishing() || running) {
            done.run(false);
            return;
        }
        running = true;
        final Utilities.Callback<Boolean> finish = granted -> {
            if (running) {
                running = false;
                ChatLock.onAuthFinished(granted);
                finishedAt = android.os.SystemClock.elapsedRealtime();
                done.run(granted);
            }
        };
        try {
            if (hasPasscode()) {
                final boolean fingerprint = SharedConfig.useFingerprintLock && activity instanceof FragmentActivity && has(activity, BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    && FingerprintController.isKeyReady() && !FingerprintController.checkDeviceFingerprintsChanged();
                if (fingerprint) {
                    prompt((FragmentActivity) activity, reason, false, granted -> {
                        if (granted) {
                            finish.run(true);
                        } else {
                            askCode(activity, reason, finish);
                        }
                    });
                } else {
                    askCode(activity, reason, finish);
                }
                return;
            }
            final KeyguardManager keyguard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            if (activity instanceof FragmentActivity && keyguard != null && keyguard.isDeviceSecure()) {
                prompt((FragmentActivity) activity, reason, true, finish);
                return;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        final AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle(PureStrings.get("security.auth.noPasscodeTitle"))
            .setMessage(PureStrings.get("security.auth.noPasscodeText"))
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .create();
        dialog.setOnDismissListener(d -> finish.run(true));
        dialog.show();
    }

    private static void prompt(FragmentActivity activity, String reason, boolean deviceCode, Utilities.Callback<Boolean> done) {
        final BiometricPrompt prompt = new BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int code, @NonNull CharSequence text) {
                done.run(false);
            }

            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                done.run(true);
            }
        });
        final BiometricPrompt.PromptInfo.Builder info = new BiometricPrompt.PromptInfo.Builder().setTitle(reason).setConfirmationRequired(false);
        if (deviceCode) {
            info.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            info.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setNegativeButtonText(PureStrings.get("security.auth.enterPasscode"));
        }
        prompt.authenticate(info.build());
    }

    private static void askCode(Activity activity, String reason, Utilities.Callback<Boolean> done) {
        final EditTextBoldCursor field = new EditTextBoldCursor(activity);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        field.setHintColor(Theme.getColor(Theme.key_groupcreate_hintText));
        field.setHintText(PureStrings.get("security.auth.enterPasscode"));
        field.setBackground(null);
        field.setLineColors(Theme.getColor(Theme.key_windowBackgroundWhiteInputField), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated), Theme.getColor(Theme.key_text_RedRegular));
        field.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        field.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));
        field.setInputType(SharedConfig.passcodeType == SharedConfig.PASSCODE_TYPE_PIN ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        final FrameLayout layout = new FrameLayout(activity);
        layout.addView(field, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 24, 0, 24, 10));

        final boolean[] granted = {false};
        final AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle(reason)
            .setView(layout)
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .create();
        final Runnable check = () -> {
            final long now = android.os.SystemClock.elapsedRealtime();
            if (now > SharedConfig.lastUptimeMillis) {
                SharedConfig.passcodeRetryInMs = Math.max(0, SharedConfig.passcodeRetryInMs - (now - SharedConfig.lastUptimeMillis));
            }
            SharedConfig.lastUptimeMillis = now;
            if (SharedConfig.passcodeRetryInMs > 0) {
                SharedConfig.saveConfig();
                field.setText("");
                field.setHintText(LocaleController.formatString(R.string.TooManyTries, LocaleController.formatPluralString("Seconds", (int) Math.max(1, Math.ceil(SharedConfig.passcodeRetryInMs / 1000.0)))).replace('\n', ' '));
                AndroidUtilities.shakeView(field);
                return;
            }
            if (SharedConfig.checkPasscode(field.getText().toString())) {
                SharedConfig.badPasscodeTries = 0;
                SharedConfig.passcodeRetryInMs = 0;
                SharedConfig.saveConfig();
                granted[0] = true;
                dialog.dismiss();
            } else {
                SharedConfig.increaseBadPasscodeTries();
                field.setText("");
                AndroidUtilities.shakeView(field);
            }
        };
        field.setOnEditorActionListener((v, action, event) -> {
            check.run();
            return true;
        });
        dialog.setOnDismissListener(d -> {
            AndroidUtilities.hideKeyboard(field);
            done.run(granted[0]);
        });
        dialog.setOnShowListener(d -> AndroidUtilities.runOnUIThread(() -> {
            field.requestFocus();
            AndroidUtilities.showKeyboard(field);
        }, 100));
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> check.run());
    }
}
