package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.UserConfig;

public class ChatInfoPlugin implements ZeusPlugin {
    @Override public String getId() { return "chat_info"; }
    @Override public String getName() { return "اطلاعات چت (Chat Info)"; }
    @Override public String getDescription() { return "نمایش آیدی عددی چت و اکانت با دستور .id"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String low = text.trim().toLowerCase();
        if (low.equals(".id") || low.equals("آیدی")) {
            long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
            return "Chat ID: `" + dialogId + "`\nMy ID: `" + selfId + "`";
        }
        return text;
    }
}
