package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.R;
import org.telegram.messenger.ZeusConfig;
import org.telegram.messenger.zeus.plugins.ZeusPlugin;
import org.telegram.messenger.zeus.plugins.ZeusPluginManager;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ZeusSettingsActivity extends BaseFragment {

    private static final int ID_GHOST_MODE = 1;
    private static final int ID_GHOST_STORIES = 2;
    private static final int ID_GHOST_VOICE = 3;
    private static final int ID_SAVE_TIMED_MEDIA = 4;
    private static final int ID_SHOW_DELETED = 5;
    private static final int ID_EDIT_HISTORY = 6;
    private static final int ID_BYPASS_RESTRICTED = 7;
    private static final int ID_LOCAL_PREMIUM = 8;
    private static final int ID_PROFILE_DETAILS = 9;
    private static final int ID_PROFILE_TRACKER = 10;
    private static final int ID_CONFIRM_CALLS = 11;
    private static final int ID_HIDE_STORIES = 12;
    private static final int ID_HIDE_SPONSORED = 13;
    private static final int ID_CLEAR_TRACKERS = 14;
    private static final int ID_RESET_DEFAULTS = 15;
    private static final int ID_ANTI_DELETE_CHAT = 16;
    private static final int ID_SYNC_PLUGINS = 17;
    private static final int ID_PLUGIN_BASE = 1000;

    private UniversalRecyclerView listView;

    @Override
    public boolean onFragmentCreate() {
        ZeusConfig.load();
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("پنل مدیریت زئوس");
        actionBar.setSubtitle("هایبرید • پلاگین‌ها و تنظیمات پیشرفته");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new UniversalRecyclerView(this, this::fillItems, this::onClick, null);
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        fragmentView = frameLayout;
        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        int activeCount = 0;
        if (ZeusConfig.ghostMode) activeCount++;
        if (ZeusConfig.ghostStories) activeCount++;
        if (ZeusConfig.ghostVoice) activeCount++;
        if (ZeusConfig.saveTimedMedia) activeCount++;
        if (ZeusConfig.showDeletedMessages) activeCount++;
        if (ZeusConfig.antiDeleteChat) activeCount++;
        if (ZeusConfig.saveEditHistory) activeCount++;
        if (ZeusConfig.bypassRestrictedMedia) activeCount++;
        if (ZeusConfig.localPremium) activeCount++;
        if (ZeusConfig.showProfileDetails) activeCount++;
        if (ZeusConfig.trackProfileChanges) activeCount++;
        if (ZeusConfig.confirmCalls) activeCount++;
        if (ZeusConfig.hideStories) activeCount++;
        if (ZeusConfig.hideSponsored) activeCount++;

        ZeusPluginManager pm = ZeusPluginManager.getInstance();
        List<ZeusPlugin> plugins = pm.getPlugins();
        int activePlugins = 0;
        for (ZeusPlugin p : plugins) {
            if (pm.isEnabled(p)) activePlugins++;
        }
        boolean subActive = org.telegram.messenger.zeus.ZeusActivationManager.isActivatedLocally();

        items.add(UItem.asHeader("داشبورد وضعیت زئوس"));
        items.add(UItem.asShadow(
            "⚡ وضعیت اشتراک: " + (subActive ? "فعال ✅" : "غیرفعال ❌") +
            "\n🧩 پلاگین‌های فعال: " + activePlugins + " از " + plugins.size() +
            "\n🛡️ قابلیت‌های هسته فعال: " + activeCount + " از ۱۳"
        ));

        items.add(UItem.asHeader("گوست مود و حریم خصوصی"));
        items.add(UItem.asCheck(ID_GHOST_MODE, "گوست مود کامل (تیک دوم، تایپ و آنلاین)").setChecked(ZeusConfig.ghostMode));
        items.add(UItem.asCheck(ID_GHOST_STORIES, "گوست مود استوری (بدون ثبت بازدید)").setChecked(ZeusConfig.ghostStories));
        items.add(UItem.asCheck(ID_GHOST_VOICE, "گوست مود ویس و ویدیومسیج").setChecked(ZeusConfig.ghostVoice));
        items.add(UItem.asShadow("با فعال بودن گوست مود، هنگام باز کردن چت تیک خواندن، وضعیت آنلاین و در حال تایپ ارسال نمی‌شود."));

        items.add(UItem.asHeader("مدیا، ضدحذف و ذخیره در Zeus Messenger"));
        items.add(UItem.asCheck(ID_SAVE_TIMED_MEDIA, "دکمه ذخیره کنار مدیای تایمردار").setChecked(ZeusConfig.saveTimedMedia));
        items.add(UItem.asCheck(ID_BYPASS_RESTRICTED, "ذخیره و اسکرین‌شات در چت‌های محدودشده").setChecked(ZeusConfig.bypassRestrictedMedia));
        items.add(UItem.asCheck(ID_SHOW_DELETED, "ضدحذف ماندگار (حفظ پیام‌های پاک‌شده)").setChecked(ZeusConfig.showDeletedMessages));
        items.add(UItem.asCheck(ID_ANTI_DELETE_CHAT, "لغو حذف دوطرفه کل چت (Anti-Clear Chat)").setChecked(ZeusConfig.antiDeleteChat));
        items.add(UItem.asCheck(ID_EDIT_HISTORY, "ثبت تاریخچه ویرایش پیام‌ها").setChecked(ZeusConfig.saveEditHistory));
        items.add(UItem.asShadow("دکمه کنار مدیای تایمردار قبل از باز کردن، فایل را در پوشه Zeus Messenger ذخیره می‌کند؛ سپس با لمس عادی باز و سوزانده می‌شود."));

        items.add(UItem.asHeader("اطلاعات پروفایل و استاکر"));
        items.add(UItem.asCheck(ID_PROFILE_DETAILS, "نمایش ID عددی، DC و سن اکانت").setChecked(ZeusConfig.showProfileDetails));
        items.add(UItem.asCheck(ID_PROFILE_TRACKER, "ردیابی تغییر نام، یوزرنیم و بیو").setChecked(ZeusConfig.trackProfileChanges));

        items.add(UItem.asHeader("پرمیوم و رابط کاربری"));
        items.add(UItem.asCheck(ID_LOCAL_PREMIUM, "آنلاک پرمیوم سمت کلاینت (Local Premium)").setChecked(ZeusConfig.localPremium));
        items.add(UItem.asCheck(ID_CONFIRM_CALLS, "تأیید قبل از برقراری تماس").setChecked(ZeusConfig.confirmCalls));
        items.add(UItem.asCheck(ID_HIDE_STORIES, "مخفی کردن نوار استوری‌ها").setChecked(ZeusConfig.hideStories));
        items.add(UItem.asCheck(ID_HIDE_SPONSORED, "حذف پیام‌های تبلیغاتی کانال‌ها").setChecked(ZeusConfig.hideSponsored));

        items.add(UItem.asHeader("پلاگین‌های داخلی (Plugins)"));
        for (int i = 0; i < plugins.size(); i++) {
            ZeusPlugin plugin = plugins.get(i);
            items.add(UItem.asCheck(ID_PLUGIN_BASE + i, plugin.getName() + " (v" + plugin.getVersion() + ")").setChecked(pm.isEnabled(plugin)));
        }

        items.add(UItem.asHeader("مدیریت داده‌ها"));
        items.add(UItem.asButton(ID_SYNC_PLUGINS, R.drawable.msg_retry, "همگام‌سازی پلاگین‌ها با سرور"));
        items.add(UItem.asButton(ID_CLEAR_TRACKERS, R.drawable.msg_delete, "پاکسازی تاریخچه ضدحذف، ادیت و پروفایل‌ها"));
        items.add(UItem.asButton(ID_RESET_DEFAULTS, R.drawable.msg_reset, "بازگردانی تنظیمات پیش‌فرض زئوس").red());
        items.add(UItem.asShadow("برای اعمال تغییرات ظاهری مثل مخفی‌سازی استوری‌ها یا پرمیوم، یک بار برنامه را ببندید و باز کنید."));
    }

    private void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id >= ID_PLUGIN_BASE) {
            int index = item.id - ID_PLUGIN_BASE;
            ZeusPluginManager pm = ZeusPluginManager.getInstance();
            List<ZeusPlugin> plugins = pm.getPlugins();
            if (index >= 0 && index < plugins.size()) {
                ZeusPlugin plugin = plugins.get(index);
                pm.setEnabled(currentAccount, plugin, !pm.isEnabled(plugin));
                listView.adapter.update(true);
            }
            return;
        }
        switch (item.id) {
            case ID_GHOST_MODE: ZeusConfig.toggleGhostMode(); break;
            case ID_GHOST_STORIES: ZeusConfig.toggleGhostStories(); break;
            case ID_GHOST_VOICE: ZeusConfig.toggleGhostVoice(); break;
            case ID_SAVE_TIMED_MEDIA: ZeusConfig.toggleSaveTimedMedia(); break;
            case ID_SHOW_DELETED: ZeusConfig.toggleShowDeletedMessages(); break;
            case ID_ANTI_DELETE_CHAT: ZeusConfig.toggleAntiDeleteChat(); break;
            case ID_EDIT_HISTORY: ZeusConfig.toggleSaveEditHistory(); break;
            case ID_BYPASS_RESTRICTED: ZeusConfig.toggleBypassRestrictedMedia(); break;
            case ID_LOCAL_PREMIUM: ZeusConfig.toggleLocalPremium(); break;
            case ID_PROFILE_DETAILS: ZeusConfig.toggleShowProfileDetails(); break;
            case ID_PROFILE_TRACKER: ZeusConfig.toggleTrackProfileChanges(); break;
            case ID_CONFIRM_CALLS: ZeusConfig.toggleConfirmCalls(); break;
            case ID_HIDE_STORIES: ZeusConfig.toggleHideStories(); break;
            case ID_HIDE_SPONSORED: ZeusConfig.toggleHideSponsored(); break;
            case ID_SYNC_PLUGINS:
                ZeusPluginManager.getInstance().syncRemoteConfig();
                BulletinFactory.of(this).createSuccessBulletin("در حال همگام‌سازی پلاگین‌ها با سرور...").show();
                return;
            case ID_CLEAR_TRACKERS:
                ZeusConfig.clearLocalTrackers();
                BulletinFactory.of(this).createSuccessBulletin("تاریخچه محلی پاکسازی شد").show();
                return;
            case ID_RESET_DEFAULTS:
                if (getParentActivity() != null) {
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("بازگردانی تنظیمات")
                            .setMessage("تنظیمات زئوس به حالت پیش‌فرض برگردد؟")
                            .setPositiveButton("بله", (d, w) -> {
                                ZeusConfig.resetDefaults();
                                listView.adapter.update(true);
                                BulletinFactory.of(this).createSuccessBulletin("تنظیمات بازگردانی شد").show();
                            })
                            .setNegativeButton("لغو", null)
                            .show();
                }
                return;
        }
        listView.adapter.update(true);
    }
}
