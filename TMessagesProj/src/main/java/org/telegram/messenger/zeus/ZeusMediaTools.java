package org.telegram.messenger.zeus;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;

/**
 * Pure-Android media & FFmpeg-style conversion tools for Zeus Messenger:
 * - Photo -> Animated GIF (smooth zoom pulse)
 * - Video -> Animated GIF
 * - Video -> Audio (M4A/AAC, lossless demux)
 * - Video -> Muted Video (MP4, lossless demux)
 * - Trim Video/Audio (lossless demux)
 */
public class ZeusMediaTools {

    public interface Callback {
        void onSuccess(File outFile);
        void onError(String message);
    }

    public static File getOutputDir() {
        File dir = new File(AndroidUtilities.getCacheDir(), "zeus_tools");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static void photoToGifAsync(String imagePath, Callback cb) {
        new Thread(() -> {
            try {
                File out = photoToGif(imagePath);
                AndroidUtilities.runOnUIThread(() -> cb.onSuccess(out));
            } catch (Throwable t) {
                FileLog.e(t);
                AndroidUtilities.runOnUIThread(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "خطا در تبدیل عکس به گیف"));
            }
        }).start();
    }

    public static File photoToGif(String imagePath) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        Bitmap src = BitmapFactory.decodeFile(imagePath, opts);
        if (src == null) {
            throw new IOException("امکان خواندن عکس وجود ندارد");
        }
        int maxDim = 480;
        float scale = Math.min(1.0f, Math.min((float) maxDim / src.getWidth(), (float) maxDim / src.getHeight()));
        int w = Math.max(2, Math.round(src.getWidth() * scale));
        int h = Math.max(2, Math.round(src.getHeight() * scale));
        Bitmap base = Bitmap.createScaledBitmap(src, w, h, true);
        if (base != src) src.recycle();

        File out = new File(getOutputDir(), "zeus_gif_" + System.currentTimeMillis() + ".gif");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            GifEncoder encoder = new GifEncoder();
            encoder.start(fos);
            encoder.setDelay(90);
            encoder.setRepeat(0);

            Bitmap frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            Matrix matrix = new Matrix();

