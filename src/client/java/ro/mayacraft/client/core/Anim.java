package ro.mayacraft.client.core;

/** Valoare care se apropie lin de o tinta, independent de FPS. */
public final class Anim {
    private final double speed;
    private double value;
    private double target;
    private long last = -1;

    public Anim(double initial, double speed) {
        this.value = this.target = initial;
        this.speed = speed;
    }

    public void to(double target) {
        this.target = target;
    }

    public float get(long nowNanos) {
        if (last >= 0) {
            double dt = Math.min(0.1, Math.max(0, (nowNanos - last) / 1e9));
            value += (target - value) * (1 - Math.exp(-speed * dt));
            if (Math.abs(target - value) < 0.001) value = target;
        }
        last = nowNanos;
        return (float) value;
    }

    public static float easeOutCubic(float t) {
        float c = 1 - Math.clamp(t, 0f, 1f);
        return 1 - c * c * c;
    }
}
