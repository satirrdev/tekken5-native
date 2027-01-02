package id.satirr.tekken5native;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * v0.20: GitHub and Telegram logo buttons on the launcher home
 * screen, beside the existing YouTube button. Both marks are
 * hand-drawn vector shapes in code (simplified silhouettes that
 * resemble the official logos); no logo asset was downloaded or
 * bundled. Drawn in a 100x100 coordinate space scaled to the
 * drawable bounds, so they stay crisp at any density.
 */
final class SocialIcons {
    private SocialIcons() {}

    static Drawable github() { return new Mark(true); }
    static Drawable telegram() { return new Mark(false); }

    private static final class Mark extends Drawable {
        private final boolean github;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int alpha = 255;

        Mark(boolean github) { this.github = github; }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 100f, b.height() / 100f);
            if (github) drawGithub(canvas); else drawTelegram(canvas);
            canvas.restore();
        }

        /** White octocat-style silhouette: ears, round head, body
         *  with a curled tentacle tail, dark eyes. */
        private void drawGithub(Canvas c) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(alpha);
            // Ears.
            Path earL = new Path();
            earL.moveTo(29, 38); earL.lineTo(32, 15); earL.lineTo(47, 26);
            earL.close();
            c.drawPath(earL, paint);
            Path earR = new Path();
            earR.moveTo(71, 38); earR.lineTo(68, 15); earR.lineTo(53, 26);
            earR.close();
            c.drawPath(earR, paint);
            // Head.
            c.drawCircle(50, 46, 24, paint);
            // Body below the head, tapering to the base.
            Path body = new Path();
            body.moveTo(35, 63);
            body.cubicTo(35, 78, 38, 86, 44, 89);
            body.lineTo(56, 89);
            body.cubicTo(62, 86, 65, 78, 65, 63);
            body.cubicTo(57, 69, 43, 69, 35, 63);
            body.close();
            c.drawPath(body, paint);
            // Curled tentacle tail on the right.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            paint.setStrokeCap(Paint.Cap.ROUND);
            Path tail = new Path();
            tail.moveTo(60, 86);
            tail.cubicTo(75, 88, 84, 80, 80, 68);
            tail.cubicTo(77, 60, 68, 60, 67, 67);
            c.drawPath(tail, paint);
            // Eyes (dark, punched into the white head).
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF111111);
            paint.setAlpha(alpha);
            c.drawOval(new RectF(39, 43, 45, 52), paint);
            c.drawOval(new RectF(55, 43, 61, 52), paint);
        }

        /** Blue disc with a white paper plane. */
        private void drawTelegram(Canvas c) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF229ED9);
            paint.setAlpha(alpha);
            c.drawCircle(50, 50, 47, paint);
            // Paper plane silhouette.
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(alpha);
            Path plane = new Path();
            plane.moveTo(20, 51);
            plane.lineTo(81, 25);
            plane.lineTo(67, 79);
            plane.lineTo(49, 61);
            plane.lineTo(37, 73);
            plane.lineTo(39, 55);
            plane.close();
            c.drawPath(plane, paint);
            // Fold line back to the disc colour.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFF229ED9);
            paint.setAlpha(alpha);
            c.drawLine(39, 55, 72, 36, paint);
        }

        @Override public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
            invalidateSelf();
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
