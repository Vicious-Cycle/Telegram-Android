package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.ZeusConfig;

public class AntiDeletePlugin implements ZeusPlugin {
    @Override public String getId() { return "anti_delete"; }
    @Override public String getName() { return "ضد حذف (Anti Delete)"; }
    @Override public String getDescription() { return "جلوگیری از حذف شدن پیام‌های طرف مقابل در چت"; }
    @Override public String getVersion() { return "1.0"; }
    @Override public boolean isEnabledByDefault() { return true; }

    @Override
    public void onEnable(int currentAccount) {
        ZeusConfig.antiDelete = true;
        ZeusConfig.save();
    }

    @Override
    public void onDisable(int currentAccount) {
        ZeusConfig.antiDelete = false;
        ZeusConfig.save();
    }
}
