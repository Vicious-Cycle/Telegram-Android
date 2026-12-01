package org.telegram.messenger.zeus.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Central registry and safe event dispatcher for internal Zeus plugins.
 */
public class ZeusPluginManager {

    private static volatile ZeusPluginManager instance;

    private final List<ZeusPlugin> plugins = new ArrayList<>();
    private final SharedPreferences prefs;

    private ZeusPluginManager() {
        prefs = ApplicationLoader.applicationContext.getSharedPreferences("zeus_plugins", Context.MODE_PRIVATE);
        registerBuiltInPlugins();
        syncRemoteConfig();
    }

    public static ZeusPluginManager getInstance() {
        if (instance == null) {
            synchronized (ZeusPluginManager.class) {
                if (instance == null) {
                    instance = new ZeusPluginManager();
                }
            }
        }
        return instance;
    }

    private void registerBuiltInPlugins() {
        register(new QuickCommandsPlugin());
        register(new SetUserPlugin());
        register(new PurgePlugin());
        register(new NukePlugin());
        register(new AutoReplyPlugin());
        register(new TextStylerPlugin());
        register(new SpamPlugin());
        register(new ChatInfoPlugin());
    }

    public synchronized void register(ZeusPlugin plugin) {
        if (plugin == null) return;
        for (ZeusPlugin existing : plugins) {
            if (existing.getId().equals(plugin.getId())) {
                return;
            }
        }
        plugins.add(plugin);
    }

    public synchronized List<ZeusPlugin> getPlugins() {
        return Collections.unmodifiableList(new ArrayList<>(plugins));
    }

    public boolean isEnabled(ZeusPlugin plugin) {
        if (plugin == null) return false;
        if (prefs.getBoolean("remote_disabled_" + plugin.getId(), false)) {
            return false;
        }
        return prefs.getBoolean("enabled_" + plugin.getId(), plugin.isEnabledByDefault());
    }

    public void syncRemoteConfig() {
        new Thread(() -> {
            try {
                java.net.URL url = new java.net.URL("https://api3.telemio.ir/api/plugins/config");
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                if (conn.getResponseCode() == 200) {
                    java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();
                    org.json.JSONObject root = new org.json.JSONObject(sb.toString());
                    org.json.JSONObject pluginsObj = root.optJSONObject("plugins");
                    if (pluginsObj != null) {
                        SharedPreferences.Editor editor = prefs.edit();
                        java.util.Iterator<String> keys = pluginsObj.keys();
                        while (keys.hasNext()) {
                            String pid = keys.next();
                            org.json.JSONObject item = pluginsObj.optJSONObject(pid);
                            if (item != null) {
                                boolean enabled = item.optBoolean("enabled", true);
                                String mode = item.optString("mode", "local");
                                boolean remoteDisabled = !enabled || !"local".equals(mode);
                                editor.putBoolean("remote_disabled_" + pid, remoteDisabled);
                            }
                        }
                        editor.apply();
                    }
                }
                conn.disconnect();
            } catch (Throwable t) {
                FileLog.e("ZeusPluginManager syncRemoteConfig error", t);
            }
        }).start();
    }

    public void setEnabled(int currentAccount, ZeusPlugin plugin, boolean enabled) {
        if (plugin == null) return;
        prefs.edit().putBoolean("enabled_" + plugin.getId(), enabled).apply();
        try {
            if (enabled) {
                plugin.onEnable(currentAccount);
            } else {
                plugin.onDisable(currentAccount);
            }
        } catch (Throwable t) {
            FileLog.e("ZeusPluginManager toggle error: " + plugin.getId(), t);
        }
    }

    // --- Event Dispatchers ---

    public void dispatchNewMessage(int currentAccount, MessageObject message) {
        if (message == null) return;
        for (ZeusPlugin plugin : getPlugins()) {
            if (!isEnabled(plugin)) continue;
            try {
                plugin.onNewMessage(currentAccount, message);
            } catch (Throwable t) {
                FileLog.e("ZeusPlugin onNewMessage error: " + plugin.getId(), t);
            }
        }
    }

    public String dispatchOutgoingText(int currentAccount, long dialogId, String text) {
        return dispatchOutgoingText(currentAccount, dialogId, text, null);
    }

