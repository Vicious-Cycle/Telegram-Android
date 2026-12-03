package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

import java.util.concurrent.ConcurrentHashMap;

public class AutoReplyPlugin implements ZeusPlugin {
    private static final String DEFAULT_REPLY = "در حال حاضر آنلاین نیستم، بعداً پاسخ می‌دهم.";
    private static final String PREF_KEY = "reply_msg";
    private static final long COOLDOWN_MS = 60_000L;
    private static final ConcurrentHashMap<Long, Long> lastReplyTime = new ConcurrentHashMap<>();

    @Override public String getId() { return "auto_reply"; }
    @Override public String getName() { return "پاسخ خودکار (Auto Reply)"; }
    @Override public String getDescription() { return "پاسخ خودکار در پی‌وی (.autoreply <متن>)"; }
    @Override public String getVersion() { return "1.1"; }

    private String getReplyText() {
        String saved = ZeusPluginManager.getInstance().getPrefString(getId(), PREF_KEY, "");
        return (saved == null || saved.isEmpty()) ? DEFAULT_REPLY : saved;
    }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.toLowerCase().startsWith(".autoreply ")) {
            String msg = t.substring(11).trim();
            if (!msg.isEmpty()) {
                ZeusPluginManager.getInstance().putPrefString(getId(), PREF_KEY, msg);
                return "➻ متن پاسخ خودکار ذخیره شد.";
            }
        }
        return text;
    }

    @Override
    public void onNewMessage(int currentAccount, MessageObject message) {
        if (message == null || message.isOut() || message.messageOwner == null) return;
        if (message.type == MessageObject.TYPE_ACTION_PHOTO || message.messageOwner instanceof TLRPC.TL_messageService) return;
        long dialogId = message.getDialogId();
        if (dialogId <= 0) return;
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
        if (user != null && (user.bot || user.self)) return;
        long now = System.currentTimeMillis();
        Long prev = lastReplyTime.get(dialogId);
        if (prev != null && (now - prev) < COOLDOWN_MS) return;
        lastReplyTime.put(dialogId, now);
        ZeusPluginManager.sendText(currentAccount, dialogId, getReplyText());
    }
}
