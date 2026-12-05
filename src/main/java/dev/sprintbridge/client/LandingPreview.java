package dev.sprintbridge.client;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Read-only full-block preview. Every real placement still goes through the use key. */
final class LandingPreview {
    private static final List<Box> FULL_CUBE = List.of(new Box(0, 0, 0, 1, 1, 1));
    private static final double[] FACE_HEIGHTS = {0.25, 0.05, 0.45, 0.15, 0.35, 0.01, 0.49, 0.10, 0.20, 0.30, 0.40, 0.025, 0.475};

    record Tap(BlockHitResult hit, BlockPos destination, double margin, boolean keepYaw) {}
    // Compare landing types first, then use the edge margin to break ties.
    private static final double NORMAL_RISE = 10;
    private static final double EMERGENCY_RISE = 8;

    private final ClientWorld world;
    private final ClientPlayerEntity player;
    private final Vec3d back;
    private final Vec3d straightInput, diagonalInput, side;
    private final double reach;
    private final int raisedBlockY;
    private final boolean allowSixth;
    private final float returnArc;

    LandingPreview(ClientWorld world, ClientPlayerEntity player, Vec3d back, int takeoffBlockY, boolean allowSixth, float returnArc) {
        this.world = world;
        this.player = player;
        this.back = back;
        this.allowSixth = allowSixth;
        this.returnArc = returnArc;
        side = new Vec3d(back.z, 0, -back.x).multiply(Math.signum(returnArc));
        straightInput = back.multiply(-0.0196);
        diagonalInput = side.subtract(back).multiply(0.0196 / Math.sqrt(2));
        reach = player.getBlockInteractionRange();
        raisedBlockY = takeoffBlockY + 1;
    }

    record Touchdown(double advanceFromCenter, int ticks) {}

    Touchdown touchdown(BlockPos origin) {
        Vec3d position = player.getBoundingBox().getCenter();
        Vec3d velocity = player.getVelocity();
        double feet = player.getY();
        int ticks = 0;
        do {
            Vec3d move = velocity.add(straightInput);
            position = position.add(move);
            feet += move.y;
            velocity = drag(move);
            ticks++;
        } while ((velocity.y >= 0 || feet > raisedBlockY + 1) && ticks < 14);
        Vec3d offset = position.subtract(Vec3d.ofCenter(origin));
        return new Touchdown(-offset.dotProduct(back), ticks);
    }

    int brakeDuration(BlockPos origin, Touchdown touchdown) {
        // Keep momentum until the projected center is within 0.22 blocks of the
        // front edge. Retain all three braking ticks when an overhang is likely.
        double distanceToEdge = 3.5 - touchdown.advanceFromCenter;
        int requested = (int) Math.ceil((0.22 - distanceToEdge) * 6);
        requested = Math.max(0, Math.min(Math.min(3, touchdown.ticks), requested));
        // A diagonal key also produces real sideways movement. Leave room for the drift
        // that persists after the key comes up, especially on a one-block-wide ledge.
        double drift = player.getBoundingBox().getCenter().subtract(Vec3d.ofCenter(origin)).dotProduct(side)
                + player.getVelocity().dotProduct(side) / (1 - 0.91);
        int room = (int) Math.floor((0.45 - drift) / (0.0196 / Math.sqrt(2) / (1 - 0.91)));
        return Math.max(0, Math.min(requested, room));
    }

    record Plan(float pitch, int brakeTicks, double score) {}

    Plan choosePlan(BlockHitResult face, double horizontal, int requested) {
        Plan best = new Plan(Float.NaN, 0, Double.NEGATIVE_INFINITY);
        for (int ticks = requested; ticks >= 0; ticks--) {
            Plan option = choosePitch(face, horizontal, ticks);
            if (option.score > best.score) best = option;
            if (option.score >= NORMAL_RISE - 0.65) break;
        }
        return best;
    }

