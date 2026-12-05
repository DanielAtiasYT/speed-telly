package dev.sprintbridge.client;

import dev.sprintbridge.client.mixin.BlockItemAccessor;
import net.minecraft.block.Block;
import net.minecraft.block.ShapeContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.RaycastContext;

/** First 4BF attachment, selected from exposed surfaces of the launch block. */
record OpeningLedge(BlockPos ledge, Direction outward) {
    private static final double[] WIDTHS = {0.5, 0.25, 0.75, 0.125, 0.875, 0.02, 0.98};
    private static final double[] HEIGHTS = {0.5, 0.25, 0.75, 0.05, 0.95, 0.01, 0.99};
    private static final double[] APPROACH_DISTANCES = {2.25, 2.75, 1.75};
    record Angles(float yaw, float pitch) {}

    float approachYaw(ClientPlayerEntity player, float laneYaw) {
        Vec3d pos = player.getEntityPos();
        Vec3d side = player.getRotationVector(0, laneYaw + 90);
        double offset = pos.subtract(Vec3d.ofCenter(player.getBlockPos())).dotProduct(side);
        double inward = MathHelper.clamp(offset, -0.22, 0.22) - offset;
        double runway = Vec3d.ofCenter(ledge).subtract(pos).dotProduct(outward.getDoubleVector()) + 0.5;
        return laneYaw + (float)Math.toDegrees(Math.atan2(inward, Math.max(2, runway)));
    }

    static boolean partial(net.minecraft.world.World world, ClientPlayerEntity player, BlockPos pos) {
        return !Block.isShapeFullCube(world.getBlockState(pos).getOutlineShape(world, pos, ShapeContext.of(player)));
    }

    // Check the visible runway before claiming the player's keys. A longer runway is
    // checked again at takeoff, when its actual supporting block is known.
    static OpeningLedge upcoming(ClientWorld world, ClientPlayerEntity player) {
        var footing = player.supportingBlockPos.orElseGet(player::getSteppingPos);
        Surface last = new Surface(footing, player.getY());
        Vec3d direction = player.getRotationVector(0, player.getYaw());
        for (double distance = 0.25; distance <= 10.0; distance += 0.25) {
            Vec3d sample = player.getEntityPos().add(direction.multiply(distance));
            Surface next = supportAt(world, player, sample, last);
            if (next == null) return along(last.block(), player);
            last = next;
        }
        return null;
    }

    record Surface(BlockPos block, double height) {}

    static Surface supportAt(ClientWorld world, ClientPlayerEntity player, Vec3d sample, Surface from) {
        BlockPos cell = BlockPos.ofFloored(sample.x, from.block().getY(), sample.z);
        Surface best = null;
        for (int dy = -1; dy <= 1; dy++) {
            BlockPos candidate = cell.up(dy);
            var shape = world.getBlockState(candidate).getCollisionShape(world, candidate);
            for (Box box : shape.getBoundingBoxes()) {
                double top = candidate.getY() + box.maxY;
                double x = sample.x - candidate.getX(), z = sample.z - candidate.getZ();
                if (x < box.minX || x > box.maxX || z < box.minZ || z > box.maxZ
                        || Math.abs(top - from.height()) > 0.601 || (best != null && top <= best.height())) continue;
                // At a tread boundary, sample just inside this surface. A box centered
                // on the seam would also collide with the neighboring, higher tread.
                double px = candidate.getX() + MathHelper.clamp(x, box.minX + 0.002, box.maxX - 0.002);
                double pz = candidate.getZ() + MathHelper.clamp(z, box.minZ + 0.002, box.maxZ - 0.002);
                Box headroom = new Box(px - 0.001, top + 0.001, pz - 0.001,
                        px + 0.001, top + player.getHeight(), pz + 0.001);
                if (world.isSpaceEmpty(player, headroom)) best = new Surface(candidate, top);
            }
        }
        return best;
    }

    static OpeningLedge along(BlockPos pos, ClientPlayerEntity player) {
        Vec3d heading = player.getRotationVector(0, player.getYaw());
        double tx = Math.abs(heading.x) < 1e-6 ? Double.POSITIVE_INFINITY
                : (pos.getX() + (heading.x > 0 ? 1 : 0) - player.getX()) / heading.x;
        double tz = Math.abs(heading.z) < 1e-6 ? Double.POSITIVE_INFINITY
                : (pos.getZ() + (heading.z > 0 ? 1 : 0) - player.getZ()) / heading.z;
        Direction xSide = heading.x > 0 ? Direction.EAST : Direction.WEST;
        Direction zSide = heading.z > 0 ? Direction.SOUTH : Direction.NORTH;
        Direction side = tx < tz ? xSide : zSide;
        Direction other = tx < tz ? zSide : xSide;
        // Near a runway corner the ray can cross into the adjacent runway block
        // before it crosses the exposed front face used by the four-block row.
        if (!player.getEntityWorld().getBlockState(pos.offset(side)).isReplaceable()
                && heading.dotProduct(other.getDoubleVector()) > 0.7
                && player.getEntityWorld().getBlockState(pos.offset(other)).isReplaceable()) side = other;
        return new OpeningLedge(pos, side);
    }