            int totalFrames = 12;
            for (int i = 0; i < totalFrames; i++) {
                float t = (float) Math.sin((Math.PI * i) / (totalFrames - 1));
                float zoom = 1.0f + 0.06f * t;
                canvas.drawColor(Color.BLACK);
                matrix.reset();
                matrix.postScale(zoom, zoom, w / 2f, h / 2f);
                canvas.drawBitmap(base, matrix, paint);
                encoder.addFrame(frame);
            }
            encoder.finish();
            frame.recycle();
        } finally {
            base.recycle();
        }
        return out;
    }

    public static void videoToGifAsync(String videoPath, int maxDurationSec, Callback cb) {
        new Thread(() -> {
            try {
                File out = videoToGif(videoPath, maxDurationSec);
                AndroidUtilities.runOnUIThread(() -> cb.onSuccess(out));
            } catch (Throwable t) {
                FileLog.e(t);
                AndroidUtilities.runOnUIThread(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "خطا در تبدیل ویدیو به گیف"));
            }
        }).start();
    }

    public static File videoToGif(String videoPath, int maxDurationSec) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(videoPath);
            String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durMs = durStr != null ? Long.parseLong(durStr) : 3000L;
            long limitMs = Math.min(durMs, maxDurationSec * 1000L);
            int fps = 8;
            int stepMs = 1000 / fps;
            int framesCount = Math.max(1, (int) (limitMs / stepMs));
            framesCount = Math.min(framesCount, 64);

            File out = new File(getOutputDir(), "zeus_vgif_" + System.currentTimeMillis() + ".gif");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                GifEncoder encoder = new GifEncoder();
                encoder.start(fos);
                encoder.setDelay(stepMs);
                encoder.setRepeat(0);

                for (int i = 0; i < framesCount; i++) {
                    long timeUs = (long) i * stepMs * 1000L;
                    Bitmap raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (raw == null) continue;
                    int maxDim = 360;
                    float scale = Math.min(1.0f, Math.min((float) maxDim / raw.getWidth(), (float) maxDim / raw.getHeight()));
                    int w = Math.max(2, Math.round(raw.getWidth() * scale));
                    int h = Math.max(2, Math.round(raw.getHeight() * scale));
                    Bitmap scaled = (scale < 0.99f) ? Bitmap.createScaledBitmap(raw, w, h, true) : raw;
                    encoder.addFrame(scaled);
                    if (scaled != raw) scaled.recycle();
                    raw.recycle();
                }
                encoder.finish();
            }
            return out;
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {}
        }
    }

    public static void extractAudioAsync(String videoPath, Callback cb) {
        new Thread(() -> {
            try {
                File out = remuxTrack(videoPath, true, false, -1, -1, "zeus_audio_", ".m4a");
                AndroidUtilities.runOnUIThread(() -> cb.onSuccess(out));
            } catch (Throwable t) {
                FileLog.e(t);
                AndroidUtilities.runOnUIThread(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "تراک صوتی در ویدیو یافت نشد"));
            }
        }).start();
    }

    public static void muteVideoAsync(String videoPath, Callback cb) {
        new Thread(() -> {
            try {
                File out = remuxTrack(videoPath, false, true, -1, -1, "zeus_muted_", ".mp4");
                AndroidUtilities.runOnUIThread(() -> cb.onSuccess(out));
            } catch (Throwable t) {
                FileLog.e(t);
                AndroidUtilities.runOnUIThread(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "خطا در حذف صدای ویدیو"));
            }
        }).start();
    }

    public static void trimMediaAsync(String mediaPath, long startMs, long endMs, Callback cb) {
        new Thread(() -> {
            try {
                File out = remuxTrack(mediaPath, true, true, startMs, endMs, "zeus_trim_", ".mp4");
                AndroidUtilities.runOnUIThread(() -> cb.onSuccess(out));
            } catch (Throwable t) {
                FileLog.e(t);
                AndroidUtilities.runOnUIThread(() -> cb.onError(t.getMessage() != null ? t.getMessage() : "خطا در برش مدیا"));
            }
        }).start();
    }

    private static File remuxTrack(String srcPath, boolean keepAudio, boolean keepVideo, long startMs, long endMs, String prefix, String ext) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            extractor.setDataSource(srcPath);
            int trackCount = extractor.getTrackCount();
            File out = new File(getOutputDir(), prefix + System.currentTimeMillis() + ext);
            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            int[] dstTrackIndex = new int[trackCount];
            int maxBufSize = 256 * 1024;
            int selected = 0;

            for (int i = 0; i < trackCount; i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                dstTrackIndex[i] = -1;
                if (mime == null) continue;
                boolean isAudio = mime.startsWith("audio/");
                boolean isVideo = mime.startsWith("video/");
                if ((isAudio && keepAudio) || (isVideo && keepVideo)) {
                    extractor.selectTrack(i);
                    dstTrackIndex[i] = muxer.addTrack(format);
                    selected++;
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        int sz = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE);
                        if (sz > maxBufSize) maxBufSize = sz;
                    }
                }
            }

            if (selected == 0) {
                throw new IOException("تراک مناسب در فایل یافت نشد");
            }

            muxer.start();
            if (startMs > 0) {
                extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            ByteBuffer buffer = ByteBuffer.allocate(maxBufSize);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long endUs = endMs > 0 ? endMs * 1000L : Long.MAX_VALUE;

            while (true) {
                info.offset = 0;
                info.size = extractor.readSampleData(buffer, 0);
                if (info.size < 0) {
                    break;
                }
                long sampleTime = extractor.getSampleTime();
                if (sampleTime > endUs) {
                    break;
                }
                int trackIndex = extractor.getSampleTrackIndex();
                if (trackIndex >= 0 && dstTrackIndex[trackIndex] >= 0) {
                    info.presentationTimeUs = sampleTime;
                    info.flags = extractor.getSampleFlags();
                    muxer.writeSampleData(dstTrackIndex[trackIndex], buffer, info);
                }
                extractor.advance();
            }

            muxer.stop();
            return out;
        } finally {
            try {
                extractor.release();
            } catch (Throwable ignored) {}
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Lightweight LZW Animated GIF Encoder (no external native libs needed).
     */
    private static class GifEncoder {
        private int width, height;
        private OutputStream out;
        private int delay = 10; // in 1/100 sec
        private int repeat = 0;
        private boolean started = false;
        private boolean firstFrame = true;
        private byte[] pixels;
        private byte[] indexedPixels;
        private byte[] colorTab;
        private int colorDepth;
        private int palSize = 7;

        public void setDelay(int ms) {
            delay = Math.max(2, Math.round(ms / 10.0f));
        }

        public void setRepeat(int iter) {
            repeat = iter;
        }

        public void start(OutputStream os) throws IOException {
            out = os;
            out.write("GIF89a".getBytes("ASCII"));
            started = true;
        }

        public void addFrame(Bitmap im) throws IOException {
            if (!started || im == null) return;
            if (firstFrame) {
                width = im.getWidth();
                height = im.getHeight();
                writeLSD();
                if (repeat >= 0) {
                    writeNetscapeExt();
                }
            }
            getImagePixels(im);
            analyzePixels();
            if (firstFrame) {
                // Global color table already skipped; use local color table per frame
                firstFrame = false;
            }
            writeGraphicCtrlExt();
            writeImageDesc();
            writePalette();
            writePixels();
        }

        public void finish() throws IOException {
            if (!started) return;
            started = false;
            out.write(0x3b);
            out.flush();
        }

        private void getImagePixels(Bitmap image) {
            int w = image.getWidth();
            int h = image.getHeight();
            int[] intPixels = new int[w * h];
            image.getPixels(intPixels, 0, w, 0, 0, w, h);
            pixels = new byte[w * h * 3];
            for (int i = 0; i < intPixels.length; i++) {
                int c = intPixels[i];
                pixels[i * 3] = (byte) ((c >> 16) & 0xFF);
                pixels[i * 3 + 1] = (byte) ((c >> 8) & 0xFF);
                pixels[i * 3 + 2] = (byte) (c & 0xFF);
            }
        }

        private void analyzePixels() {
            // Fast uniform 3-3-2 RGB quantization (256-color palette) for speed and stability
            int nPix = pixels.length / 3;
            indexedPixels = new byte[nPix];
            colorTab = new byte[256 * 3];
            for (int r = 0; r < 8; r++) {
                for (int g = 0; g < 8; g++) {
                    for (int b = 0; b < 4; b++) {
                        int idx = (r << 5) | (g << 2) | b;
                        colorTab[idx * 3] = (byte) (r * 36);
                        colorTab[idx * 3 + 1] = (byte) (g * 36);
                        colorTab[idx * 3 + 2] = (byte) (b * 85);
                    }
                }
            }
            for (int i = 0; i < nPix; i++) {
                int r = (pixels[i * 3] & 0xFF) >> 5;
                int g = (pixels[i * 3 + 1] & 0xFF) >> 5;
                int b = (pixels[i * 3 + 2] & 0xFF) >> 6;
                indexedPixels[i] = (byte) ((r << 5) | (g << 2) | b);
            }
            colorDepth = 8;
            palSize = 7;
        }

        private void writeLSD() throws IOException {
            writeShort(width);
            writeShort(height);
            out.write(0x70); // no global color table, 8-bit color res
            out.write(0);
            out.write(0);
        }

        private void writeNetscapeExt() throws IOException {
            out.write(0x21);
            out.write(0xff);
            out.write(11);
            out.write("NETSCAPE2.0".getBytes("ASCII"));
            out.write(3);
            out.write(1);
            writeShort(repeat);
            out.write(0);
        }

        private void writeGraphicCtrlExt() throws IOException {
            out.write(0x21);
            out.write(0xf9);
            out.write(4);
            out.write(0);
            writeShort(delay);
            out.write(0);
            out.write(0);
        }

        private void writeImageDesc() throws IOException {
            out.write(0x2c);
            writeShort(0);
            writeShort(0);
            writeShort(width);
            writeShort(height);
            out.write(0x80 | palSize); // local color table
        }

        private void writePalette() throws IOException {
            out.write(colorTab, 0, colorTab.length);
        }

        private void writePixels() throws IOException {
            LZWEncoder encoder = new LZWEncoder(width, height, indexedPixels, colorDepth);
            encoder.encode(out);
        }

        private void writeShort(int value) throws IOException {
            out.write(value & 0xff);
            out.write((value >> 8) & 0xff);
        }
    }

    private static class LZWEncoder {
        private static final int EOF = -1;
        private final int imgW, imgH;
        private final byte[] pixAry;
        private final int initCodeSize;
        private int remaining, curPixel;
        private static final int BITS = 12;
        private static final int HSIZE = 5003;
        private int n_bits;
        private int maxbits = BITS;
        private int maxcode;
        private int maxmaxcode = 1 << BITS;
        private int[] htab = new int[HSIZE];
        private int[] codetab = new int[HSIZE];
        private int hsize = HSIZE;
        private int free_ent = 0;
        private boolean clear_flg = false;
        private int g_init_bits;
        private int ClearCode;
        private int EOFCode;
        private int cur_accum = 0;
        private int cur_bits = 0;
        private final int[] masks = {0x0000, 0x0001, 0x0003, 0x0007, 0x000F, 0x001F, 0x003F, 0x007F, 0x00FF,
                0x01FF, 0x03FF, 0x07FF, 0x0FFF, 0x1FFF, 0x3FFF, 0x7FFF, 0xFFFF};
        private int a_count;
        private byte[] accum = new byte[256];

        LZWEncoder(int width, int height, byte[] pixels, int color_depth) {
            imgW = width;
            imgH = height;
            pixAry = pixels;
            initCodeSize = Math.max(2, color_depth);
        }

        void encode(OutputStream os) throws IOException {
            os.write(initCodeSize);
            remaining = imgW * imgH;
            curPixel = 0;
            compress(initCodeSize + 1, os);
            os.write(0);
        }

        private void char_out(byte c, OutputStream outs) throws IOException {
            accum[a_count++] = c;
            if (a_count >= 254) flush_char(outs);
        }

        private void flush_char(OutputStream outs) throws IOException {
            if (a_count > 0) {
                outs.write(a_count);
                outs.write(accum, 0, a_count);
                a_count = 0;
            }
        }

        private void cl_block(OutputStream outs) throws IOException {
            cl_hash(hsize);
            free_ent = ClearCode + 2;
            clear_flg = true;
            output(ClearCode, outs);
        }

        private void cl_hash(int hsize) {
            for (int i = 0; i < hsize; ++i) htab[i] = -1;
        }

        private void compress(int init_bits, OutputStream outs) throws IOException {
            int fcode, i, c, ent, disp, hsize_reg, hshift;
            g_init_bits = init_bits;
            clear_flg = false;
            n_bits = g_init_bits;
            maxcode = (1 << n_bits) - 1;
            ClearCode = 1 << (init_bits - 1);
            EOFCode = ClearCode + 1;
            free_ent = ClearCode + 2;
            a_count = 0;
            ent = nextPixel();
            hshift = 0;
            for (fcode = hsize; fcode < 65536; fcode *= 2) ++hshift;
            hshift = 8 - hshift;
            hsize_reg = hsize;
            cl_hash(hsize_reg);
            output(ClearCode, outs);
            outer_loop:
            while ((c = nextPixel()) != EOF) {
                fcode = (c << maxbits) + ent;
                i = (c << hshift) ^ ent;
                if (htab[i] == fcode) {
                    ent = codetab[i];
                    continue;
                } else if (htab[i] >= 0) {
                    disp = hsize_reg - i;
                    if (i == 0) disp = 1;
                    do {
                        if ((i -= disp) < 0) i += hsize_reg;
                        if (htab[i] == fcode) {
                            ent = codetab[i];
                            continue outer_loop;
                        }
                    } while (htab[i] >= 0);
                }
                output(ent, outs);
                ent = c;
                if (free_ent < maxmaxcode) {
                    codetab[i] = free_ent++;
                    htab[i] = fcode;
                } else {
                    cl_block(outs);
                }
            }
            output(ent, outs);
            output(EOFCode, outs);
        }

        private int nextPixel() {
            if (remaining == 0) return EOF;
            --remaining;
            return pixAry[curPixel++] & 0xff;
        }

        private void output(int code, OutputStream outs) throws IOException {
            cur_accum &= masks[cur_bits];
            if (cur_bits > 0) cur_accum |= (code << cur_bits);
            else cur_accum = code;
            cur_bits += n_bits;
            while (cur_bits >= 8) {
                char_out((byte) (cur_accum & 0xff), outs);
                cur_accum >>= 8;
                cur_bits -= 8;
            }
            if (free_ent > maxcode || clear_flg) {
                if (clear_flg) {
                    maxcode = (1 << (n_bits = g_init_bits)) - 1;
                    clear_flg = false;
                } else {
                    ++n_bits;
                    maxcode = (n_bits == maxbits) ? maxmaxcode : (1 << n_bits) - 1;
                }
            }
            if (code == EOFCode) {
                while (cur_bits > 0) {
                    char_out((byte) (cur_accum & 0xff), outs);
                    cur_accum >>= 8;
                    cur_bits -= 8;
                }
                flush_char(outs);
            }
        }
    }
}
