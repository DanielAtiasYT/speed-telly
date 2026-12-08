package dev.sprintbridge.client;

import dev.sprintbridge.client.mixin.BlockItemAccessor;
import net.minecraft.block.Block;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributes;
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
import java.util.List;

/** First 4BF attachment, selected from exposed surfaces of the launch block. */
record OpeningLedge(BlockPos ledge, Direction outward) {
    private static final double[] WIDTHS = {0.5, 0.25, 0.75, 0.125, 0.875, 0.02, 0.98};
    private static final double[] HEIGHTS = {0.5, 0.25, 0.75, 0.05, 0.95, 0.01, 0.99};
    private static final double[] APPROACH_DISTANCES = {2.25, 2.75, 1.75};
    record Angles(float yaw, float pitch) {}

    float approachYaw(ClientPlayerEntity player, float laneYaw) {
        Vec3d pos = player.getEntityPos();
        Vec3d side = player.getRotationVector(0, laneYaw + 90);
        double offset = pos.subtract(Vec3d.ofCenter(ledge)).dotProduct(side);
        // The first sprint jump starts while the view is still turning onto the lane.
        // Its sideways impulse and the existing velocity carry into the approach.
        double initialStrafe = player.getRotationVector(0, player.getYaw()).dotProduct(side);
        double drift = offset + 1.75 * initialStrafe + 4 * player.getVelocity().dotProduct(side);
        double inward = MathHelper.clamp(drift, -0.18, 0.18) - drift;
        double runway = Vec3d.ofCenter(ledge).subtract(pos).dotProduct(outward.getDoubleVector()) + 0.5;
        // Keep most of the second jump's sprint impulse along the row.
        float correction = (float)Math.toDegrees(Math.atan2(inward, Math.max(2, runway)));
        return laneYaw + MathHelper.clamp(correction, -5, 5);
    }

    static boolean partial(net.minecraft.world.World world, ClientPlayerEntity player, BlockPos pos) {
        return !Block.isShapeFullCube(world.getBlockState(pos).getOutlineShape(world, pos, ShapeContext.of(player)));
    }

    // Check the visible runway before claiming the player's keys. A longer runway is
    // checked again at takeoff, when its actual supporting block is known.
    static OpeningLedge upcoming(ClientWorld world, ClientPlayerEntity player, float approachYaw) {
        var footing = player.supportingBlockPos.orElseGet(player::getSteppingPos);
        Surface last = new Surface(footing, player.getY());
        Vec3d direction = player.getRotationVector(0, approachYaw);
        Vec3d origin = player.getEntityPos();
        if (Math.abs(direction.x) < 1e-5) {
            origin = new Vec3d(Math.max(footing.getX() + .001, Math.min(footing.getX() + .999, origin.x)), origin.y, origin.z);
        } else if (Math.abs(direction.z) < 1e-5) {
            origin = new Vec3d(origin.x, origin.y, Math.max(footing.getZ() + .001, Math.min(footing.getZ() + .999, origin.z)));
        }
        for (double distance = 0.25; distance <= 10.0; distance += 0.25) {
            Vec3d sample = origin.add(direction.multiply(distance));
            Surface next = supportAt(world, player, sample, last);
            if (next == null) return along(last.block(), player, direction);
            last = next;
        }
        return null;
    }

    record Surface(BlockPos block, double height) {}

    record LandingSight(int ticks, float pitch) {}

    enum RunUpStep { JUMP, FORWARD, COAST }

