package org.telegram.messenger.zeus.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SendMessagesHelper;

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
        return prefs.getBoolean("enabled_" + plugin.getId(), plugin.isEnabledByDefault());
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
