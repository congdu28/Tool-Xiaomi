package app.cd.mitool.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import app.cd.mitool.R;

/** Samples only the electrical measurements reported at the battery. */
public final class ChargingTesterHelper {
    private static final int SAMPLE_COUNT = 10;
    private static final long SAMPLE_INTERVAL_MS = 1_000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public record CableTestResult(int maxCurrentMa, int avgCurrentMa, int stabilityPercent, float avgPowerW) {}

    public interface CableTestListener {
        void onProgress(int sample, int total, BatteryHelper.BatteryInfo live);
        void onComplete(CableTestResult result);
        void onError(String message);
    }

    private static Runnable activeTest;

    private ChargingTesterHelper() {}

    public static void startCableTest(Context context, CableTestListener listener) {
        stopCableTest();
        Context app = context.getApplicationContext();
        if (!BatteryHelper.getBatteryState(app).isCharging) {
            listener.onError(app.getString(R.string.battery_cable_not_charging));
            return;
        }
        activeTest = new Runnable() {
            private int samples;
            private int maxCurrent;
            private int minCurrent = Integer.MAX_VALUE;
            private long totalCurrent;
            private float totalPower;

            @Override public void run() {
                if (activeTest != this) return;
                BatteryHelper.BatteryInfo live = BatteryHelper.getBatteryState(app);
                if (live.isCharging) BatteryHelper.measureElectricalData(app, live, false);
                if (!live.isCharging || live.currentMa <= 0 || live.voltageMv <= 0) {
                    stopCableTest();
                    listener.onError(app.getString(!live.isCharging
                            ? R.string.battery_cable_disconnected : R.string.battery_cable_missing_readings));
                    return;
                }

                samples++;
                maxCurrent = Math.max(maxCurrent, live.currentMa);
                minCurrent = Math.min(minCurrent, live.currentMa);
                totalCurrent += live.currentMa;
                totalPower += live.powerWatt;
                listener.onProgress(samples, SAMPLE_COUNT, live);
                if (activeTest != this) return;
                if (samples < SAMPLE_COUNT) {
                    MAIN.postDelayed(this, SAMPLE_INTERVAL_MS);
                    return;
                }

                stopCableTest();
                int stability = Math.round(100f * minCurrent / maxCurrent);
                listener.onComplete(new CableTestResult(maxCurrent,
                        Math.round(totalCurrent / (float) samples), stability, totalPower / samples));
            }
        };
        MAIN.post(activeTest);
    }

    public static void stopCableTest() {
        if (activeTest == null) return;
        MAIN.removeCallbacks(activeTest);
        activeTest = null;
    }
}