    private Plan choosePitch(BlockHitResult face, double horizontal, int brakeTicks) {
        double best = Double.NEGATIVE_INFINITY;
        float pitch = Float.NaN;
        for (double height : FACE_HEIGHTS) {
            double rise = player.getEyeY() - face.getBlockPos().getY() - height;
            double radians = Math.atan2(rise, horizontal);
            Vec3d ray = back.multiply(Math.cos(radians)).add(0, -Math.sin(radians), 0).multiply(reach);
            double score = trace(ray, List.of(), true, brakeTicks);
            if (score > best) {
                best = score;
                pitch = (float) Math.toDegrees(radians);
            }
        }
        return new Plan(pitch, brakeTicks, best);
    }

    float variedPitch(Plan plan, BlockHitResult first, double horizontal, double bias) {
        if (!Float.isFinite(plan.pitch())) return plan.pitch();
        double rise = player.getEyeY() - first.getBlockPos().getY();
        double height = rise - horizontal * Math.tan(Math.toRadians(plan.pitch()));
        double offset = Math.max(0.015, Math.min(0.485, height + (bias - 0.5) * 0.24));
        float varied = (float) Math.toDegrees(Math.atan2(rise - offset, horizontal));
        List<BlockPos> original = new ArrayList<>(), trial = new ArrayList<>();
        double oldScore = trace(pitchRay(plan.pitch()), List.of(), true, plan.brakeTicks(), original);
        double newScore = trace(pitchRay(varied), List.of(), true, plan.brakeTicks(), trial);
        return trial.equals(original) && newScore >= oldScore ? varied : plan.pitch();
    }

    private Vec3d pitchRay(float pitch) {
        double radians = Math.toRadians(pitch);
        return back.multiply(Math.cos(radians)).add(0, -Math.sin(radians), 0).multiply(reach);
    }

    Tap liveTap(Collection<BlockPos> placed) {
        Vec3d ray = player.getRotationVec(1).multiply(reach);
        if (trace(ray, placed, false, 0) >= EMERGENCY_RISE) return null;
        return findTap(player.getEyePos(), player.getBoundingBox(), player.getVelocity(), placed, List.of());
    }

    private double trace(Vec3d ray, Collection<BlockPos> existing, boolean testTap, int brakeTicks) {
        return trace(ray, existing, testTap, brakeTicks, new ArrayList<>());
    }

    private double trace(Vec3d ray, Collection<BlockPos> existing, boolean testTap, int brakeTicks, List<BlockPos> added) {
        Box body = player.getBoundingBox();
        Vec3d eye = player.getEyePos(), velocity = player.getVelocity();
        List<BlockPos> supports = new ArrayList<>(existing);
        Tap correction = null;
        for (int tick = 0; tick < 16; tick++) {
            if (allowSixth && testTap && added.size() == 5 && correction == null) {
                correction = findTap(eye, body, velocity, added, added);
            }
            BlockHitResult hit = pick(eye, eye.add(ray), added);
            if ((allowSixth || supports.size() < 5) && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos next = hit.getBlockPos().offset(hit.getSide());
                if (!supports.contains(next) && world.getBlockState(next).isReplaceable()
                        && !body.intersects(new Box(next))) {
                    added.add(next);
                    supports.add(next);
                }
            }
            Vec3d move = velocity.add(tick < brakeTicks ? diagonalInput : straightInput);
            Box nextBody = body.offset(move);
            double best = Double.NEGATIVE_INFINITY;
            for (BlockPos block : supports) {
                if (touchesOnDescent(body, nextBody, block)) {
                    double margin = landingMargin(nextBody, block);
                    double score = block.getY() >= raisedBlockY ? NORMAL_RISE : 0;
                    // An overhanging center can leave support by the next movement sample.
                    if (margin < -0.8) score -= 4;
                    best = Math.max(best, score + margin);
                }
            }
            if (Double.isFinite(best)) return result(best, correction);
            body = nextBody;
            eye = eye.add(move);
            velocity = drag(move);
        }
        return result(Double.NEGATIVE_INFINITY, correction);
    }

    private static double result(double normal, Tap correction) {
        return correction == null ? normal : Math.max(normal, EMERGENCY_RISE + correction.margin);
    }

