package dev.sprintbridge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.*;
import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.*;
import net.minecraft.util.*;
import dev.sprintbridge.core.AimRandom;
import static dev.sprintbridge.client.Legacy.*;




/** Predict visible block faces using ordinary movement before committing the next input. */
final class SpeedFinish {
    static final class Window {
        final float low;
        final float high;
        Window(float low, float high) {
            this.low = low;
            this.high = high;
        }
        float low() { return low; }
        float high() { return high; }
}
    private final BridgeAim aim;
    private final Vec3d[] eyes;
    private final Box[] bodies;
    private final Vec3d heading;
    private final int touchdown;
    private final double reach;
    private final float sightFraction, preferredDip;

    SpeedFinish(BridgeAim aim, EntityPlayerSP player, float yaw, int coastTicks, int coastDelay, int lateCoast, int brakeTicks, int sign,
                float sightFraction, float preferredDip, Vec3d[] turningInputs) {
        this.aim = aim;
        this.sightFraction = sightFraction;
        this.preferredDip = preferredDip;
        reach = getBlockInteractionRange(player);
        heading = rotation(0, yaw);
        touchdown = player.onGround ? 0 : FlatBridge.ticksToFloor(player, aim.ledge().getY() + 2);
        eyes = new Vec3d[touchdown + 4];
        bodies = new Box[eyes.length];
        Vec3d diagonal = rotation(0, yaw + 180 - sign * 45);
        Vec3d origin = BridgeMovementInput.steeringPosition(player);
        eyes[0] = origin.add(0, player.getEyeHeight(), 0);
        bodies[0] = getBoundingBox(player).offset(origin.x-player.posX, 0, origin.z-player.posZ);
        Vec3d velocity = BridgeMovementInput.steeringVelocity(player);
        for (int t = 1; t < eyes.length; t++) {
            double acceleration = t > touchdown ? 0.098 : .0196;
            Vec3d input = heading.negate();
            if (t <= brakeTicks) input = input.add(heading.z * sign, 0, -heading.x * sign).normalize();
            if (t <= touchdown && (t > coastDelay && t <= coastDelay + coastTicks || t > touchdown - lateCoast)) acceleration = 0;
            Vec3d movement = turningInputs != null && t <= turningInputs.length && acceleration != 0 && t <= touchdown
                    ? turningInputs[t - 1] : input.multiply(acceleration);
            // A press is consumed before movement. From the first Classic use
            // onward the entire placement phase holds the mirrored diagonal.
            if (turningInputs != null && t >= turningInputs.length)
                movement = diagonal.multiply(t > touchdown ? .098 : .0196);
            if (t <= touchdown && t > touchdown - lateCoast) movement = Vec3d.ZERO;
            Vec3d step = velocity.add(movement);
            if (t >= touchdown) step = new Vec3d(step.x, aim.ledge().getY() + 2 - bodies[t-1].minY, step.z);
            eyes[t] = eyes[t-1].add(step);
            bodies[t] = bodies[t-1].offset(step);
            double drag = t > touchdown ? 0.546 : 0.91;
            velocity = new Vec3d(step.x * drag, (step.y - 0.08) * 0.98, step.z * drag);
        }
    }

    // The last horizontal step follows the vertical collision in vanilla.
    // Check both axes on the touchdown block using the preceding footprint.
    boolean hasLandingFooting() {
        if (touchdown == 0) return true;
        Box body = bodies[touchdown - 1];
        BlockPos cap = aim.speedFace(3).destination();
        double x = Math.min(body.maxX, cap.getX()+1) - Math.max(body.minX, cap.getX());
        double z = Math.min(body.maxZ, cap.getZ()+1) - Math.max(body.minZ, cap.getZ());
        return x > .018 && z > .018;
    }

    double landingAdvance() {
        return bodies[touchdown].center().subtract(Vec3d.ofCenter(aim.ledge())).dotProduct(unit(aim.outward()));
    }

    int ticksToLanding() { return touchdown; }

    double sideExitCost(int sign, boolean centered) {
        Vec3d row = unit(aim.outward());
        Vec3d side = new Vec3d(-row.z * sign, 0, row.x * sign);
        Vec3d relative = bodies[touchdown].center().subtract(Vec3d.ofCenter(aim.ledge()));
        double velocity = touchdown == 0 ? 0 : .91 * eyes[touchdown].subtract(eyes[touchdown - 1]).dotProduct(side);
        double exit = relative.dotProduct(side) + 3 * velocity;
        if (centered) return .12 * Math.abs(exit) + 2 * Math.max(0, Math.abs(exit) - .25);
        return 3 * Math.max(0, -.20 - exit) + 3 * Math.max(0, exit - .62);
    }

    double forwardSpeedAtLanding() {
        if (touchdown == 0) return 0;
        return eyes[touchdown].subtract(eyes[touchdown - 1]).dotProduct(unit(aim.outward())) * .91;
    }

    static final class ClassicLook {

        final float pitch;

        final int turnTicks;

        final float dip;

        final boolean capLast;

        final int dipFrom;

        final int dipUntil;

        final int fourthTick;

