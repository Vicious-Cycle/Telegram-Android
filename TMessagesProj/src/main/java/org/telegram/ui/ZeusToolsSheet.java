package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.messenger.zeus.ZeusCallMediaController;
import org.telegram.messenger.zeus.ZeusMediaTools;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;

/**
 * In-chat Zeus Tools bottom sheet for Media conversions (Photo->GIF, Video->GIF,
 * Extract Audio, Mute Video, Trim) and High-Quality Call Media Playback.
 */
public class ZeusToolsSheet extends BottomSheet {

    private final ChatActivity chatActivity;
    private final MessageObject messageObject;
    private final int currentAccount;
    private final long dialogId;

    public ZeusToolsSheet(ChatActivity fragment, MessageObject msg) {
        super(fragment.getParentActivity(), false);
        this.chatActivity = fragment;
        this.messageObject = msg;
        this.currentAccount = fragment.getCurrentAccount();
        this.dialogId = fragment.getDialogId();

        Context ctx = fragment.getParentActivity();
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(20));
        scroll.addView(root);

        TextView title = new TextView(ctx);
        title.setText("ابزارهای مدیا و تماس زئوس");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setGravity(Gravity.RIGHT);
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        String filePath = resolveLocalFilePath(msg);
        boolean hasFile = !TextUtils.isEmpty(filePath) && new File(filePath).exists();
        boolean isPhoto = msg != null && msg.isPhoto();
        boolean isVideo = msg != null && (msg.isVideo() || msg.isGif() || msg.isRoundVideo());
        boolean isAudio = msg != null && (msg.isMusic() || msg.isVoice());

        TextView subtitle = new TextView(ctx);
        if (msg == null) {
            subtitle.setText("برای تبدیل فایل‌ها (عکس به گیف، استخراج صدا و...) روی یک پیام مدیا بزنید و «ابزارهای زئوس» را انتخاب کنید.");
        } else if (!hasFile) {
            subtitle.setText("فایل این پیام هنوز دانلود نشده است. ابتدا فایل را دانلود کنید.");
        } else {
            subtitle.setText("عملیات مورد نظر را روی فایل انتخاب‌شده اجرا کنید:");
        }
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitle.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        subtitle.setGravity(Gravity.RIGHT);
        root.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        if (hasFile) {
            if (isPhoto) {
                addActionRow(root, ctx, "تبدیل عکس به گیف متحرک (GIF)", R.drawable.msg_gif, () -> {
                    dismiss();
                    runWithProgress("در حال ساخت گیف از عکس...", cb -> ZeusMediaTools.photoToGifAsync(filePath, cb));
                });
            }
            if (isVideo) {
                addActionRow(root, ctx, "تبدیل ویدیو به گیف (GIF تا ۱۰ ثانیه)", R.drawable.msg_gif, () -> {
                    dismiss();
                    runWithProgress("در حال تبدیل ویدیو به گیف...", cb -> ZeusMediaTools.videoToGifAsync(filePath, 10, cb));
                });
                addActionRow(root, ctx, "استخراج صدای ویدیو (M4A / AAC)", R.drawable.msg_mute, () -> {
                    dismiss();
                    runWithProgress("در حال استخراج صدا...", cb -> ZeusMediaTools.extractAudioAsync(filePath, cb));
                });
                addActionRow(root, ctx, "حذف صدای ویدیو (بی‌صدا کردن)", R.drawable.msg_mute, () -> {
                    dismiss();
                    runWithProgress("در حال حذف صدای ویدیو...", cb -> ZeusMediaTools.muteVideoAsync(filePath, cb));
                });
                addActionRow(root, ctx, "برش ۱۰ ثانیه اول ویدیو (Trim)", R.drawable.msg_videocall, () -> {
                    dismiss();
                    runWithProgress("در حال برش ویدیو...", cb -> ZeusMediaTools.trimMediaAsync(filePath, 0, 10000, cb));
                });
            }
            if (isAudio) {
                addActionRow(root, ctx, "برش ۳۰ ثانیه اول آهنگ/ویس", R.drawable.msg_mute, () -> {
                    dismiss();
                    runWithProgress("در حال برش فایل صوتی...", cb -> ZeusMediaTools.trimMediaAsync(filePath, 0, 30000, cb));
                });
            }
        }

