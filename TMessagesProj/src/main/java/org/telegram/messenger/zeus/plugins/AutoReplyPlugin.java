package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

public class AutoReplyPlugin implements ZeusPlugin {
    private static volatile String replyMessage = "در حال حاضر آنلاین نیستم، بعداً پاسخ می‌دهم.";

    @Override public String getId() { return "auto_reply"; }
    @Override public String getName() { return "پاسخ خودکار (Auto Reply)"; }
    @Override public String getDescription() { return "پاسخ خودکار در پی‌وی (.autoreply <متن>)"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.toLowerCase().startsWith(".autoreply ")) {
            replyMessage = t.substring(11).trim();
            ZeusPluginManager.showToast("متن پاسخ خودکار ذخیره شد");
            return null;
        }
        return text;
    }

    @Override
    public void onNewMessage(int currentAccount, MessageObject message) {
        if (message == null || message.isOut()) return;
        long dialogId = message.getDialogId();
        if (dialogId > 0) {
            ZeusPluginManager.sendText(currentAccount, dialogId, replyMessage);
        }
    }
}