        ClassicLook(float pitch, int turnTicks, float dip, boolean capLast, int dipFrom, int dipUntil, int fourthTick) {

            this.pitch = pitch;

            this.turnTicks = turnTicks;

            this.dip = dip;

            this.capLast = capLast;

            this.dipFrom = dipFrom;

            this.dipUntil = dipUntil;

            this.fourthTick = fourthTick;

        }

        float pitch() { return pitch; }

        int turnTicks() { return turnTicks; }

        float dip() { return dip; }

        boolean capLast() { return capLast; }

        int dipFrom() { return dipFrom; }

        int dipUntil() { return dipUntil; }

        int fourthTick() { return fourthTick; }

        boolean gradualDip() { return dipFrom < fourthTick; }
    }

    enum FirstContact { EXACT, WIDEST }

    ClassicLook classicLook(int entryTicks, FirstContact contact) {
        ClassicLook look = classicLook(entryTicks, false, false, contact);
        if (entryTicks == 0 || (look != null && (contact != FirstContact.EXACT || look.dipUntil() == entryTicks + 4))) return look;
        ClassicLook otherOrder = classicLook(entryTicks, true, false, contact);
        if (otherOrder != null && (look == null || otherOrder.dipUntil() < look.dipUntil())) look = otherOrder;
        if (look == null) look = classicLook(entryTicks, false, true, contact);
        if (look == null) look = classicLook(entryTicks, true, true, contact);
        return look;
    }

    private ClassicLook classicLook(int entryTicks, boolean capLast, boolean allowLanding, FirstContact contact) {
        int[] order = capLast ? new int[]{0, 1, 2, 3, 4} : new int[]{0, 1, 2, 4, 3};
        boolean supported = touchdown > 0 && (supports(bodies[touchdown-1], aim.speedFace(2).destination())
                || capLast && supports(bodies[touchdown-1], aim.speedFace(3).destination()));
        int limit = touchdown + (allowLanding && supported ? 1 : 0);
        int firstTick = entryTicks == 0 ? 2 : entryTicks - 1;
        int earliestTick = entryTicks == 0 ? 0 : firstTick;
        if (limit - earliestTick < order.length) return null;
        Window[][] windows = new Window[order.length][limit];
        for (int index = 0; index < order.length; index++) {
            BridgeAim.Face face = aim.speedFace(order[index]);
            Box block = new Box(face.destination());
            // Reserve a different tick for every earlier and later placement.
            boolean reachable = false;
            int lastTick = limit - (order.length - index);
            for (int tick = earliestTick + index; tick <= lastTick; tick++) {
                if (tick == touchdown && index != order.length - 1) continue;
                if ((entryTicks > 0 ? bodies[tick].expand(.035, 0, .035) : bodies[tick]).intersects(block)) continue;
                Window fit = entryTicks > 0
                        ? window(aim, face, eyes[tick], heading, reach, .045, .06)
                        : window(face, eyes[tick]);
                windows[index][tick] = fit;
                if (fit != null) reachable = true;
            }
            if (!reachable) return null;
        }
        // Plan the high sight and the final dip together. The first four real
        // contacts share one angle. The last samples a slightly steeper ray.
        for (int first = firstTick; first >= earliestTick; first--) {
            for (int end = first + 4; end < limit; end++) {
                Window last = windows[4][end];
                if (last == null) continue;
                for (int fourth = end - 1; fourth >= first + 3; fourth--) {
                    Window penultimate = windows[3][fourth];
                    if (penultimate == null) continue;
                    ClassicLook best = fitFirstThree(windows, first, fourth, end, capLast, contact, entryTicks == 0);
                    if (best != null) return best;
                }
            }
        }
        return null;
    }

    private ClassicLook fitFirstThree(Window[][] windows, int first, int fourth, int end,
                                      boolean capLast, FirstContact contact, boolean allowEarlyDip) {
        Window penultimate = windows[3][fourth], last = windows[4][end];
        ClassicLook best = null, gradual = null;
        float bestMargin = 0;
        int lastFirst = contact == FirstContact.EXACT ? first : fourth - 3;
        for (int t = first; t <= lastFirst; t++) {
            Window firstFace = windows[0][t];
            if (firstFace == null) continue;
            for (int second = t+1; second < fourth-1; second++) {
                Window w2 = windows[1][second];
                if (w2 == null) continue;
                for (int third = second+1; third < fourth; third++) {
                    Window w3 = windows[2][third];
                    if (w3 == null) continue;
                    float baseLow = Math.max(firstFace.low, Math.max(w2.low, w3.low));
                    float baseHigh = Math.min(firstFace.high, Math.min(w2.high, w3.high));
                    if (baseLow >= baseHigh) continue;
                    float low = Math.max(baseLow, penultimate.low), high = Math.min(baseHigh, penultimate.high);
                    if (allowEarlyDip && gradual == null && entryCanDip(baseLow, baseHigh, penultimate, last)) {
                        gradual = fitGradualDip(baseLow, baseHigh, penultimate, last, t, third, fourth, end, capLast);
                    }
                    // Prefer a modest dip. A tight face may permit less; both endpoints must fit.
                    if (low > high || low > last.high) continue;
                    float dip = Math.min(12, Math.max(0, Math.min(last.high - low,
                            Math.max(preferredDip, last.low - high + .8f))));
                    low = Math.max(low, last.low - dip);
                    high = Math.min(high, last.high - dip);
                    if (high - low <= bestMargin) continue;
                    bestMargin = high - low;
                    best = new ClassicLook(low + sightFraction * (high - low), t + 1, dip, capLast, fourth + 1,
                            end + 1, fourth + 1);
                }
            }
        }
        return best != null ? best : gradual;
    }

