package id.satirr.tekken5native;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

/**
 * Android thermal status for Diagnostics (stage 8), read through the
 * public PowerManager API (getCurrentThermalStatus, API 29+). No
 * permission is needed and none is added to the manifest. This is
 * how one COPY LOG separates SoC thermal throttling (status rising
 * over a session while fps decays gradually) from a lifecycle or
 * settings bug (fps already collapsed at session start with thermal
 * status none/light).
 *
 * Returns the platform THERMAL_STATUS_* value (0 none .. 6
 * shutdown), or -1 when unavailable (Android below API 29, no
 * PowerManager, or any failure). Labels live in PerfStats so they
 * are host-testable.
 */
public final class ThermalStatus {
    private ThermalStatus() {}

    public static int current(Context context) {
        try {
            if (context == null || Build.VERSION.SDK_INT < 29) return -1;
            PowerManager pm = (PowerManager)
                context.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return -1;
            return pm.getCurrentThermalStatus();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** "light (1)" / "not available" for the log. */
    public static String describe(Context context) {
        int status = current(context);
        return status < 0 ? "not available"
            : PerfStats.thermalLabel(status) + " (" + status + ")";
    }
}