    private BlockHitResult pick(Vec3d eye, Vec3d end, Collection<BlockPos> virtual) {
        BlockHitResult closest = world.raycast(new RaycastContext(eye, end,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
        double distance = eye.squaredDistanceTo(closest.getPos());
        for (BlockPos pos : virtual) {
            BlockHitResult hit = Box.raycast(FULL_CUBE, eye, end, pos);
            if (hit != null && eye.squaredDistanceTo(hit.getPos()) < distance) {
                closest = hit;
                distance = eye.squaredDistanceTo(hit.getPos());
            }
        }
        return closest;
    }

    private Tap findTap(Vec3d eye, Box body, Vec3d velocity, Collection<BlockPos> placed,
                        Collection<BlockPos> virtual) {
        Box landing = body;
        Box after = body;
        // The destination must support the feet on the descending part of this jump.
        for (int t = 0; t < 14; t++) {
            Vec3d move = velocity.add(straightInput);
            after = landing.offset(move);
            if (move.y < 0 && after.minY <= raisedBlockY + 1) break;
            velocity = drag(move);
            landing = after;
        }
        Tap best = null;
        for (BlockPos base : placed) {
            for (Direction side : Direction.values()) {
                BlockPos dest = base.offset(side);
                if (dest.getY() != raisedBlockY || !touchesOnDescent(landing, after, dest)
                        || placed.contains(dest) || !world.getBlockState(dest).isReplaceable()
                        || body.intersects(new Box(dest))) continue;
                double margin = landingMargin(after, dest);
                if (best != null && margin <= best.margin) continue;
                Vec3d center = Vec3d.ofCenter(base).add(side.getDoubleVector().multiply(0.5));
                // Prefer a pitch-only correction. The center of a face can lie on
                // the other side of the yaw boundary even when its surface is directly below.
                Vec3d offset = center.subtract(eye);
                double distance = switch (side.getAxis()) {
                    case X -> offset.x / back.x;
                    case Z -> offset.z / back.z;
                    case Y -> Math.max(0.001, offset.dotProduct(back));
                };
                if (distance > 0 && distance <= reach) {
                    Vec3d alongHeading = new Vec3d(back.x * distance, offset.y, back.z * distance);
                    BlockHitResult hit = tapHit(eye, alongHeading, base, side, virtual);
                    if (hit != null) {
                        best = new Tap(hit, dest, margin, true);
                        continue;
                    }
                }
                // A side correction must stay inside the arc back toward the jump heading.
                double rightTurn = Math.toDegrees(Math.atan2(back.x * offset.z - back.z * offset.x,
                        back.dotProduct(offset)));
                if (rightTurn * returnArc < 0 || Math.abs(rightTurn) > Math.abs(returnArc)) continue;
                BlockHitResult hit = tapHit(eye, offset, base, side, virtual);
                if (hit != null) best = new Tap(hit, dest, margin, false);
            }
        }
        return best;
    }

    private BlockHitResult tapHit(Vec3d eye, Vec3d delta, BlockPos base, Direction side,
                                  Collection<BlockPos> virtual) {
        if (delta.y >= 0 || delta.lengthSquared() > reach * reach) return null;
        BlockHitResult hit = pick(eye, eye.add(delta.normalize().multiply(reach)), virtual);
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(base)
                && hit.getSide() == side ? hit : null;
    }

    private static Vec3d drag(Vec3d move) {
        return new Vec3d(move.x * 0.91, (move.y - 0.08) * 0.98, move.z * 0.91);
    }

    private static boolean touchesOnDescent(Box before, Box after, BlockPos pos) {
        return after.minY < before.minY && before.minY >= pos.getY() + 1 && after.minY <= pos.getY() + 1
                && before.maxX > pos.getX() && before.minX < pos.getX() + 1
                && before.maxZ > pos.getZ() && before.minZ < pos.getZ() + 1;
    }

    private double landingMargin(Box after, BlockPos pos) {
        Vec3d center = after.getCenter();
        return (center.x - pos.getX() - 0.5) * back.x + (center.z - pos.getZ() - 0.5) * back.z;
    }
}
