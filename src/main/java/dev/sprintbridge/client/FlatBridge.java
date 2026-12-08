package dev.sprintbridge.client;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** A straight row of side-face placements. Each click is checked against the real crosshair. */
final class FlatBridge {
    private final BridgeAim aim;

    FlatBridge(BridgeAim aim) { this.aim = aim; }

    BlockPos block(int index) { return aim.ledge().offset(aim.outward(), index); }

    static boolean canReachFive(ClientPlayerEntity player, OpeningLedge ledge) {
        return fiveAdvance(player, ledge, false) >= 4.85;
    }

    static int fiveEntryDelay(ClientPlayerEntity player, OpeningLedge ledge) {
        double clearance = fiveAdvance(player, ledge, true) - 4.5;
        return Math.clamp((int)Math.ceil((.10 - clearance) / .04), 0, 3);
    }

    private static double fiveAdvance(ClientPlayerEntity player, OpeningLedge ledge, boolean beforeLanding) {
        Vec3d outward = ledge.outward().getDoubleVector();
        Vec3d facing = player.getRotationVector(0, player.getYaw());
        Vec3d start = player.getEntityPos().subtract(Vec3d.ofCenter(ledge.ledge()));
        double alignment = facing.dotProduct(outward);
        if (alignment < 0.94 || player.getVelocity().dotProduct(outward) <= 0) return 0;

        // Predict the powered sprint jump from the actual launch position. The first
        // move uses ground friction, then the remaining moves use air acceleration.
        Vec3d move = player.getVelocity().add(facing.multiply(0.2 + 0.1274));
        Vec3d travel = start.add(move);
        Vec3d velocity = move.multiply(0.546);
        double feet = player.getY() + 0.42;
        double rise = (0.42 - 0.08) * 0.98;
        double floor = ledge.ledge().getY() + 1;
        for (int tick = 2; tick <= 20; tick++) {
            move = velocity.add(outward.multiply(tick <= 3 ? 0.02548 : 0.0196));
            feet += rise;
            if (beforeLanding && rise <= 0 && feet <= floor) break;
            travel = travel.add(move);
            if (rise <= 0 && feet <= floor) break;
            velocity = move.multiply(0.91);
            rise = (rise - 0.08) * 0.98;
        }
        // Block five starts 4.5 blocks from the launch block's center. Allow some
        // room on its top for the final face contact and the first-grounded jump.
        double lateral = ledge.outward().getOffsetX() == 0 ? travel.x : travel.z;
        return Math.abs(lateral) <= 0.55 ? travel.dotProduct(outward) : 0;
    }

    static int ticksToFloor(ClientPlayerEntity player, int floorY) {
        double y = player.getY(), v = player.getVelocity().y;
        for (int tick = 1; tick <= 20; tick++) {
            y += v;
            if (v < 0 && y <= floorY) return tick;
            v = (v - 0.08) * 0.98;
        }
        return 21;
    }

    private static double landingCost(double atTouchdown, double beforeTouchdown, double target, double limit) {
        return Math.abs(atTouchdown - target) + 16 * Math.max(0, beforeTouchdown - limit);
    }

    boolean wouldOvershoot(ClientPlayerEntity player, int ticks, double target, boolean consecutive) {
        Vec3d position = player.getEyePos(), velocity = player.getVelocity();
        Vec3d beforeLanding = position;
        for (int t = ticks; t > 0; t--) {
            if (t == 1) beforeLanding = position;
            // At the start of the placement turn W gives way to strafe/back.
            // Forecast the shorter sprint window before deciding to release W.
            boolean sprint = Double.isFinite(target) ? t > 7 : t > 4 || t == 1;
            double acceleration = sprint ? .02548 : .0196;
            Vec3d step = velocity.subtract(aim.back().multiply(acceleration));
            position = position.add(step);
            velocity = step.multiply(0.91);
        }
        Vec3d front = Vec3d.ofCenter(block(4)).add(aim.outward().getDoubleVector().multiply(0.5));
        // Let the feet approach the edge, keeping a strip of the footprint on the block.
        double safeOverhang = player.getWidth() / 2.0 - .07;
        double powered = position.subtract(front).dotProduct(aim.outward().getDoubleVector());
        if (!Double.isFinite(target)) return powered > safeOverhang;
        double overlapLimit = player.getWidth() * .5 - .013;
        if (consecutive) {
            double preceding = beforeLanding.subtract(front).dotProduct(aim.outward().getDoubleVector());
            double best = landingCost(powered, preceding, target, overlapLimit);
            boolean releaseNow = false;
            // On the touchdown move the support check has already happened. A release
            // then costs takeoff speed on the following flat without improving support.
            for (int remaining = 2; remaining <= ticks; remaining++) {
                // Compare a coast now to a smaller one later; early release also drops sprint.
                double input = remaining > 7 ? .02548 : .0196;
                double loss = input * (1 - Math.pow(.91, remaining)) / .09;
                double previousLoss = remaining == 1 ? 0 : (loss - input) / .91;
                double cost = landingCost(powered - loss, preceding - previousLoss, target, overlapLimit)
                        + (remaining > 7 ? .025 : .001) + (remaining == 2 ? .014 : 0);
                if (cost < best) {
                    best = cost;
                    releaseNow = remaining == ticks;
                }
            }
            return releaseNow;
        }
        if (beforeLanding.subtract(front).dotProduct(aim.outward().getDoubleVector()) > overlapLimit) return true;
        // Withholding one air input affects every remaining move. Coast only
        // when it brings the expected landing closer to the selected coordinate.
        double coastDistance = .02548 * (1 - Math.pow(.91, ticks)) / (1 - .91);
        return powered - target > .5 * coastDistance;
    }

}
