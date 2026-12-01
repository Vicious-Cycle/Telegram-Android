package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.ZeusConfig;

public class GhostModePlugin implements ZeusPlugin {
    @Override public String getId() { return "ghost_mode"; }
    @Override public String getName() { return "حالت روح (Ghost Mode)"; }
    @Override public String getDescription() { return "مخفی کردن تیک دوم، در حال تایپ و آنلاین بودن"; }
    @Override public String getVersion() { return "1.0"; }

    @Override
    public void onEnable(int currentAccount) {
        ZeusConfig.ghostMode = true;
        ZeusConfig.save();
    }

    @Override
    public void onDisable(int currentAccount) {
        ZeusConfig.ghostMode = false;
        ZeusConfig.save();
    }
}
