package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

public class PurgePlugin implements ZeusPlugin {
    @Override public String getId() { return "purge"; }
    @Override public String getName() { return "حذف کلی (Purge)"; }
    @Override public String getDescription() { return "حذف پیام‌های خودتان در چت با .delall یا .purge"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String low = text.trim().toLowerCase();
        if (low.equals(".delall") || low.equals(".purge") || low.equals("حذف کلی") || low.equals("پاک پیامام")) {
            purgeOwnMessages(currentAccount, dialogId);
            return null;
        }
        return text;
    }

    private void purgeOwnMessages(int currentAccount, long dialogId) {
        TLRPC.InputPeer peer = MessagesController.getInstance(currentAccount).getInputPeer(dialogId);
        if (peer == null) return;
        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = peer;
        req.limit = 100;
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages msgs = (TLRPC.messages_Messages) response;
                ArrayList<Integer> ids = new ArrayList<>();
                for (TLRPC.Message m : msgs.messages) {
                    if (m.out) {
                        ids.add(m.id);
                    }
                }
                if (!ids.isEmpty()) {
                    MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
                    ZeusPluginManager.showToast("حذف " + ids.size() + " پیام انجام شد");
                }
            }
        });
    }
}