    public String dispatchOutgoingText(int currentAccount, long dialogId, String text, MessageObject replyToMsg) {
        if (text == null) return null;
        String current = text;
        for (ZeusPlugin plugin : getPlugins()) {
            if (!isEnabled(plugin)) continue;
            try {
                current = plugin.onOutgoingText(currentAccount, dialogId, current, replyToMsg);
                if (current == null) {
                    return null;
                }
            } catch (Throwable t) {
                FileLog.e("ZeusPlugin onOutgoingText error: " + plugin.getId(), t);
            }
        }
        return current;
    }

    public void dispatchMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
        if (text == null || msgId <= 0) return;
        String current = text;
        for (ZeusPlugin plugin : getPlugins()) {
            if (!isEnabled(plugin)) continue;
            try {
                String res = plugin.onMessageSent(currentAccount, dialogId, msgId, current, replyToMsg);
                if (res != null && !res.equals(current)) {
                    current = res;
                }
            } catch (Throwable t) {
                FileLog.e("ZeusPlugin onMessageSent error: " + plugin.getId(), t);
            }
        }
        if (!current.equals(text)) {
            editMessageText(currentAccount, dialogId, msgId, current);
            scheduleDeleteMessage(currentAccount, dialogId, msgId, 3500L);
        }
    }

    public static void editMessageText(int currentAccount, long dialogId, int msgId, String newText) {
        if (newText == null || msgId <= 0) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                TLRPC.TL_messages_editMessage req = new TLRPC.TL_messages_editMessage();
                req.peer = MessagesController.getInstance(currentAccount).getInputPeer(dialogId);
                req.id = msgId;
                req.message = newText;
                req.flags |= 2048;
                req.no_webpage = true;
                if (newText.startsWith("➻ ")) {
                    req.entities = new ArrayList<>();
                    TLRPC.TL_messageEntityBold boldEntity = new TLRPC.TL_messageEntityBold();
                    boldEntity.offset = 0;
                    boldEntity.length = newText.length();
                    req.entities.add(boldEntity);
                    req.flags |= 8;
                }
                ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
                    if (error == null && response instanceof TLRPC.Updates) {
                        MessagesController.getInstance(currentAccount).processUpdates((TLRPC.Updates) response, false);
                    }
                });
            } catch (Throwable t) {
                FileLog.e("ZeusPluginManager editMessageText error", t);
            }
        });
    }

    public static void scheduleDeleteMessage(int currentAccount, long dialogId, int msgId, long delayMs) {
        if (msgId <= 0) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                ArrayList<Integer> ids = new ArrayList<>(1);
                ids.add(msgId);
                MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
            } catch (Throwable t) {
                FileLog.e("ZeusPluginManager scheduleDeleteMessage error", t);
            }
        }, delayMs);
    }

    public void dispatchChatOpened(int currentAccount, long dialogId) {
        for (ZeusPlugin plugin : getPlugins()) {
            if (!isEnabled(plugin)) continue;
            try {
                plugin.onChatOpened(currentAccount, dialogId);
            } catch (Throwable t) {
                FileLog.e("ZeusPlugin onChatOpened error: " + plugin.getId(), t);
            }
        }
    }

    // --- Helper APIs for Plugins ---

    public static void sendText(int currentAccount, long dialogId, String text) {
        sendReply(currentAccount, dialogId, null, text);
    }

    public static void sendReply(int currentAccount, long dialogId, MessageObject replyTo, String text) {
        if (text == null || text.isEmpty()) return;
        AndroidUtilities.runOnUIThread(() -> {
            SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(
                    text, dialogId, replyTo, null, null, true, null, null, null, true, 0, 0, null, false
            );
            SendMessagesHelper.getInstance(currentAccount).sendMessage(params);
        });
    }

    public static void showToast(String message) {
        if (message == null) return;
        AndroidUtilities.runOnUIThread(() ->
                Toast.makeText(ApplicationLoader.applicationContext, message, Toast.LENGTH_SHORT).show()
        );
    }

    public String getPrefString(String pluginId, String key, String defValue) {
        return prefs.getString("pref_" + pluginId + "_" + key, defValue);
    }

    public void putPrefString(String pluginId, String key, String value) {
        prefs.edit().putString("pref_" + pluginId + "_" + key, value).apply();
    }

    public boolean getPrefBoolean(String pluginId, String key, boolean defValue) {
        return prefs.getBoolean("pref_" + pluginId + "_" + key, defValue);
    }

    public void putPrefBoolean(String pluginId, String key, boolean value) {
        prefs.edit().putBoolean("pref_" + pluginId + "_" + key, value).apply();
    }
}
