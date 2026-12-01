package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class SetUserPlugin implements ZeusPlugin {
    private static final ConcurrentHashMap<Long, Set<Long>> TARGETS = new ConcurrentHashMap<>();
    private static volatile String replyText = "سلام!";

    @Override public String getId() { return "set_user"; }
    @Override public String getName() { return "ست یوزر (Set User)"; }
    @Override public String getDescription() { return "پاسخ خودکار به کاربر هدف در چت (.setuser / .resetuser)"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        String low = t.toLowerCase();
        if (low.startsWith(".setuser ") || low.startsWith("ست یوزر ")) {
            String arg = t.substring(t.indexOf(' ') + 1).trim();
            if (!arg.isEmpty()) {
                replyText = arg;
                ZeusPluginManager.showToast("متن ست یوزر تنظیم شد");
            }
            return null;
        }
        if (low.equals(".resetuser") || low.equals("ریست یوزر")) {
            TARGETS.remove(dialogId);
            ZeusPluginManager.showToast("لیست ست یوزر پاک شد");
            return null;
        }
        return text;
    }

    @Override
    public void onNewMessage(int currentAccount, MessageObject message) {
        if (message == null || message.isOut() || message.messageOwner == null) return;
        long dialogId = message.getDialogId();
        Set<Long> set = TARGETS.get(dialogId);
        if (set == null || set.isEmpty()) return;
        long senderId = message.getSenderId();
        if (set.contains(senderId)) {
            ZeusPluginManager.sendText(currentAccount, dialogId, replyText);
        }
    }

    public static void addTarget(long dialogId, long userId) {
        TARGETS.computeIfAbsent(dialogId, k -> Collections.synchronizedSet(new HashSet<>())).add(userId);
    }
}
