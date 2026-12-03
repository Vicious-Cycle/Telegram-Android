package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Environment;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.messenger.zeus.ZeusCallMediaController;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Professional Call & Group Call Media Control Panel.
 * Ensures zero accidental mic voice or camera leak.
 */
public class ZeusCallControlSheet extends BottomSheet {

    private final ChatActivity chatActivity;

    public ZeusCallControlSheet(ChatActivity fragment) {
        super(fragment.getParentActivity(), false);
        this.chatActivity = fragment;
        rebuildUI();
    }

    private void rebuildUI() {
        Context ctx = chatActivity.getParentActivity();
        if (ctx == null) return;

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(20));
        scroll.addView(root);

        TextView title = new TextView(ctx);
        title.setText("پنل حرفه‌ای پخش در تماس و کال گروهی");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setGravity(Gravity.RIGHT);
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        boolean inCall = VoIPService.getSharedInstance() != null;
        boolean hookAlive = ZeusCallMediaController.isWebRtcHookAlive();
        boolean active = ZeusCallMediaController.isActive();

        TextView statusTv = new TextView(ctx);
        String callStr = inCall ? "تماس فعال: بله" : "تماس فعال: خیر (ابتدا وارد کال شوید)";
        String hookStr = hookAlive ? "ورودی صدای تماس: متصل" : "ورودی صدای تماس: غیرفعال";
        String mediaStr = active ? ("در حال پخش: " + ZeusCallMediaController.getMediaName()) : "مدیایی در حال پخش نیست";
        statusTv.setText(callStr + "\n" + hookStr + "\n" + mediaStr);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        statusTv.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        statusTv.setGravity(Gravity.RIGHT);
        root.addView(statusTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Volume slider
        TextView volLabel = new TextView(ctx);
        int volPct = Math.round(ZeusCallMediaController.getMusicVolume() * 100);
        volLabel.setText("بلندی صدای پخش: " + volPct + "%");
        volLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        volLabel.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        volLabel.setGravity(Gravity.RIGHT);
        root.addView(volLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));

        SeekBar seek = new SeekBar(ctx);
        seek.setMax(150);
        seek.setProgress(volPct);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    ZeusCallMediaController.setMusicVolume(progress / 100f);
                    volLabel.setText("بلندی صدای پخش: " + progress + "%");
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(seek, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        if (active) {
            boolean paused = ZeusCallMediaController.isPaused();
            addRow(root, ctx, paused ? "ادامه پخش (Resume)" : "توقف موقت (Pause)", R.drawable.msg_videocall, () -> {
                ZeusCallMediaController.setPaused(!paused);
                rebuildUI();
            });
            addRow(root, ctx, "توقف کامل + میوت خودکار میکروفون (امن)", R.drawable.msg_delete, () -> {
                ZeusCallMediaController.stop();
                BulletinFactory.of(chatActivity).createSuccessBulletin("پخش متوقف و میکروفون برای امنیت میوت شد").show();
                dismiss();
            });
        }

        boolean mixMic = ZeusCallMediaController.isMixMicWithMusic();
        addRow(root, ctx,
                mixMic ? "حالت میکروفون: ترکیب صدای من + آهنگ (کلیک=قفل)" : "حالت میکروفون: قفل کامل صدای من (فقط مدیا - امن)",
                R.drawable.msg_mute, () -> {
                    ZeusCallMediaController.setMixMicWithMusic(!mixMic);
                    BulletinFactory.of(chatActivity).createSuccessBulletin(
                            !mixMic ? "هشدار: صدای میکروفون شما هم ترکیب می‌شود" : "قفل امنیتی فعال شد: فقط صدای فایل پخش می‌شود"
                    ).show();
                    rebuildUI();
                });

        boolean monitor = ZeusCallMediaController.isLocalMonitor();
        addRow(root, ctx,
                monitor ? "شنیدن هم‌زمان روی گوشی خودم: روشن" : "شنیدن هم‌زمان روی گوشی خودم: خاموش",
                R.drawable.msg_mute, () -> {
                    ZeusCallMediaController.setLocalMonitor(!monitor);
                    rebuildUI();
                });

        addRow(root, ctx, "انتخاب آهنگ / ویدیو / عکس از حافظه گوشی", R.drawable.msg_download, this::openLocalFilePicker);

        setCustomView(scroll);
    }

    private void openLocalFilePicker() {
        Context ctx = chatActivity.getParentActivity();
        if (ctx == null) return;
        List<File> found = new ArrayList<>();
        File[] dirs = new File[]{
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        };
        for (File d : dirs) {
            if (d != null && d.exists() && d.isDirectory()) {
                File[] list = d.listFiles();
                if (list != null) {
                    for (File f : list) {
                        if (!f.isFile()) continue;
                        String n = f.getName().toLowerCase();
                        if (n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".ogg") || n.endsWith(".wav")
                                || n.endsWith(".mp4") || n.endsWith(".mkv")
                                || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")) {
                            found.add(f);
                        }
                    }
                }
            }
        }
        if (found.isEmpty()) {
            BulletinFactory.of(chatActivity).createErrorBulletin("فایل مدیا در Download / Music / Movies پیدا نشد").show();
            return;
        }
        CharSequence[] names = new CharSequence[found.size()];
        for (int i = 0; i < found.size(); i++) {
            names[i] = found.get(i).getName();
        }
        new AlertDialog.Builder(ctx)
                .setTitle("انتخاب فایل برای پخش در تماس")
                .setItems(names, (d, which) -> {
                    if (VoIPService.getSharedInstance() == null) {
                        BulletinFactory.of(chatActivity).createErrorBulletin("ابتدا وارد تماس صوتی یا گروهی شوید").show();
                        return;
                    }
                    File sel = found.get(which);
                    String n = sel.getName().toLowerCase();
                    if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")) {
                        ZeusCallMediaController.startPhoto(sel.getAbsolutePath());
                    } else if (n.endsWith(".mp4") || n.endsWith(".mkv")) {
                        ZeusCallMediaController.startVideo(sel.getAbsolutePath());
                    } else {
                        ZeusCallMediaController.startAudio(sel.getAbsolutePath());
                    }
                    BulletinFactory.of(chatActivity).createSuccessBulletin("پخش در تماس شروع شد: " + sel.getName()).show();
                    rebuildUI();
                })
                .show();
    }

    private void addRow(LinearLayout root, Context ctx, String label, int iconRes, Runnable onClick) {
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
}
