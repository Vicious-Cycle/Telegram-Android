package org.telegram.messenger.zeus.plugins;

public class SpamPlugin implements ZeusPlugin {
    @Override public String getId() { return "spam"; }
    @Override public String getName() { return "اسپم / تکرار (Spam)"; }
    @Override public String getDescription() { return "ارسال متوالی پیام با .spam <تعداد> <متن>"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.toLowerCase().startsWith(".spam ")) {
            String[] parts = t.substring(6).trim().split(" ", 2);
            if (parts.length == 2) {
                try {
                    int count = Math.max(1, Math.min(20, Integer.parseInt(parts[0])));
                    String msg = parts[1];
                    for (int i = 0; i < count; i++) {
                        ZeusPluginManager.sendText(currentAccount, dialogId, msg);
                    }
                    return "➻ ارسال " + count + " پیام انجام شد.";
                } catch (NumberFormatException ignored) {}
            }
            return "➻ فرمت صحیح: .spam <تعداد> <متن>";
        }
        return text;
    }
}
