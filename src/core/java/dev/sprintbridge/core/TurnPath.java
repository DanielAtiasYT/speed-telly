package dev.sprintbridge.core;

/** Integrated angular speed, indexed in 125-microsecond samples at the normal game tick rate. */
public final class TurnPath {
    public static final int SAMPLES_PER_TICK = 400;
    private long start;
    private int length;
    private double peakTime = 0.65, entrySpeed, pitchBow;
    private float yaw, pitch, yawDistance, pitchDistance;
    private boolean openingReturn;
    private int openingLead;
    private boolean evenSpeed;
    private double rampFraction;
    private double forwardBias;
    // 127 packed steps are still directional; 128 is an ambiguous half-turn.
    public static final float MAX_SAMPLED_SWEEP = 178f;
    private double entryYawRate, entryPitchRate, tangentLength;

    public void begin(long sample, int duration, float fromYaw, float fromPitch, float toYaw, float toPitch) {
        begin(sample, duration, fromYaw, fromPitch, toYaw, toPitch, 0, 0.65, 0);
    }

    public void begin(long sample, int duration, float fromYaw, float fromPitch, float toYaw, float toPitch,
                      double incomingYawSpeed, double peakTime, double pitchBow) {
        openingReturn = false;
        openingLead = 0;
        evenSpeed = false;
        forwardBias = 0;
        this.peakTime = peakTime;
        this.pitchBow = pitchBow;
        double rate = Math.max(0, incomingYawSpeed * duration / Math.max(1, Math.abs(toYaw - fromYaw)));
        double area = peakTime / 2 + 0.05 + (0.83 - peakTime) * 0.25 + 0.01125;
        entrySpeed = Math.min(0.3, rate * area / Math.max(0.1, 1 - rate * peakTime / 2));
        start = sample;
        length = Math.max(1, duration);
        yaw = fromYaw;
        pitch = fromPitch;
        yawDistance = toYaw - fromYaw;
        pitchDistance = toPitch - fromPitch;
    }

    /** Round the opener's downward stroke into the return while preserving both angular velocities. */
    public void beginOpeningReturn(long sample, int duration, float fromYaw, float fromPitch,
                                   float toYaw, float toPitch, FlatLine line) {
        beginOpeningReturn(sample, duration, fromYaw, fromPitch, toYaw, toPitch, line, sample);
    }

    public void beginOpeningReturn(long sample, int duration, float fromYaw, float fromPitch,
                                   float toYaw, float toPitch, FlatLine line, long lastStrokeSample) {
        begin(sample, duration, fromYaw, fromPitch, toYaw, toPitch);
        openingReturn = true;
        entryYawRate = line.yawSpeed(lastStrokeSample);
        entryPitchRate = line.pitch(lastStrokeSample) - line.pitch(lastStrokeSample - 1);
        tangentLength = length * 0.65;
        if (entryPitchRate > 0) {
            // Leave room to round the corner before Minecraft's straight-down pitch limit.
            tangentLength = Math.min(tangentLength, (90.0 - fromPitch) / entryPitchRate);
        }
        if (length > 2) {
            // Very short sweeps can visibly accelerate within a single sample. Carry the
            // incoming finite difference across that first sample, then ease to the same deadline.
            double progress = openingProgress(start + 1);
            double tail = tangentWeight(start + 1) - 1;
            if (Math.abs(yawDistance * progress + entryYawRate * tail) > 0.001
                    || Math.abs(pitchDistance * progress + entryPitchRate * tail) > 0.001) {
                openingLead = 1;
                tangentLength = Math.max(0, tangentLength - 1);
            }
        }
    }

    private double openingProgress(long sample) {
        double t = Math.max(0, Math.min(1, (sample - start - openingLead) / (double)(length - openingLead)));
        return t*t*t*(10 + t*(6*t - 15));
    }

    private double tangentWeight(long sample) {
        if (sample <= start) return 0;
        double elapsed = sample - start - openingLead;
        double lead = openingLead == 0 ? 0 : 1 - openingProgress(sample);
        if (elapsed <= 0 || elapsed >= tangentLength) return lead;
        double t = elapsed / tangentLength, left = 1 - t;
        return lead + elapsed * left*left*left * (1 + 3*t);
    }

    public float yawAt(long sample) {
        if (!openingReturn) return yaw(progress(sample));
        return yaw(openingProgress(sample)) + (float)(entryYawRate * tangentWeight(sample));
    }

    public float pitchAt(long sample) {
        if (!openingReturn) return pitch(progress(sample));
        return pitch(openingProgress(sample)) + (float)(entryPitchRate * tangentWeight(sample));
    }

    public void clear() { length = 0; }
    public void useEvenSpeed() { useEvenSpeed(0.22); }
    public void useEvenSpeed(double rampFraction) {
        this.rampFraction = rampFraction;
        evenSpeed = true;
    }
    public void carryForwardIntoEntry() {
        forwardBias = .85;
    }
    public boolean active() { return length != 0; }
    public boolean finished(long sample) { return sample >= start + length; }

    /** Limit an already unwrapped signed sweep so a spectator can infer its direction from the endpoints. */
    public static float boundedHeading(float from, float to) {
        return from + Math.max(-MAX_SAMPLED_SWEEP, Math.min(MAX_SAMPLED_SWEEP, to - from));
    }
    public float yaw(double progress) { return yaw + (float) (yawDistance * progress); }
    public float pitch(double progress) { return pitch + (float) (pitchDistance * (progress + pitchBow * progress * (1 - progress))); }

    public double progress(long sample) {
        double t = Math.max(0, Math.min(1, (sample - start) / (double) length));
        if (evenSpeed) {
            t -= forwardBias * t * (1 - t);
            // Cosine ramps join the steady part with continuous angular velocity.
            // Both yaw and pitch use this same continuous velocity profile.
            double ramp = rampFraction, area = 1-ramp;
            double edge = Math.min(t,1-t);
            if (edge < ramp) {
                double distance = (edge - ramp/Math.PI*Math.sin(Math.PI*edge/ramp)) / (2*area);
                return t < 0.5 ? distance : 1-distance;
            }
            return (t-ramp/2)/area;
        }
        // Integral of a piecewise-linear speed envelope. Peak to quarter speed takes 8% of the sweep.
        final double peak = peakTime, brakeEnd = peak + 0.08, finalBrake = 0.91;
        final double rampArea = (1 + entrySpeed) * peak / 2, brakeArea = (brakeEnd - peak) * 0.625;
        final double coastArea = (finalBrake - brakeEnd) * 0.25;
        final double total = rampArea + brakeArea + coastArea + (1 - finalBrake) * 0.125;
        if (t <= peak) return (entrySpeed * t + (1 - entrySpeed) * t * t / (2 * peak)) / total;
        if (t <= brakeEnd) {
            double dt = t - peak;
            return (rampArea + dt - 0.375 * dt * dt / (brakeEnd - peak)) / total;
        }
        if (t <= finalBrake) return (rampArea + brakeArea + 0.25 * (t - brakeEnd)) / total;
        double left = 1 - t;
        return 1 - 0.125 * left * left / ((1 - finalBrake) * total);
    }
}
