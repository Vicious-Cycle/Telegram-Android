package org.telegram.messenger.zeus;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Manages client activation against the Telemio selfbot HTTP API.
 */
public class ZeusActivationManager {
    private static final String BASE_URL = "http://api3.telemio.ir";
    private static final String PREFS_NAME = "zeusconfig";
    private static final String KEY_TOKEN = "activation_token";
    private static final String KEY_ACTIVATED = "activation_valid";
    private static final String KEY_DEVICE_ID = "activation_device_id";
    private static final int TIMEOUT_MS = 10000;

    private static volatile boolean dialogShowing = false;

    public interface Callback {
        void onResult(boolean ok, String message);
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isActivatedLocally() {
        SharedPreferences prefs = getPrefs();
        return prefs.getBoolean(KEY_ACTIVATED, false) && !TextUtils.isEmpty(prefs.getString(KEY_TOKEN, ""));
    }

    public static String getToken() {
        return getPrefs().getString(KEY_TOKEN, "");
    }

    public static String getDeviceId() {
        SharedPreferences prefs = getPrefs();
        String id = prefs.getString(KEY_DEVICE_ID, "");
        if (!TextUtils.isEmpty(id)) {
            return id;
        }
        try {
            String androidId = Settings.Secure.getString(
                ApplicationLoader.applicationContext.getContentResolver(),
                Settings.Secure.ANDROID_ID
            );
            if (!TextUtils.isEmpty(androidId)) {
                id = androidId;
            }
        } catch (Throwable ignored) {
        }
        if (TextUtils.isEmpty(id)) {
            id = UUID.randomUUID().toString();
        }
        prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        return id;
    }

    private static void saveActivation(String token, boolean valid) {
        getPrefs().edit()
            .putString(KEY_TOKEN, token != null ? token : "")
            .putBoolean(KEY_ACTIVATED, valid)
            .apply();
    }

    public static void clearActivation() {
        saveActivation("", false);
    }

    public static void checkStatusAsync(Callback callback) {
        String token = getToken();
        if (TextUtils.isEmpty(token)) {
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.onResult(false, "کد فعال‌سازی ثبت نشده است"));
            }
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("token", token);
                body.put("device_id", getDeviceId());
                JSONObject resp = postJson("/api/status", body);
                boolean ok = resp.optBoolean("ok", false) && resp.optBoolean("active", false);
                if (!ok && resp.has("active") && !resp.optBoolean("active", true)) {
                    clearActivation();
                }
                String msg = resp.optString("error", resp.optString("message", ""));
                if (callback != null) {
                    AndroidUtilities.runOnUIThread(() -> callback.onResult(ok, msg));
                }
            } catch (Exception e) {
                // On network error, keep local state if already activated
                boolean local = isActivatedLocally();
                if (callback != null) {
                    AndroidUtilities.runOnUIThread(() -> callback.onResult(local, e.getMessage()));
                }
            }
        }, "ZeusStatusCheck").start();
    }

    public static void activateAsync(String code, Callback callback) {
        if (TextUtils.isEmpty(code)) {
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.onResult(false, "لطفاً کد فعال‌سازی را وارد کنید"));
            }
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("code", code.trim());
                body.put("device_id", getDeviceId());
                body.put("device_model", Build.MANUFACTURER + " " + Build.MODEL);
                body.put("app_version", BuildConfig.VERSION_NAME);
                JSONObject resp = postJson("/api/activate", body);
                boolean ok = resp.optBoolean("ok", false);
                String token = resp.optString("token", "");
                if (ok && !TextUtils.isEmpty(token)) {
                    saveActivation(token, true);
                    if (callback != null) {
                        AndroidUtilities.runOnUIThread(() -> callback.onResult(true, "فعال‌سازی با موفقیت انجام شد"));
                    }
                } else {
                    String err = resp.optString("error", "کد فعال‌سازی نامعتبر است");
                    if (callback != null) {
                        AndroidUtilities.runOnUIThread(() -> callback.onResult(false, err));
                    }
                }
            } catch (Exception e) {
                if (callback != null) {
                    AndroidUtilities.runOnUIThread(() -> callback.onResult(false, "خطا در ارتباط با سرور: " + e.getMessage()));
                }
            }
        }, "ZeusActivate").start();
    }

    private static JSONObject postJson(String path, JSONObject body) throws Exception {
        URL url = new URL(BASE_URL + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");

        byte[] out = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(out);
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }
        }
        conn.disconnect();
        if (sb.length() == 0) {
            throw new Exception("HTTP " + code);
        }
        return new JSONObject(sb.toString());
    }

    public static void ensureActivated(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (isActivatedLocally()) {
            checkStatusAsync((ok, msg) -> {
                if (!ok && !activity.isFinishing()) {
                    showActivationDialog(activity);
                }
            });
            return;
        }
        showActivationDialog(activity);
    }

    public static void showActivationDialog(Activity activity) {
        if (activity == null || activity.isFinishing() || dialogShowing) {
            return;
        }
        dialogShowing = true;

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(20);
        container.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(4));

        TextView descView = new TextView(activity);
        descView.setText("برای استفاده از برنامه، کد فعال‌سازی خود را وارد کنید:");
        descView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        descView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        descView.setGravity(Gravity.RIGHT);
        container.addView(descView);

        EditText input = new EditText(activity);
        input.setHint("کد فعال‌سازی");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = AndroidUtilities.dp(12);
        container.addView(input, lp);

        TextView errorView = new TextView(activity);
        errorView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        errorView.setTextColor(Color.parseColor("#E53935"));
        errorView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        errLp.topMargin = AndroidUtilities.dp(8);
        container.addView(errorView, errLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("فعال‌سازی Zeus");
        builder.setView(container);
        builder.setCancelable(false);
        builder.setPositiveButton("فعال‌سازی", null);

        AlertDialog dialog = builder.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(false);
        dialog.setOnDismissListener(d -> dialogShowing = false);
        dialog.show();

        View positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (positiveBtn != null) {
            positiveBtn.setOnClickListener(v -> {
                String code = input.getText() != null ? input.getText().toString().trim() : "";
                if (TextUtils.isEmpty(code)) {
                    errorView.setText("لطفاً کد فعال‌سازی را وارد کنید");
                    errorView.setVisibility(View.VISIBLE);
                    return;
                }
                positiveBtn.setEnabled(false);
                errorView.setVisibility(View.GONE);
                activateAsync(code, (ok, msg) -> {
                    if (ok) {
                        dialogShowing = false;
                        dialog.dismiss();
                    } else {
                        positiveBtn.setEnabled(true);
                        errorView.setText(msg != null ? msg : "کد نامعتبر است");
                        errorView.setVisibility(View.VISIBLE);
                    }
                });
            });
        }
    }
}
