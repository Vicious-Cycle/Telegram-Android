package org.telegram.messenger.zeus.plugins;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Built-in starter plugin: replaces quick dot-commands (.ping, .id, .time) before sending.
 */
public class QuickCommandsPlugin implements ZeusPlugin {

    @Override
    public String getId() {
        return "quick_commands";
    }

    @Override
    public String getName() {
        return "Quick Commands";
    }

    @Override
    public String getDescription() {
        return "Replaces .ping, .id, and .time in outgoing messages.";
    }

    @Override
    public String getVersion() {
        return "1.0";
    }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        String trimmed = text.trim();
        if (".ping".equalsIgnoreCase(trimmed)) {
            return "➻ Pong!";
        }
        if (".id".equalsIgnoreCase(trimmed)) {
            return "➻ Chat ID: " + dialogId;
        }
        if (".time".equalsIgnoreCase(trimmed)) {
            return "➻ " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        }
        return text;
    }
}