    boolean canApproach(ClientWorld world, ClientPlayerEntity player) {
        Vec3d forward = player.getRotationVector(0, player.getYaw());
        Vec3d normal = outward.getDoubleVector();
        double along = forward.dotProduct(normal);
        if (along <= 0) return false;
        double toFace = Vec3d.ofCenter(ledge).subtract(player.getEyePos()).dotProduct(normal) + 0.5;
        // Preview the descending approach from beyond the ledge. The live click
        // repeats the raycast and the item-specific placement check from the real eye.
        for (double run : APPROACH_DISTANCES) {
            Vec3d point = player.getEyePos().add(forward.multiply((toFace + run) / along));
            Vec3d eye = new Vec3d(point.x, ledge.getY() + 3.35, point.z);
            if (find(world, player, eye, player.getYaw() - 180, false) != null) return true;
        }
        return false;
    }

    Angles find(ClientWorld world, ClientPlayerEntity player, Vec3d eye, float backYaw, boolean live) {
        return find(world, player, eye, backYaw, live, 0.5);
    }

    Angles find(ClientWorld world, ClientPlayerEntity player, Vec3d eye, float backYaw, boolean live, double preferredHeight) {
        if (!(player.getMainHandStack().getItem() instanceof BlockItem)) return null;
        var face = new BridgeAim.Face(ledge, outward);
        VoxelShape shape = world.getBlockState(ledge).getOutlineShape(world, ledge, ShapeContext.of(player));
        boolean xNormal = outward.getAxis() == Direction.Axis.X;
        Vec3d back = player.getRotationVector(0, backYaw);
        double reach = player.getBlockInteractionRange();
        Angles best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Box box : shape.getBoundingBoxes()) {
            double plane = outward.getDirection() == Direction.AxisDirection.POSITIVE
                    ? box.getMax(outward.getAxis()) : box.getMin(outward.getAxis());
            double run = xNormal ? (ledge.getX() + plane - eye.x) / back.x : (ledge.getZ() + plane - eye.z) / back.z;
            if (!(run > 0)) continue;
            double lo = xNormal ? box.minZ : box.minX, hi = xNormal ? box.maxZ : box.maxX;
            double aligned = xNormal ? eye.z + back.z * run - ledge.getZ() : eye.x + back.x * run - ledge.getX();
            for (int i = -1; i < WIDTHS.length; i++) {
                double width = i < 0 ? MathHelper.clamp(aligned, lo + 0.001, hi - 0.001) : lo + (hi - lo) * WIDTHS[i];
                for (int j = -1; j < HEIGHTS.length; j++) {
                    double fraction = j < 0 ? preferredHeight : HEIGHTS[j];
                    double height = box.minY + (box.maxY - box.minY) * fraction;
                    Vec3d target = new Vec3d(ledge.getX() + (xNormal ? plane : width), ledge.getY() + height,
                            ledge.getZ() + (xNormal ? width : plane));
                    Vec3d delta = target.subtract(eye);
                    if (delta.lengthSquared() > reach * reach) continue;
                    float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
                    double score = Math.abs(MathHelper.wrapDegrees(yaw - backYaw)) + Math.abs(fraction - preferredHeight) * 0.01;
                    if (score >= bestScore) continue;
                    BlockHitResult hit = world.raycast(new RaycastContext(eye, eye.add(delta.normalize().multiply(reach)),
                            RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
                    if (!face.matches(hit) || hit.getPos().squaredDistanceTo(target) > 1.0e-6
                            || !placeable(player, hit, live)) continue;
                    bestScore = score;
                    best = new Angles(yaw, (float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalLength())));
                }
            }
        }
        return best;
    }

    boolean placeable(ClientPlayerEntity player, BlockHitResult hit, boolean live) {
        if (!(player.getMainHandStack().getItem() instanceof BlockItem item)) return false;
        var context = new ItemPlacementContext(player, Hand.MAIN_HAND, player.getMainHandStack(), hit);
        if (!context.canPlace()) return false;
        context = item.getPlacementContext(context);
        BlockPos destination = ledge.offset(outward);
        if (context == null || !context.getBlockPos().equals(destination)) return false;
        // At takeoff the player can still overhang the future placement cell.
        // Check that collision from the actual pose before sending the first Use.
        if (!live && player.getBoundingBox().intersects(new Box(destination))) return true;
        return ((BlockItemAccessor) item).sprintbridge$placementState(context) != null;
    }
}
