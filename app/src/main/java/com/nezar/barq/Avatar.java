package com.nezar.barq;

import android.graphics.*;
import java.util.Random;

/** A hand-drawn looking face, always the same for the same seed. */
final class Avatar {
    private static final int[] BACK = {0xFFFFD166, 0xFF8ECAE6, 0xFFF4A6C0, 0xFFB5E48C, 0xFFCDB4DB, 0xFFFFB4A2};
    private static final int[] SKIN = {0xFFF2C9A0, 0xFFE0A878, 0xFFC68642, 0xFF9C6B43, 0xFFF6D7B8};
    private static final int[] HAIR = {0xFF1F1A17, 0xFF3B2416, 0xFF6B3F22, 0xFF2B2B33};
    private static final int[] CLOTH = {0xFF2F6690, 0xFF3A7D44, 0xFF9D4EDD, 0xFFD1495B, 0xFF30343F};
    private static final int INK = 0xFF2B1D16;

    static Bitmap draw(long seed, int size) {
        Random r = new Random(seed);
        r.nextInt();
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        c.scale(size / 200f, size / 200f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path clip = new Path();
        clip.addCircle(100, 100, 100, Path.Direction.CW);
        c.clipPath(clip);
        c.drawColor(BACK[r.nextInt(BACK.length)]);
        int skin = SKIN[r.nextInt(SKIN.length)], hair = HAIR[r.nextInt(HAIR.length)];
        int cloth = CLOTH[r.nextInt(CLOTH.length)];
        int style = r.nextInt(4);
        boolean beard = style < 2 && r.nextBoolean(), glasses = r.nextInt(3) == 0;

        if (style == 3) shape(c, p, cloth, new RectF(40, 30, 160, 200));
        shape(c, p, cloth, new RectF(30, 158, 170, 270));
        shape(c, p, skin, new RectF(84, 130, 116, 172));
        shape(c, p, skin, new RectF(50, 86, 70, 116));
        shape(c, p, skin, new RectF(130, 86, 150, 116));
        shape(c, p, skin, new RectF(58, 46, 142, 152));

        p.setStyle(Paint.Style.FILL);
        p.setColor(hair);
        if (beard) {
            Path b = new Path();
            b.moveTo(60, 108);
            b.cubicTo(62, 178, 138, 178, 140, 108);
            b.cubicTo(126, 142, 74, 142, 60, 108);
            c.drawPath(b, p);
        }
        if (style == 0) {
            Path h = new Path();
            h.moveTo(56, 92);
            h.cubicTo(48, 30, 150, 22, 146, 92);
            h.cubicTo(132, 60, 104, 74, 70, 68);
            h.close();
            c.drawPath(h, p);
        } else if (style == 1) {
            for (int i = 0; i < 9; i++) c.drawCircle(62 + i * 9.5f, 62 - (float) Math.sin(i * Math.PI / 8) * 22, 14, p);
        } else if (style == 2) {
            p.setColor(cloth);
            c.drawArc(new RectF(56, 34, 144, 112), 180, 180, true, p);
            c.drawRoundRect(new RectF(54, 68, 166, 80), 6, 6, p);
        } else {
            p.setColor(cloth);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(20);
            c.drawOval(new RectF(52, 40, 148, 158), p);
        }

        p.setStyle(Paint.Style.FILL);
        p.setColor(INK);
        c.drawOval(new RectF(76, 92, 86, 106), p);
        c.drawOval(new RectF(114, 92, 124, 106), p);
        p.setColor(Color.WHITE);
        c.drawCircle(83, 96, 2, p);
        c.drawCircle(121, 96, 2, p);
        p.setColor(0x55E5625E);
        c.drawCircle(72, 116, 8, p);
        c.drawCircle(128, 116, 8, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setColor(INK);
        c.drawArc(new RectF(72, 80, 92, 94), 200, 140, false, p);
        c.drawArc(new RectF(108, 80, 128, 94), 200, 140, false, p);
        c.drawArc(new RectF(94, 100, 108, 118), 20, 130, false, p);
        c.drawArc(new RectF(84, 112, 116, 132), 25, 130, false, p);
        if (glasses) {
            p.setStrokeWidth(3);
            c.drawCircle(81, 99, 14, p);
            c.drawCircle(119, 99, 14, p);
            c.drawLine(95, 97, 105, 97, p);
        }
        return bitmap;
    }

    /** Filled oval with a slightly offset outline, like a marker sketch. */
    private static void shape(Canvas c, Paint p, int color, RectF box) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawOval(box, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(INK);
        c.drawArc(new RectF(box.left + 1, box.top - 1, box.right + 2, box.bottom + 1), -80, 335, false, p);
    }
}