    /** Use the first setup jump whose touchdown carries into the next takeoff. */
    RunUpStep nextRunUpStep(ClientWorld world, ClientPlayerEntity player, float approachYaw) {
        Vec3d normal = outward.getDoubleVector();
        double edge = Vec3d.ofCenter(ledge).dotProduct(normal) + .5;
        if (edge - player.getEntityPos().dotProduct(normal) < 1) return RunUpStep.JUMP;
        Box bounds = player.getBoundingBox();
        Vec3d forward = player.getRotationVector(0, approachYaw);
        Vec3d launch = player.getRotationVector(0, player.getYaw());
        var floor = world.getBlockState(player.getVelocityAffectingPos()).getBlock();
        float friction = floor.getSlipperiness();
        double speed = player.getAttributeValue(EntityAttributes.MOVEMENT_SPEED);
        double groundInput = .98 * speed * .21600002 / (friction * friction * friction);
        double rise = player.getAttributeValue(EntityAttributes.JUMP_STRENGTH)
                * floor.getJumpVelocityMultiplier() + player.getJumpBoostVelocityModifier();
        boolean lowerSlab = bottomSlab(world, ledge) && player.getY() > ledge.getY() + .99;
        boolean levelRunway = !partial(world, player, ledge) && Math.abs(player.getY() - ledge.getY() - 1) < .001;
        Vec3d cross = new Vec3d(normal.z, 0, -normal.x);
        double lane = player.getEntityPos().subtract(Vec3d.ofCenter(ledge)).dotProduct(cross);
        // At an outside corner, keep walking forward while the view aligns with the runway.
        // Jumping into the side edge here leaves too little forward speed on the next landing.
        if (levelRunway && edge - player.getEntityPos().dotProduct(normal) > 2
                && Math.abs(lane) > .26 && lane * launch.dotProduct(cross) > .025) return RunUpStep.FORWARD;
        if ((lowerSlab || levelRunway) && player.isSprinting()) {
            if (edge - player.getEntityPos().dotProduct(normal) > 5) return RunUpStep.FORWARD;
            var step = planApproach(player, approachYaw, rise, groundInput, friction, lowerSlab);
            if (step != null) return step;
        }
        Vec3d velocity = player.getVelocity().multiply(1, 0, 1)
                .add(launch.multiply((player.isSprinting() ? .2 : 0) + groundInput)).add(0, rise, 0);
        double airInput = player.isSprinting() ? .02548 : .0196;
        double gravity = player.getFinalGravity();
        for (int tick = 0; tick < 40; tick++) {
            Vec3d step = Entity.adjustMovementForCollisions(player, velocity, bounds, world, List.of());
            bounds = bounds.offset(step);
            double overhang = bounds.getCenter().dotProduct(normal) - edge;
            if (velocity.y < 0 && step.y > velocity.y + 1e-7) {
                double target = launchOverhang(world, player, bounds.minY);
                if (overhang >= target) return RunUpStep.JUMP;
                return RunUpStep.FORWARD;
            }
            if (overhang > player.getWidth() || bounds.minY < ledge.getY() - 1) return RunUpStep.JUMP;
            double drag = tick == 0 ? friction * .91 : .91;
            velocity = new Vec3d(step.x * drag, ((step.y == velocity.y ? velocity.y : 0) - gravity) * .98,
                    step.z * drag).add(forward.multiply(airInput));
        }
        return RunUpStep.JUMP;
    }

    // Pick the shortest grounded approach that clears the raised Classic center
    // after the flat, with the last runway tile still supporting the setup landing.
    private RunUpStep planApproach(ClientPlayerEntity player, float yaw, double rise, double acceleration,
                                   double friction, boolean lowerSlab) {
        Vec3d forward = player.getRotationVector(0, yaw);
        Vec3d along = outward.getDoubleVector(), cross = new Vec3d(-along.z, 0, along.x);
        Vec3d poweredStep = forward.multiply(acceleration);
        double drag = friction * .91, gravity = player.getFinalGravity();
        int flight = 0;
        double y = player.getY(), floor = ledge.getY() + (lowerSlab ? .5 : 1);
        do {
            y += rise;
            rise = (rise - gravity) * .98;
            flight++;
        } while (flight < 40 && y > floor);
        double retention = Math.pow(.91, flight - 1);
        double carry = (1 - retention) / (1 - .91);
        double airTravel = .02548 * ((flight - 1) - .91 * carry) / (1 - .91);
        // Includes the sprint impulse and ground acceleration on the takeoff tick.
        Vec3d jumpInput = player.getRotationVector(0, player.getYaw()).multiply(.2 + acceleration);
        Vec3d origin = player.getEntityPos().subtract(Vec3d.ofCenter(ledge));
        double flatTarget = SprintBridge.flatLandingTarget();
        boolean edgeStart = !lowerSlab && flatTarget > .465;
        double best = Double.POSITIVE_INFINITY;
        RunUpStep first = null;
        for (int steps = 0; steps <= 5; steps++) {
            for (int coastMask = 0; coastMask < (1 << steps); coastMask++) {
                Vec3d pos = origin, velocity = player.getVelocity();
                // A coast uses the forward velocity already earned. Never plan a
                // stationary wait, or move sideways to tune the launch distance.
                if ((coastMask & 1) != 0 && velocity.dotProduct(along) < .04) continue;
                for (int t = 0; t < steps; t++) {
                    Vec3d step = (coastMask & (1 << t)) == 0 ? velocity.add(poweredStep) : velocity;
                    pos = pos.add(step);
                    velocity = step.multiply(drag);
                }
                Vec3d launch = velocity.add(jumpInput);
                Vec3d landing = pos.add(launch.multiply(1 + drag * carry)).add(forward.multiply(airTravel));
                double overhang = landing.dotProduct(along) - .5;
                double finalSpeed = launch.dotProduct(along) * drag * retention + .02548 * .91 * carry;
                // A bottom slab ends the opening jump two ticks earlier as the
                // feet meet the full-height row. Reserve room for the next rebound.
                double min = (lowerSlab ? .515 : .415) + 3.5 * Math.max(0, .258 - finalSpeed);
                double max = player.getWidth() * .5 + finalSpeed / .91 - (lowerSlab ? .006 : .04);
                double side = landing.dotProduct(cross);
                if (overhang < min || overhang > max || Math.abs(side) > .60) continue;
                double goal = edgeStart ? flatTarget - 6 * (finalSpeed - .258) : (lowerSlab ? .55 : .465);
                double cost = Math.abs(overhang - goal) + .12 * Math.abs(side)
                        + .006 * steps + .008 * Integer.bitCount(coastMask);
                if (cost >= best) continue;
                best = cost;
                first = steps == 0 ? RunUpStep.JUMP
                        : ((coastMask & 1) == 0 ? RunUpStep.FORWARD : RunUpStep.COAST);
            }
            if (first != null && !edgeStart) return first;
        }
        return first;
    }

