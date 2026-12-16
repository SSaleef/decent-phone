package com.decentphone.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Collections;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/** Runs the NudeNet model on the phone. Pictures stay in memory and are never saved or sent. */
final class NudityDetector implements AutoCloseable {
    private static final int SIZE = 320;

    // Positions in the model's output.
    static final int FACE_FEMALE = 1;
    static final int BUTTOCKS = 2;
    static final int FEMALE_BREAST = 3;
    static final int FEMALE_GENITALS = 4;
    static final int ANUS = 6;
    static final int MALE_GENITALS = 14;
    private static final int CLASSES = 18;

    /** Uncovered parts only. Cleavage, bare arms, stomach and feet are allowed. */
    static final int[] BLOCKED = {BUTTOCKS, FEMALE_BREAST, FEMALE_GENITALS, ANUS, MALE_GENITALS};
    static final float LIMIT = 0.35f;

    /**
     * Extra parts for the "cover cleavage too" choice. The model has no separate class for cleavage:
     * these fire on breasts or buttocks showing their shape under clothes, so bikinis, underwear and
     * some tight clothes are covered as well.
     */
    static final int[] REVEALING = {16, 17, 0};
    static final float REVEALING_LIMIT = 0.40f;

    /** Should this picture be covered? */
    static boolean isBad(float[] scores, int[] blocked, boolean strict) {
        return worst(scores, blocked) >= LIMIT || strict && worst(scores, REVEALING) >= REVEALING_LIMIT;
    }

    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;
    private final Bitmap square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    private final int[] pixels = new int[SIZE * SIZE];
    private final FloatBuffer input = ByteBuffer.allocateDirect(4 * 3 * SIZE * SIZE)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);

    NudityDetector(Context c) throws IOException, OrtException {
        OrtSession.SessionOptions o = new OrtSession.SessionOptions();
        o.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        session = env.createSession(readModel(c), o);
    }

    /** Highest score for each body-part class anywhere in the picture. */
    float[] scan(Bitmap b) throws OrtException {
        int w = b.getWidth(), h = b.getHeight();
        if (h < w * 3 / 2) return look(b, 0, 0, Math.max(w, h));
        // A phone screen is tall. Two overlapping halves keep small details visible.
        int side = Math.max(w, h * 11 / 20);
        float[] top = look(b, 0, 0, side);
        float[] bottom = look(b, 0, h - side, side);
        for (int i = 0; i < CLASSES; i++) top[i] = Math.max(top[i], bottom[i]);
        return top;
    }

    static float worst(float[] scores, int[] classes) {
        float m = 0;
        for (int c : classes) m = Math.max(m, scores[c]);
        return m;
    }

    private float[] look(Bitmap b, int x, int y, int side) throws OrtException {
        int w = Math.min(side, b.getWidth() - x), h = Math.min(side, b.getHeight() - y);
        Canvas canvas = new Canvas(square);
        canvas.drawColor(Color.BLACK);
        canvas.drawBitmap(b, new Rect(x, y, x + w, y + h),
                new Rect(0, 0, Math.round((float) w * SIZE / side), Math.round((float) h * SIZE / side)), smooth);
        square.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
        int n = pixels.length;
        // The model was published with blue first, so keep that order.
        for (int i = 0; i < n; i++) {
            int p = pixels[i];
            input.put(i, (p & 255) / 255f);
            input.put(n + i, (p >> 8 & 255) / 255f);
            input.put(2 * n + i, (p >> 16 & 255) / 255f);
        }
        input.rewind();
        float[] best = new float[CLASSES];
        try (OnnxTensor t = OnnxTensor.createTensor(env, input, new long[]{1, 3, SIZE, SIZE});
             OrtSession.Result r = session.run(Collections.singletonMap("images", t))) {
            float[][] out = ((float[][][]) r.get(0).getValue())[0];
            for (int c = 0; c < CLASSES; c++) {
                for (float s : out[4 + c]) if (s > best[c]) best[c] = s;
            }
        }
        Arrays.fill(pixels, 0);
        return best;
    }

    private static byte[] readModel(Context c) throws IOException {
        try (InputStream in = c.getAssets().open("320n.onnx")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(13_000_000);
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    @Override
    public void close() throws OrtException { session.close(); }
}
