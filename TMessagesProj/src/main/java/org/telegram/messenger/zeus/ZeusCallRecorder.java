package org.telegram.messenger.zeus;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.ZeusConfig;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Records incoming call/video-call audio to a WAV file and sends it to Saved Messages when the call ends.
 */
public class ZeusCallRecorder {

    private static final Object LOCK = new Object();
    private static volatile boolean recording = false;
    private static RandomAccessFile wavFile;
    private static File outputFile;
    private static long dataBytes = 0;
    private static int sampleRate = 48000;
    private static int channels = 1;
    private static int activeAccount = 0;
    private static String activePeerName = "";

    public static void startRecording(int account, String peerName) {
        ZeusConfig.load();
        if (!ZeusConfig.autoRecordCalls) {
            return;
        }
        synchronized (LOCK) {
            if (recording) {
                return;
            }
            try {
                File dir = new File(ApplicationLoader.getFilesDirFixed(), "zeus_recordings");
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                outputFile = new File(dir, "call_" + ts + ".wav");
                wavFile = new RandomAccessFile(outputFile, "rw");
                wavFile.write(new byte[44]); // placeholder WAV header
                dataBytes = 0;
                sampleRate = 48000;
                channels = 1;
                activeAccount = account;
                activePeerName = peerName != null ? peerName : "";
                recording = true;
            } catch (Throwable t) {
                FileLog.e("ZeusCallRecorder startRecording error", t);
                closeQuietly();
                recording = false;
            }
        }
    }

    public static void onRemoteAudio(ByteBuffer buf, int bytesCount, int rate, int ch) {
        if (!recording || buf == null || bytesCount <= 0) {
            return;
        }
        synchronized (LOCK) {
            if (!recording || wavFile == null) {
                return;
            }
            try {
                if (rate > 0) sampleRate = rate;
                if (ch > 0) channels = ch;
                byte[] tmp = new byte[bytesCount];
                int oldPos = buf.position();
                buf.position(0);
                buf.get(tmp, 0, bytesCount);
                buf.position(oldPos);
                wavFile.write(tmp, 0, bytesCount);
                dataBytes += bytesCount;
            } catch (Throwable t) {
                FileLog.e("ZeusCallRecorder onRemoteAudio error", t);
            }
        }
    }

    public static void stopAndSend() {
        final File fileToSend;
        final int account;
        final String peer;
        final long recordedBytes;

        synchronized (LOCK) {
            if (!recording) {
                return;
            }
            recording = false;
            recordedBytes = dataBytes;
            fileToSend = outputFile;
            account = activeAccount;
            peer = activePeerName;
            try {
                if (wavFile != null && recordedBytes > 0) {
                    writeWavHeader(wavFile, recordedBytes, sampleRate, channels);
                }
            } catch (Throwable t) {
                FileLog.e("ZeusCallRecorder writeWavHeader error", t);
            } finally {
                closeQuietly();
            }
            outputFile = null;
            dataBytes = 0;
        }

        if (fileToSend == null || !fileToSend.exists() || recordedBytes <= 0) {
            if (fileToSend != null && fileToSend.exists()) {
                fileToSend.delete();
            }
            return;
        }

        saveToDownloads(fileToSend);

        AndroidUtilities.runOnUIThread(() -> {
            try {
                long selfId = UserConfig.getInstance(account).getClientUserId();
                if (selfId == 0) {
                    return;
                }
                ArrayList<String> paths = new ArrayList<>();
                paths.add(fileToSend.getAbsolutePath());
                ArrayList<String> originalPaths = new ArrayList<>();
                originalPaths.add(fileToSend.getAbsolutePath());
                String caption = peer.isEmpty() ? "📞 ضبط تماس" : ("📞 ضبط تماس (" + peer + ")");
                SendMessagesHelper.prepareSendingDocuments(
                        AccountInstance.getInstance(account),
                        paths,
                        originalPaths,
                        null,
                        caption,
                        "audio/wav",
                        selfId,
                        null,
                        null,
                        null,
                        null,
                        null,
                        true,
                        0,
                        null,
                        null,
                        0,
                        false,
                        0
                );
            } catch (Throwable t) {
                FileLog.e("ZeusCallRecorder send error", t);
            }
        });
    }

    private static void saveToDownloads(File src) {
        try {
            android.content.Context ctx = org.telegram.messenger.ApplicationLoader.applicationContext;
            if (ctx == null || src == null || !src.exists()) return;
            String fileName = src.getName();
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "audio/wav");
                values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Zeus Messenger/Call Recordings");
                values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                android.net.Uri uri = ctx.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) return;
                try (java.io.InputStream in = new java.io.FileInputStream(src); java.io.OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                    if (out == null) return;
                    byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                }
                values.clear();
                values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, values, null, null);
            } else {
                File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "Zeus Messenger/Call Recordings");
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, fileName);
                try (java.io.InputStream in = new java.io.FileInputStream(src); java.io.OutputStream out = new java.io.FileOutputStream(outFile)) {
                    byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                }
            }
        } catch (Throwable t) {
            FileLog.e("ZeusCallRecorder saveToDownloads error", t);
        }
    }

    private static void writeWavHeader(RandomAccessFile out, long totalAudioLen, int rate, int ch) throws Exception {
        long totalDataLen = totalAudioLen + 36;
        long byteRate = (long) rate * ch * 2;
        byte[] header = new byte[44];
        header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
        header[4] = (byte) (totalDataLen & 0xff);
        header[5] = (byte) ((totalDataLen >> 8) & 0xff);
        header[6] = (byte) ((totalDataLen >> 16) & 0xff);
        header[7] = (byte) ((totalDataLen >> 24) & 0xff);
        header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
        header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
        header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0;
        header[20] = 1; header[21] = 0;
        header[22] = (byte) ch; header[23] = 0;
        header[24] = (byte) (rate & 0xff);
        header[25] = (byte) ((rate >> 8) & 0xff);
        header[26] = (byte) ((rate >> 16) & 0xff);
        header[27] = (byte) ((rate >> 24) & 0xff);
        header[28] = (byte) (byteRate & 0xff);
        header[29] = (byte) ((byteRate >> 8) & 0xff);
        header[30] = (byte) ((byteRate >> 16) & 0xff);
        header[31] = (byte) ((byteRate >> 24) & 0xff);
        header[32] = (byte) (ch * 2); header[33] = 0;
        header[34] = 16; header[35] = 0;
        header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
        header[40] = (byte) (totalAudioLen & 0xff);
        header[41] = (byte) ((totalAudioLen >> 8) & 0xff);
        header[42] = (byte) ((totalAudioLen >> 16) & 0xff);
        header[43] = (byte) ((totalAudioLen >> 24) & 0xff);
        out.seek(0);
        out.write(header, 0, 44);
    }

    private static void closeQuietly() {
        if (wavFile != null) {
            try {
                wavFile.close();
            } catch (Throwable ignored) {}
            wavFile = null;
        }
    }
}
