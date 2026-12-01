package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

public class SpamPlugin implements ZeusPlugin {
    @Override public String getId() { return "spam"; }
    @Override public String getName() { return "اسپم پیشرفته (Spam)"; }
    @Override public String getDescription() { return "ارسال متوالی با دستور: اسپم <متن> <تعداد> (با پشتیبانی از ریپلای و پاپ‌آپ انیمیشنی)"; }
    @Override public String getVersion() { return "2.0"; }

    @Override
    public String onMessageSent(int currentAccount, long dialogId, int msgId, String text, MessageObject replyToMsg) {
        if (text == null) return text;
        String t = text.trim();
        String low = t.toLowerCase();
        String body = null;
        if (low.startsWith("اسپم ")) {
            body = t.substring(5).trim();
        } else if (low.startsWith(".spam ")) {
            body = t.substring(6).trim();
        }
        if (body == null || body.isEmpty()) {
            return text;
        }

        int lastSpace = body.lastIndexOf(' ');
        if (lastSpace <= 0) {
            showBulletin("فرمت صحیح: اسپم <متن> <تعداد>", false);
            deleteCommandMessage(currentAccount, dialogId, msgId);
            return text;
        }

        String spamText = body.substring(0, lastSpace).trim();
        String countStr = body.substring(lastSpace + 1).trim();
        int count;
        try {
            count = Integer.parseInt(countStr);
        } catch (NumberFormatException e) {
            showBulletin("تعداد باید عدد باشد (مثال: اسپم سلام 20)", false);
            deleteCommandMessage(currentAccount, dialogId, msgId);
            return text;
        }

        if (spamText.isEmpty() || count <= 0) {
            deleteCommandMessage(currentAccount, dialogId, msgId);
            return text;
        }

        count = Math.min(200, count);
        deleteCommandMessage(currentAccount, dialogId, msgId);
        showBulletin("در حال ارسال " + count + " پیام اسپم...", true);

        final int total = count;
        for (int i = 0; i < total; i++) {
            final int idx = i;
            AndroidUtilities.runOnUIThread(() -> {
                ZeusPluginManager.sendReply(currentAccount, dialogId, replyToMsg, spamText);
                if (idx == total - 1) {
                    showBulletin("ارسال " + total + " پیام اسپم تکمیل شد", true);
                }
            }, idx * 120L);
        }
        return text;
    }

    private void deleteCommandMessage(int currentAccount, long dialogId, int msgId) {
        if (msgId <= 0) return;
        AndroidUtilities.runOnUIThread(() -> {
            ArrayList<Integer> ids = new ArrayList<>(1);
            ids.add(msgId);
            MessagesController.getInstance(currentAccount).deleteMessages(ids, null, null, dialogId, 0, true, 0);
        });
    }

    private void showBulletin(String msg, boolean success) {
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment frag = LaunchActivity.getLastFragment();
            if (frag != null) {
                if (success) {
                    BulletinFactory.of(frag).createSuccessBulletin(msg).show();
                } else {
                    BulletinFactory.of(frag).createErrorBulletin(msg).show();
                }
            } else {
                ZeusPluginManager.showToast(msg);
            }
        });
    }
}
