package com.dreamdock;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import com.dreamdock.core.Fusion;
import com.dreamdock.core.M;
import com.dreamdock.core.Steady;

/** Head rotation from the phone's fused gyroscope, predicted slightly ahead to hide display delay. */
final class HeadTracker implements SensorEventListener {
    private final SensorManager sensors;
    private final Fusion fusion = new Fusion();      // sensor thread
    private HandlerThread thread;
    private final Steady steady = new Steady(20, 110);     // GL thread
    private final float[] rate = new float[3];       // sensor thread
    private volatile Sample sample;
    volatile int displayRotation = Surface.ROTATION_90;

    HeadTracker(Context c) { sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE); }

    void start() {
        thread = new HandlerThread("head");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        h.post(new Runnable() { @Override public void run() { fusion.reset(); sample = null; } });
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (s == null) s = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (s != null) sensors.registerListener(this, s, 5000, h);
        Sensor g = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (g != null) sensors.registerListener(this, g, 2500, h);
    }

    void stop() {
        sensors.unregisterListener(this);
        if (thread != null) thread.quitSafely();
        thread = null;
    }

    /** One moment: rotation, turn rate and when it was measured. Never changed once published. */
    private static final class Sample {
        final float[] turn, rate; final long at;
        Sample(float[] turn, float[] rate, long at) { this.turn = turn; this.rate = rate; this.at = at; }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            float k = .45f;
            for (int i = 0; i < 3; i++) rate[i] += (e.values[i] - rate[i])*k;
            fusion.gyro(e.values[0], e.values[1], e.values[2], e.timestamp);
            float[] q = fusion.rotation();
            if (q != null) sample = new Sample(q, rate.clone(), e.timestamp);
            return;
        }
        float x = e.values[0], y = e.values[1], z = e.values[2];
        float w = e.values.length > 3 ? e.values[3] : (float) Math.sqrt(Math.max(0, 1 - x*x - y*y - z*z));
        fusion.reference(new float[]{x, y, z, w});
        // Without a gyroscope reading yet, this is all there is.
        if (sample == null) sample = new Sample(fusion.rotation(), new float[3], e.timestamp);
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    /**
     * Head-to-world with Y up and the viewer looking along -Z, as it will be at a moment on the sensor clock.
     * Predicting to the time the picture appears, rather than by a fixed amount, keeps every frame evenly spaced.
     */
    float[] head(long when, float dt) {
        Sample s = sample;
        if (s == null) { steady.reset(); return null; }
        float ahead = M.clamp((when - s.at)/1e9f, 0, .05f), speed = (float) Math.sqrt(s.rate[0]*s.rate[0] + s.rate[1]*s.rate[1] + s.rate[2]*s.rate[2]);
        // Hardly moving: predicting would only add the sensor's own noise.
        ahead *= M.clamp(speed*6, 0, 1);
        return steady.follow(head(s.turn, s.rate, ahead, displayRotation), speed, dt);
    }

    static float[] head(float[] d, float[] r, float ahead, int rotation) {
        float[] q = M.qmul(d, M.fromRotationVector(r[0]*ahead, r[1]*ahead, r[2]*ahead));
        float turn = rotation == Surface.ROTATION_90 ? -90 : rotation == Surface.ROTATION_270 ? 90 : rotation == Surface.ROTATION_180 ? 180 : 0;
        q = M.qmul(q, M.q(0, 0, 1, (float) Math.toRadians(turn)));
        return M.qmul(M.q(1, 0, 0, (float) -Math.PI/2), q);
    }
}
