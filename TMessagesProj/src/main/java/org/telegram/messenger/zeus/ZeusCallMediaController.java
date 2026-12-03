package org.telegram.messenger.zeus;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.Instance;
import org.telegram.messenger.voip.VoIPService;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Privacy-first, high-quality Photo, Video, and Music streamer for 1-on-1 & Group Calls.
 * Guarantees zero accidental mic/camera leak when media mode is active or stopped.
 */
public class ZeusCallMediaController {

    private static void showToast(String text) {
        if (text == null) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    public static final int MODE_NONE = 0;
    public static final int MODE_AUDIO = 1;
    public static final int MODE_PHOTO = 2;
    public static final int MODE_VIDEO = 3;

    private static volatile int currentMode = MODE_NONE;
    private static volatile String mediaPath = null;
    private static volatile boolean paused = false;
    private static volatile boolean mixMicWithMusic = false; // false = hard-lock real mic!
    private static volatile boolean localMonitor = false;
    private static volatile float musicVolume = 1.0f;
    private static volatile long lastWebRtcHookTime = 0L;

    private static final int RING_CAPACITY = 48000 * 4;
    private static final short[] pcmRing = new short[RING_CAPACITY];
    private static int ringReadPos = 0;
    private static int ringWritePos = 0;
    private static int ringAvailable = 0;
    private static final Object ringLock = new Object();

    private static volatile int targetSampleRate = 48000;
    private static volatile int targetChannels = 1;
    private static volatile boolean audioDecoderRunning = false;
    private static Thread audioDecoderThread;
    private static AudioTrack monitorTrack;

    private static volatile Surface videoSurface;
    private static volatile int videoWidth = 1280;
    private static volatile int videoHeight = 720;
    private static MediaPlayer mediaPlayer;
    private static HandlerThread photoRenderThread;
    private static Handler photoRenderHandler;
    private static volatile boolean photoRenderRunning = false;

    public static boolean isActive() {
        return currentMode != MODE_NONE;
    }

    public static int getCurrentMode() {
        return currentMode;
    }

    public static String getMediaName() {
        if (mediaPath == null) return "هیچ فایلی انتخاب نشده";
        return new File(mediaPath).getName();
    }

    public static boolean isPaused() {
        return paused;
    }

    public static void setPaused(boolean p) {
        paused = p;
        if (mediaPlayer != null) {
            try {
                if (p && mediaPlayer.isPlaying()) mediaPlayer.pause();
                else if (!p && !mediaPlayer.isPlaying()) mediaPlayer.start();
            } catch (Throwable ignored) {}
        }
    }

    public static boolean hasVideoOrPhoto() {
        return currentMode == MODE_PHOTO || currentMode == MODE_VIDEO;
    }

    public static boolean isAudioMode() {
        return currentMode == MODE_AUDIO || currentMode == MODE_VIDEO;
    }

    public static boolean isAudioPlaying() {
        return !paused && audioDecoderRunning && isAudioMode();
    }

    public static boolean isWebRtcHookAlive() {
        return (System.currentTimeMillis() - lastWebRtcHookTime) < 2000L;
    }

    public static void setMixMicWithMusic(boolean mix) {
        mixMicWithMusic = mix;
    }

    public static boolean isMixMicWithMusic() {
        return mixMicWithMusic;
    }

    public static void setLocalMonitor(boolean monitor) {
        localMonitor = monitor;
        if (!monitor) {
            stopMonitorTrack();
        }
    }

    public static boolean isLocalMonitor() {
        return localMonitor;
    }

    public static void setMusicVolume(float vol) {
        musicVolume = Math.max(0f, Math.min(1.5f, vol));
    }

    public static float getMusicVolume() {
        return musicVolume;
    }

    public static void startAudio(String path) {
        stopInternal(false);
        if (path == null) return;
        mediaPath = path;
        paused = false;
        currentMode = MODE_AUDIO;
        unmuteCallMic();
        startAudioDecoder(path);
    }

    public static void startPhoto(String path) {
        stopInternal(false);
        if (path == null) return;
        mediaPath = path;
        paused = false;
        currentMode = MODE_PHOTO;
        activateCallVideo();
    }

    public static void startVideo(String path) {
        stopInternal(false);
        if (path == null) return;
        mediaPath = path;
        paused = false;
        currentMode = MODE_VIDEO;
        unmuteCallMic();
        startAudioDecoder(path);
        activateCallVideo();
    }

    public static void stop() {
        stopInternal(true);
    }

    private static void stopInternal(boolean muteMicAfterStop) {
        int prevMode = currentMode;
        currentMode = MODE_NONE;
        paused = false;
        mediaPath = null;
        stopAudioDecoder();
        stopMonitorTrack();
        detachVideoSurface();
        AndroidUtilities.runOnUIThread(() -> {
            VoIPService svc = VoIPService.getSharedInstance();
            if (svc != null) {
                if (prevMode == MODE_PHOTO || prevMode == MODE_VIDEO) {
                    svc.setVideoState(false, Instance.VIDEO_STATE_INACTIVE);
                }
                if (muteMicAfterStop && !mixMicWithMusic) {
                    // Privacy safety: auto-mute real mic when playback stops so voice never leaks
                    svc.setMicMute(true, false, false);
                }
            }
        });
    }

    private static void unmuteCallMic() {
        AndroidUtilities.runOnUIThread(() -> {
            VoIPService svc = VoIPService.getSharedInstance();
            if (svc != null && svc.isMicMute()) {
                svc.setMicMute(false, false, false);
            }
        });
    }

    private static void activateCallVideo() {
        AndroidUtilities.runOnUIThread(() -> {
            VoIPService svc = VoIPService.getSharedInstance();
            if (svc != null) {
                svc.setVideoState(false, Instance.VIDEO_STATE_ACTIVE);
            }
        });
    }

    // --- Called from WebRtcAudioRecord.AudioRecordThread ---

    public static void mixOrReplaceAudio(ByteBuffer byteBuffer, int bytesRead, int sampleRate, int channels) {
        lastWebRtcHookTime = System.currentTimeMillis();
        if (!isAudioMode() || byteBuffer == null || bytesRead <= 0) {
            return;
        }
        if (sampleRate > 0) targetSampleRate = sampleRate;
        if (channels > 0) targetChannels = channels;

        byteBuffer.order(ByteOrder.LITTLE_ENDIAN);
        int samplesNeeded = bytesRead / 2;

        // Privacy lock: if real mic is NOT mixed, zero out mic buffer first so real voice NEVER leaks even while paused/buffering
        if (!mixMicWithMusic) {
            for (int i = 0; i < samplesNeeded; i++) {
                byteBuffer.putShort(i * 2, (short) 0);
            }
        }

        if (paused || !audioDecoderRunning) {
            return;
        }

        short[] musicBuf = new short[samplesNeeded];
        int got = readRing(musicBuf, samplesNeeded);
        if (got <= 0) {
            return;
        }

        for (int i = 0; i < got; i++) {
            int offset = i * 2;
            short musicSample = (short) Math.max(-32768, Math.min(32767, Math.round(musicBuf[i] * musicVolume)));
            if (mixMicWithMusic) {
                short micSample = byteBuffer.getShort(offset);
                int mixed = micSample + musicSample;
                if (mixed > 32767) mixed = 32767;
                if (mixed < -32768) mixed = -32768;
                byteBuffer.putShort(offset, (short) mixed);
            } else {
                byteBuffer.putShort(offset, musicSample);
            }
        }

        if (localMonitor) {
            writeMonitor(musicBuf, got, targetSampleRate, targetChannels);
        }
    }

    private static void writeMonitor(short[] samples, int count, int rate, int ch) {
        try {
            if (monitorTrack == null) {
                int chMask = ch == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
                int minBuf = AudioTrack.getMinBufferSize(rate, chMask, AudioFormat.ENCODING_PCM_16BIT);
                monitorTrack = new AudioTrack(
                        new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        new AudioFormat.Builder()
                                .setSampleRate(rate)
                                .setChannelMask(chMask)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build(),
                        Math.max(minBuf, count * 4),
                        AudioTrack.MODE_STREAM,
                        AudioManager.AUDIO_SESSION_ID_GENERATE
                );
                monitorTrack.play();
            }
            monitorTrack.write(samples, 0, count);
        } catch (Throwable ignored) {}
    }

    private static void stopMonitorTrack() {
        if (monitorTrack != null) {
            try {
                monitorTrack.stop();
                monitorTrack.release();
            } catch (Throwable ignored) {}
            monitorTrack = null;
        }
    }

    private static void writeRing(short[] samples, int count) {
        synchronized (ringLock) {
            for (int i = 0; i < count; i++) {
                if (ringAvailable == RING_CAPACITY) {
                    ringReadPos = (ringReadPos + 1) % RING_CAPACITY;
                    ringAvailable--;
                }
                pcmRing[ringWritePos] = samples[i];
                ringWritePos = (ringWritePos + 1) % RING_CAPACITY;
                ringAvailable++;
            }
        }
    }

    private static int readRing(short[] dst, int count) {
        synchronized (ringLock) {
            int toRead = Math.min(count, ringAvailable);
            for (int i = 0; i < toRead; i++) {
                dst[i] = pcmRing[ringReadPos];
                ringReadPos = (ringReadPos + 1) % RING_CAPACITY;
            }
            ringAvailable -= toRead;
            return toRead;
        }
    }

    private static void clearRing() {
        synchronized (ringLock) {
            ringReadPos = 0;
            ringWritePos = 0;
            ringAvailable = 0;
        }
    }

    private static void startAudioDecoder(String path) {
        stopAudioDecoder();
        clearRing();
        audioDecoderRunning = true;
        audioDecoderThread = new Thread(() -> {
            while (audioDecoderRunning && path.equals(mediaPath)) {
                decodeAudioOnce(path);
                if (!audioDecoderRunning || !path.equals(mediaPath)) break;
            }
        }, "ZeusCallAudioDecoder");
        audioDecoderThread.start();
    }

    private static void stopAudioDecoder() {
        audioDecoderRunning = false;
        if (audioDecoderThread != null) {
            audioDecoderThread.interrupt();
            audioDecoderThread = null;
        }
        clearRing();
    }

    private static void decodeAudioOnce(String path) {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(path);
            int audioTrack = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    format = f;
                    break;
                }
            }
            if (audioTrack < 0 || format == null) {
                audioDecoderRunning = false;
                showToast("تراک صوتی قابل پخش در این فایل پیدا نشد");
                return;
            }
            extractor.selectTrack(audioTrack);
            String mime = format.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            int srcSampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int srcChannels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean sawInputEOS = false;
            boolean sawOutputEOS = false;

