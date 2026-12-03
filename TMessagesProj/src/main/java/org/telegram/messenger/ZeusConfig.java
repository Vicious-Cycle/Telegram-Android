package org.telegram.messenger;

import android.content.Context;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ZeusConfig {
    private static final String PREFS_NAME = "zeusconfig";
    private static final String EDITS_PREFS = "zeus_edits";
    private static final String PROFILES_PREFS = "zeus_profiles";
    private static final String KEY_DELETED_SET = "deletedKeysSet";
    private static final int MAX_DELETED_PERSISTED = 2500;
    private static final int MAX_EDITS_PERSISTED = 500;

    public static boolean ghostMode = false;
    public static volatile boolean allowReadOnce = false;
    public static boolean ghostStories = true;
    public static boolean ghostVoice = true;
    public static boolean saveTimedMedia = true;
    public static boolean showDeletedMessages = true;
    public static boolean antiDeleteChat = true;
    public static boolean saveEditHistory = true;
    public static boolean bypassRestrictedMedia = true;
    public static boolean localPremium = true;
    public static boolean showProfileDetails = true;
    public static boolean trackProfileChanges = true;
    public static boolean confirmCalls = true;
    public static boolean hideStories = false;
    public static boolean hideSponsored = true;
    public static boolean boostDownloadSpeed = true;
    public static boolean keepBackgroundDownloads = true;
    public static boolean autoRecordCalls = true;
    private static final ConcurrentHashMap<String, Long> selfDeletedIds = new ConcurrentHashMap<>();
    private static final Set<Long> enabledAntiDeleteGroups = ConcurrentHashMap.newKeySet();

    private static final Set<String> deletedMessageKeys = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, String> editHistoryMap = new ConcurrentHashMap<>();
    private static boolean loaded = false;

    public static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return;
        }
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        ghostMode = prefs.getBoolean("ghostMode", false);
        ghostStories = prefs.getBoolean("ghostStories", true);
        ghostVoice = prefs.getBoolean("ghostVoice", true);
        saveTimedMedia = prefs.getBoolean("saveTimedMedia", true);
        showDeletedMessages = prefs.getBoolean("showDeletedMessages", true);
        antiDeleteChat = prefs.getBoolean("antiDeleteChat", true);
        saveEditHistory = prefs.getBoolean("saveEditHistory", true);
        autoRecordCalls = prefs.getBoolean("autoRecordCalls", true);
        bypassRestrictedMedia = prefs.getBoolean("bypassRestrictedMedia", true);
        localPremium = prefs.getBoolean("localPremium", true);
        showProfileDetails = prefs.getBoolean("showProfileDetails", true);
        trackProfileChanges = prefs.getBoolean("trackProfileChanges", true);
        confirmCalls = prefs.getBoolean("confirmCalls", true);
        hideStories = prefs.getBoolean("hideStories", false);
        hideSponsored = prefs.getBoolean("hideSponsored", true);
        boostDownloadSpeed = prefs.getBoolean("boostDownloadSpeed", true);
        keepBackgroundDownloads = prefs.getBoolean("keepBackgroundDownloads", true);

        Set<String> savedDeleted = prefs.getStringSet(KEY_DELETED_SET, null);
        if (savedDeleted != null) {
            deletedMessageKeys.addAll(savedDeleted);
        }

        SharedPreferences editPrefs = ctx.getSharedPreferences(EDITS_PREFS, Context.MODE_PRIVATE);
        for (String k : editPrefs.getAll().keySet()) {
            Object v = editPrefs.getAll().get(k);
            if (v instanceof String) {
                editHistoryMap.put(k, (String) v);
            }
        }
    }

    public static boolean isLocalPremium() {
        load();
        return localPremium;
    }

    public static void markMessagesDeleted(long channelId, ArrayList<Integer> ids) {
        if (ids == null || ids.isEmpty()) return;
        load();
        for (int i = 0; i < ids.size(); i++) {
            deletedMessageKeys.add(channelId + "_" + ids.get(i));
        }
        persistDeletedKeys();
    }

    private static void persistDeletedKeys() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        Set<String> copy = new HashSet<>(deletedMessageKeys);
        if (copy.size() > MAX_DELETED_PERSISTED) {
            Set<String> trimmed = new HashSet<>();
            int count = 0;
            for (String s : copy) {
                trimmed.add(s);
                if (++count >= MAX_DELETED_PERSISTED) break;
            }
            copy = trimmed;
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_DELETED_SET, copy)
                .apply();
    }

    public static boolean isMessageDeleted(MessageObject obj) {
        if (obj == null || obj.isOutOwner()) return false;
        load();
        if (obj.deleted) return true;
        long channelId = obj.messageOwner != null && obj.messageOwner.peer_id != null ? obj.messageOwner.peer_id.channel_id : 0;
        return deletedMessageKeys.contains(channelId + "_" + obj.getId());
    }

    public static void recordEdit(long dialogId, int msgId, String oldText, String newText) {
        load();
        if (!saveEditHistory || TextUtils.isEmpty(oldText) || TextUtils.equals(oldText, newText)) {
            return;
        }
        String key = dialogId + "_" + msgId;
        String existing = editHistoryMap.get(key);
        String updated = TextUtils.isEmpty(existing) ? oldText : (existing + "\n---\n" + oldText);
        if (updated.length() > 2000) {
            updated = updated.substring(updated.length() - 2000);
        }
        editHistoryMap.put(key, updated);
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            SharedPreferences sp = ctx.getSharedPreferences(EDITS_PREFS, Context.MODE_PRIVATE);
            if (sp.getAll().size() > MAX_EDITS_PERSISTED) {
                sp.edit().clear().apply();
            }
            sp.edit().putString(key, updated).apply();
        }
    }

    public static boolean hasEditHistory(MessageObject obj) {
        if (obj == null) return false;
        load();
        String key = obj.getDialogId() + "_" + obj.getId();
        return editHistoryMap.containsKey(key);
    }

    public static String getEditHistory(MessageObject obj) {
        if (obj == null) return null;
        load();
        return editHistoryMap.get(obj.getDialogId() + "_" + obj.getId());
    }

    public static String estimateAccountAge(long userId) {
        if (userId <= 0) return "";
        if (userId < 100_000_000L) return "2013–2015";
        if (userId < 300_000_000L) return "2016–2017";
        if (userId < 600_000_000L) return "2018";
        if (userId < 1_000_000_000L) return "2019–2020";
        if (userId < 2_000_000_000L) return "2021";
        if (userId < 5_500_000_000L) return "2022–2023";
        if (userId < 7_000_000_000L) return "2024";
        return "2025+";
    }

    public static String buildProfileDetails(TLRPC.User user, TLRPC.UserFull userFull) {
        if (user == null) return "";
        load();
        StringBuilder sb = new StringBuilder();
        sb.append("ID: ").append(user.id);
        if (user.photo != null && user.photo.dc_id > 0) {
            sb.append("  •  DC").append(user.photo.dc_id);
        }
        String age = estimateAccountAge(user.id);
        if (!TextUtils.isEmpty(age)) {
            sb.append("  •  ~").append(age);
        }
        if (trackProfileChanges) {
            String changes = trackAndGetChanges(user, userFull);
            if (!TextUtils.isEmpty(changes)) {
                sb.append("\n").append(changes);
            }
        }
        return sb.toString();
    }

    private static String trackAndGetChanges(TLRPC.User user, TLRPC.UserFull userFull) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null || user == null) return "";
        SharedPreferences sp = ctx.getSharedPreferences(PROFILES_PREFS, Context.MODE_PRIVATE);
        String idKey = String.valueOf(user.id);
        String name = ((user.first_name != null ? user.first_name : "") + " " + (user.last_name != null ? user.last_name : "")).trim();
        String username = user.username != null ? user.username : "";
        String bio = userFull != null && userFull.about != null ? userFull.about : "";

        String prevName = sp.getString(idKey + "_name", null);
        String prevUser = sp.getString(idKey + "_user", null);
        String prevBio = sp.getString(idKey + "_bio", null);

        StringBuilder diff = new StringBuilder();
        if (prevName != null && !TextUtils.equals(prevName, name)) {
            diff.append("نام قبلی: ").append(prevName);
        }
        if (prevUser != null && !TextUtils.equals(prevUser, username)) {
            if (diff.length() > 0) diff.append(" | ");
            diff.append("یوزرنیم قبلی: @").append(prevUser.isEmpty() ? "—" : prevUser);
        }
        if (prevBio != null && userFull != null && !TextUtils.equals(prevBio, bio)) {
            if (diff.length() > 0) diff.append("\n");
            diff.append("بیوی قبلی: ").append(prevBio.isEmpty() ? "—" : prevBio);
        }

        SharedPreferences.Editor ed = sp.edit();
        ed.putString(idKey + "_name", name);
        ed.putString(idKey + "_user", username);
        if (userFull != null) {
            ed.putString(idKey + "_bio", bio);
        }
        ed.apply();
        return diff.toString();
    }


    public static int saveMediaToZeusFolder(Context context, int currentAccount, MessageObject msg) {
        if (context == null || msg == null || msg.messageOwner == null) return 0;
        File src = FileLoader.getInstance(currentAccount).getPathToMessage(msg.messageOwner);
        if (src == null || !src.exists() || src.length() == 0) {
            TLRPC.MessageMedia media = MessageObject.getMedia(msg.messageOwner);
            if (media != null && media.document != null) {
                FileLoader.getInstance(currentAccount).loadFile(media.document, msg, FileLoader.PRIORITY_HIGH, 1);
                return -1;
            } else if (media != null && media.photo != null && media.photo.sizes != null && !media.photo.sizes.isEmpty()) {
                TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, AndroidUtilities.getPhotoSize());
                if (size != null) {
                    FileLoader.getInstance(currentAccount).loadFile(ImageLocation.getForPhoto(size, media.photo), msg, null, FileLoader.PRIORITY_HIGH, 1);
                    return -1;
                }
            }
            return 0;
        }

        boolean isVoice = msg.isVoice();
        boolean isVideo = !isVoice && (msg.isVideo() || msg.isRoundVideo());
        String ext = isVoice ? ".ogg" : (isVideo ? ".mp4" : ".jpg");
        String mime = isVoice ? "audio/ogg" : (isVideo ? "video/mp4" : "image/jpeg");
        String fileName = "Zeus_" + System.currentTimeMillis() + ext;

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                String baseDir = isVoice ? Environment.DIRECTORY_MUSIC : (isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/Zeus Messenger");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri collection = isVoice ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : (isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                Uri uri = context.getContentResolver().insert(collection, values);
                if (uri == null) return 0;
                try (InputStream in = new FileInputStream(src); OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                    if (out == null) return 0;
                    byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                }
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(uri, values, null, null);
            } else {
                String baseDir = isVoice ? Environment.DIRECTORY_MUSIC : (isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES);
                File dir = new File(Environment.getExternalStoragePublicDirectory(baseDir), "Zeus Messenger");
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, fileName);
                try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                }
                if (!isVoice) {
                    AndroidUtilities.addMediaToGallery(outFile.getAbsolutePath());
                }
            }

            // Also save a copy to Saved Messages
            long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
            if (selfId != 0) {
                String path = src.getAbsolutePath();
                AndroidUtilities.runOnUIThread(() -> {
                    if (isVoice) {
                        SendMessagesHelper.prepareSendingDocument(AccountInstance.getInstance(currentAccount), path, path, null, null, mime, selfId, null, null, null, null, null, true, 0, null, null, 0, false);
                    } else if (isVideo) {
                        SendMessagesHelper.prepareSendingVideo(AccountInstance.getInstance(currentAccount), path, null, null, null, selfId, null, null, null, null, null, 0, null, true, 0, 0, false, false, null, null, 0, 0);
                    } else {
                        SendMessagesHelper.prepareSendingPhoto(AccountInstance.getInstance(currentAccount), path, null, selfId, null, null, null, null, null, null, null, 0, null, true, 0, 0, null);
                    }
                });
            }
            return 1;
        } catch (Exception e) {
            FileLog.e(e);
            return 0;
        }
    }

    public static void clearLocalTrackers() {
        deletedMessageKeys.clear();
        editHistoryMap.clear();
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_DELETED_SET).apply();
            ctx.getSharedPreferences(EDITS_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
            ctx.getSharedPreferences(PROFILES_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        }
    }

    public static void resetDefaults() {
        ghostMode = false;
        ghostStories = true;
        ghostVoice = true;
        saveTimedMedia = true;
        showDeletedMessages = true;
        antiDeleteChat = true;
        saveEditHistory = true;
        autoRecordCalls = true;
        bypassRestrictedMedia = true;
        localPremium = true;
        showProfileDetails = true;
        trackProfileChanges = true;
        confirmCalls = true;
        hideStories = false;
        hideSponsored = true;
        boostDownloadSpeed = true;
        keepBackgroundDownloads = true;
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply();
        }
    }

    public static void toggleGhostMode() { load(); ghostMode = !ghostMode; save("ghostMode", ghostMode); }
    public static void toggleGhostStories() { load(); ghostStories = !ghostStories; save("ghostStories", ghostStories); }
    public static void toggleGhostVoice() { load(); ghostVoice = !ghostVoice; save("ghostVoice", ghostVoice); }
    public static void toggleSaveTimedMedia() { load(); saveTimedMedia = !saveTimedMedia; save("saveTimedMedia", saveTimedMedia); }
    public static void toggleShowDeletedMessages() { load(); showDeletedMessages = !showDeletedMessages; save("showDeletedMessages", showDeletedMessages); }
    public static void toggleAntiDeleteChat() { load(); antiDeleteChat = !antiDeleteChat; save("antiDeleteChat", antiDeleteChat); }
    public static void toggleSaveEditHistory() { load(); saveEditHistory = !saveEditHistory; save("saveEditHistory", saveEditHistory); }
    public static void toggleAutoRecordCalls() { load(); autoRecordCalls = !autoRecordCalls; save("autoRecordCalls", autoRecordCalls); }
    public static void toggleBypassRestrictedMedia() { load(); bypassRestrictedMedia = !bypassRestrictedMedia; save("bypassRestrictedMedia", bypassRestrictedMedia); }
    public static void toggleLocalPremium() { load(); localPremium = !localPremium; save("localPremium", localPremium); }
    public static void toggleShowProfileDetails() { load(); showProfileDetails = !showProfileDetails; save("showProfileDetails", showProfileDetails); }
    public static void toggleTrackProfileChanges() { load(); trackProfileChanges = !trackProfileChanges; save("trackProfileChanges", trackProfileChanges); }
    public static void toggleConfirmCalls() { load(); confirmCalls = !confirmCalls; save("confirmCalls", confirmCalls); }
    public static void toggleHideStories() { load(); hideStories = !hideStories; save("hideStories", hideStories); }
    public static void toggleHideSponsored() { load(); hideSponsored = !hideSponsored; save("hideSponsored", hideSponsored); }
    public static void toggleBoostDownloadSpeed() { load(); boostDownloadSpeed = !boostDownloadSpeed; save("boostDownloadSpeed", boostDownloadSpeed); }
    public static void toggleKeepBackgroundDownloads() { load(); keepBackgroundDownloads = !keepBackgroundDownloads; save("keepBackgroundDownloads", keepBackgroundDownloads); }

    public static void recordSelfDeleted(long dialogId, long channelId, ArrayList<Integer> ids) {
        if (ids == null || ids.isEmpty()) return;
        load();
        long now = System.currentTimeMillis();
        if (selfDeletedIds.size() > 1000) {
            selfDeletedIds.clear();
        }
        boolean changed = false;
        for (int i = 0; i < ids.size(); i++) {
            Integer id = ids.get(i);
            if (id != null) {
                selfDeletedIds.put(dialogId + "_" + id, now);
                selfDeletedIds.put("0_" + id, now);
                if (deletedMessageKeys.remove(channelId + "_" + id)) changed = true;
                if (deletedMessageKeys.remove("0_" + id)) changed = true;
            }
        }
        if (changed) {
            persistDeletedKeys();
        }
    }

    public static boolean toggleChatAntiDelete(long dialogId) {
        long key = -Math.abs(dialogId);
        if (enabledAntiDeleteGroups.contains(key)) {
            enabledAntiDeleteGroups.remove(key);
            return false;
        } else {
            enabledAntiDeleteGroups.add(key);
            return true;
        }
    }

    public static boolean isChatAntiDeleteEnabled(long dialogId) {
        if (dialogId > 0) {
            return true;
        }
        return enabledAntiDeleteGroups.contains(dialogId) || enabledAntiDeleteGroups.contains(-Math.abs(dialogId));
    }

    public static void clearChatTrackers(long channelId, long dialogId) {
        load();
        String chPrefix = channelId + "_";
        String dPrefix = dialogId + "_";
        deletedMessageKeys.removeIf(k -> k.startsWith(chPrefix) || k.startsWith("0_"));
        editHistoryMap.keySet().removeIf(k -> k.startsWith(dPrefix));
        persistDeletedKeys();
    }

    public static boolean isSelfDeleted(long dialogId, int msgId) {
        Long ts = selfDeletedIds.get(dialogId + "_" + msgId);
        if (ts == null) {
            ts = selfDeletedIds.get("0_" + msgId);
        }
        return ts != null && (System.currentTimeMillis() - ts) < 300000L;
    }

    private static void save(String key, boolean value) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(key, value).apply();
    }
}
