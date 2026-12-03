package org.telegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.ZeusConfig;
import org.telegram.messenger.zeus.plugins.ZeusPlugin;
import org.telegram.messenger.zeus.plugins.ZeusPluginManager;
import org.telegram.messenger.zeus.plugins.ZeusPythonPluginEngine;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Environment;
import android.widget.EditText;
import java.io.File;
import java.util.List;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.StarParticlesView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ZeusSettingsActivity extends BaseFragment {

    public static final int SECTION_MAIN = 0;
    public static final int SECTION_PRIVACY = 1;
    public static final int SECTION_MEDIA = 2;
    public static final int SECTION_PLUGINS = 3;
    public static final int SECTION_PROFILE = 4;
    public static final int SECTION_UI = 5;
    public static final int SECTION_DATA = 6;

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

    private final int section;
    private UniversalRecyclerView listView;

    public ZeusSettingsActivity() {
        this(SECTION_MAIN);
    }

    public ZeusSettingsActivity(int section) {
        this.section = section;
    }

    @Override
    public boolean onFragmentCreate() {
        ZeusConfig.load();
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        if (section == SECTION_MAIN) {
            actionBar.setBackgroundColor(Color.TRANSPARENT);
            actionBar.setCastShadows(false);
            actionBar.setTitle("");
            actionBar.setItemsColor(Color.WHITE, false);
        } else {
            actionBar.setTitle(getSectionTitle(section));
        }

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

    private String getSectionTitle(int sec) {
        switch (sec) {
            case SECTION_PRIVACY: return "گوست مود و حریم خصوصی";
            case SECTION_MEDIA: return "مدیا، ضدحذف و ذخیره";
            case SECTION_PLUGINS: return "پلاگین‌های داخلی زئوس";
            case SECTION_PROFILE: return "پروفایل و استاکر";
            case SECTION_UI: return "پرمیوم و رابط کاربری";
            case SECTION_DATA: return "مدیریت داده‌ها";
            default: return "پنل مدیریت زئوس";
        }
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (section == SECTION_MAIN) {
            fillMainScreen(items);
            return;
        }
        switch (section) {
            case SECTION_PRIVACY:
                items.add(UItem.asHeader("گوست مود و حریم خصوصی"));
                items.add(UItem.asCheck(ID_GHOST_MODE, "گوست مود کامل (تیک دوم، تایپ و آنلاین)").setChecked(ZeusConfig.ghostMode));
                items.add(UItem.asCheck(ID_GHOST_STORIES, "گوست مود استوری (بدون ثبت بازدید)").setChecked(ZeusConfig.ghostStories));
                items.add(UItem.asCheck(ID_GHOST_VOICE, "گوست مود ویس و ویدیومسیج").setChecked(ZeusConfig.ghostVoice));
                items.add(UItem.asShadow("با فعال بودن گوست مود، هنگام باز کردن چت تیک خواندن، وضعیت آنلاین و در حال تایپ ارسال نمی‌شود."));
                break;

            case SECTION_MEDIA:
                items.add(UItem.asHeader("مدیا، ضدحذف و ذخیره در Zeus Messenger"));
                items.add(UItem.asCheck(ID_SAVE_TIMED_MEDIA, "دکمه ذخیره کنار مدیای تایمردار").setChecked(ZeusConfig.saveTimedMedia));
                items.add(UItem.asCheck(ID_BYPASS_RESTRICTED, "ذخیره و اسکرین‌شات در چت‌های محدودشده").setChecked(ZeusConfig.bypassRestrictedMedia));
                items.add(UItem.asCheck(ID_SHOW_DELETED, "ضدحذف ماندگار (حفظ پیام‌های پاک‌شده)").setChecked(ZeusConfig.showDeletedMessages));
                items.add(UItem.asCheck(ID_ANTI_DELETE_CHAT, "لغو حذف دوطرفه کل چت (Anti-Clear Chat)").setChecked(ZeusConfig.antiDeleteChat));
                items.add(UItem.asCheck(ID_EDIT_HISTORY, "ثبت تاریخچه ویرایش پیام‌ها").setChecked(ZeusConfig.saveEditHistory));
                items.add(UItem.asCheck(9101, "افزایش سرعت دانلود (بوست اتصالات)").setChecked(ZeusConfig.boostDownloadSpeed));
                items.add(UItem.asCheck(9102, "ادامه دانلود پس از خروج از چت").setChecked(ZeusConfig.keepBackgroundDownloads));
                items.add(UItem.asShadow("دکمه کنار مدیای تایمردار قبل از باز کردن، فایل را در پوشه Zeus Messenger ذخیره می‌کند؛ سپس با لمس عادی باز و سوزانده می‌شود."));
                break;

            case SECTION_PROFILE:
                items.add(UItem.asHeader("اطلاعات پروفایل و استاکر"));
                items.add(UItem.asCheck(ID_PROFILE_DETAILS, "نمایش ID عددی، DC و سن اکانت").setChecked(ZeusConfig.showProfileDetails));
                break;

            case SECTION_UI:
                items.add(UItem.asHeader("پرمیوم و رابط کاربری"));
                items.add(UItem.asCheck(ID_LOCAL_PREMIUM, "آنلاک پرمیوم سمت کلاینت (Local Premium)").setChecked(ZeusConfig.localPremium));
                items.add(UItem.asCheck(ID_CONFIRM_CALLS, "تأیید قبل از برقراری تماس").setChecked(ZeusConfig.confirmCalls));
                items.add(UItem.asCheck(ID_HIDE_STORIES, "مخفی کردن نوار استوری‌ها").setChecked(ZeusConfig.hideStories));
                items.add(UItem.asCheck(ID_HIDE_SPONSORED, "حذف پیام‌های تبلیغاتی کانال‌ها").setChecked(ZeusConfig.hideSponsored));
                items.add(UItem.asShadow("برای اعمال تغییرات ظاهری مثل مخفی‌سازی استوری‌ها یا پرمیوم، یک بار برنامه را ببندید و باز کنید."));
                break;

            case SECTION_PLUGINS:
                items.add(UItem.asHeader("ساخت و مدیریت پلاگین پایتون"));
                items.add(UItem.asButton(9201, R.drawable.msg_add, "افزودن پلاگین (پیست کد پایتون)"));
                items.add(UItem.asButton(9202, R.drawable.msg_download, "وارد کردن فایل .py از پوشه Download"));
                items.add(UItem.asButton(9203, R.drawable.msg_copy, "کپی داکیومنت و پرامپت برای هوش مصنوعی"));
                items.add(UItem.asButton(9204, R.drawable.msg_download, "ذخیره فایل داکیومنت در Download"));
                items.add(UItem.asButton(9205, R.drawable.msg_edit, "مشاهده لاگ خطاهای پلاگین‌ها"));
                ZeusPluginManager pm = ZeusPluginManager.getInstance();
                List<ZeusPlugin> plugins = pm.getPlugins();
                items.add(UItem.asHeader("پلاگین‌های نصب‌شده (" + plugins.size() + ")"));
                if (plugins.isEmpty()) {
                    items.add(UItem.asShadow("هیچ پلاگینی نصب نیست. داکیومنت را کپی کنید، به هوش مصنوعی بدهید تا کد پایتون بسازد و اینجا اضافه کنید."));
                } else {
                    for (int i = 0; i < plugins.size(); i++) {
                        ZeusPlugin plugin = plugins.get(i);
                        items.add(UItem.asCheck(ID_PLUGIN_BASE + i, plugin.getName() + " (v" + plugin.getVersion() + ") [کلیک=تغییر، نگه داشتن=حذف]").setChecked(pm.isEnabled(plugin)));
                    }
                }
                break;

            case SECTION_DATA:
                items.add(UItem.asHeader("مدیریت داده‌ها"));
                items.add(UItem.asButton(ID_CLEAR_TRACKERS, R.drawable.msg_delete, "پاکسازی تاریخچه ضدحذف، ادیت و پروفایل‌ها"));
                items.add(UItem.asButton(ID_RESET_DEFAULTS, R.drawable.msg_reset, "بازگردانی تنظیمات پیش‌فرض زئوس").red());
                break;
        }
    }

    private void fillMainScreen(ArrayList<UItem> items) {
        Context ctx = getParentActivity();
        if (ctx == null) return;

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
        if (ZeusConfig.confirmCalls) activeCount++;
        if (ZeusConfig.hideStories) activeCount++;
        if (ZeusConfig.hideSponsored) activeCount++;

        ZeusPluginManager pm = ZeusPluginManager.getInstance();
        List<ZeusPlugin> plugins = pm.getPlugins();
        int activePlugins = 0;
        for (ZeusPlugin p : plugins) {
            if (pm.isEnabled(p)) activePlugins++;
        }
        items.add(UItem.asCustom(createHeroHeader(ctx, true, activePlugins, plugins.size(), activeCount)));

        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_PRIVACY, 0xFFFF8A2B, "ghost",
                "گوست مود و حریم خصوصی",
                "مخفی‌سازی تیک دوم، وضعیت آنلاین، تایپ و بازدید استوری و ویس"
        )));
        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_MEDIA, 0xFFEE5353, "shield",
                "مدیا، ضدحذف و ذخیره",
                "ذخیره مدیای تایمردار، بایپس محدودیت، ضدحذف ماندگار و تاریخچه ویرایش"
        )));
        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_PLUGINS, 0xFF8B5CF6, "bolt",
                "پلاگین‌های پایتون و داکیومنت (" + plugins.size() + ")",
                "افزودن کد پایتون، ایمپورت فایل .py و کپی داکیومنت برای هوش مصنوعی"
        )));
        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_PROFILE, 0xFF3B82F6, "profile",
                "اطلاعات پروفایل و استاکر",
                "نمایش آیدی عددی، کپی سریع، دیتاسنتر و سن اکانت"
        )));
        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_UI, 0xFF10B981, "diamond",
                "پرمیوم و رابط کاربری",
                "آنلاک پرمیوم لوکال، تأیید تماس، حذف تبلیغات و نوار استوری"
        )));
        items.add(UItem.asCustom(createCategoryCard(
                ctx, SECTION_DATA, 0xFF64748B, "gear",
                "مدیریت داده‌ها و بازنشانی",
                "همگام‌سازی با سرور، پاکسازی کش ضدحذف و بازگشت به پیش‌فرض"
        )));
        items.add(UItem.asShadow("Zeus Hybrid Messenger • طراحی شده در سبک Telegram Business"));
    }

    private View createHeroHeader(Context context, boolean subActive, int activePlugins, int totalPlugins, int activeCore) {
        FrameLayout root = new FrameLayout(context) {
            private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                bgPaint.setShader(new LinearGradient(
                        0, 0, 0, h,
                        new int[]{0xFF1A1F36, 0xFF161C28, Theme.getColor(Theme.key_windowBackgroundGray)},
                        new float[]{0f, 0.72f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);
                super.dispatchDraw(canvas);
            }
        };
        root.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(250)));

        StarParticlesView particlesView = new StarParticlesView(context);
        particlesView.drawable.useGradient = true;
        particlesView.drawable.useBlur = false;
        particlesView.drawable.forceMaxAlpha = true;
        particlesView.drawable.checkBounds = true;
        particlesView.drawable.init();
        root.addView(particlesView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        LinearLayout centerBox = new LinearLayout(context);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER_HORIZONTAL);
        centerBox.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(56), AndroidUtilities.dp(24), AndroidUtilities.dp(16));

        View badgeView = new View(context) {
            private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path boltPath = new Path();

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                circlePaint.setShader(new LinearGradient(0, 0, w, h, 0xFF9F7AEA, 0xFF5A67D8, Shader.TileMode.CLAMP));
                glowPaint.setColor(0x448B5CF6);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                float r = Math.min(cx, cy) - AndroidUtilities.dp(4);
                canvas.drawCircle(cx, cy, r + AndroidUtilities.dp(4), glowPaint);
                canvas.drawCircle(cx, cy, r, circlePaint);

                boltPaint.setColor(Color.WHITE);
                boltPaint.setStyle(Paint.Style.FILL);
                boltPath.reset();
                float s = r * 0.52f;
                boltPath.moveTo(cx + s * 0.15f, cy - s);
                boltPath.lineTo(cx - s * 0.65f, cy + s * 0.12f);
                boltPath.lineTo(cx - s * 0.05f, cy + s * 0.12f);
                boltPath.lineTo(cx - s * 0.2f, cy + s);
                boltPath.lineTo(cx + s * 0.65f, cy - s * 0.12f);
                boltPath.lineTo(cx + s * 0.05f, cy - s * 0.12f);
                boltPath.close();
                canvas.drawPath(boltPath, boltPaint);
            }
        };
        centerBox.addView(badgeView, LayoutHelper.createLinear(80, 80, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

        TextView titleTv = new TextView(context);
        titleTv.setText("Zeus Control Panel");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleTv.setTypeface(AndroidUtilities.bold());
        titleTv.setGravity(Gravity.CENTER);
        centerBox.addView(titleTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 6));

        TextView subTv = new TextView(context);
        subTv.setText(
                "اشتراک: " + (subActive ? "فعال ✅" : "غیرفعال ❌") +
                "  •  پلاگین‌ها: " + activePlugins + " از " + totalPlugins +
                "  •  هسته: " + activeCore + " از ۱۴"
        );
        subTv.setTextColor(0xFFD1D5DB);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        subTv.setGravity(Gravity.CENTER);
        centerBox.addView(subTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

        root.addView(centerBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        return root;
    }

    private View createCategoryCard(Context context, int targetSection, int iconColor, String iconType, String title, String subtitle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        row.setForeground(Theme.getSelectorDrawable(false));
        row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
        row.setOnClickListener(v -> presentFragment(new ZeusSettingsActivity(targetSection)));

        View iconBox = new View(context) {
            private final Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fgP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path p = new Path();
            private final RectF rf = new RectF();

            {
                bgP.setColor(iconColor);
                fgP.setColor(Color.WHITE);
                fgP.setStyle(Paint.Style.FILL);
                strokeP.setColor(Color.WHITE);
                strokeP.setStyle(Paint.Style.STROKE);
                strokeP.setStrokeCap(Paint.Cap.ROUND);
                strokeP.setStrokeJoin(Paint.Join.ROUND);
            }

            @Override
            protected void onDraw(Canvas c) {
                float w = getWidth();
                float h = getHeight();
                rf.set(0, 0, w, h);
                float cr = AndroidUtilities.dp(10);
                c.drawRoundRect(rf, cr, cr, bgP);

                float cx = w / 2f;
                float cy = h / 2f;
                float s = w * 0.28f;
                strokeP.setStrokeWidth(AndroidUtilities.dp(2));
                p.reset();

                switch (iconType) {
                    case "ghost":
                        p.moveTo(cx - s, cy + s * 0.85f);
                        p.lineTo(cx - s, cy - s * 0.2f);
                        p.cubicTo(cx - s, cy - s * 1.05f, cx + s, cy - s * 1.05f, cx + s, cy - s * 0.2f);
                        p.lineTo(cx + s, cy + s * 0.85f);
                        p.lineTo(cx + s * 0.5f, cy + s * 0.45f);
                        p.lineTo(cx, cy + s * 0.85f);
                        p.lineTo(cx - s * 0.5f, cy + s * 0.45f);
                        p.close();
                        c.drawPath(p, fgP);
                        fgP.setColor(iconColor);
                        c.drawCircle(cx - s * 0.36f, cy - s * 0.15f, s * 0.17f, fgP);
                        c.drawCircle(cx + s * 0.36f, cy - s * 0.15f, s * 0.17f, fgP);
                        fgP.setColor(Color.WHITE);
                        break;
                    case "shield":
                        p.moveTo(cx, cy - s * 0.95f);
                        p.lineTo(cx + s * 0.88f, cy - s * 0.55f);
                        p.lineTo(cx + s * 0.88f, cy + s * 0.05f);
                        p.cubicTo(cx + s * 0.88f, cy + s * 0.65f, cx, cy + s * 0.98f, cx, cy + s * 0.98f);
                        p.cubicTo(cx, cy + s * 0.98f, cx - s * 0.88f, cy + s * 0.65f, cx - s * 0.88f, cy + s * 0.05f);
                        p.lineTo(cx - s * 0.88f, cy - s * 0.55f);
                        p.close();
                        c.drawPath(p, strokeP);
                        c.drawLine(cx - s * 0.32f, cy + s * 0.02f, cx - s * 0.05f, cy + s * 0.3f, strokeP);
                        c.drawLine(cx - s * 0.05f, cy + s * 0.3f, cx + s * 0.38f, cy - s * 0.22f, strokeP);
                        break;
                    case "bolt":
                        p.moveTo(cx + s * 0.15f, cy - s);
                        p.lineTo(cx - s * 0.7f, cy + s * 0.12f);
                        p.lineTo(cx - s * 0.05f, cy + s * 0.12f);
                        p.lineTo(cx - s * 0.2f, cy + s);
                        p.lineTo(cx + s * 0.7f, cy - s * 0.12f);
                        p.lineTo(cx + s * 0.05f, cy - s * 0.12f);
                        p.close();
                        c.drawPath(p, fgP);
                        break;
                    case "profile":
                        c.drawCircle(cx, cy - s * 0.32f, s * 0.36f, strokeP);
                        rf.set(cx - s * 0.75f, cy + s * 0.18f, cx + s * 0.75f, cy + s * 1.1f);
                        c.drawArc(rf, 180, 180, false, strokeP);
                        break;
                    case "diamond":
                        p.moveTo(cx - s * 0.55f, cy - s * 0.65f);
                        p.lineTo(cx + s * 0.55f, cy - s * 0.65f);
                        p.lineTo(cx + s * 0.95f, cy - s * 0.1f);
                        p.lineTo(cx, cy + s * 0.85f);
                        p.lineTo(cx - s * 0.95f, cy - s * 0.1f);
                        p.close();
                        c.drawPath(p, strokeP);
                        c.drawLine(cx - s * 0.92f, cy - s * 0.1f, cx + s * 0.92f, cy - s * 0.1f, strokeP);
                        break;
                    default:
                        c.drawCircle(cx, cy, s * 0.42f, strokeP);
                        for (int a = 0; a < 8; a++) {
                            double ang = a * Math.PI / 4.0;
                            c.drawLine(
                                    (float) (cx + Math.cos(ang) * s * 0.58f),
                                    (float) (cy + Math.sin(ang) * s * 0.58f),
                                    (float) (cx + Math.cos(ang) * s * 0.92f),
                                    (float) (cy + Math.sin(ang) * s * 0.92f),
                                    strokeP
                            );
                        }
                        break;
                }
            }
        };

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subView = new TextView(context);
        subView.setText(subtitle);
        subView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subView.setMaxLines(2);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        TextView chevron = new TextView(context);
        chevron.setText(LocaleController.isRTL ? "‹" : "›");
        chevron.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText3));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        chevron.setGravity(Gravity.CENTER);

        if (LocaleController.isRTL) {
            row.addView(chevron, LayoutHelper.createLinear(20, LayoutHelper.WRAP_CONTENT, 0, 0, 10, 0));
            row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 14, 0));
            row.addView(iconBox, LayoutHelper.createLinear(36, 36));
        } else {
            row.addView(iconBox, LayoutHelper.createLinear(36, 36, 0, 0, 14, 0));
            row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            row.addView(chevron, LayoutHelper.createLinear(20, LayoutHelper.WRAP_CONTENT, 10, 0, 0, 0));
        }
        return row;
    }

    private void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id >= ID_PLUGIN_BASE && item.id < 9000) {
            int index = item.id - ID_PLUGIN_BASE;
            ZeusPluginManager pm = ZeusPluginManager.getInstance();
            List<ZeusPlugin> plugins = pm.getPlugins();
            if (index >= 0 && index < plugins.size()) {
                ZeusPlugin plugin = plugins.get(index);
                if (getParentActivity() != null) {
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle(plugin.getName())
                            .setMessage(plugin.getDescription())
                            .setPositiveButton(pm.isEnabled(plugin) ? "غیرفعال کردن" : "فعال کردن", (d, w) -> {
                                pm.setEnabled(currentAccount, plugin, !pm.isEnabled(plugin));
                                listView.adapter.update(true);
                            })
                            .setNegativeButton("حذف پلاگین", (d, w) -> {
                                ZeusPythonPluginEngine.removePlugin(plugin.getId());
                                listView.adapter.update(true);
                                BulletinFactory.of(this).createSuccessBulletin("پلاگین حذف شد").show();
                            })
                            .show();
                }
            }
            return;
        }
        switch (item.id) {
            case 9101: ZeusConfig.toggleBoostDownloadSpeed(); break;
            case 9102: ZeusConfig.toggleKeepBackgroundDownloads(); break;
            case 9201: {
                if (getParentActivity() != null) {
                    EditText et = new EditText(getParentActivity());
                    et.setHint("# id: my_plugin\n# name: پلاگین من\ndef on_outgoing_text(text, dialog_id):\n    return text");
                    et.setMinLines(6);
                    et.setTextSize(13);
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("افزودن پلاگین پایتون")
                            .setView(et)
                            .setPositiveButton("ذخیره و نصب", (d, w) -> {
                                ZeusPythonPluginEngine.CustomPlugin cp = ZeusPythonPluginEngine.addOrUpdateFromCode(et.getText().toString());
                                if (cp != null) {
                                    listView.adapter.update(true);
                                    BulletinFactory.of(this).createSuccessBulletin("پلاگین نصب شد: " + cp.getName()).show();
                                } else {
                                    BulletinFactory.of(this).createErrorBulletin("کد پلاگین خالی است").show();
                                }
                            })
                            .setNegativeButton("لغو", null)
                            .show();
                }
                return;
            }
            case 9202: {
                if (getParentActivity() != null) {
                    File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    File[] files = dl != null && dl.exists() ? dl.listFiles((dir, name) -> name.toLowerCase().endsWith(".py")) : null;
                    if (files == null || files.length == 0) {
                        BulletinFactory.of(this).createErrorBulletin("هیچ فایل .py در پوشه Download پیدا نشد").show();
                        return;
                    }
                    CharSequence[] names = new CharSequence[files.length];
                    for (int i = 0; i < files.length; i++) names[i] = files[i].getName();
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("انتخاب فایل پایتون (.py)")
                            .setItems(names, (d, which) -> {
                                try {
                                    ZeusPythonPluginEngine.CustomPlugin cp = ZeusPythonPluginEngine.importFromFile(files[which]);
                                    listView.adapter.update(true);
                                    BulletinFactory.of(this).createSuccessBulletin("نصب شد: " + (cp != null ? cp.getName() : "")).show();
                                } catch (Exception e) {
                                    BulletinFactory.of(this).createErrorBulletin("خطا در خواندن فایل").show();
                                }
                            })
                            .show();
                }
                return;
            }
            case 9203: {
                if (getParentActivity() != null) {
                    ClipboardManager cm = (ClipboardManager) getParentActivity().getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Zeus Plugin Docs", ZeusPythonPluginEngine.getAiDocsText()));
                        BulletinFactory.of(this).createSuccessBulletin("داکیومنت کامل کپی شد! به هوش مصنوعی بدهید").show();
                    }
                }
                return;
            }
            case 9205: {
                if (getParentActivity() != null) {
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("لاگ خطاهای پلاگین‌ها")
                            .setMessage(ZeusPythonPluginEngine.getPluginLogsText())
                            .setPositiveButton("بستن", null)
                            .setNegativeButton("پاک کردن لاگ", (d, w) -> ZeusPythonPluginEngine.clearPluginLogs())
                            .show();
                }
                return;
            }
            case 9204: {
                try {
                    File f = ZeusPythonPluginEngine.saveDocsToDownloads();
                    BulletinFactory.of(this).createSuccessBulletin("ذخیره شد: " + f.getName()).show();
                } catch (Exception e) {
                    BulletinFactory.of(this).createErrorBulletin("خطا در ذخیره فایل در Download").show();
                }
                return;
            }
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
            case ID_CONFIRM_CALLS: ZeusConfig.toggleConfirmCalls(); break;
            case ID_HIDE_STORIES: ZeusConfig.toggleHideStories(); break;
            case ID_HIDE_SPONSORED: ZeusConfig.toggleHideSponsored(); break;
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
