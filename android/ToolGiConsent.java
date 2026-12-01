package com.allinone.pdf.image.tools.calculator;

import android.app.Activity;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.FormError;
import com.google.android.ump.UserMessagingPlatform;

/** Request live ads only when the packaged UMP SDK permits the request. */
public final class ToolGiConsent {
    public interface Result { void done(boolean allowed, String status); }
    private static void finish(ConsentInformation info, FormError error, Result result) {
        boolean allowed = info.canRequestAds();
        String status = allowed ? "Privacy status permits ads" : "Privacy choice required";
        if (error != null) status += " (UMP " + error.getErrorCode() + "): " + error.getMessage();
        result.done(allowed, status);
    }
    static boolean canRequest(Activity a) {
        try { return UserMessagingPlatform.getConsentInformation(a).canRequestAds(); }
        catch(RuntimeException | LinkageError e) { return false; }
    }
    public static void update(Activity activity, boolean test, Result result) {
        if (test) { result.done(true, "Demo ads only"); return; }
        try {
            ConsentInformation info = UserMessagingPlatform.getConsentInformation(activity);
            info.requestConsentInfoUpdate(activity, new ConsentRequestParameters.Builder().build(),
                () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity, error -> finish(info, error, result)),
                error -> finish(info, error, result));
        } catch (RuntimeException | LinkageError e) { result.done(false, "Privacy setup: " + e); }
    }
    public static void options(Activity activity, boolean test, Result result) {
        if (test) { result.done(true, "Demo ads only"); return; }
        try {
            ConsentInformation info = UserMessagingPlatform.getConsentInformation(activity);
            UserMessagingPlatform.showPrivacyOptionsForm(activity, error -> finish(info, error, result));
        } catch (RuntimeException | LinkageError e) { result.done(false, "Privacy options: " + e); }
    }
}
