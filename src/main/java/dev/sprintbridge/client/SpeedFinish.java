package dev.sprintbridge.client;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Set;

/** Predict visible block faces using ordinary movement before committing the next input. */
final class SpeedFinish {
    record Contact(BridgeAim.Face face, float pitch, int moves, double score) {}
    private record Window(float low, float high) {}
    private final BridgeAim aim;
    private final Vec3d[] eyes;
    private final Box[] bodies;
    private final Vec3d heading;
    private final int touchdown;
    private final double reach;
    private final Set<BlockPos> built;

    SpeedFinish(BridgeAim aim, ClientPlayerEntity player, float yaw, Set<BlockPos> built, int coastTicks, int brakeTicks, int sign) {
        this(aim, player, yaw, built, 0, coastTicks, brakeTicks, sign, false);
    }

    SpeedFinish(BridgeAim aim, ClientPlayerEntity player, float yaw, Set<BlockPos> built, int poweredTicks, int coastTicks, int brakeTicks, int sign, boolean sprintEntry) {
        this.aim = aim;
        this.built = built;
        reach = player.getBlockInteractionRange();
        heading = player.getRotationVector(0, yaw);
        touchdown = player.isOnGround() ? 0 : FlatBridge.ticksToFloor(player, aim.ledge().getY() + 2);
        eyes = new Vec3d[touchdown + 4];
        bodies = new Box[eyes.length];
        eyes[0] = player.getEyePos();
        bodies[0] = player.getBoundingBox();
        Vec3d velocity = player.getVelocity();
        for (int t = 1; t < eyes.length; t++) {
            double acceleration = t > touchdown ? 0.098 : sprintEntry && t == 1 ? .02548 : .0196;
            Vec3d input = heading.negate();
            if (t <= brakeTicks) input = input.add(heading.z * sign, 0, -heading.x * sign).normalize();
            if (t > poweredTicks && t <= poweredTicks + coastTicks && t <= touchdown) acceleration = 0;
            Vec3d step = velocity.add(input.multiply(acceleration));
            if (t >= touchdown) step = new Vec3d(step.x, aim.ledge().getY() + 2 - bodies[t-1].minY, step.z);
            eyes[t] = eyes[t-1].add(step);
            bodies[t] = bodies[t-1].offset(step);
            double drag = t > touchdown ? 0.546 : 0.91;
            velocity = new Vec3d(step.x * drag, (step.y - 0.08) * 0.98, step.z * drag);
        }
    }

    double landingAdvance() {
        return bodies[touchdown].getCenter().subtract(Vec3d.ofCenter(aim.ledge())).dotProduct(aim.outward().getDoubleVector());
    }

    double forwardSpeedAtLanding() {
        if (touchdown == 0) return 0;
        return eyes[touchdown].subtract(eyes[touchdown - 1]).dotProduct(aim.outward().getDoubleVector()) * .91;
    }

    record ClassicLook(float pitch, int turnTicks) {}

    ClassicLook classicLook(boolean pairLast, boolean timedEntry, boolean earliestContact) {
        return classicLook(pairLast, timedEntry, earliestContact, pairLast);
    }

    ClassicLook classicLook(boolean pairLast, boolean timedEntry, boolean earliestContact, boolean allowLandingContact) {
        int[] order = pairLast ? new int[]{0, 1, 2, 4} : new int[]{0, 1, 2, 4, 3};
        // The central block can support the landing before the outer block is attached.
        boolean innerSupport = touchdown > 0 && supports(bodies[touchdown-1], aim.speedFace(2).destination());
        int limit = touchdown + (allowLandingContact && innerSupport ? 1 : 0);
        Window[][] windows = new Window[order.length][limit];
        for (int contact = 0; contact < order.length; contact++) {
            var face = aim.speedFace(order[contact]);
            Box block = new Box(face.destination());
            for (int tick = contact; tick < limit; tick++) {
                if (tick == touchdown && contact != order.length - 1) continue;
                if (pairLast && contact == 3 && window(aim.speedFace(3), eyes[tick]) == null) continue;
                if (bodies[tick].intersects(block)) continue;
                Window fit = window(face, eyes[tick]);
                if (fit != null && earliestContact && pairLast && contact == 3) {
                    // The sprint entry can carry the real eye slightly farther than
                    // straight backward input. Leave room inside the final top edge.
                    fit = new Window(fit.low, fit.high - 1.5f);
                }
                windows[contact][tick] = fit;
            }
        }
        // Leave the modern entry turn its full three ticks whenever the first face permits it.
        for (int earliest = 2; earliest >= (timedEntry ? 1 : 0); earliest--) {
            if (earliestContact) {
                for (int t = earliest; t <= limit - order.length; t++) {
                    Window face = windows[0][t];
                    if (face == null) continue;
                    Window shared = widest(windows, 1, t + 1, face);
                    if (shared != null && shared.high - shared.low >= 0.25f)
                        return new ClassicLook((shared.low + shared.high) / 2, t + 1);
                }
            }
            Window shared = widest(windows, 0, earliest, new Window(0, 90));
            if (shared != null) {
                float pitch = (shared.low + shared.high) / 2;
                for (int t = earliest; t < limit; t++) {
                    Window first = windows[0][t];
                    if (first != null && pitch >= first.low && pitch <= first.high) return new ClassicLook(pitch, t + 1);
                }
            }
        }
        return null;
    }

