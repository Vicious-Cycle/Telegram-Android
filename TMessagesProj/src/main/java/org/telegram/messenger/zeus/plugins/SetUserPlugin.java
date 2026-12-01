package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class SetUserPlugin implements ZeusPlugin {
    private static final ConcurrentHashMap<Long, Set<Long>> TARGETS = new ConcurrentHashMap<>();
    private static final String PREF_WORDS_KEY = "words_list";
    private static final List<String> DEFAULT_WORDS = Arrays.asList("سلام", "چطوری؟", "خب", "باشه", "اوکی");

    @Override public String getId() { return "set_user"; }
    @Override public String getName() { return "ست یوزر (Set User)"; }
    @Override public String getDescription() { return "ریپلای با کلمه رندوم روی کاربر هدف (ست یوزر / ریست یوزر / اد کلمه)"; }
    @Override public String getVersion() { return "2.0"; }

    private List<String> getWords() {
        String raw = ZeusPluginManager.getInstance().getPrefString(getId(), PREF_WORDS_KEY, "");
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>(DEFAULT_WORDS);
        }
        List<String> list = new ArrayList<>();
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        return list.isEmpty() ? new ArrayList<>(DEFAULT_WORDS) : list;
    }

    private void saveWords(List<String> words) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(words.get(i));
        }
        ZeusPluginManager.getInstance().putPrefString(getId(), PREF_WORDS_KEY, sb.toString());
    }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text, MessageObject replyToMsg) {
        if (text == null) return null;
        String t = text.trim();
        String low = t.toLowerCase();

        if (low.equals("ست یوزر") || low.equals(".setuser")) {
            if (replyToMsg == null) {
                return "❌ برای ست یوزر روی پیام کاربر ریپلای کنید.";
            }
            long targetId = replyToMsg.getSenderId();
            if (targetId == 0) {
                return "❌ آیدی کاربر یافت نشد.";
            }
            addTarget(dialogId, targetId);
            return "✅ یوزر ست شد: " + targetId;
        }

        if (low.equals("ریست یوزر") || low.equals(".resetuser")) {
            TARGETS.remove(dialogId);
            return "🗑 لیست ست یوزر پاک شد.";
        }

        if (low.startsWith("اد کلمه ") || low.startsWith(".addword ")) {
            String word = t.substring(t.indexOf(' ') + 1).trim();
            if (word.isEmpty()) {
                return "❌ کلمه را وارد کنید.";
            }
            List<String> words = getWords();
            if (!words.contains(word)) {
                words.add(word);
                saveWords(words);
            }
            return "✅ کلمه اضافه شد: " + word + " (تعداد کل: " + words.size() + ")";
        }

        if (low.equals("پاک کلمات") || low.equals(".clearwords")) {
            ZeusPluginManager.getInstance().putPrefString(getId(), PREF_WORDS_KEY, "");
            return "🗑 لیست کلمات به حالت پیش‌فرض برگشت.";
        }

        if (low.equals("لیست کلمات") || low.equals(".words")) {
            List<String> words = getWords();
            return "📝 لیست کلمات (" + words.size() + "):\n" + String.join(" | ", words);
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
            List<String> words = getWords();
            String randomWord = words.get(ThreadLocalRandom.current().nextInt(words.size()));
            ZeusPluginManager.sendReply(currentAccount, dialogId, message, randomWord);
        }
    }

    public static void addTarget(long dialogId, long userId) {
        TARGETS.computeIfAbsent(dialogId, k -> Collections.synchronizedSet(new HashSet<>())).add(userId);
    }
}