    private static boolean entryCanDip(float low, float high, Window fourth, Window last) {
        return low <= fourth.high && low <= last.high && high + 12 >= last.low;
    }

    /** Keep a fixed pitch through contact three, then follow one downward curve through four and five. */
    private ClassicLook fitGradualDip(float low, float high, Window fourth, Window last,
                                      int firstTick, int thirdTick, int fourthTick, int endTick, boolean capLast) {
        double t = (fourthTick - thirdTick) / (double)(endTick - thirdTick);
        double progress = t * t * (3 - 2 * t);
        // At the last two contacts the pitch must be base + progress*dip and base + dip.
        // Intersect the allowed separations for each pair of face windows first.
        double minDip = Math.max(0, Math.max(last.low - high,
                Math.max((fourth.low - high) / progress, (last.low - fourth.high) / (1 - progress))));
        double maxDip = Math.min(12, Math.min(last.high - low,
                Math.min((fourth.high - low) / progress, (last.high - fourth.low) / (1 - progress))));
        if (minDip >= maxDip) return null;
        double margin = .2 * (maxDip - minDip);
        float dip = (float)Legacy.clamp(preferredDip, minDip + margin, maxDip - margin);
        float lo = (float)Math.max(low, Math.max(fourth.low - progress * dip, last.low - dip));
        float hi = (float)Math.min(high, Math.min(fourth.high - progress * dip, last.high - dip));
        if (hi <= lo) return null;
        return new ClassicLook(lo + sightFraction * (hi - lo), firstTick + 1, dip, capLast, thirdTick + 1,
                endTick + 1, fourthTick + 1);
    }

    // Ease from the fourth contact through the fifth, then carry that rate into the turnout.
    static double placementProgress(double t, double ease) {
        return t*t*t * (1 - (1-ease)*t*(1-t));
    }

    static double placementSlope(double t, double ease) {
        return t*t * (3 + (1-ease)*t*(5*t - 4));
    }

    static double placementAcceleration(double t, double ease) {
        return t * (6 + (1-ease)*t*(20*t - 12));
    }

    private boolean supports(Box body, BlockPos pos) {
        return pos.getY() == aim.ledge().getY() + 1 && body.maxX > pos.getX() && body.minX < pos.getX() + 1
                && body.maxZ > pos.getZ() && body.minZ < pos.getZ() + 1;
    }

    private Window window(BridgeAim.Face face, Vec3d eye) {
        return window(face, eye, .035);
    }

    private Window window(BridgeAim.Face face, Vec3d eye, double inset) {
        return window(aim, face, eye, heading, reach, inset);
    }

    static Window window(BridgeAim aim, BridgeAim.Face face, Vec3d eye, Vec3d heading, double reach, double inset) {
        return window(aim, face, eye, heading, reach, inset, .02);
    }

    static Window window(BridgeAim aim, BridgeAim.Face face, Vec3d eye, Vec3d heading, double reach, double inset, double sideInset) {
        Vec3d outward = unit(aim.outward());
        Vec3d front = Vec3d.ofCenter(face.anchor()).add(outward.multiply(0.5));
        double toward = -heading.dotProduct(outward);
        double run = eye.subtract(front).dotProduct(outward) / toward;
        boolean top = face.side() == EnumFacing.UP;
        if (toward <= 0 || run <= 0 && !top) return null;
        double drop = eye.y - face.anchor().getY() - 1;
        double near = top ? Math.max(0.001, run + inset / toward) : run;
        double far = top ? run + (1 - inset) / toward : run;
        if (far <= near && top || far <= 0 || drop <= 0) return null;
        boolean alongX = aim.outward().getFrontOffsetX() == 0;
        double start = alongX ? eye.x - face.anchor().getX() : eye.z - face.anchor().getZ();
        double drift = alongX ? heading.x : heading.z;
        if (Math.abs(drift) > 0.0001) {
            double lo = (sideInset - start) / drift, hi = (1 - sideInset - start) / drift;
            near = Math.max(near, Math.min(lo, hi));
            far = Math.min(far, Math.max(lo, hi));
        } else if (start < sideInset || start > 1 - sideInset) return null;
        if (far < near || near * near + drop * drop > reach * reach) return null;
        double lo = Math.toDegrees(Math.atan2(drop + (top ? 0 : inset), far));
        double hi = Math.toDegrees(Math.atan2(drop + (top ? 0 : 1 - inset), near));
        return new Window((float)lo + 0.08f, (float)hi - 0.08f);
    }
}
