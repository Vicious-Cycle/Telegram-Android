package org.telegram.messenger.zeus.plugins;

public class TextStylerPlugin implements ZeusPlugin {
    @Override public String getId() { return "text_styler"; }
    @Override public String getName() { return "استایل متن (Text Styler)"; }
    @Override public String getDescription() { return "تبدیل سریع متن با .bold / .mono / .spoiler"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.toLowerCase().startsWith(".bold ")) return "**" + t.substring(6).trim() + "**";
        if (t.toLowerCase().startsWith(".mono ")) return "`" + t.substring(6).trim() + "`";
        if (t.toLowerCase().startsWith(".spoiler ")) return "||" + t.substring(9).trim() + "||";
        return text;
    }
}