        // Call Media Playback section
        boolean inCall = VoIPService.getSharedInstance() != null;
        TextView callHeader = new TextView(ctx);
        callHeader.setText(inCall ? "پخش باکیفیت در تماس فعال" : "پخش در تماس (فعلاً تماسی برقرار نیست)");
        callHeader.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        callHeader.setTypeface(Typeface.DEFAULT_BOLD);
        callHeader.setTextColor(Theme.getColor(Theme.key_dialogTextBlue2));
        callHeader.setGravity(Gravity.RIGHT);
        root.addView(callHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 6));

        if (inCall && hasFile) {
            if (isPhoto) {
                addActionRow(root, ctx, "پخش این عکس در تماس (جایگزین دوربین)", R.drawable.msg_gif, () -> {
                    ZeusCallMediaController.startPhoto(filePath);
                    BulletinFactory.of(chatActivity).createSuccessBulletin("پخش عکس در تماس شروع شد").show();
                    dismiss();
                });
            } else if (isVideo) {
                addActionRow(root, ctx, "پخش این ویدیو با صدا در تماس", R.drawable.msg_videocall, () -> {
                    ZeusCallMediaController.startVideo(filePath);
                    BulletinFactory.of(chatActivity).createSuccessBulletin("پخش ویدیو و صدا در تماس شروع شد").show();
                    dismiss();
                });
            } else if (isAudio) {
                addActionRow(root, ctx, "پخش این آهنگ/ویس با کیفیت بالا در تماس", R.drawable.msg_mute, () -> {
                    ZeusCallMediaController.startAudio(filePath);
                    BulletinFactory.of(chatActivity).createSuccessBulletin("پخش آهنگ در تماس شروع شد").show();
                    dismiss();
                });
            }
        }

        if (ZeusCallMediaController.isActive()) {
            addActionRow(root, ctx, "توقف پخش مدیا در تماس", R.drawable.msg_delete, () -> {
                ZeusCallMediaController.stop();
                BulletinFactory.of(chatActivity).createSuccessBulletin("پخش مدیا در تماس متوقف شد").show();
                dismiss();
            });
            boolean mixing = ZeusCallMediaController.isMixMicWithMusic();
            addActionRow(root, ctx, mixing ? "میکروفون + آهنگ (کلیک برای فقط آهنگ)" : "فقط آهنگ (کلیک برای ترکیب با میکروفون)", R.drawable.msg_mute, () -> {
                ZeusCallMediaController.setMixMicWithMusic(!mixing);
                BulletinFactory.of(chatActivity).createSuccessBulletin(!mixing ? "ترکیب میکروفون و آهنگ فعال شد" : "فقط صدای آهنگ ارسال می‌شود").show();
                dismiss();
            });
        }

        setCustomView(scroll);
    }

    private interface ToolStarter {
        void start(ZeusMediaTools.Callback cb);
    }

    private void runWithProgress(String progressText, ToolStarter starter) {
        if (chatActivity.getParentActivity() == null) return;
        AlertDialog progressDialog = new AlertDialog(chatActivity.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progressDialog.setMessage(progressText);
        progressDialog.setCancelable(false);
        try {
            progressDialog.show();
        } catch (Throwable ignored) {}

        starter.start(new ZeusMediaTools.Callback() {
            @Override
            public void onSuccess(File outFile) {
                try {
                    progressDialog.dismiss();
                } catch (Throwable ignored) {}
                showResultOptions(outFile);
            }

            @Override
            public void onError(String message) {
                try {
                    progressDialog.dismiss();
                } catch (Throwable ignored) {}
                BulletinFactory.of(chatActivity).createErrorBulletin(message).show();
            }
        });
    }

    private void showResultOptions(File outFile) {
        if (outFile == null || !outFile.exists() || chatActivity.getParentActivity() == null) return;
        new AlertDialog.Builder(chatActivity.getParentActivity())
                .setTitle("عملیات انجام شد")
                .setMessage("فایل آماده است:\n" + outFile.getName())
                .setPositiveButton("ارسال در همین چت", (d, w) -> sendFileToChat(outFile))
                .setNegativeButton("بستن", null)
                .show();
    }

    private void sendFileToChat(File outFile) {
        String name = outFile.getName().toLowerCase();
        String mime = "application/octet-stream";
        if (name.endsWith(".gif")) mime = "image/gif";
        else if (name.endsWith(".mp4")) mime = "video/mp4";
        else if (name.endsWith(".m4a")) mime = "audio/mp4";

        SendMessagesHelper.prepareSendingDocument(
                chatActivity.getAccountInstance(),
                outFile.getAbsolutePath(),
                outFile.getAbsolutePath(),
                null,
                outFile.getName(),
                mime,
                dialogId,
                null,
                null,
                null,
                null,
                null,
                true,
                0,
                null,
                null,
                false
        );
        BulletinFactory.of(chatActivity).createSuccessBulletin("فایل در حال ارسال در چت است").show();
    }

    private void addActionRow(LinearLayout root, Context ctx, String label, int iconRes, Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        tv.setGravity(Gravity.RIGHT);
        row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

        android.widget.ImageView iv = new android.widget.ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(Theme.getColor(Theme.key_dialogIcon));
        row.addView(iv, LayoutHelper.createLinear(24, 24));

        row.setOnClickListener(v -> onClick.run());
        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private String resolveLocalFilePath(MessageObject msg) {
        if (msg == null || msg.messageOwner == null) return null;
        if (!TextUtils.isEmpty(msg.messageOwner.attachPath)) {
            File f = new File(msg.messageOwner.attachPath);
            if (f.exists()) return f.getAbsolutePath();
        }
        File f = FileLoader.getInstance(currentAccount).getPathToMessage(msg.messageOwner);
        if (f != null && f.exists()) {
            return f.getAbsolutePath();
        }
        return null;
    }
}
