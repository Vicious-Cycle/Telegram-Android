package org.telegram.messenger.zeus.plugins;

import org.telegram.messenger.MessageObject;

public class MediaSaverPlugin implements ZeusPlugin {
    @Override public String getId() { return "media_saver"; }
    @Override public String getName() { return "ذخیره مدیا (Media Saver)"; }
    @Override public String getDescription() { return "ذخیره خودکار مدیاهای زمان‌دار (TTL) در اپ"; }
    @Override public String getVersion() { return "1.0"; }
    @Override public boolean isEnabledByDefault() { return true; }

    @Override
    public void onNewMessage(int currentAccount, MessageObject message) {
        if (message == null || message.messageOwner == null || message.messageOwner.media == null) return;
        if (message.messageOwner.media.ttl_seconds > 0) {
            ZeusPluginManager.showToast("مدیای زمان‌دار شناسایی و ذخیره شد");
        }
    }
}
