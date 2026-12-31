package id.satirr.tekken5native;

import android.app.Activity;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Startup video (v0.10): plays assets/startup.mp4 fullscreen in
 * landscape when Play is pressed, then hands over to the game.
 *
 * Contract with MainActivity: RESULT_OK means "proceed into the
 * game" (video finished, tap to skip, playback failed, or the
 * watchdog fired — the video must never block the game);
 * RESULT_CANCELED means the user pressed Back and Play is aborted
 * back to the launcher. Serial by design: the core is only started
 * after this activity finishes, so there is no parallel-boot race.
 */
public class StartupVideoActivity extends Activity {
    /** Hard ceiling: even if MediaPlayer wedges, the game starts. */
    static final long WATCHDOG_MS = 15_000;

    private MediaPlayer player;
    private SurfaceView surface;
    private boolean finished;
    private boolean surfaceReady;
    private boolean prepared;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable watchdog = () -> proceed();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        TextView hint = new TextView(this);
        hint.setText("Tap to skip");
        hint.setTextColor(0xAAFFFFFF);
        hint.setTextSize(13);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
            -2, -2, Gravity.BOTTOM | Gravity.END);
        hintLp.setMargins(0, 0, dp(20), dp(16));
        root.addView(hint, hintLp);
        root.setOnClickListener(v -> proceed());
        setContentView(root);
        ui.postDelayed(watchdog, WATCHDOG_MS);
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) {
                surfaceReady = true;
                startPlayback(holder);
            }
            @Override public void surfaceChanged(SurfaceHolder holder,
                    int format, int width, int height) {}
            @Override public void surfaceDestroyed(SurfaceHolder holder) {
                surfaceReady = false;
                if (player != null) {
                    try { player.setSurface(null); } catch (Exception ignored) {}
                }
            }
        });
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void startPlayback(SurfaceHolder holder) {
        if (finished || player != null) return;
        try {
            player = new MediaPlayer();
            try (AssetFileDescriptor afd = getAssets().openFd("startup.mp4")) {
                player.setDataSource(afd.getFileDescriptor(),
                    afd.getStartOffset(), afd.getLength());
            }
            player.setSurface(holder.getSurface());
            player.setOnPreparedListener(mp -> {
                prepared = true;
                fitSurface(mp.getVideoWidth(), mp.getVideoHeight());
                if (!finished) mp.start();
            });
            player.setOnCompletionListener(mp -> proceed());
            player.setOnErrorListener((mp, what, extra) -> {
                proceed(); // never block the game on a video error
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            proceed();
        }
    }

    /** Size the surface to fill the screen, cropping overflow
     *  (the video is 16:9; wider phones crop top/bottom slightly). */
    private void fitSurface(int videoW, int videoH) {
        if (videoW <= 0 || videoH <= 0) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        float scale = Math.max((float) screenW / videoW,
            (float) screenH / videoH);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            Math.round(videoW * scale), Math.round(videoH * scale),
            Gravity.CENTER);
        surface.setLayoutParams(lp);
    }

    /** Video done/skipped/failed: go straight into the game. */
    private void proceed() {
        if (finished) return;
        finished = true;
        ui.removeCallbacks(watchdog);
        setResult(RESULT_OK);
        finish();
    }

    @Override public void onBackPressed() {
        // Back aborts Play and returns to the launcher; it must
        // never leave the user stuck on the video.
        if (finished) return;
        finished = true;
        ui.removeCallbacks(watchdog);
        setResult(RESULT_CANCELED);
        finish();
    }

    @Override protected void onPause() {
        super.onPause();
        if (player != null && prepared && !finished) {
            try { if (player.isPlaying()) player.pause(); }
            catch (Exception ignored) {}
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (player != null && prepared && !finished) {
            try { player.start(); } catch (Exception ignored) {}
        }
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(watchdog);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