            while (!sawOutputEOS && audioDecoderRunning && path.equals(mediaPath)) {
                if (paused) {
                    try { Thread.sleep(30); } catch (InterruptedException e) { break; }
                    continue;
                }
                synchronized (ringLock) {
                    if (ringAvailable > RING_CAPACITY / 2) {
                        try { Thread.sleep(15); } catch (InterruptedException e) { break; }
                        continue;
                    }
                }

                if (!sawInputEOS) {
                    int inIndex = codec.dequeueInputBuffer(5000);
                    if (inIndex >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIndex);
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            sawInputEOS = true;
                        } else {
                            codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }

                int outIndex = codec.dequeueOutputBuffer(info, 5000);
                if (outIndex >= 0) {
                    ByteBuffer outBuf = codec.getOutputBuffer(outIndex);
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        outBuf.order(ByteOrder.LITTLE_ENDIAN);
                        int numSrcShorts = info.size / 2;
                        short[] srcShorts = new short[numSrcShorts];
                        outBuf.asShortBuffer().get(srcShorts);
                        pushResampled(srcShorts, numSrcShorts, srcSampleRate, srcChannels, targetSampleRate, targetChannels);
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true;
                    }
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = codec.getOutputFormat();
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcSampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        srcChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                }
            }
        } catch (Throwable t) {
            FileLog.e("ZeusCallMediaController decodeAudioOnce error", t);
            audioDecoderRunning = false;
            showToast("خطا در کدگشایی صدا: " + (t.getMessage() != null ? t.getMessage() : "فرمت پشتیبانی نشد"));
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                    codec.release();
                } catch (Throwable ignored) {}
            }
            try {
                extractor.release();
            } catch (Throwable ignored) {}
        }
    }

    private static void pushResampled(short[] src, int srcShortsLen, int srcRate, int srcCh, int dstRate, int dstCh) {
        if (srcCh <= 0) srcCh = 1;
        if (dstCh <= 0) dstCh = 1;
        int srcFrames = srcShortsLen / srcCh;
        if (srcFrames <= 0) return;
        int dstFrames = (int) Math.max(1, Math.round((double) srcFrames * dstRate / srcRate));
        short[] dst = new short[dstFrames * dstCh];
        double ratio = (double) srcFrames / dstFrames;
        for (int f = 0; f < dstFrames; f++) {
            int sFrame = Math.min(srcFrames - 1, (int) (f * ratio));
            int sIdx = sFrame * srcCh;
            short mono = (srcCh == 1) ? src[sIdx] : (short) (((int) src[sIdx] + (int) src[sIdx + 1]) / 2);
            if (dstCh == 1) {
                dst[f] = mono;
            } else {
                dst[f * 2] = src[sIdx];
                dst[f * 2 + 1] = (srcCh > 1) ? src[sIdx + 1] : src[sIdx];
            }
        }
        writeRing(dst, dst.length);
    }

    // --- Video/Photo Surface ---

    public static void attachVideoSurface(Surface surface, int width, int height) {
        detachVideoSurface();
        videoSurface = surface;
        videoWidth = Math.max(16, width);
        videoHeight = Math.max(16, height);
        String path = mediaPath;
        if (surface == null || path == null) return;

        if (currentMode == MODE_PHOTO) {
            startPhotoRenderer(surface, path, videoWidth, videoHeight);
        } else if (currentMode == MODE_VIDEO) {
            startVideoRenderer(surface, path);
        }
    }

    public static void detachVideoSurface() {
        photoRenderRunning = false;
        if (photoRenderThread != null) {
            photoRenderThread.quitSafely();
            photoRenderThread = null;
            photoRenderHandler = null;
        }
        if (mediaPlayer != null) {
            try {
                mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Throwable ignored) {}
            mediaPlayer = null;
        }
        videoSurface = null;
    }

    private static void startPhotoRenderer(Surface surface, String path, int w, int h) {
        final Bitmap bmp = BitmapFactory.decodeFile(path);
        if (bmp == null) return;
        photoRenderRunning = true;
        photoRenderThread = new HandlerThread("ZeusCallPhotoRenderer");
        photoRenderThread.start();
        photoRenderHandler = new Handler(photoRenderThread.getLooper());
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Matrix matrix = new Matrix();
        float scale = Math.min((float) w / bmp.getWidth(), (float) h / bmp.getHeight());
        float dx = (w - bmp.getWidth() * scale) / 2f;
        float dy = (h - bmp.getHeight() * scale) / 2f;
        matrix.setScale(scale, scale);
        matrix.postTranslate(dx, dy);

        Runnable drawTask = new Runnable() {
            @Override
            public void run() {
                if (!photoRenderRunning || !surface.isValid()) {
                    bmp.recycle();
                    return;
                }
                try {
                    Canvas c = surface.lockCanvas(null);
                    c.drawColor(Color.BLACK);
                    c.drawBitmap(bmp, matrix, paint);
                    surface.unlockCanvasAndPost(c);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
                if (photoRenderRunning && photoRenderHandler != null) {
                    photoRenderHandler.postDelayed(this, 66);
                } else {
                    bmp.recycle();
                }
            }
        };
        photoRenderHandler.post(drawTask);
    }

    private static void startVideoRenderer(Surface surface, String path) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(path);
            mp.setSurface(surface);
            mp.setVolume(0f, 0f);
            mp.setLooping(true);
            mp.setOnPreparedListener(player -> {
                if (!paused) player.start();
            });
            mp.prepareAsync();
            mediaPlayer = mp;
        } catch (Throwable t) {
            FileLog.e("ZeusCallMediaController startVideoRenderer error", t);
        }
    }
}