    boolean readyOnLanding(ClientWorld world, ClientPlayerEntity player, BlockPos footing) {
        if (!footing.equals(ledge)) return false;
        double overhang = player.getEntityPos().subtract(Vec3d.ofCenter(ledge)).dotProduct(outward.getDoubleVector()) - .5;
        return overhang >= launchOverhang(world, player, player.getY());
    }

    private double launchOverhang(ClientWorld world, ClientPlayerEntity player, double feetY) {
        if (partial(world, player, ledge) && feetY < ledge.getY() + .99) return .435;
        return -.08;
    }

    static boolean bottomSlab(net.minecraft.world.World world, BlockPos pos) {
        var state = world.getBlockState(pos);
        return state.getBlock() instanceof SlabBlock && state.get(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    /** Project the airborne footprint through the actual collision shapes, including overhead blocks. */
    static LandingSight landingSight(ClientWorld world, ClientPlayerEntity player, float heading, double ahead, double runwayY) {
        Box bounds = player.getBoundingBox();
        Vec3d velocity = player.getVelocity();
        Vec3d forward = player.getRotationVector(0, heading);
        Vec3d input = forward.multiply(player.isSprinting() ? .02548 : .0196);
        double gravity = player.getFinalGravity();
        int levelCrossing = 0;
        Vec3d crossing = player.getEntityPos();
        for (int ticks = 1; ticks <= 40; ticks++) {
            Vec3d travel = velocity.add(input);
            Vec3d step = Entity.adjustMovementForCollisions(player, travel, bounds, world, List.of());
            bounds = bounds.offset(step);
            Vec3d center = bounds.getCenter();
            Vec3d feet = new Vec3d(center.x, bounds.minY, center.z);
            if (travel.y < 0 && step.y > travel.y + 1e-7)
                return sightAt(world, player, forward, feet, ahead, ticks);
            if (levelCrossing == 0 && travel.y < 0 && feet.y <= runwayY) {
                levelCrossing = ticks;
                crossing = new Vec3d(feet.x, runwayY, feet.z);
            }
            velocity = new Vec3d(step.x * .91, ((step.y == travel.y ? step.y : 0) - gravity) * .98, step.z * .91);
        }
        // The row the opener will build does not exist in the world yet.
        return sightAt(world, player, forward, crossing, ahead, levelCrossing > 0 ? levelCrossing : 40);
    }

    private static LandingSight sightAt(ClientWorld world, ClientPlayerEntity player, Vec3d forward, Vec3d feet, double ahead, int ticks) {
        var footing = new Surface(BlockPos.ofFloored(feet.x, feet.y - .001, feet.z), feet.y);
        Vec3d sight = feet.add(forward.multiply(ahead));
        Surface nearby = supportAt(world, player, sight, footing);
        double height = nearby == null ? footing.height() : nearby.height();
        double eye = feet.y + player.getEyePos().y - player.getY();
        return new LandingSight(ticks, (float)Math.toDegrees(Math.atan2(eye - height, ahead)));
    }

    static boolean runwayContinues(ClientWorld world, ClientPlayerEntity player, Surface footing, Vec3d rear, float laneYaw) {
        if (supportAt(world, player, rear, footing) != null) return true;
        Direction lane = Direction.fromHorizontalDegrees(laneYaw);
        if (Math.abs(MathHelper.wrapDegrees(laneYaw - lane.getPositiveHorizontalDegrees())) > 0.01f) return false;
        // The center of the feet can overhang the side while the player is still
        // standing on the runway. Check the supported strip at the same forward distance.
        BlockPos block = footing.block();
        boolean alongX = lane.getAxis() == Direction.Axis.X;
        double cross = alongX ? rear.z : rear.x;
        int cell = alongX ? block.getZ() : block.getX();
        if (cross >= cell && cross < cell + 1) return false;
        double inside = MathHelper.clamp(cross, cell + .001, cell + .999);
        Vec3d supportedRear = alongX ? new Vec3d(rear.x, rear.y, inside) : new Vec3d(inside, rear.y, rear.z);
        return supportAt(world, player, supportedRear, footing) != null;
    }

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

    static OpeningLedge atTakeoff(BlockPos footing, ClientPlayerEntity player, OpeningLedge runwayEnd) {
        Vec3d heading = player.getRotationVector(0, player.getYaw());
        // A foot can overhang the side as well as the front of the launch block.
        // Keep the exposed face found along the runway in that case.
        if (runwayEnd != null && footing.equals(runwayEnd.ledge) && player.getEntityWorld().getBlockState(footing.offset(runwayEnd.outward)).isReplaceable()) return runwayEnd;
        OpeningLedge actual = along(footing, player, heading);
        if (runwayEnd == null || actual.outward != runwayEnd.outward) return actual;

        // At a seam vanilla reports one supporting block even when both rows
        // support the player. Keep the planned row if the jump is moving into it.
        Direction.Axis cross = actual.outward.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z;
        int offset = runwayEnd.ledge.getComponentAlongAxis(cross) - footing.getComponentAlongAxis(cross);
        if (Math.abs(offset) != 1 || !footing.offset(cross, offset).equals(runwayEnd.ledge)) return actual;
        var world = player.getEntityWorld();
        if (partial(world, player, footing) || partial(world, player, runwayEnd.ledge)
                || !world.getBlockState(runwayEnd.ledge.offset(runwayEnd.outward)).isReplaceable()) return actual;
        double edge = Math.max(footing.getComponentAlongAxis(cross), runwayEnd.ledge.getComponentAlongAxis(cross));
        Box feet = player.getBoundingBox();
        if (feet.getMin(cross) >= edge || feet.getMax(cross) <= edge) return actual;
        double lateral = player.getVelocity().getComponentAlongAxis(cross);
        return lateral * offset > 0 && heading.getComponentAlongAxis(cross) * offset >= 0 ? runwayEnd : actual;
    }

    private static OpeningLedge along(BlockPos pos, ClientPlayerEntity player, Vec3d heading) {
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

    boolean canApproach(ClientWorld world, ClientPlayerEntity player, float approachYaw) {
        Vec3d forward = player.getRotationVector(0, approachYaw);
        Vec3d normal = outward.getDoubleVector();
        double along = forward.dotProduct(normal);
        if (along <= 0) return false;
        double toFace = Vec3d.ofCenter(ledge).subtract(player.getEyePos()).dotProduct(normal) + 0.5;
        // Preview the descending approach from beyond the ledge. The live click
        // repeats the raycast and the item-specific placement check from the real eye.
        for (double run : APPROACH_DISTANCES) {
            Vec3d point = player.getEyePos().add(forward.multiply((toFace + run) / along));
            Vec3d eye = new Vec3d(point.x, ledge.getY() + 3.35, point.z);
            if (find(world, player, eye, approachYaw - 180, false) != null) return true;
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
