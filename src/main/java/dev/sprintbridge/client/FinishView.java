package dev.sprintbridge.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

/** Read only the live player's world and use the same input path as a Classic. */
final class FinishView implements ClutchFinish.View {
    private final MinecraftClient mc;
    FinishView(MinecraftClient client) { mc=client; }

    public boolean solid(int x,int y,int z) {
        BlockPos p=new BlockPos(x,y,z);
        return mc.world.getBlockState(p).isFullCube(mc.world,p);
    }
    public ClutchFinish.Face anchorFace(int x,int y,int z) {
        BlockPos pos=new BlockPos(x,y,z);
        var state=mc.world.getBlockState(pos);
        if (state.isAir()) return ClutchFinish.Face.NONE;
        if (state.isFullCube(mc.world,pos)) return ClutchFinish.Face.FULL;
        if (state.getBlock() instanceof net.minecraft.block.SlabBlock)
            return state.get(net.minecraft.block.SlabBlock.TYPE)==net.minecraft.block.enums.SlabType.TOP
                    ? ClutchFinish.Face.TOP : ClutchFinish.Face.BOTTOM;
        if (state.getBlock() instanceof net.minecraft.block.StairsBlock)
            return state.get(net.minecraft.block.StairsBlock.HALF)==net.minecraft.block.enums.BlockHalf.TOP
                    ? ClutchFinish.Face.TOP : ClutchFinish.Face.BOTTOM;
        // Non-cubes such as farmland can still expose a full-width band.
        // Ignore narrow posts and thin edges that the planned ray could miss.
        for (var box : state.getOutlineShape(mc.world,pos).getBoundingBoxes()) {
            if (box.minX>0 || box.minZ>0 || box.maxX<1 || box.maxZ<1) continue;
            if (box.minY<=0 && box.maxY>=.5) return ClutchFinish.Face.BOTTOM;
            if (box.minY<=.5 && box.maxY>=1) return ClutchFinish.Face.TOP;
        }
        return ClutchFinish.Face.NONE;
    }
    public boolean clear(int x,int y,int z) {
        BlockPos p=new BlockPos(x,y,z);
        var state=mc.world.getBlockState(p);
        return state.isAir() || state.getBlock() instanceof net.minecraft.block.AbstractPressurePlateBlock;
    }
    public boolean canBuild() {
        var stack=mc.player.getMainHandStack();
        return !mc.player.isUsingItem() && !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && item.getBlock().getDefaultState().isFullCube(mc.world,mc.player.getBlockPos())
                && mc.getOverlay()==null && !mc.options.useKey.isUnbound();
    }
    public int available() { return mc.player.isCreative() ? 64 : mc.player.getMainHandStack().getCount(); }
    public boolean use(int x,int y,int z,int dx,int dz) {
        if (mc.options.useKey.isPressed() || !mc.world.isAir(new BlockPos(x+dx,y,z+dz))) return false;
        mc.gameRenderer.updateCrosshairTarget(1);
        if (!(mc.crosshairTarget instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !new BlockPos(x,y,z).equals(hit.getBlockPos())
                || hit.getSide().getOffsetX()!=dx || hit.getSide().getOffsetZ()!=dz) return false;
        var context=new ItemPlacementContext(mc.player,Hand.MAIN_HAND,mc.player.getMainHandStack(),hit);
        if (!context.canPlace() || !(mc.player.getMainHandStack().getItem() instanceof BlockItem item)) return false;
        context=item.getPlacementContext(context);
        return context!=null && context.getBlockPos().equals(new BlockPos(x+dx,y,z+dz))
                && ((dev.sprintbridge.client.mixin.BlockItemAccessor)item).sprintbridge$placementState(context)!=null
                && UseClick.press(mc);
    }
    public void look(float yaw,float pitch) {
        mc.player.changeLookDirection((yaw-mc.player.getYaw())/.15,(pitch-mc.player.getPitch())/.15);
    }
}
