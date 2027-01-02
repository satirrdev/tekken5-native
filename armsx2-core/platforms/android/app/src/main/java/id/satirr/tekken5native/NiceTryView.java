package id.satirr.tekken5native;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * v0.21: fullscreen "Nice Try" screen, shown on Play ONLY for the
 * impersonating build class (official package name signed by a
 * non-official key; see BuildIntegrity). Official builds and
 * honest unofficial source builds/forks never see it. The
 * launcher itself stays fully usable in every class; this screen
 * only delays the game by a 30-second countdown, every Play
 * press, and then boots through the normal Play path.
 *
 * Everything is drawn by hand on Canvas (no bundled artwork):
 * dark-red vignette, small red warning triangle, big white
 * title, pink warning line, monospace repository URL typed in
 * with a red block cursor and red underline, small countdown
 * line, and a dark block skyline silhouette along the bottom.
 * The glitch is deliberately light (a brief red/cyan offset copy
 * of the title every few seconds, never a full-screen flash) so
 * the text stays readable. Tapping anywhere except the URL does
 * nothing and never skips; tapping the URL opens the official
 * repository in an external browser (this app stays offline).
 * Back is swallowed by MainActivity while this screen shows.
 */
final class NiceTryView extends View {
    interface Listener {
        /** The repository URL was tapped. */
        void onUrlTap();
    }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** elapsedRealtime when this screen instance appeared
     *  (drives fade-in + URL typewriter only, never the
     *  countdown, which is deadline-based in MainActivity). */
    private final long shownAtElapsedMs;
    /** Countdown seconds left, pushed in by MainActivity ticks. */
    private int secondsLeft = BuildIntegrity.COUNTDOWN_SECONDS;
    /** Tappable URL area (full URL width, padded), set in draw. */
    private final RectF urlBounds = new RectF();

    NiceTryView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        this.shownAtElapsedMs = SystemClock.elapsedRealtime();
        setContentDescription(BuildIntegrity.TITLE + ". "
            + BuildIntegrity.LINE_MODIFIED + " "
            + BuildIntegrity.LINE_BEWARE + " "
            + BuildIntegrity.LINE_DOWNLOAD + " "
            + BuildIntegrity.REPO_URL);
        setFocusable(true);
    }

    void setSecondsLeft(int seconds) {
        if (seconds != secondsLeft) {
            secondsLeft = seconds;
            invalidate();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            if (urlBounds.contains(event.getX(), event.getY()))
                listener.onUrlTap();
            // Any other tap is consumed and does nothing: the
            // countdown cannot be skipped by tapping.
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        long now = SystemClock.elapsedRealtime();
        long ageMs = now - shownAtElapsedMs;
        float density = getResources().getDisplayMetrics().density;
        float cx = w / 2f;

        // Dark-red vignette background.
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, h * 0.42f,
            Math.max(w, h) * 0.75f,
            new int[]{0xFF4A0D10, 0xFF2A0608, 0xFF140203},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        drawSkyline(canvas, w, h, density);

        // Fade/slide-in for the text block (first ~600 ms).
        float in = Math.min(1f, ageMs / 600f);
        int alpha = (int) (255 * in);
        float rise = (1f - in) * 14f * density;

        float y = h * 0.06f + rise;
        drawWarningTriangle(canvas, cx, y, 26f * density, alpha);

        // Title, with a light occasional glitch (offset colour
        // copies for ~90 ms every ~2.7 s; never a flash).
        y += 96f * density;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(54f * density);
        boolean glitch = (now % 2700) < 90;
        if (glitch) {
            paint.setColor(0xFFFF2A3C);
            paint.setAlpha(alpha / 2);
            canvas.drawText(BuildIntegrity.TITLE,
                cx - 3f * density, y, paint);
            paint.setColor(0xFF35E0E6);
            paint.setAlpha(alpha / 2);
            canvas.drawText(BuildIntegrity.TITLE,
                cx + 3f * density, y, paint);
        }
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        canvas.drawText(BuildIntegrity.TITLE, cx, y, paint);

        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(19f * density);
        y += 36f * density;
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        canvas.drawText(BuildIntegrity.LINE_MODIFIED, cx, y, paint);

        y += 30f * density;
        paint.setColor(0xFFFF8A9B);
        paint.setAlpha(alpha);
        canvas.drawText(BuildIntegrity.LINE_BEWARE, cx, y, paint);

        y += 40f * density;
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        canvas.drawText(BuildIntegrity.LINE_DOWNLOAD, cx, y, paint);

        // Repository URL: monospace, typed in over ~1.6 s with a
        // blinking red block cursor, red underline. The tappable
        // area always covers the full URL, even while typing.
        y += 34f * density;
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(20f * density);
        String url = BuildIntegrity.REPO_URL;
        float urlWidth = paint.measureText(url);
        float urlLeft = cx - urlWidth / 2f;
        int typed = (int) Math.min(url.length(),
            Math.max(0, (ageMs - 500) * url.length() / 1600));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        String shown = url.substring(0, typed);
        canvas.drawText(shown, urlLeft, y, paint);
        float cursorX = urlLeft + paint.measureText(shown);
        boolean cursorOn = typed < url.length()
            || (now / 500) % 2 == 0;
        if (cursorOn) {
            paint.setColor(0xFFE53935);
            paint.setAlpha(alpha);
            canvas.drawRect(cursorX + 2f * density,
                y - 18f * density,
                cursorX + 13f * density, y + 3f * density, paint);
        }
        paint.setColor(0xFFE53935);
        paint.setAlpha(alpha);
        canvas.drawRect(urlLeft, y + 7f * density,
            urlLeft + urlWidth, y + 9.5f * density, paint);
        urlBounds.set(urlLeft - 16f * density, y - 30f * density,
            urlLeft + urlWidth + 16f * density, y + 22f * density);

        // Countdown line.
        y += 44f * density;
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(17f * density);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(0xFFFFC9CE);
        paint.setAlpha(255);
        canvas.drawText(BuildIntegrity.countdownText(secondsLeft),
            cx, y, paint);

        paint.setAlpha(255);
    }

    /** Small red warning triangle with a white exclamation mark. */
    private void drawWarningTriangle(Canvas canvas, float cx,
                                     float top, float half,
                                     int alpha) {
        Path tri = new Path();
        tri.moveTo(cx, top);
        tri.lineTo(cx + half, top + half * 1.75f);
        tri.lineTo(cx - half, top + half * 1.75f);
        tri.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE53935);
        paint.setAlpha(alpha);
        canvas.drawPath(tri, paint);
        // Exclamation: bar + dot, punched in white.
        float density = getResources().getDisplayMetrics().density;
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        canvas.drawRect(cx - 2.2f * density, top + half * 0.72f,
            cx + 2.2f * density, top + half * 1.22f, paint);
        canvas.drawCircle(cx, top + half * 1.45f,
            2.6f * density, paint);
    }

    /** Dark block skyline silhouette along the bottom edge.
     *  Deterministic pseudo-random block widths/heights, so it
     *  is stable between frames (no shimmer). */
    private void drawSkyline(Canvas canvas, int w, int h,
                             float density) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0D0102);
        paint.setAlpha(235);
        long seed = 0x5EED5L;
        float x = 0;
        while (x < w) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float blockW = (34 + ((seed >>> 33) % 70)) * density;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float blockH = (22 + ((seed >>> 33) % 62)) * density;
            canvas.drawRect(x, h - blockH, x + blockW + 1, h, paint);
            x += blockW;
        }
        paint.setAlpha(255);
    }
}
