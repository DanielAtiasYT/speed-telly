package dev.sprintbridge.core;

/** Immutable throughout the flat row. A click cannot restart or slow this stroke. */
public final class FlatLine {
    private final long start;
    private final int duration;
    private final Arc arc;
    private final float fromPitch, toPitch, bias;
    private final long[] contactTimes;
    private final float[] contactPitches;
    private final boolean gentleEntry;

    /** A large-radius circle through the endpoints of the stroke in yaw/pitch space. */
    public static final class Arc {
        private final double centerYaw, centerPitch, radiusSquared, rootSign;
        private final float startYaw, startPitch;
        private final boolean bendLate;
        public Arc(float yaw, float pitch, float endYaw, double bend) {
            this(yaw, pitch, endYaw, bend, false);
        }
        public Arc(float yaw, float pitch, float endYaw, double bend, boolean bendLate) {
            startYaw = yaw;
            startPitch = pitch;
            this.bendLate = bendLate;
            double dx=endYaw-yaw, dy=Math.max(8, 86-pitch);
            double chord=Math.hypot(dx,dy);
            double sag=Math.copySign(Math.max(0.08, Math.min(Math.abs(bend), Math.abs(dx)*0.1)), bend);
            double offset=chord*chord/(8*sag)-sag/2;
            centerYaw=yaw+dx/2+dy/chord*offset;
            centerPitch=pitch+dy/2-dx/chord*offset;
            double x=yaw-centerYaw, y=pitch-centerPitch;
            radiusSquared=x*x+y*y;
            rootSign=Math.signum(x);
        }
        public float yaw(float pitch) {
            double y=pitch-centerPitch;
            float yaw = (float)(centerYaw+rootSign*Math.sqrt(Math.max(0,radiusSquared-y*y)));
            if (!bendLate) return yaw;
            // The first five-flat face is far behind the eye. Keep the early
            // part of the stroke inside it, then carry the bend into the turnout.
            double t = Math.max(0, Math.min(1, (pitch - startPitch) / Math.max(8, 86 - startPitch)));
            return startYaw + (float)((yaw - startYaw) * t * t * (3 - 2 * t));
        }
    }

    public FlatLine(long start, int duration, Arc arc, float fromPitch, float toPitch, float bias) {
        this.start = start;
        this.duration = duration;
        this.arc = arc;
        this.fromPitch = fromPitch;
        this.toPitch = toPitch;
        this.bias = bias;
        contactTimes = null;
        contactPitches = null;
        gentleEntry = false;
    }

    public FlatLine(Arc arc, long[] times, float[] pitches) {
        this(arc, times, pitches, false);
    }

    public FlatLine(Arc arc, long[] times, float[] pitches, boolean gentleEntry) {
        this.arc = arc;
        this.gentleEntry = gentleEntry;
        contactTimes = times.clone();
        contactPitches = pitches.clone();
        start = times[0];
        duration = (int)(times[times.length - 1] - start);
        fromPitch = pitches[0];
        toPitch = pitches[pitches.length - 1];
        bias = 0;
    }

    public float yaw(float pitch) { return arc.yaw(pitch); }

    public boolean hasContactSchedule() { return contactTimes != null; }

    /** Map a frame to the original stroke. Queued contacts arrive together at the next tick. */
    public long queuedSample(long wallTime, long pressTime) {
        long previousWall = start, previousPose = start;
        final int step = TurnPath.SAMPLES_PER_TICK;
        for (int i = 1; i < contactTimes.length; ) {
            long first = contactTimes[i++];
            long boundary = first + Math.floorMod(-first, (long)step);
            long last = first;
            while (i < contactTimes.length && contactTimes[i] <= boundary) last = contactTimes[i++];
            if (wallTime < boundary) {
                long elapsed = Math.max(0, wallTime - previousWall);
                return previousPose + elapsed * (first - previousPose) / (boundary - previousWall);
            }
            if (wallTime == boundary) return Math.max(first, Math.min(last, pressTime));
            previousWall = boundary;
            previousPose = last;
        }
        return previousPose;
    }

    public float pitch(long sample) {
        if (contactTimes != null) return openingPitch(sample);
        double t = Math.min(1, Math.max(0, (sample-start) / (double)duration));
        double u = t + bias*t*(1-t);
        // One acceleration and one deceleration across the entire row.
        double progress = u*u*(3-2*u);
        return fromPitch + (float)((toPitch-fromPitch)*progress);
    }

    /** Interpolate along the same arc with a continuous slope through each contact. */
    private float openingPitch(long sample) {
        if (sample <= start) return fromPitch;
        if (sample >= start + duration) return toPitch;
        int i = 0;
        while (sample > contactTimes[i + 1]) i++;
        double span = contactTimes[i + 1] - contactTimes[i];
        double t = (sample - contactTimes[i]) / span;
        if (gentleEntry && i == 0) {
            // Leave the raised sight with zero velocity and acceleration. Join
            // the first contact with its original position, velocity and curvature.
            double rest = 1 - t;
            t -= t * rest * rest * rest;
        }
        double left = 1 - t;
        return (float)(left * left * (1 + 2*t) * contactPitches[i] + t*t * (3 - 2*t) * contactPitches[i+1]
                + span * t * left * (left * slope(i) - t * slope(i+1)));
    }

    private double slope(int i) {
        if (i == 0) return 0;
        double a = (double)(contactPitches[i] - contactPitches[i-1]) / (contactTimes[i] - contactTimes[i-1]);
        if (i == contactTimes.length - 1) return a;
        double b = (double)(contactPitches[i+1] - contactPitches[i]) / (contactTimes[i+1] - contactTimes[i]);
        return a*b <= 0 ? 0 : 2*a*b/(a+b);
    }

    public float yawSpeed(long sample) { return yaw(pitch(sample))-yaw(pitch(sample-1)); }
}
