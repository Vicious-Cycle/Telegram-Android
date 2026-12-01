package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

public class PurgePlugin implements ZeusPlugin {
    private static final int CHUNK_SIZE = 90;

    @Override public String getId() { return "purge"; }
    @Override public String getName() { return "حذف کلی (Purge)"; }
    @Override public String getDescription() { return "حذف پیام‌های خودتان در چت (حذف 20 / حذف 200 / حذف کلی)"; }
    @Override public String getVersion() { return "2.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String t = text.trim();
        String low = t.toLowerCase();

        if (low.equals(".delall") || low.equals(".purge") || low.equals("حذف کلی") || low.equals("پاک پیامام")) {
            purgeOwnMessages(currentAccount, dialogId, Integer.MAX_VALUE, 0);
            return "➻ در حال حذف کلی پیام‌ها (چانک ۹۰ تایی)...";
        }

        if (low.equals("حذف") || low.equals(".del")) {
            purgeOwnMessages(currentAccount, dialogId, 1, 0);
            return "➻ در حال حذف 1 پیام...";
        }

        if (low.startsWith("حذف ") || low.startsWith(".del ")) {
            String arg = t.substring(t.indexOf(' ') + 1).trim();
            try {
                int count = Integer.parseInt(arg);
                if (count > 0) {
                    purgeOwnMessages(currentAccount, dialogId, count, 0);
                    return "➻ در حال حذف " + count + " پیام...";
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return text;
    }

    private void purgeOwnMessages(int currentAccount, long dialogId, int remaining, int offsetId) {
        if (remaining <= 0) return;
        TLRPC.InputPeer peer = MessagesController.getInstance(currentAccount).getInputPeer(dialogId);
        if (peer == null) return;

        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = peer;
        req.limit = CHUNK_SIZE;
        req.offset_id = offsetId;

        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages msgs = (TLRPC.messages_Messages) response;
                if (msgs.messages == null || msgs.messages.isEmpty()) {
                    return;
                }
                ArrayList<Integer> ids = new ArrayList<>();
                int minId = Integer.MAX_VALUE;
                int left = remaining;
                for (TLRPC.Message m : msgs.messages) {
                    if (m.id < minId) {
                        minId = m.id;
                    }
                    if (m.out && left > 0) {
                        ids.add(m.id);
                        if (remaining != Integer.MAX_VALUE) {
                            left--;
                        }
                    }
                }
                if (!ids.isEmpty()) {
                    MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
                }
                if (left > 0 && msgs.messages.size() >= CHUNK_SIZE && minId != Integer.MAX_VALUE && minId > 1) {
                    final int nextLeft = left;
                    final int nextOffset = minId;
                    AndroidUtilities.runOnUIThread(() -> purgeOwnMessages(currentAccount, dialogId, nextLeft, nextOffset), 250);
                }
            }
        });
    }
}
