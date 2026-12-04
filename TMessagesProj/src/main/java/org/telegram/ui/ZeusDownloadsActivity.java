package org.telegram.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.ZeusConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.File;
import java.util.ArrayList;

public class ZeusDownloadsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private RecyclerListView listView;
    private DownloadsAdapter adapter;
    private TextView emptyView;

    private static final int MENU_TOGGLE_ALL = 1;
    private static final int MENU_CLEAR_RECENT = 2;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        getNotificationCenter().addObserver(this, NotificationCenter.onDownloadingFilesChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.fileLoadProgressChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.fileLoaded);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        getNotificationCenter().removeObserver(this, NotificationCenter.onDownloadingFilesChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.fileLoadProgressChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.fileLoaded);
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("مدیریت دانلود زئوس");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_TOGGLE_ALL) {
                    DownloadController dc = getDownloadController();
                    if (dc.zeusDownloadsPaused) {
                        dc.resumeAllDownloads();
                        BulletinFactory.of(ZeusDownloadsActivity.this).createSimpleBulletin(R.drawable.ic_play, "همه دانلودها ادامه یافتند").show();
                    } else {
                        dc.pauseAllDownloads();
                        BulletinFactory.of(ZeusDownloadsActivity.this).createSimpleBulletin(R.drawable.ic_pause, "همه دانلودها متوقف شدند").show();
                    }
                    updateList();
                } else if (id == MENU_CLEAR_RECENT) {
                    DownloadController dc = getDownloadController();
                    if (!dc.recentDownloadingFiles.isEmpty()) {
                        dc.deleteRecentFiles(new ArrayList<>(dc.recentDownloadingFiles));
                        updateList();
                        BulletinFactory.of(ZeusDownloadsActivity.this).createSimpleBulletin(R.drawable.msg_delete, "لیست تکمیل‌شده‌ها پاک شد").show();
                    }
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_TOGGLE_ALL, R.drawable.ic_pause);
        menu.addItem(MENU_CLEAR_RECENT, R.drawable.msg_delete);

        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setAdapter(adapter = new DownloadsAdapter(context));
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setText("هیچ دانلودی در لیست نیست");
        emptyView.setTextSize(15);
        emptyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        emptyView.setGravity(Gravity.CENTER);
        frameLayout.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        updateList();
        fragmentView = frameLayout;
        return fragmentView;
    }

    private void updateList() {
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        if (emptyView != null) {
            DownloadController dc = getDownloadController();
            boolean empty = dc.downloadingFiles.isEmpty() && dc.recentDownloadingFiles.isEmpty();
            emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.onDownloadingFilesChanged
                || id == NotificationCenter.fileLoadProgressChanged
                || id == NotificationCenter.fileLoaded) {
            AndroidUtilities.runOnUIThread(this::updateList);
        }
    }

    private class DownloadsAdapter extends RecyclerListView.SelectionAdapter {
        private final Context context;

        DownloadsAdapter(Context context) {
            this.context = context;
        }

        @Override
        public int getItemCount() {
            DownloadController dc = getDownloadController();
            return dc.downloadingFiles.size() + dc.recentDownloadingFiles.size();
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
            card.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

            TextView titleView = new TextView(context);
            titleView.setTextSize(15);
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            titleView.setSingleLine(true);
            card.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView infoView = new TextView(context);
            infoView.setTextSize(13);
            infoView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            card.addView(infoView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 6));

            ProgressBar progressBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            progressBar.setMax(100);
            card.addView(progressBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            card.setTag(new View[]{titleView, infoView, progressBar});
            card.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(card);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            DownloadController dc = getDownloadController();
            int activeCount = dc.downloadingFiles.size();
            boolean isActive = position < activeCount;
            MessageObject msg = isActive
                    ? dc.downloadingFiles.get(position)
                    : dc.recentDownloadingFiles.get(position - activeCount);

            View[] views = (View[]) holder.itemView.getTag();
            TextView titleView = (TextView) views[0];
            TextView infoView = (TextView) views[1];
            ProgressBar progressBar = (ProgressBar) views[2];

            TLRPC.Document doc = msg.getDocument();
            String name = doc != null ? FileLoader.getDocumentFileName(doc) : "فایل";
            if (name == null || name.isEmpty()) {
                name = "فایل بدون نام";
            }
            titleView.setText(name);

            String sizeStr = doc != null ? AndroidUtilities.formatFileSize(doc.size) : "";
            if (isActive) {
                progressBar.setVisibility(View.VISIBLE);
                Float p = getFileLoader().getBufferedProgressFromPosition(0, msg.getFileName());
                int percent = p != null ? Math.max(0, Math.min(100, (int) (p * 100))) : 0;
                progressBar.setProgress(percent);
                String status = dc.zeusDownloadsPaused ? "متوقف شده" : "در حال دانلود";
                infoView.setText(status + " • " + sizeStr + " • " + percent + "%");
                holder.itemView.setOnClickListener(v -> {
                    if (dc.zeusDownloadsPaused) {
                        dc.resumeAllDownloads();
                    } else {
                        dc.pauseAllDownloads();
                    }
                    updateList();
                });
            } else {
                progressBar.setVisibility(View.GONE);
                infoView.setText("تکمیل شده • " + sizeStr + " (لمس برای ذخیره در Zeus Messenger)");
                holder.itemView.setOnClickListener(v -> {
                    File path = getFileLoader().getPathToMessage(msg.messageOwner);
                    if (path != null && path.exists()) {
                        ZeusConfig.saveMediaToZeusFolder(context, currentAccount, msg);
                        BulletinFactory.of(ZeusDownloadsActivity.this).createSimpleBulletin(R.drawable.msg_download, "در پوشه Zeus Messenger ذخیره شد").show();
                    } else {
                        BulletinFactory.of(ZeusDownloadsActivity.this).createErrorBulletin("فایل در حافظه موقت پیدا نشد").show();
                    }
                });
            }
        }
    }
}
