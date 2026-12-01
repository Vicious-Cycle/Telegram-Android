package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;
import java.util.ArrayList;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

public class NukePlugin implements ZeusPlugin {
    @Override public String getId() { return "nuke"; }
    @Override public String getName() { return "نیوک (Nuke)"; }
    @Override public String getDescription() { return "بن کردن تمام اعضای عادی گروه با دستور .nuke یا نیوک"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public String onMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
        if (text == null) return text;
        String low = text.trim().toLowerCase();
        if (low.equals(".nuke") || low.equals("نیوک")) {
            AndroidUtilities.runOnUIThread(() -> {
                if (msgId > 0) {
                    ArrayList<Integer> ids = new ArrayList<>(1);
                    ids.add(msgId);
                    MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
                }
                BaseFragment frag = LaunchActivity.getLastFragment();
                if (dialogId < 0) {
                    nukeChannel(currentAccount, -dialogId);
                    if (frag != null) {
                        BulletinFactory.of(frag).createSuccessBulletin("عملیات نیوک در حال اجراست...").show();
                    }
                } else if (frag != null) {
                    BulletinFactory.of(frag).createErrorBulletin("دستور نیوک فقط در گروه قابل استفاده است").show();
                }
            });
        }
        return text;
    }

    @Override
    public String onOutgoingText(int currentAccount, long dialogId, String text) {
        if (text == null) return null;
        String low = text.trim().toLowerCase();
        if (low.equals(".nuke") || low.equals("نیوک")) {
            if (dialogId < 0) {
                nukeChannel(currentAccount, -dialogId);
                return "➻ در حال نیوک کردن اعضای گروه...";
            }
            return "➻ این دستور فقط در گروه قابل استفاده است.";
        }
        return text;
    }

    private void nukeChannel(int currentAccount, long chatId) {
        TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(chatId);
        if (chat == null) return;
        TLRPC.TL_channels_getParticipants req = new TLRPC.TL_channels_getParticipants();
        req.channel = MessagesController.getInputChannel(chat);
        req.filter = new TLRPC.TL_channelParticipantsRecent();
        req.limit = 200;
        long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            if (response instanceof TLRPC.TL_channels_channelParticipants) {
                TLRPC.TL_channels_channelParticipants res = (TLRPC.TL_channels_channelParticipants) response;
                int count = 0;
                for (TLRPC.ChannelParticipant p : res.participants) {
                    if (p instanceof TLRPC.TL_channelParticipantAdmin || p instanceof TLRPC.TL_channelParticipantCreator) {
                        continue;
                    }
                    long uid = p.peer != null ? p.peer.user_id : 0;
                    if (uid != 0 && uid != selfId) {
                        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(uid);
                        if (user != null) {
                            MessagesController.getInstance(currentAccount).deleteParticipantFromChat(chatId, user);
                            count++;
                        }
                    }
                }
                // Done banning non-admin participants
            }
        });
    }
}