    // Intersect the five angular windows. The entire placement uses their shared midpoint.
    private static Window widest(Window[][] faces, int index, int earliest, Window allowed) {
        Window best = null;
        int last = faces[index].length - (faces.length - index);
        for (int t = earliest; t <= last; t++) {
            Window face = faces[index][t];
            if (face == null) continue;
            float low = Math.max(allowed.low, face.low), high = Math.min(allowed.high, face.high);
            if (low > high) continue;
            Window intersection = new Window(low, high);
            Window candidate = index + 1 == faces.length ? intersection : widest(faces, index + 1, t + 1, intersection);
            if (candidate != null && (best == null || candidate.high - candidate.low > best.high - best.low)) best = candidate;
        }
        return best;
    }

    /** A single pitch must intersect every remaining face at its own movement sample. */
    Contact fixedTwoSupports(float pitch, int earliest, boolean recoveringFromFive) {
        int remaining = 5 - built.size();
        if (remaining <= 0) return null;
        int lastTick = touchdown;
        if (recoveringFromFive && touchdown > 0) {
            BlockPos inner = aim.flatSpeedFace(3).destination();
            while (lastTick < touchdown + 2 && supports(bodies[lastTick - 1], inner)) lastTick++;
        }
        Window[][] windows = new Window[remaining][lastTick + 1];
        BridgeAim.Face first = null;
        int i = 0;
        for (int index = 0; index < 5; index++) {
            BridgeAim.Face face = aim.flatSpeedFace(index);
            if (built.contains(face.destination())) continue;
            if (first == null) first = face;
            Box block = new Box(face.destination());
            for (int t = earliest + i; t <= lastTick; t++) {
                if (bodies[t].intersects(block)) continue;
                // At touchdown the preceding block must already support the landing move.
                if (t >= touchdown && t > 0 && (index != 4
                        || !supports(bodies[t - 1], aim.flatSpeedFace(3).destination()))) continue;
                windows[i][t] = window(face, eyes[t], .012);
            }
            i++;
        }
        Window allowed = Float.isFinite(pitch) ? new Window(pitch, pitch) : new Window(0, 90);
        if (touchdown > 0) {
            Window[] last = windows[remaining - 1];
            windows[remaining - 1] = java.util.Arrays.copyOf(last, touchdown);
            Contact airborne = commonLook(first, windows, allowed, earliest, touchdown - 1);
            if (airborne != null) return new Contact(first, airborne.pitch, airborne.moves, airborne.score + 10);
            windows[remaining - 1] = last;
        }
        return commonLook(first, windows, allowed, earliest, lastTick);
    }

    private Contact commonLook(BridgeAim.Face first, Window[][] windows, Window allowed, int earliest, int lastTick) {
        int remaining = windows.length;
        for (int t = earliest; t + remaining - 1 <= lastTick; t++) {
            Window face = windows[0][t];
            if (face == null) continue;
            float low = Math.max(face.low, allowed.low), high = Math.min(face.high, allowed.high);
            if (low > high) continue;
            Window shared = remaining == 1 ? new Window(low, high)
                    : widest(windows, 1, t + 1, new Window(low, high));
            if (shared == null) continue;
            double margin = shared.high - shared.low;
            return new Contact(first, (shared.high + shared.low) * .5f, t, Math.min(3, margin));
        }
        return null;
    }

    private boolean supports(Box body, BlockPos pos) {
        return pos.getY() == aim.ledge().getY() + 1 && body.maxX > pos.getX() && body.minX < pos.getX() + 1
                && body.maxZ > pos.getZ() && body.minZ < pos.getZ() + 1;
    }

    private Window window(BridgeAim.Face face, Vec3d eye) {
        return window(face, eye, .035);
    }

    private Window window(BridgeAim.Face face, Vec3d eye, double inset) {
        Vec3d outward = aim.outward().getDoubleVector();
        Vec3d front = Vec3d.ofCenter(face.anchor()).add(outward.multiply(0.5));
        double toward = -heading.dotProduct(outward);
        double run = eye.subtract(front).dotProduct(outward) / toward;
        boolean top = face.side() == Direction.UP;
        if (toward <= 0 || run <= 0 && !top) return null;
        double drop = eye.y - face.anchor().getY() - 1;
        double near = top ? Math.max(0.001, run + inset / toward) : run;
        double far = top ? run + (1 - inset) / toward : run;
        if (far <= near && top || far <= 0 || drop <= 0) return null;
        boolean alongX = aim.outward().getOffsetX() == 0;
        double start = alongX ? eye.x - face.anchor().getX() : eye.z - face.anchor().getZ();
        double drift = alongX ? heading.x : heading.z;
        if (Math.abs(drift) > 0.0001) {
            double lo = (0.02 - start) / drift, hi = (0.98 - start) / drift;
            near = Math.max(near, Math.min(lo, hi));
            far = Math.min(far, Math.max(lo, hi));
        } else if (start < 0.02 || start > 0.98) return null;
        if (far < near || near * near + drop * drop > reach * reach) return null;
        double lo = Math.toDegrees(Math.atan2(drop + (top ? 0 : inset), far));
        double hi = Math.toDegrees(Math.atan2(drop + (top ? 0 : 1 - inset), near));
        return new Window((float)lo + 0.08f, (float)hi - 0.08f);
    }
}
