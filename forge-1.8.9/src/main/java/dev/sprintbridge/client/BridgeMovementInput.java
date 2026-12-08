package dev.sprintbridge.client;

import dev.sprintbridge.core.BridgeCycle.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovementInputFromOptions;

/** Convert the active bridge's directional input to the legacy airborne input scale. */
final class BridgeMovementInput extends MovementInput {
    private final EntityPlayerSP player;
    private final MovementInput original;
    private double targetX, targetZ, speedX, speedZ;
    private boolean tracking;
    private double laneSin,laneCos;

    private BridgeMovementInput(EntityPlayerSP player) {
        this.player=player;
        original=player.movementInput;
    }
    static void prepare(EntityPlayerSP player) {
        if (player!=null && player.movementInput!=null && player.movementInput.getClass()==MovementInputFromOptions.class)
            player.movementInput=new BridgeMovementInput(player);
    }
    // The movement adapter already tracks the modern horizontal trajectory. Read it for
    // steering decisions only. Placement rays and support checks use the actual world.
    private static BridgeMovementInput forecast(EntityPlayerSP player) {
        if (!(player.movementInput instanceof BridgeMovementInput)) return null;
        BridgeMovementInput input = (BridgeMovementInput) player.movementInput;
        return input.tracking && !player.isCollidedHorizontally
                && Math.hypot(input.targetX - player.posX, input.targetZ - player.posZ) <= .15 ? input : null;
    }
    static Vec3d steeringPosition(EntityPlayerSP player) {
        BridgeMovementInput input = forecast(player);
        return input == null ? Legacy.getEntityPos(player) : new Vec3d(input.targetX, player.posY, input.targetZ);
    }
    static Vec3d steeringVelocity(EntityPlayerSP player) {
        BridgeMovementInput input = forecast(player);
        return input == null ? Legacy.getVelocity(player) : new Vec3d(input.speedX, player.motionY, input.speedZ);
    }
    static boolean hasForecast(EntityPlayerSP player) {
        return forecast(player) != null;
    }
    @Override public void updatePlayerMoveState() {
        original.updatePlayerMoveState();
        moveForward=original.moveForward;
        moveStrafe=original.moveStrafe;
        jump=original.jump;
        sneak=original.sneak;
        // These phases select actual keys. Pass W and the Space tap straight through
        // during the setup, and let vanilla apply the chained flat's directional keys.
        Stage stage = SprintBridge.CYCLE.stage();
        boolean runUp = stage == Stage.RUN_UP || stage == Stage.RUN_UP_TAKEOFF || stage == Stage.RUN_UP_FLIGHT;
        if (SprintBridge.held() && (runUp || SprintBridge.nativeFlatRun())) {
            tracking = false;
            return;
        }
        if (!SprintBridge.held() || !SprintBridge.CYCLE.moving() || player.isCollidedHorizontally
                || player.capabilities.isFlying || player.isInWater() || player.isInLava() || sneak) {
            tracking=false;
            if (!SprintBridge.held() || SprintBridge.CYCLE.stage()==Stage.RUN_UP) {
                double heading=Math.toRadians(Math.round(player.rotationYaw/90f)*90);
                laneSin=Math.sin(heading); laneCos=Math.cos(heading);
            }
            return;
        }
        if (!tracking || Math.hypot(targetX-player.posX,targetZ-player.posZ)>.15) {
            targetX=player.posX;
            targetZ=player.posZ;
            speedX=player.motionX;
            speedZ=player.motionZ;
            tracking=true;
            double heading=Math.toRadians(Math.round(player.rotationYaw/90f)*90);
            laneSin=Math.sin(heading); laneCos=Math.cos(heading);
        }
        float yaw=player.rotationYaw * 0.017453292F;
        double cos=net.minecraft.util.MathHelper.cos(yaw), sin=net.minecraft.util.MathHelper.sin(yaw);
        float forward=moveForward, side=moveStrafe;
        double length=Math.hypot(side,forward);
        boolean sprint=forward>=.8f && player.getFoodStats().getFoodLevel()>6 && Minecraft.getMinecraft().gameSettings.keyBindSprint.isKeyDown();
        double drag=.91f;
        double base=sprint?.025999999f:.02f;
        double oldBase=player.jumpMovementFactor;
        double impulseX=0,impulseZ=0;
        if (player.onGround) {
            net.minecraft.util.BlockPos ground=new net.minecraft.util.BlockPos(player.posX,player.getEntityBoundingBox().minY-1,player.posZ);
            float friction=player.worldObj.getBlockState(ground).getBlock().slipperiness;
            drag=friction*.91f;
            double attribute=player.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.movementSpeed).getAttributeValue();
            float groundSpeed=(float)(attribute*(sprint?1.3:1)/(player.isSprinting()?1.3:1));
            base=groundSpeed*(.21600002f/(friction*friction*friction));
            oldBase=groundSpeed*(.16277136f/((float)drag*(float)drag*(float)drag));
            if (jump && sprint) {
                impulseX=-.2*sin;
                impulseZ=.2*cos;
            }
        }
        if (speedX*speedX+speedZ*speedZ<9.0e-6) speedX=speedZ=0;
        double scale=base*.98f/Math.max(1,.98f*length);
        speedX+=impulseX+(side*cos-forward*sin)*scale;
        speedZ+=impulseZ+(forward*cos+side*sin)*scale;
        targetX+=speedX;
        targetZ+=speedZ;
        speedX*=drag;
        speedZ*=drag;
        if (length==0 || oldBase<=0) return;
        double nx=Math.abs(player.motionX)<.005?0:player.motionX;
        double nz=Math.abs(player.motionZ)<.005?0:player.motionZ;
        double x=(targetX-player.posX-nx-impulseX)/oldBase;
        double z=(targetZ-player.posZ-nz-impulseZ)/oldBase;
        // Lateral clearance selects the face for the next Classic. Preserve the
        // attainable sideways component before allocating the remaining forward input.
        double across=Legacy.clamp(x*laneCos+z*laneSin,-1,1);
        double left=Math.sqrt(Math.max(0,1-across*across));
        double along=Legacy.clamp(-x*laneSin+z*laneCos,-left,left);
        x=across*laneCos-along*laneSin;
        z=across*laneSin+along*laneCos;
        double newSide=(x*cos+z*sin)/.98;
        double newForward=(z*cos-x*sin)/.98;
        if (forward>0 && newForward>0 && newForward<.81) {
            newSide*=.81/newForward;
            newForward=.81;
        }
        moveStrafe=(float)Legacy.clamp(newSide,side>0?0:side<0?-1:-.4,side<0?0:side>0?1:.4);
        moveForward=(float)Legacy.clamp(newForward,forward<0?-1:forward>0?.81:-.4,forward>0?1:forward<0?0:.4);
    }
}
