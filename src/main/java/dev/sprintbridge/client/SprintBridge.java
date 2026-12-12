package dev.sprintbridge.client;

import dev.sprintbridge.core.BridgeCycle;
import dev.sprintbridge.core.BridgeCycle.Stage;
import dev.sprintbridge.core.ClickCadence;
import dev.sprintbridge.core.FlatLine;
import dev.sprintbridge.core.TurnPath;
import dev.sprintbridge.core.SpeedPitch;
import dev.sprintbridge.core.TurnKeys;
import dev.sprintbridge.client.mixin.ClientUseAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.pattern.CachedBlockPosition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import dev.sprintbridge.client.OffsetProfile.Group;
import static dev.sprintbridge.client.OffsetProfile.Axis.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class SprintBridge implements ClientModInitializer {

    public static final BridgeCycle CYCLE = new BridgeCycle();
    private static KeyBinding activate, unbraked, flats, clutchHH, toggleDirection;
    private static KeyBinding toggleBlocks, openSettings, queueMissKey;
    private static ClientPlayerEntity queuedMissPlayer;
    private static boolean missThisSegment, missedClick;
    private static long missStart = -1, missExit;
    private static float missYaw, missPitch, missOffset;
    private static final BlockStackCycle blockStacks = new BlockStackCycle();
    private static boolean changeBlocks;
    private static boolean centeredSelected, centeredClassic;
    private static String openingUseIssue;
    private static String lastOpenerResult = "No attempt yet";
    private static final Path BLOCKS_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-blocks-changer.txt");
    private static final Path TURN_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-turn.txt");
    private static final Path CLASSIC_STYLE_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-classic-style.txt");
    private static final Path PLACEMENT_TURN_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-placement-turn.txt");
    static final int DEFAULT_PLACEMENT_TURN = 94;
    private static int placementTurnAmount = DEFAULT_PLACEMENT_TURN, segmentTurnAmount;
    private static boolean segmentPlacementTurn;
    private static double placementEase;
    private static long sideAirEnd, approachSideTick, approachBackTick;
    private static long lastUseTick = Long.MIN_VALUE;
    private static long clientTick;
    private static boolean drainingTickInputs;
    private static boolean placeRight, steeringLeft;
    // Positive yaw is right. The return and placement turns use opposite signs.
    private static int returnSign = 1;
    private static boolean finishOnThisTick;
    private static boolean opener = true, flatJump, queuedFlat, flatWasHeld, shapedSpeed, flatCoast;
    private static boolean flatSpeed, recoveringAfterFlat;
    private static boolean secondSpeedAfterFlat, straightPlacement;
    private static FlatBridge flat, chainedRow;
    private static long sprintStrafeTick = Long.MIN_VALUE;
    private static int sprintStrafeKey;
    private static OpeningLedge openingLedge, openingRunwayEnd, setupLedge;
    private static int flatBlocks = 4;
    private static boolean requestFive;
    private static boolean openingFlatChain;
    private static boolean waitForRelease;
    private static BridgeAim bridgeAim;
    private static BridgeAim.Face targetFace;
    private static ClientWorld world;
    private static ClientPlayerEntity runner;
    private static BlockPos takeoff, candidate;
    private static BlockState beforeUse;
    private static final Set<BlockPos> placed = new HashSet<>();
    private static float forwardYaw, forwardPitch, placementYaw, speedForwardEnd;
    private static LandingPreview preview;
    private static final TurnPath sweep = new TurnPath();
    private static final TurnKeys turnKeys = new TurnKeys();
    private static final ClickCadence clicks = new ClickCadence();
    private static long tickSample, sample;
    private static final double FOUR_BLOCK_THRESHOLD = .500;
    private static boolean fourBlockSpeed, fourBlockQueued, fourBlockKeyDown, fourBlockFromTap;
    private static boolean recoveringFromFour, reboundingFromFive, fiveRecovery;
    private static SpeedFinish.Recovery recoveryStroke;
    private static long recoveryStart;
    private static double lastLandingEdge = Double.NaN;
    private static boolean facingBack, returning, inputReady, beforePhysics;
    private static float classicPitch;
    private static BlockPos confirmedLaunch;
    private static long speedCoastStart, speedCoastUntil, classicBrakeUntil;
    private static long footingCheckTick = Long.MIN_VALUE;
    private static boolean coastForFooting;
    private static long coastBeforeLanding = Long.MAX_VALUE, coastLandingEnd;
    private static float sideBias, flatEntryYaw, speedYaw;
    private static double strokeLean, leanFrom, leanTo;
    private static int leanStep, leanLength;
    private static final float[] faceHeights = new float[6];
    private static FlatLine flatLine;
    private static FlatLine.Entry flatEntry;
    private static long flatTurnEnd;
    private static float flatTurnPitch;
    private static double flatEntryRate, openingFloor, openingCornerRadius;
    private static long flatStrokeSample, flatStrokeWall;
    private static double returnPeak, returnPitchBow, placementPeak, openingLift, rowBow;
    private static boolean openingLowered, counterNext;
    private static long raisedAt, dropAt;
    private static int requestedHold;
    private static Vec3d highPoint;
    private static float headingBias;
    private static int turnSamples;
    private static final int STEP = TurnPath.SAMPLES_PER_TICK;
    private static boolean ordinarySpeed, classicAfterFlat, earlyClassicAfterFlat, capLast, gradualFinalDip;
    private static float finalDip, finalYawLead, finalDipFromYaw;
    private static long finalLeadStart, finalLeadEnd;
    private static final SpeedPitch pitchArc = new SpeedPitch();
    private static float sightFraction, preferredDip;
    private static double firstFaceFraction;
    private static final double MIN_FOOT_OVERLAP = .018;
    private static final double FOOT_OVERLAP_VARIATION = .03;
    private static double landingInset, nextClassicInset;
    private static double lastFootX, lastFootZ, landingReach;
    private static boolean gainingWithDiagonal;
    private static double landingCorrection;
    private static long flatTrimTick = Long.MIN_VALUE;
    private static boolean flatTrim, consecutiveFlat;
    private static double flatTargetCorrection;
    private static double lastFlatStepX, lastFlatStepZ;
    private static long footSampleTick = Long.MIN_VALUE;
    private static boolean buildingLandingMomentum;
    private static boolean plannedSetup;
    private static int setupForwardInput;
    private static long setupTrimTick = Long.MIN_VALUE;
    private static long finalDipStart, finalDipEnd;
    private static boolean earlyFlatContacts, rebuildClassic;
    private static long speedEntryContact;
    private static long pendingEntryStart = -1;
    private static boolean classicTurnout, releasedTurnout, normalExitInputs;
    private static boolean readingForwardKey;
    private static float releaseYawDelta;
    private static long releaseBlendStart;
    private static float pendingEntryPitch;
    private static boolean tightRebound, reboundDiagonal, reboundAirDiagonal, reboundAirBack, reboundAirSide;
    private static final int ENTRY_TICKS = 3;
    private static final int FIRST_CONTACT_TICKS = 4;
    private static double speedStrokeMix;

    private static final ClutchFinish FINISH = new ClutchFinish();

    private static boolean finishValid(MinecraftClient client) {
        if (!FINISH.active()) return false;
        FINISH.sampleHold(clutchHH.isPressed());
        if (!FINISH.active()) return false;
        if (activeWorld(client) && FINISH.owns(client.player, client.world) && physicalForward(client.options.forwardKey)) return true;
        FINISH.reset();
        return false;
    }

    private static boolean finishInput(MinecraftClient client) {
        boolean pressed = false;
        while (clutchHH != null && clutchHH.wasPressed()) pressed = true;
        if (!pressed && !FINISH.pending()) return false;
        FINISH.key(client.player, client.world, pressed, clutchHH.isPressed());
        // Never interrupt a live placement. Handoff at the same decision that
        // normally schedules the next rebound, before the next segment starts.
        if (runner != null && (!client.player.isOnGround() || CYCLE.stage() != Stage.LANDING && CYCLE.stage() != Stage.STOPPED)) return false;
        if (!FINISH.update(new FinishView(client), offsets, physicalForward(client.options.forwardKey), client.player.isOnGround(), client.player.isSprinting(),
                client.player.getX(), client.player.getY(), client.player.getZ(), client.player.getEyeY(),
                client.player.getVelocity().x, client.player.getVelocity().y, client.player.getVelocity().z,
                runner == null ? client.player.getYaw() : forwardYaw, client.player.getYaw(), client.player.getPitch())) return false;
        if (runner != null) clear();
        if (activate.isPressed()) waitForRelease = true;
        return true;
    }

    public static void tickLook() {
        ServerJoinGuard.checkSession();
        ++clientTick;
        if (finishValid(MinecraftClient.getInstance())) FINISH.render(1);
        drainingTickInputs = true;
        if (queueNextTickSelected() && held() && flatJump && CYCLE.backward()) {
            // All contacts from this interval see the same eye position until the next movement.
            advance(tickSample + STEP - 1);
        }
        tickSample += STEP;
        beforePhysics = true;
        advance(tickSample);
        if (held() && flatJump && CYCLE.stage() == Stage.LANDING && runner.isOnGround() && overlapsFlatEnd()) {
            // A last contact after the landing move can put the last block under the feet.
            // supportingBlockPos still identifies the previous block until the next move.
            confirmedLaunch = flat.block(flatBlocks);
            CYCLE.tick(true, runner.getVelocity().y, false, true, false);
            startSegment();
        }
        beforePhysics = false;
        drainingTickInputs = false;
    }

    public static boolean controlsLook() {
        return FINISH.looking() || held() && (sweep.active() || CYCLE.backward() || pitchArc.active() && (opener || openingLedge != null));
    }

    public static void frameLook(MinecraftClient client) {
        UseClick.update(client);
        if (finishValid(client)) {
            FINISH.render(client.getRenderTickCounter().getTickProgress(false));
            return;
        }
        if (!held()) return;
        advance(tickSample + Math.min(STEP - 1, (int) (client.getRenderTickCounter().getTickProgress(false) * STEP)));
    }

    private static void advance(long now) {
        now = Math.max(sample, now);
        if (held() && missStart >= 0) {
            sample = now;
            animateMiss();
            return;
        }
        if (!held()) {
            sample = now;
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (queueNextTickSelected() && !drainingTickInputs && flatJump && CYCLE.backward()
                && flatLine != null && !flatLine.hasContactSchedule()) {
            // A free-running stroke has no explicit face times to interpolate between.
            long span = Math.clamp(clicks.nextContact() - tickSample, 0L, (long) STEP);
            long elapsed = Math.clamp(now - tickSample, 0L, (long) STEP);
            now = Math.max(sample, tickSample + elapsed * span / STEP);
        }
        if (flatJump && (!queueNextTickSelected() || drainingTickInputs)) {
            while (CYCLE.backward() && clicks.nextContact() <= now) {
                long press = clicks.nextContact();
                sample = Math.max(sample, press);
                clicks.consume();
                applySample(client, press);
                boolean due = inputReady && (flatLine == null
                        || flatLine.contactDue(placed.size() - (openingLedge == null ? 1 : 0), press));
                KeyBinding use = client.options.useKey;
                boolean delivered = !missThisSegment && UseClick.press(client);
                boolean bound = delivered && use.wasPressed();
                if (due) {
                    if (bound || missThisSegment) useIfReady(client);
                    else noteOpeningIssue(delivered ? "Use binding missed the press" : UseClick.lastBlocker());
                }
                if (!held() || missStart >= 0) break;
            }
        }
        sample = now;
        if (held()) {
            if (missStart >= 0) animateMiss();
            else applySample(client);
        }
    }

    private static void applySample(MinecraftClient client) {
        applySample(client, Long.MAX_VALUE);
    }

    private static void applySample(MinecraftClient client, long press) {
        if (pendingEntryStart >= 0 && sample >= pendingEntryStart) {
            long start = pendingEntryStart;
            pendingEntryStart = -1;
            if (sweep.active()) applyLook(sweep.yawAt(start), pitchArc.active() ? pitchArc.at(start) : sweep.pitchAt(start));
            beginSpeedEntry(start, pendingEntryPitch);
        }
        boolean joiningFlat = flatJump && facingBack && flatLine == null && flatTurnEnd > 0;
        if (sweep.active() || pitchArc.active() || joiningFlat) {
            float pitch = pitchArc.active() ? pitchArc.at(sample)
                    : sweep.active() ? sweep.pitchAt(sample) : runner.getPitch();
            if (joiningFlat) {
                double ticks = (sample - flatTurnEnd) / (double)STEP;
                if (ticks >= 0) {
                    pitch = flatTurnPitch + (float)(flatEntryRate * STEP * ticks / (1 + ticks * .5));
                } else if (openingLedge != null && highPoint != null && sweep.active()) {
                    pitch = sweep.openingCornerPitch(sample, pitch, openingCornerRadius, flatEntryRate);
                } else if (ticks > -1) {
                    double u = 1 + ticks;
                    pitch += (float)(flatEntryRate * STEP * ticks * u*u*(3-2*u));
                }
            }
            float yaw = sweep.active() ? sweep.yawAt(sample) : runner.getYaw();
            if (sweep.active() && releasedTurnout && releaseYawDelta != 0) {
                double t = Math.min(1, Math.max(0, (sample - releaseBlendStart) / (2.0 * STEP)));
                yaw += (float)(releaseYawDelta * t * t * (3 - 2 * t));
            }
            applyLook(yaw, pitch);
            if (sweep.active() && sweep.finished(sample)
                    && (!releasedTurnout || releaseYawDelta == 0 || sample >= releaseBlendStart + 2L * STEP)) sweep.clear();
        }
        if (pitchArc.active() && pitchArc.finished(sample)) pitchArc.clear();
        if (recoveryStroke != null && CYCLE.backward() && !returning && !sweep.active()) {
            applyLook(lastBlockYaw(sample), recoveryStroke.pitchAt((sample - recoveryStart) / (double)STEP));
        } else if (finalDipStart >= 0 && placed.size() >= 3 && ordinarySpeed && CYCLE.backward() && !returning && !sweep.active()) {
            double t = Math.clamp((sample - finalDipStart) / (double)Math.max(1, finalDipEnd - finalDipStart), 0, 1);
            float pitch = gradualFinalDip || placed.size() >= 4 ? classicPitch + finalDip * (float)(t*t*(3-2*t)) : classicPitch;
            applyLook(lastBlockYaw(sample), pitch);
        }
        if (highPoint != null && !openingLowered && CYCLE.stage() == Stage.BRIDGE_FLIGHT && sample >= dropAt) {
            beginOpeningStroke();
        }
        if (flatLine != null && (CYCLE.backward() || CYCLE.stage() == Stage.BRIDGE_FLIGHT)) {
            long pose = sample;
            long wall = press == Long.MAX_VALUE || !queueNextTickSelected() ? sample : press + Math.floorMod(-press, (long)STEP);
            // A queued press can observe a tick boundary before the last
            // render sample of the preceding tick is drained.
            flatStrokeWall = Math.max(flatStrokeWall, wall);
            if (queueNextTickSelected() && flatLine.hasContactSchedule()) {
                pose = flatLine.queuedSample(wall, press);
            }
            flatStrokeSample = Math.max(flatStrokeSample, pose);
            float pitch = flatLine.pitch(flatStrokeSample);
            if (flatEntry != null) {
                if (flatStrokeWall < flatEntry.end()) pitch = flatEntry.pitch(flatStrokeWall);
                else flatEntry = null;
            }
            applyLook(flatLine.yaw(pitch), pitch);
        }
    }

    public static void nextInputs(MinecraftClient client) {
        inputReady = false;
        boolean wasPlacing = CYCLE.backward();
        beforePick(client);
        if (held() && flatJump && CYCLE.backward()) {
            if (!wasPlacing && flatLine == null) {
                if (queueNextTickSelected() && openingLedge == null) clicks.start(tickSample + STEP + Math.round(STEP * offset(FLAT_CLICK)), 1);
                else clicks.start(sample);
            }
            inputReady = true;
            advance(sample);
        }
    }

    private static void useIfReady(MinecraftClient client) {
        if (!CYCLE.backward()) return;
        if (client.player.isUsingItem() || client.getOverlay() != null) {
            noteOpeningIssue(client.player.isUsingItem() ? "Already using an item" : "Game overlay was open");
            return;
        }
        client.gameRenderer.updateCrosshairTarget(1);
        if (!beforeInput(client)) return;
        ((ClientUseAccessor) client).sprintbridge$use();
        afterInput(client);
    }

    private static boolean waitingForTurnout() {
        return skippingCap() && placed.size() == 4
                && tickSample < recoveryStart + (long)recoveryStroke.turnoutTick * STEP;
    }

    public static void queueUse(MinecraftClient client) {
        UseClick.release(client);
        if (finishValid(client)) {
            if (lastUseTick != clientTick) FINISH.click(clutchHH.isPressed());
            return;
        }
        if (flatJump || missStart >= 0 || lastUseTick == clientTick) return;
        candidate = null;
        if (!held() || !CYCLE.backward() || client.player.isUsingItem() || client.getOverlay() != null
                || client.options.useKey.isPressed()) return;
        client.gameRenderer.updateCrosshairTarget(1);
        if (skippingCap() && placed.size() == 4 && !waitingForTurnout()) {
            // All load-bearing blocks are already present. Use the original
            // turnout boundary without sending another click or raising the camera.
            beforePhysics = true;
            CYCLE.foundSupport();
            turnForward();
            afterInput(client);
            beforePhysics = false;
            return;
        }
        if (!beforeInput(client)) return;
        if (!UseClick.press(client)) candidate = null;
    }

    public static void finishUse(MinecraftClient client) {
        if (FINISH.active()) { if (finishValid(client)) FINISH.observe(); return; }
        if (candidate == null) return;
        beforePhysics = true;
        afterInput(client);
        beforePhysics = false;
    }

    public static boolean keyState(KeyBinding key, boolean physical) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && FINISH.pending() && key == client.options.jumpKey) {
            // Manual Space is independent of the finish pulse, including handoff.
            if (physical) return true;
            if (FINISH.active()) return finishValid(client) && FINISH.jump();
        }
        if (client != null && FINISH.active() && key == client.options.sprintKey && finishValid(client)) return true;
        if (runner == null || client == null || client.options == null) return physical;
        var options = client.options;
        if (key != options.forwardKey && key != options.backKey && key != options.leftKey
                && key != options.rightKey && key != options.sprintKey && key != options.jumpKey) return physical;
        if (readingForwardKey || !held()) return physical;
        boolean moving = CYCLE.moving();
        if (normalExitInputs && returning && classicTurnout && (moving || sweep.active())
                && (releasedTurnout || (!activate.isPressed() && !flats.isPressed() && !queuedFlat))
                && key != options.jumpKey && key != options.sprintKey) {
            // Once the cycle stops, honor a player who releases W or changes direction.
            if (!moving && !activate.isPressed() && !physicalForward(options.forwardKey)) return physical;
            return travelKey(key, forwardYaw);
        }
        if (!moving) return physical;
        Stage stage = CYCLE.stage();
        boolean legacyLanding = offsets.usesLegacyLanding(segmentGroup);
        if (plannedSetup && stage == Stage.RUN_UP_FLIGHT && !runner.isOnGround()
                && (key == options.forwardKey || key == options.backKey)) {
            if (setupTrimTick != clientTick) {
                setupForwardInput = setupLedge.descendingInput(runner, flatLandingTarget());
                setupTrimTick = clientTick;
            }
            return key == options.forwardKey ? setupForwardInput > 0 : setupForwardInput < 0;
        }
        if (stage == Stage.RUN_UP || stage == Stage.RUN_UP_TAKEOFF || stage == Stage.RUN_UP_FLIGHT
                || (openingLedge != null && stage == Stage.BRIDGE_FLIGHT && turnAngle() < 22.5)) {
            return (key == options.forwardKey && !(legacyLanding && flatCoast && stage == Stage.BRIDGE_FLIGHT)) || key == options.sprintKey || (key == options.jumpKey && CYCLE.jump());
        }
        if (chainedRow != null && CYCLE.stage() == Stage.BRIDGE_FLIGHT && !runner.isOnGround() && turnAngle() < 15
                && (key == options.leftKey || key == options.rightKey || key == options.forwardKey || key == options.backKey)) {
            if (sprintStrafeTick != clientTick) {
                sprintStrafeTick = clientTick;
                sprintStrafeKey = chainedRow.sprintStrafe(runner, flatLandingTarget() + flatTargetCorrection);
            }
            if (sprintStrafeKey != 0) {
                return key == options.forwardKey || key == (sprintStrafeKey < 0 ? options.leftKey : options.rightKey);
            }
        }
        if (flatJump && offsets.hasLandingTarget(segmentGroup) && flat != null && !placed.isEmpty() && !runner.isOnGround()
                && (CYCLE.stage() == Stage.PLACING || CYCLE.stage() == Stage.LANDING)
                && key != options.jumpKey && key != options.sprintKey && trimFlatLanding()) return false;
        if (ordinarySpeed && !runner.isOnGround() && (landingCoastAt(tickSample) || needsFootingCoast())
                && key != options.jumpKey && key != options.sprintKey) return false;
        if (ordinarySpeed && tickSample == approachSideTick && !coastingSpeed() && !placingClassicDiagonal()) {
            if (key == options.forwardKey || key == options.backKey) return false;
            if (key == options.rightKey || key == options.leftKey)
                return key == (returnSign > 0 ? options.rightKey : options.leftKey);
        }
        // As the camera leads off the last face, keep the travel direction by
        // choosing the nearest real WASD diagonal for this part of the turn.
        if (((!returning && CYCLE.backward()) || (returning && lastUseTick == clientTick && !CYCLE.jump() && !runner.isOnGround()))
                && finalLeadStart >= 0 && sample >= finalLeadStart
                && (fourBlockSpeed || skippingCap())) {
            float travel = speedYaw + 180 - (straightPlacement ? 0 : returnSign * 45);
            if (key != options.jumpKey && key != options.sprintKey) return travelKey(key, travel);
        }
        if (gainingWithDiagonal && returning && !runner.isOnGround() && !CYCLE.jump() && placed.size() == (skippingCap() ? 4 : 5)
                && diagonalCloserToForward(turnAngle()) && (key == options.rightKey || key == options.leftKey)) {
            return key == (returnSign > 0 ? options.rightKey : options.leftKey);
        }
        if (ordinarySpeed && ((tickSample == approachBackTick && !coastingSpeed() && !placingClassicDiagonal())
                || returning && !runner.isOnGround() && !CYCLE.jump() && placed.size() == (skippingCap() ? 4 : 5))) {
            if (key == options.backKey) return true;
            if (key == options.forwardKey || key == options.leftKey || key == options.rightKey) return false;
        }
        if (placingClassicDiagonal()) {
            if (key == options.forwardKey) return false;
            if (key == options.backKey) return true;
            if (key == options.leftKey || key == options.rightKey)
                return !straightPlacement && key == (returnSign > 0 ? options.rightKey : options.leftKey);
        }
        if (key == options.forwardKey) return forward();
        if (key == options.backKey) return backwardKey();
        if (key == options.jumpKey) return jumpKey();
        if (key == options.sprintKey) return true;
        if (steeringSideways()) return key == (steeringLeft ? options.leftKey : options.rightKey);
        if (strafe() > 0) return key == (returnSign > 0 ? options.leftKey : options.rightKey);
        return physical;
    }

    private static boolean travelKey(KeyBinding key, float travel) {
        var options = MinecraftClient.getInstance().options;
        int sector = Math.round(MathHelper.wrapDegrees(travel - runner.getYaw()) / 45f);
        if (key == options.forwardKey) return Math.abs(sector) <= 1;
        if (key == options.backKey) return Math.abs(sector) >= 3;
        if (key == options.leftKey) return sector <= -1 && sector >= -3;
        return key == options.rightKey && sector >= 1 && sector <= 3;
    }

    private static boolean physicalForward(KeyBinding forward) {
        // Read the rebinding-aware vanilla state through our own held-key hook.
        readingForwardKey = true;
        try {
            return forward.isPressed();
        } finally {
            readingForwardKey = false;
        }
    }

    public static boolean jumpKey() {
        return FINISH.jump() || CYCLE.jump();
    }

    // Position relative to the leading face of the last support, in the travel direction.
    private static double classicStrideTarget() {
        if (fourBlockSpeed || !ordinarySpeed || !offsets.hasLandingTarget(segmentGroup)
                || !Double.isFinite(lastLandingEdge)) return Double.NaN;
        return Math.min(offsets.level(segmentGroup, EDGE_TRAVEL) / 1000.0, lastLandingEdge + .200);
    }

    private static double reachableLandingExtension(double along) {
        double ready = Math.max(0, Math.min(1, (along - .57) / .17));
        return Math.max(0, offset(EDGE_TRAVEL) + landingCorrection) * ready * ready * (3 - 2 * ready);
    }

    private static boolean diagonalCloserToForward(double angle) {
        return angle >= 112.5 && angle < 157.5;
    }

    private static double turnAngle() {
        return Math.abs(MathHelper.wrapDegrees(runner.getYaw() - forwardYaw));
    }
    private static boolean steering() {
        return takeoff != null && (sweep.active() || facingBack || returning);
    }
    private static boolean placingClassicDiagonal() {
        return ordinarySpeed && CYCLE.backward() && !returning && speedEntryContact > 0
                && sample >= speedEntryContact && placed.size() < 5;
    }

    private static boolean coastingSpeed() {
        return ordinarySpeed && CYCLE.backward()
                && !runner.isOnGround() && coastAt(tickSample);
    }

    private static boolean coastAt(long at) {
        return at >= speedCoastStart && at <= speedCoastUntil || landingCoastAt(at);
    }

    // Vertical collision is resolved before the last horizontal move. Recheck the
    // last approach against the real position, which can diverge from the entry plan.
    private static boolean needsFootingCoast() {
        if (bridgeAim == null || placed.size() < 2 || !offsets.enabled
                || (CYCLE.stage() != Stage.PLACING && CYCLE.stage() != Stage.LANDING)) return false;
        if (footingCheckTick != clientTick) {
            footingCheckTick = clientTick;
            coastForFooting = bridgeAim.wouldLeaveFooting(runner) || wouldPassClassicTarget();
        }
        return coastForFooting;
    }

    // Before taking another backward step, forecast the touchdown if we release
    // the movement keys for the remaining flight. This also handles lower slider values.
    private static boolean wouldPassClassicTarget() {
        double target = classicStrideTarget();
        if (!Double.isFinite(target)) return false;
        int ticks = FlatBridge.ticksToFloor(runner, bridgeAim.ledge().getY() + 2);
        if (ticks < 1 || ticks > 4) return false;
        Vec3d along = bridgeAim.outward().getDoubleVector();
        double edge = runner.getEntityPos().subtract(Vec3d.ofCenter(bridgeAim.ledge())).dotProduct(along)
                - BridgeAim.CLASSIC_FRONT_EDGE;
        double speed = runner.getVelocity().dotProduct(along);
        double yaw = Math.toRadians(speedYaw + 180 - (straightPlacement ? 0 : returnSign * 45) - forwardYaw);
        speed += .0196 * Math.cos(yaw);
        for (int i = 0; i < ticks; i++) {
            edge += speed;
            speed *= .91;
        }
        return edge > target;
    }

    private static boolean landingCoastAt(long at) {
        return at >= coastBeforeLanding && at <= coastLandingEnd;
    }

    public static boolean backwardKey() {
        if (coastingSpeed()) return false;
        return steering() ? turnKeys.back() : CYCLE.backward();
    }
    private static boolean steeringSideways() {
        if (!runner.isOnGround() && !coastingSpeed() && approachSideSector(turnAngle(), tickSample) > 0) return true;
        if (tightRebound && reboundDiagonal && returning && runner.isOnGround() && CYCLE.jump()) return true;
        return !coastingSpeed() && steering() && turnKeys.right();
    }

    private static int approachSideSector(double angle, long time) {
        if (!ordinarySpeed || time > sideAirEnd || angle >= 67.5) return 0;
        return angle < 32 ? 1 : 2;
    }

    private static void beginTurnKeys(boolean toPlacement) {
        steeringLeft = returnSign < 0;
        turnKeys.setTimingOffset((int)Math.round(STEP * offset(flatJump ? FLAT_KEYS : SPEED_KEYS)));
        turnKeys.begin(sample, toPlacement, turnAngle());
    }

    @Override
    public void onInitializeClient() {
        activate = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.hold", GLFW.GLFW_KEY_B, KeyBinding.Category.MOVEMENT));
        unbraked = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.unbraked", GLFW.GLFW_KEY_V, KeyBinding.Category.MOVEMENT));
        flats = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.flat", GLFW.GLFW_KEY_N, KeyBinding.Category.MOVEMENT));
        clutchHH = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.clutch_hh", GLFW.GLFW_KEY_UNKNOWN, KeyBinding.Category.MOVEMENT));
        toggleDirection = registerToggle("key.sprintbridge.turn_direction", GLFW.GLFW_KEY_RIGHT_BRACKET, SprintBridge::toggleTurnDirection);
        registerToggle("key.sprintbridge.classic_style", GLFW.GLFW_KEY_LEFT_BRACKET, SprintBridge::toggleClassicStyle);
        toggleBlocks = registerToggle("key.sprintbridge.blocks_changer", GLFW.GLFW_KEY_UNKNOWN, SprintBridge::toggleBlockStacks);
        queueMissKey = registerToggle("key.sprintbridge.queue_miss", GLFW.GLFW_KEY_J, SprintBridge::queueMiss);
        openSettings = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.open_settings", GLFW.GLFW_KEY_RIGHT_SHIFT, KeyBinding.Category.MOVEMENT));
        changeBlocks = readPreference(BLOCKS_PREFERENCE, "on");
        placeRight = readPreference(TURN_PREFERENCE, "right");
        if (Files.exists(OFFSET_FILE)) {
            try { offsets = OffsetProfile.readActive(OFFSET_FILE); }
            catch (IOException ex) { org.apache.logging.log4j.LogManager.getLogger("SpeedTelly").warn("Could not read offset preset", ex); }
        }
        String savedStyle = readPreferenceValue(CLASSIC_STYLE_PREFERENCE);
        if ("side".equals(savedStyle)) centeredSelected = false;
        else if ("center".equals(savedStyle)) centeredSelected = true;
        else centeredSelected = offsets.center;
        String turnAmount = readPreferenceValue(PLACEMENT_TURN_PREFERENCE);
        try {
            placementTurnAmount = Math.clamp(Integer.parseInt(turnAmount), 0, 100);
        } catch (NumberFormatException ignored) {
            placementTurnAmount = "off".equals(turnAmount) ? 0 : 100;
        }
    }

    static void queueMiss() { queuedMissPlayer = MinecraftClient.getInstance().player; }
    static boolean missQueued() { return queuedMissPlayer != null; }

    private static KeyBinding registerToggle(String name, int key, Runnable toggle) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(name, key, KeyBinding.Category.MOVEMENT) {
            @Override
            public void setPressed(boolean pressed) {
                if (pressed && !isPressed()) {
                    MinecraftClient client = MinecraftClient.getInstance();
                    if (client.player != null && client.currentScreen == null && client.isWindowFocused()) toggle.run();
                }
                super.setPressed(pressed);
            }

            @Override
            protected boolean shouldSetOnGameFocus() { return false; }
        });
    }

    private static boolean readPreference(Path path, String enabled) {
        return enabled.equals(readPreferenceValue(path));
    }

    private static String readPreferenceValue(Path path) {
        try {
            return Files.exists(path) ? Files.readString(path).trim() : "";
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load Speed Telly preference {}", path, e);
            return "";
        }
    }

    static void toggleTurnDirection() {
        placeRight = !placeRight;
        savePreference(TURN_PREFERENCE, placeRight ? "right" : "left");
    }


    static void toggleBlockStacks() {
        changeBlocks = !changeBlocks;
        blockStacks.reset();
        savePreference(BLOCKS_PREFERENCE, changeBlocks ? "on" : "off");
    }

    static boolean queueNextTickSelected() {
        return true;
    }

    private static final Path OFFSET_FILE = CLASSIC_STYLE_PREFERENCE.resolveSibling("speed-telly-offsets.telly");
    private static OffsetProfile offsets = new OffsetProfile();
    private static Group segmentGroup = Group.SPEED;
    private static double offset(OffsetProfile.Axis axis) { return offsets.delta(segmentGroup, axis); }

    static OffsetProfile currentOffsets() {
        OffsetProfile p = offsets.copy();
        p.center = centeredSelected;
        p.turn = placementTurnAmount;
        return p;
    }

    static void applyOffsets(OffsetProfile next) throws IOException {
        next.save(OFFSET_FILE);
        offsets = next.copy();
        if (centeredSelected != next.center) toggleClassicStyle();
        setPlacementTurnAmount(next.turn);
    }

    static void toggleClassicStyle() {
        centeredSelected = !centeredSelected;
        savePreference(CLASSIC_STYLE_PREFERENCE, centeredSelected ? "center" : "side");
    }

    static void setPlacementTurnAmount(int amount) {
        int next = Math.clamp(amount, 0, 100);
        if (next == placementTurnAmount) return;
        placementTurnAmount = next;
        savePreference(PLACEMENT_TURN_PREFERENCE, Integer.toString(next));
    }

    record Settings(boolean turnRight, boolean changeBlocks, Integer turnWhilePlacing, boolean centered, String offsetData) {
        Settings(boolean turnRight, boolean changeBlocks, Integer turnWhilePlacing, boolean centered) {
            this(turnRight, changeBlocks, turnWhilePlacing, centered, null);
        }
        Settings {
            turnWhilePlacing = turnWhilePlacing == null ? DEFAULT_PLACEMENT_TURN : Math.clamp(turnWhilePlacing, 0, 100);
        }
    }

    static Settings settings() {
        return new Settings(placeRight, changeBlocks, placementTurnAmount, centeredSelected);
    }

    static Settings presetSnapshot() {
        return new Settings(placeRight, changeBlocks, placementTurnAmount, centeredSelected, currentOffsets().encode());
    }

    static void applyPreset(Settings preset) {
        try {
            OffsetProfile p = preset.offsetData() == null ? OffsetProfile.stock(preset.centered()) : OffsetProfile.decode(preset.offsetData());
            p.center = preset.centered();
            p.turn = preset.turnWhilePlacing();
            applyOffsets(p);
        } catch (IOException ex) { throw new IllegalArgumentException("Could not load offsets", ex); }
        setPlacementTurnAmount(preset.turnWhilePlacing());
        if (preset.turnRight() != placeRight) toggleTurnDirection();
        if (preset.changeBlocks() != changeBlocks) toggleBlockStacks();
    }

    private static String lastSpeed;
    private static int lastSpeedBlocks;

    static String lastSpeed() {
        return lastSpeed == null ? "None yet" : lastSpeed + " / " + lastSpeedBlocks + " blocks";
    }

    static String lastOpener() {
        return lastOpenerResult == null ? "In progress" : lastOpenerResult;
    }

    private static void noteOpeningIssue(String reason) {
        if (openingLedge != null && openingUseIssue == null) openingUseIssue = reason;
    }

    private static void savePreference(Path path, String value) {
        try {
            Files.writeString(path, value + "\n");
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not save Speed Telly preference {}", path, e);
        }
    }

    public static boolean forward() {
        if (ordinarySpeed && !runner.isOnGround() && approachSideSector(turnAngle(), tickSample) == 2) return false;
        return !coastingSpeed() && !(flatJump && CYCLE.stage() == Stage.BRIDGE_FLIGHT && flatCoast)
                && (steering() ? turnKeys.forward() : !CYCLE.backward());
    }

    public static int strafe() {
        return CYCLE.backward() && backwardKey() && !steeringSideways() && (!flatJump && !flatSpeed && tickSample <= classicBrakeUntil) ? 1 : 0;
    }

    private static boolean activeWorld(MinecraftClient client) {
        return activate != null && ServerJoinGuard.allowed(client) && client.isWindowFocused()
                && client.currentScreen == null && !client.isPaused()
                && client.player != null && client.world != null && client.player.isAlive()
                && client.getCameraEntity() == client.player && !client.player.isSpectator()
                && !client.player.hasVehicle() && !client.player.getAbilities().flying;
    }

    public static boolean held() {
        MinecraftClient client = MinecraftClient.getInstance();
        return runner != null && runner == client.player && world == client.world && activeWorld(client);
    }

    private static void clear() {
        footSampleTick = Long.MIN_VALUE;
        missThisSegment = false;
        missStart = -1;
        if (runner != null && lastOpenerResult == null) {
            lastOpenerResult = placed.size() + "/" + flatBlocks + "  " + (openingUseIssue == null ? "Run interrupted" : openingUseIssue);
        }
        pendingEntryStart = -1;
        tightRebound = false;
        blockStacks.reset();
        openingUseIssue = null;
        confirmedLaunch = null;
        CYCLE.reset();
        segmentPlacementTurn = false;
        pitchArc.clear();
        sweep.clear();
        normalExitInputs = classicTurnout = releasedTurnout = false;
        releaseYawDelta = 0;
        facingBack = returning = inputReady = false;
        highPoint = null;
        counterNext = false;
        headingBias = 0;
        clicks.start(sample);
        placed.clear();
        takeoff = candidate = null;
        beforeUse = null;
        preview = null;
        opener = true;
        requestFive = false;
        flatBlocks = 4;
        chainedRow = null;
        classicAfterFlat = rebuildClassic = false;
        fourBlockSpeed = fourBlockQueued = fourBlockKeyDown = fourBlockFromTap = recoveringFromFour = reboundingFromFive = fiveRecovery = false;
        recoveryStroke = null;
        lastLandingEdge = Double.NaN;
        segmentGroup = Group.SPEED;
        flatJump = queuedFlat = flatWasHeld = shapedSpeed = flatCoast = finishOnThisTick = false;
        recoveringAfterFlat = false;
        flatSpeed = false;
        bridgeAim = null;
        targetFace = null;
        flat = null;
        flatLine = null;
        flatEntry = null;
        flatTurnEnd = 0;
        openingLedge = null;
        openingRunwayEnd = setupLedge = null;
        plannedSetup = false;
        setupTrimTick = Long.MIN_VALUE;
        openingFlatChain = false;
        runner = null;
        world = null;
    }

    private static void beforePick(MinecraftClient client) {
        while (openSettings != null && openSettings.wasPressed()) {
            if (client.player != null && client.isWindowFocused() && client.currentScreen == null && client.getOverlay() == null) {
                client.setScreen(new SpeedTellyScreen(null));
            }
        }
        if (toggleDirection != null) while (toggleDirection.wasPressed()) { }
        if (toggleBlocks != null) while (toggleBlocks.wasPressed()) { }
        if (queueMissKey != null) while (queueMissKey.wasPressed()) { }
        if (queuedMissPlayer != client.player) queuedMissPlayer = null;
        // This binding is level-triggered. Drain its vanilla press counter as well.
        if (activate != null) while (activate.wasPressed()) { }
        boolean fourPressed = false;
        while (unbraked != null && unbraked.wasPressed()) fourPressed = true;
        boolean down = unbraked != null && unbraked.isPressed();
        if ((fourPressed || down && !fourBlockKeyDown) && runner != null && lastLandingEdge >= FOUR_BLOCK_THRESHOLD)
            fourBlockQueued = true;
        fourBlockKeyDown = down;
        boolean flatPress = false;
        if (flats != null) while (flats.wasPressed()) flatPress = true;
        if (activate != null && !activate.isPressed()) waitForRelease = false;
        if (!activeWorld(client)) {
            FINISH.reset();
            while (clutchHH != null && clutchHH.wasPressed()) { }
            if (runner != null) clear();
            return;
        }
        if (runner != null && (runner != client.player || world != client.world)) clear();
        if (finishInput(client)) return;
        if (missStart >= 0) {
            tryLateClick(client);
            return;
        }
        boolean mainHeld = activate.isPressed();
        boolean flatHeld = flats.isPressed();
        if (runner == null) {
            if (!mainHeld || waitForRelease || !client.player.isOnGround()) return;
            requestFive = offsets.fiveFlat && fourBlockKeyDown;
            if (requestFive) segmentGroup = Group.FIVE;
            lastOpenerResult = null;
            if (changeBlocks) blockStacks.update(client.player.getInventory(), clientTick);
            float initialYaw = client.player.getYaw();
            Direction lane = client.player.getHorizontalFacing();
            float laneYaw = near(initialYaw, lane.getPositiveHorizontalDegrees());
            float laneAngle = Math.abs(laneYaw - initialYaw);
            // A diagonal sightline can leave a narrow runway or reach a different
            // row on a wide platform. Follow the starting row when it extends forward.
            var upcoming = OpeningLedge.upcoming(client.world, client.player, laneYaw);
            boolean align = laneAngle <= 22.5f || (laneAngle < 45 && upcoming != null && upcoming.outward() == lane
                    && Vec3d.ofCenter(upcoming.ledge()).subtract(client.player.getEntityPos()).dotProduct(lane.getDoubleVector()) > .5);
            if (!align) upcoming = OpeningLedge.upcoming(client.world, client.player, initialYaw);
            boolean followLane = align && upcoming != null && upcoming.outward() == lane;
            float approachYaw = followLane ? upcoming.approachYaw(client.player, laneYaw) : initialYaw;
            if (upcoming != null && !upcoming.canApproach(client.world, client.player, approachYaw)) {
                logOpeningStop(client, "No placeable face from the runway");
                waitForRelease = true;
                return;
            }
            runner = client.player;
            world = client.world;
            openingRunwayEnd = followLane ? upcoming : null;
            setupLedge = upcoming;
            plannedSetup = upcoming != null && client.player.getY() >= upcoming.ledge().getY() + 2;
            // A moving player has already supplied the run-up tick. Test the slab
            // lip now, before committing another full ground stride past the setup.
            if (plannedSetup && runner.isSprinting() && runner.getVelocity().dotProduct(upcoming.outward().getDoubleVector()) > .12) {
                CYCLE.tick(true, 0, false, false, false);
            }
            forwardYaw = followLane ? laneYaw : initialYaw;
            double variation = offset(START_VAR);
            float startPitch = runner.getPitch() + (float)offset(START_PITCH);
            approachYaw += (float)offset(START_YAW);
            if (variation != 0) {
                approachYaw += (float)(variation * ThreadLocalRandom.current().nextDouble(-1, 1));
                startPitch += (float)(variation * ThreadLocalRandom.current().nextDouble(-1, 1));
            }
            int approachTicks = followLane && laneAngle > 15 ? 3 : 5;
            sweep.begin(sample, STEP * approachTicks, runner.getYaw(), runner.getPitch(), approachYaw, startPitch);
            sweep.useEvenSpeed(.45);
            if (upcoming != null && runner.supportingBlockPos.filter(upcoming.ledge()::equals).isPresent()
                    && OpeningLedge.partial(world, runner, upcoming.ledge())) {
                CYCLE.approachLedge();
            }
        }
        // One tap requests one segment. A held modifier is sampled again at each takeoff.
        if (!flatWasHeld && (flatPress || flatHeld)) queuedFlat = true;
        flatWasHeld = flatHeld;
        if (!mainHeld && !flatHeld && !queuedFlat && returning && classicTurnout && !releasedTurnout) {
            finishClassicOnAxis();
        }
        if (CYCLE.stage() == Stage.STOPPED) {
            queuedFlat = false;
            if (!mainHeld) {
                if (releasedTurnout && sweep.active()) return;
                clear();
                return;
            }
        }
        boolean finish = CYCLE.canFinishOnRelease() || (flatJump && CYCLE.stage() == Stage.BRIDGE_TAKEOFF);
        if (!mainHeld && !flatHeld && !finish && !queuedFlat) {
            if (releasedTurnout && sweep.active()) {
                CYCLE.stop();
                return;
            }
            clear();
            return;
        }
        // Spend any extra runway before the setup jump, so the 4BF can jump on touchdown.
        if (opener && CYCLE.stage() == Stage.RUN_UP && runner.isOnGround()) {
            float approach = sweep.active() ? sweep.yaw(1) : runner.getYaw();
            if (setupLedge == null) setupLedge = OpeningLedge.upcoming(world, runner, approach);
            if (setupLedge == null) return;
            if (!setupLedge.shouldJumpNow(world, runner, approach)) return;
        }
        // Start the opener close enough to reach the outer face of the fourth block.
        if (opener && CYCLE.stage() == Stage.RUN_UP_FLIGHT && runner.isOnGround()) {
            BlockPos footing = OpeningLedge.launchBase(world, runner.supportingBlockPos.orElseGet(runner::getSteppingPos));
            boolean halfStep = runner.getY() < footing.getY() + 0.99;
            // A normal flat needs the runway approach to carry through to its lip.
            double probe = -runner.getWidth() * .49;
            if (OpeningLedge.partial(world, runner, footing)) probe = halfStep ? -0.01 : 0.18;
            Vec3d ahead = runner.getRotationVector(0, runner.getYaw()).multiply(probe);
            var surface = new OpeningLedge.Surface(footing, runner.getY());
            if ((setupLedge == null || !setupLedge.readyOnLanding(world, runner, footing))
                    && OpeningLedge.runwayContinues(world, runner, surface, runner.getEntityPos().add(ahead), forwardYaw)) return;
            openingLedge = OpeningLedge.atTakeoff(footing, runner, openingRunwayEnd);
            if (!openingLedge.canApproach(world, runner, runner.getYaw())) {
                abandonOpeningLedge("No placeable face at takeoff");
                return;
            }
            requestFive = (requestFive || offsets.fiveFlat && fourBlockKeyDown)
                    && FlatBridge.canReachFive(runner, openingLedge);
            confirmedLaunch = openingLedge.ledge();
        }
        boolean measuredStep = footSampleTick == clientTick - 1;
        double stepX = runner.getX() - lastFootX;
        double stepZ = runner.getZ() - lastFootZ;
        lastFlatStepX = measuredStep ? stepX : 0;
        lastFlatStepZ = measuredStep ? stepZ : 0;
        lastFootX = runner.getX();
        lastFootZ = runner.getZ();
        footSampleTick = clientTick;
        Stage previous = CYCLE.stage();
        boolean standingOnPlacement = runner.isOnGround()
                && runner.supportingBlockPos.filter(SprintBridge::isLandingBlock).isPresent();
        if (flatJump && runner.isOnGround() && previous == Stage.LANDING && overlapsFlatEnd()) {
            standingOnPlacement = true;
            confirmedLaunch = flat.block(flatBlocks);
        }
        boolean classicLanding = ordinarySpeed && !flatSpeed && previous == Stage.LANDING;
        if (classicLanding && runner.isOnGround() && placed.size() == speedBlockCount()) {
            BlockPos end = fourBlockSpeed ? bridgeAim.fourBlockExtension().destination() : flatSpeed ? bridgeAim.flatSpeedFace(4).destination() : bridgeAim.speedFace(3).destination();
            // Y collision is resolved at the starting footprint of the landing move.
            // Trust this footprint only after vanilla observed a real touchdown on the placed block.
            boolean landedAtEdge = (offset(EDGE_TRAVEL) > 0) && measuredStep && placed.contains(end)
                    && !world.isAir(end) && Math.abs(runner.getY() - end.getY() - 1) < .001
                    && stepX * stepX + stepZ * stepZ < .64
                    && runner.getBoundingBox().offset(-stepX, -.01, -stepZ).intersects(new Box(end));
            if (landedAtEdge || runner.getBoundingBox().offset(0, -0.01, 0).intersects(new Box(end))) {
                standingOnPlacement = true;
                confirmedLaunch = end;
            }
        }
        // From a low slab the new row is half a block higher. The feet can touch
        // block three one tick before its outer face comes into view for click four.
        if (!standingOnPlacement && flatJump && flat != null && runner.isOnGround()
                && (previous == Stage.PLACING || previous == Stage.LANDING)
                && runner.supportingBlockPos.filter(flat.block(flatBlocks - 1)::equals).isPresent()) {
            if (placed.size() == flatBlocks - 1) aimNextBlock();
            return;
        }
        // A slightly slower sweep may put the feet on block two just before the
        // outer face opens. Use that face as soon as the live ray can reach it.
        if (previous == Stage.PLACING && shapedSpeed && runner.isOnGround() && !standingOnPlacement
                && runner.supportingBlockPos.filter(p->placed.contains(p) && p.getY()==takeoff.getY()+1).isPresent()) {
            aimNextBlock();
            return;
        }
        boolean belowBridge = takeoff != null && runner.getY() < takeoff.getY() - 0.01;
        // The final top face is clear once our feet are on the new end block. Sample
        // that click before the normal right turn and rebound, in the very same game tick.
        if (shapedSpeed && !flatSpeed && previous == Stage.PLACING && standingOnPlacement
                && placed.size() == 4) {
            finishOnThisTick = true;
            aimNextBlock();
            return;
        }
        CYCLE.tick(runner.isOnGround(), runner.getVelocity().y, !flatJump && !shapedSpeed && landingSupportBelow(),
                standingOnPlacement, belowBridge);
        if (opener && CYCLE.jump()) openingFloor = runner.getY();
        if (previous == Stage.RUN_UP_TAKEOFF && CYCLE.stage() == Stage.RUN_UP_FLIGHT
                || previous == Stage.BRIDGE_TAKEOFF && CYCLE.stage() == Stage.BRIDGE_FLIGHT
                && openingLedge != null && !pitchArc.active()) beginOpeningLookDown();
        if (ordinarySpeed && CYCLE.stage() == Stage.STOPPED && previous == Stage.BRIDGE_FLIGHT && placed.isEmpty()) {
            lastSpeed = "Classic: no five-block line";
            lastSpeedBlocks = 0;
        }
        if (openingLedge != null && CYCLE.stage() == Stage.STOPPED) {
            String reason = openingUseIssue != null ? openingUseIssue
                    : flatLine == null && placed.isEmpty() ? "No placement stroke fit the launch" : "Flight ended before next contact";
            if (previous == Stage.PLACING) turnForward();
            abandonOpeningLedge(reason);
            return;
        }

        if (CYCLE.stage() == Stage.BRIDGE_TAKEOFF) {
            if (previous == Stage.PLACING) turnForward();
            startSegment();
        }
        if (CYCLE.stage() == Stage.BRIDGE_FLIGHT) {
            if (aimAtTakeoffFace()) CYCLE.beginPlacement();
            else if (runner != null) anticipatePlacement();
        } else if (CYCLE.backward() && (flatJump || shapedSpeed)) {
            aimNextBlock();
        } else if (previous == Stage.PLACING && (CYCLE.stage() == Stage.LANDING || CYCLE.stage() == Stage.STOPPED || CYCLE.jump())) {
            turnForward();
        }
    }

    private static boolean isLandingBlock(BlockPos pos) {
        if (!placed.contains(pos)) return false;
        if (flatJump) return placed.size() == flatBlocks && flat.block(flatBlocks).equals(pos);
        if (flatSpeed) return placed.size() == 5 && bridgeAim.flatSpeedFace(4).destination().equals(pos);
        if (fourBlockSpeed && placed.size() == 6) return bridgeAim.fourBlockExtension().destination().equals(pos);
        if (shapedSpeed) return placed.size() >= 4 && bridgeAim.speedFace(3).destination().equals(pos);
        return true;
    }

    private static boolean trimFlatLanding() {
        if (flatTrimTick != clientTick) {
            flatTrimTick = clientTick;
            int remaining = FlatBridge.ticksToFloor(runner, flat.block(flatBlocks).getY() + 1);
            // Once the five-hit stroke is confirmed, a high approach is safe on
            // its extra support. Continue to use the fourth edge for eligibility.
            flatTrim = flat.wouldOvershoot(runner, remaining, flatLandingTarget() + flatTargetCorrection,
                    carryingFlatMomentum(), flatBlocks);
        }
        return flatTrim;
    }

    private static boolean carryingFlatMomentum() {
        return flatLandingTarget() >= .465 || consecutiveFlat || flats.isPressed() || queuedFlat;
    }

    static double flatLandingTarget() {
        return offsets.hasLandingTarget(segmentGroup) ? offsets.level(segmentGroup, EDGE_TRAVEL) / 1000.0 : Double.NaN;
    }

    private static boolean overlapsFlatEnd() {
        if (flat == null || placed.size() != flatBlocks) return false;
        BlockPos end = flat.block(flatBlocks);
        if (!placed.contains(end)) return false;
        Box feet = runner.getBoundingBox().offset(0, -.01, 0);
        if (feet.intersects(new Box(end))) return true;
        if (!offsets.enabled || world.isAir(end) || Math.abs(runner.getY() - end.getY() - 1) > .001) return false;
        // Vanilla resolves vertical contact before the horizontal part of a landing step.
        double dx = runner.getX() - lastFootX, dz = runner.getZ() - lastFootZ;
        if (footSampleTick == clientTick) {
            dx = lastFlatStepX;
            dz = lastFlatStepZ;
        } else if (footSampleTick != clientTick - 1) return false;
        return dx * dx + dz * dz < .64 && feet.offset(-dx, 0, -dz).intersects(new Box(end));
    }

    private static void beginOpeningLookDown() {
        var random = ThreadLocalRandom.current();
        float from = runner.getPitch();
        double ahead = random.nextDouble(.32, .54) + offset(OPEN_GROUND);
        var sight = OpeningLedge.landingSight(world, runner, forwardYaw, ahead, openingFloor);
        long landing = sample + (long)sight.ticks() * STEP;
        double variation = (ahead - .32) / .22;
        long nearLanding = landing - random.nextInt(STEP / 4 + 1);
        float ground = Math.max(from, sight.pitch());
        // Smoothstep peaks at 1.5 times its average rate. A short flight or a
        // level starting view must never force the camera to rush to the ground.
        double degreesPerTick = 3.6 + .6 * variation + offset(OPEN_RATE);
        long gradual = sample + (long)Math.ceil(1.5 * (ground - from) * STEP / degreesPerTick);
        pitchArc.lookTowardGround(sample, Math.max(nearLanding, gradual), from, ground,
                1.8 + 1.2 * variation, STEP * (5 + 3 * variation));
    }

    private static void startSegment() {
        boolean followsOpener = !opener && openingLedge != null;
        if (followsOpener) {
            openingLedge = null;
        }
        takeoff = confirmedLaunch != null ? confirmedLaunch : runner.supportingBlockPos.orElseGet(runner::getSteppingPos);
        confirmedLaunch = null;
        classicPitch = Float.NaN;
        speedCoastUntil = classicBrakeUntil = 0;
        coastBeforeLanding = Long.MAX_VALUE;
        var random = ThreadLocalRandom.current();
        boolean previousWasFlat = flatJump;
        speedEntryContact = 0;
        earlyClassicAfterFlat = false;
        speedStrokeMix = Double.NaN;
        sideAirEnd = approachSideTick = approachBackTick = -1;
        flatJump = opener || flats.isPressed() || queuedFlat;
        lastLandingEdge = !opener && bridgeAim != null && placed.contains(takeoff)
                ? runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(bridgeAim.outward().getDoubleVector()) - .5
                : Double.NaN;
        double recoveryTarget = offsets.hasLandingTarget(Group.BUILDUP)
                ? offsets.level(Group.BUILDUP, EDGE_TRAVEL) / 1000.0 : .27;
        // Both long moves spend an extra block of runway. Keep recovery
        // active until the landing, measured against the new edge, catches up.
        reboundingFromFive = previousWasFlat && flatBlocks == 5 && placed.size() == 5;
        recoveringFromFour = reboundingFromFive
                || fourBlockSpeed && placed.size() == 6
                || recoveringFromFour && lastLandingEdge < Math.min(FOUR_BLOCK_THRESHOLD, recoveryTarget);
        // Only the unbroken series of speeds following the five-block opener
        // needs the deeper, low-variance recovery. A flat or a new 4B ends it.
        recoveryStroke = null;
        fourBlockSpeed = !flatJump && lastLandingEdge >= FOUR_BLOCK_THRESHOLD && (fourBlockQueued || fourBlockKeyDown);
        fiveRecovery = !flatJump && !fourBlockSpeed && recoveringFromFour && (reboundingFromFive || fiveRecovery);
        fourBlockFromTap = fourBlockSpeed && fourBlockQueued;
        if (fourBlockSpeed) fourBlockQueued = false;
        // Resolve the whole jump before choosing its aim or movement. V can be
        // released midair without changing the current stroke or the saved style.
        Group previousGroup = segmentGroup;
        if (flatJump) segmentGroup = opener && requestFive ? Group.FIVE : Group.FLAT;
        else if (fourBlockSpeed) segmentGroup = Group.FOUR;
        else if (recoveringFromFour || fourBlockKeyDown || fourBlockQueued) segmentGroup = Group.BUILDUP;
        else segmentGroup = Group.SPEED;
        if (previousGroup != segmentGroup) landingCorrection = 0;
        openingFlatChain = flatJump && (opener || openingFlatChain);
        consecutiveFlat = previousWasFlat && flatJump && !opener;
        // For input prediction only. Placement still raycasts its actual attachment.
        chainedRow = consecutiveFlat && flat != null && bridgeAim != null && takeoff.equals(flat.block(flatBlocks))
                ? new FlatBridge(new BridgeAim(takeoff, bridgeAim.outward(), bridgeAim.back())) : null;
        if (consecutiveFlat && flat != null && bridgeAim != null && offsets.hasLandingTarget(segmentGroup) && placed.size() == flatBlocks) {
            BridgeAim previous = bridgeAim;
            double lastLanding = runner.getEntityPos().subtract(Vec3d.ofCenter(flat.block(flatBlocks)))
                    .dotProduct(previous.outward().getDoubleVector()) - .5;
            double difference = flatLandingTarget() - lastLanding;
            flatTargetCorrection = Math.max(-.014, Math.min(.014, flatTargetCorrection + .35 * difference));
        } else {
            flatTargetCorrection = 0;
        }
        // Finish reading the previous row before resetting its length.
        flatBlocks = 4;
        missThisSegment = queuedMissPlayer == runner;
        queuedMissPlayer = null;
        if (missThisSegment) {
            // Most misses are timing only. Pick a single signed error for the entire stroke.
            missOffset = random.nextInt(3) != 0 ? 0 : (random.nextBoolean() ? 1 : -1) * (float)random.nextDouble(5, 11);
        }
        if (flatJump) rebuildClassic = false;
        else if (previousWasFlat) rebuildClassic = true;
        returnSign = placeRight ? -1 : 1;
        // Anchor every segment to the launch line, so small variations never accumulate.
        placementYaw = forwardYaw - returnSign * 180;
        forwardPitch = flatJump && !opener ? (float) random.nextDouble(52, 61) : (float) random.nextDouble(20, 34);
        if (flatJump) forwardPitch += (float)offset(FORWARD_PITCH);
        if (opener || (!flatJump && previousWasFlat)) {
            strokeLean = random.nextDouble(.38, .52);
            leanTo = 0;
            leanStep = leanLength;
        }
        if (leanStep == leanLength) {
            leanFrom = strokeLean;
            leanTo = leanTo < .5 ? random.nextDouble(.76, .96) : random.nextDouble(.08, .29);
            leanLength = random.nextInt(3, 5);
            leanStep = 0;
        }
        // The sight moves across the lane and back over successive jumps. Choose one
        // heading from that arc per jump; every horizontal placement in it shares the same yaw.
        double phase = ++leanStep / (double)leanLength;
        strokeLean = leanFrom + (leanTo - leanFrom) * phase * phase * (3 - 2 * phase);
        sideBias = returnSign * (float) (flatJump && !opener ? 3.0 + 5.5 * strokeLean : 5.5 + 4.5 * strokeLean);
        sideBias += returnSign * (float)offset(FLAT_EXIT);
        speedYaw = placementYaw + MathHelper.clamp(returnSign * (float) random.nextDouble(-3.5, 3.5),
                headingBias - 9.8f, headingBias + 9.8f);
        flatEntryYaw = placementYaw - returnSign * (float) random.nextDouble(3.0, 7.5);
        if (flatJump) {
            float from = near(forwardYaw, returning && sweep.active() ? sweep.yaw(1) : runner.getYaw());
            float offset = (float) (opener ? random.nextDouble(2.5, 6.5) : 1.4 + 2.3 * strokeLean);
            float entry = placementYaw + returnSign * (offset + (float)(offset(FLAT_ENTRY) + offset(FLAT_YAW_SPREAD) * (strokeLean * 2 - 1)));
            flatEntryYaw = TurnPath.boundedHeading(from, entry);
            // An angled takeoff can put the bounded endpoint outside the first face.
            // Choose the in-lane endpoint before starting the opening turn.
            if (openingLedge != null) flatEntryYaw = openingHeading(flatEntryYaw);
        }
        earlyFlatContacts = false;
        if (flatJump && !opener) {
            Vec3d outward = runner.getRotationVector(0, forwardYaw);
            double advance = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(outward);
            double velocity = runner.getVelocity().dotProduct(outward);
            // The queued poll rounds a positive phase up to the next movement tick.
            // Reserve that tick before the sweep so a short rebound still gets four uses.
            boolean latePoll = queueNextTickSelected() && Math.round(STEP * offset(FLAT_CLICK)) > 0;
            earlyFlatContacts = latePoll || advance + 4 * (velocity - .245) > (queueNextTickSelected() ? .45 : .38);
        }
        openingLowered = false;
        highPoint = null;
        requestedHold = random.nextInt(2400, 4801) + (int)Math.round(STEP * offset(OPEN_TIME));
        rowBow = returnSign * random.nextDouble(0.55, 1.3) * (random.nextBoolean() ? 1 : -1);
        rowBow += Math.signum(rowBow) * offset(BOW);
        openingLift = random.nextDouble(1.3, 1.7);
        openingLift += offset(LIFT);
        placementPeak = random.nextDouble(0.59, 0.69);
        returnPeak = random.nextDouble(0.56, 0.70);
        returnPitchBow = random.nextDouble(-0.42, -0.15);
        returnPitchBow += offset(flatJump ? FLAT_RETURN_BOW : RETURN_BOW);
        for (int i = 0; i < faceHeights.length; i++) {
            faceHeights[i] = (float) random.nextDouble(0.16, 0.86);
            faceHeights[i] += (float)offset(FLAT_FACE);
        }
        if (flatJump) flatEntryRate = (4.0 + 3.0 * faceHeights[0] + offset(FLAT_RATE)) / STEP;
        turnSamples = STEP + random.nextInt(STEP, STEP * 2 + 1);
        facingBack = false;
        ordinarySpeed = !flatJump;
        centeredClassic = ordinarySpeed && (centeredSelected || segmentGroup.centered());
        int configuredTurn = segmentGroup.centered() ? offsets.turn(segmentGroup) : placementTurnAmount;
        segmentTurnAmount = ordinarySpeed ? (offsets.enabled ? configuredTurn : 100) : 0;
        segmentPlacementTurn = segmentTurnAmount > 0;
        landingReach = 0;
        gainingWithDiagonal = false;
        if (!ordinarySpeed || offset(EDGE_TRAVEL) == 0) landingCorrection = 0;
        if (ordinarySpeed && offset(EDGE_TRAVEL) > 0) {
            // Scale the requested reach with the actual takeoff position.
            double along = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(runner.getRotationVector(0, forwardYaw));
            double remaining = .5 + offsets.level(segmentGroup, EDGE_TRAVEL) / 1000.0 - along;
            if (previousWasFlat || Math.abs(remaining) > .08) {
                landingCorrection = 0;
            } else {
                landingCorrection = Math.max(-.018, Math.min(.018, landingCorrection + .25 * remaining));
            }
            landingReach = reachableLandingExtension(along);
            gainingWithDiagonal = !centeredClassic && along < .5 + offsets.level(segmentGroup, EDGE_TRAVEL) / 1000.0 - .07;
        }
        if (ordinarySpeed) placementEase = random.nextDouble(.40, .64) + offset(EASE);
        straightPlacement = false;
        if (ordinarySpeed) {
            Vec3d side = runner.getRotationVector(0, forwardYaw + 90);
            double lane = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                    .add(runner.getVelocity().multiply(4)).dotProduct(side) * returnSign;
            // The extra diagonal on the last airborne step helps forward travel but
            // also moves the feet across the lane. Use it only with room on that side.
            gainingWithDiagonal &= lane > .20;
            buildingLandingMomentum = recoveringFromFour || landingReach == 0 && previousWasFlat || !centeredClassic && lane < .14;
            straightPlacement = centeredClassic || ClassicRebound.needsStraightInput(lane);
            sightFraction = (float)random.nextDouble(.20, .56);
            sightFraction += (float)offset(FACE);
            preferredDip = (float)random.nextDouble(3.0, 7.2);
            preferredDip += (float)offset(DIP);
            landingInset = nextClassicInset + offset(LANDING) - landingReach;
        } else if (!opener) {
            pitchArc.clear();
        }
        // Both planners use one draw per jump. A negative center inset is safe while
        // the back of the footprint still overlaps the block.
        nextClassicInset = MIN_FOOT_OVERLAP + random.nextDouble(FOOT_OVERLAP_VARIATION) - .5 * runner.getWidth();
        if (ordinarySpeed || flatJump) {
            placementPeak = .39 + .12 * strokeLean + random.nextDouble(-.03, .03);
            returnPeak = .34 + .13 * strokeLean + random.nextDouble(-.025, .025);
        }
        placementPeak += flatJump ? offset(PLACE_PEAK) + offset(FLAT_VAR) * (strokeLean * 2 - 1) : 0;
        returnPeak += offset(flatJump ? FLAT_RETURN_PEAK : RETURN_PEAK);
        if (ordinarySpeed) {
            speedForwardEnd = near(placementYaw + returnSign * 180,
                    returning && sweep.active() ? sweep.yaw(1) : runner.getYaw());
            firstFaceFraction = random.nextDouble();
            // Leave the next forward turnout room to correct lateral drift. A fixed
            // placement directly opposite the lane would clip every inward correction
            // on the same side of a long chain.
            Vec3d right = runner.getRotationVector(0, forwardYaw + 90);
            double drift = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                    .add(runner.getVelocity().multiply(4)).dotProduct(right);
            // A fixed oblique ray must still land inside the far edge of the same
            // face when the eye reaches the first Classic contact.
            double lateralRoom = Math.max(0, 0.5 + drift * returnSign - 0.075);
            double faceLimit = Math.toDegrees(Math.atan2(lateralRoom, 1.80));
            double high = Math.min(faceLimit, 34);
            double inside = Math.toDegrees(Math.atan2(drift * returnSign + .18, 2.15));
            double low = Math.min(high - 1, Math.max(high - 3.8, Math.max(4, inside)));
            // Draw inside the reachable interval. Clipping after the draw
            // made several consecutive first clicks use the same yaw.
            double turnLimit = returnSign * (speedForwardEnd - placementYaw) - TurnPath.MAX_SAMPLED_SWEEP;
            low = Math.min(high, Math.max(low, turnLimit));
            double faceFraction = .70 * strokeLean + .30 * firstFaceFraction + offset(SPEED_YAW_SPREAD) * (firstFaceFraction - strokeLean);
            double angle = low + (high - low) * faceFraction;
            if (centeredClassic) angle = ClassicRebound.centerAngle(drift * returnSign) + 3 * (faceFraction - .5);
            angle += offset(PLACEMENT_YAW);
            speedYaw = placementYaw + returnSign * (float)angle;
            speedYaw = ordinaryPlacementHeading(speedYaw);
        }
        // Use the actual five-block finish to decide when normal braking can resume.
        // A queued or repeated flat starts a new recovery on its first following speed.
        if (flatJump) recoveringAfterFlat = false;
        else if (previousWasFlat) recoveringAfterFlat = true;
        else if (placed.size() == 5 && placed.contains(takeoff)) recoveringAfterFlat = false;
        if (flatJump) {
            for (int i = 1; i < flatBlocks - 1; i++)
                faceHeights[i] = MathHelper.lerp(i / (float)(flatBlocks - 1), faceHeights[0], faceHeights[flatBlocks - 1]);
        }
        flatSpeed = false;
        secondSpeedAfterFlat = ordinarySpeed && classicAfterFlat;
        classicAfterFlat = ordinarySpeed && previousWasFlat && !flatSpeed;
        capLast = false;
        gradualFinalDip = false;
        finalDip = 0;
        finalYawLead = 0;
        finalLeadStart = -1;
        finalDipStart = -1;
        shapedSpeed = !flatJump && previousWasFlat;
        opener = queuedFlat = false;
        bridgeAim = null;
        targetFace = null;
        flat = null;
        flatLine = null;
        flatEntry = null;
        flatTurnEnd = 0;
        flatStrokeSample = flatStrokeWall = 0;
        placed.clear();
        if (!flatJump) lastSpeedBlocks = 0;
    }

    private static void anticipatePlacement() {
        boolean opening = flatJump && openingLedge != null;
        // Delayed Classic starts once, with the pitch and contact time of its five-block plan.
        if (ordinarySpeed) return;
        if (facingBack && (!opening || openingLowered)) return;
        int until;
        if (flatJump) {
            int first = segmentGroup == Group.FIVE || earlyFlatContacts || openingLedge != null && OpeningLedge.partial(world, runner, takeoff) ? 5 : 4;
            until = FlatBridge.ticksToFloor(runner, takeoff.getY() + 1) - first;
        } else {
            double vy = runner.getVelocity().y;
            until = 0;
            while (vy > 0.10) { until++; vy = (vy - 0.08) * 0.98; }
        }
        // The opening takeoff must still receive a forward sprint impulse. Start
        // the raised look immediately after that impulse if the runway is short.
        if (facingBack) return;
        if (!opening && until > (flatJump ? 2 : !flatSpeed ? 5 : 3)) return;
        if (!flatJump && returning && sweep.active() && until > 1) return;
        int window = Math.max(STEP, until * STEP);
        int duration = opening ? Math.min(window, STEP * 7 / 4) : flatJump ? window + STEP : window;
        if (!flatJump) {
            duration = Math.max(STEP, window - STEP / 2);
        }
        long start;
        if (opening) {
            dropAt = sample + Math.max(duration, window - (segmentGroup == Group.FIVE ? 0 : STEP / 2));
            start = Math.max(sample, dropAt - requestedHold - duration);
            boolean partial = OpeningLedge.partial(world, runner, takeoff);
            if (!partial) {
                // Keep the sprint impulse through the early ascent before sighting the edge.
                start = Math.max(start, Math.min(dropAt - duration, sample + 5L * STEP));
            }
            raisedAt = start + duration;
            // Use the airtime before the downward placement stroke. A partial
            // ledge often has reserve time after the old short opening turn.
            int fullTurn = ThreadLocalRandom.current().nextInt(15 * STEP / 4, 17 * STEP / 4 + 1);
            if (partial) raisedAt = Math.max(raisedAt, Math.min(dropAt, sample + fullTurn));
            duration = (int)Math.min(raisedAt - sample, fullTurn);
            start = raisedAt - duration;
        } else {
            start = flatJump ? sample + Math.max(0, window - turnSamples) : sample + window - duration;
        }
        beginTurnKeys(true);
        float yaw = flatJump ? flatEntryYaw : speedYaw;
        float pitch = flatJump ? 56 : 72;
        if (!opening && until > 0) {
            Vec3d back = runner.getRotationVector(0, placementYaw);
            Direction side = Math.abs(back.x) > Math.abs(back.z)
                    ? (back.x < 0 ? Direction.EAST : Direction.WEST)
                    : (back.z < 0 ? Direction.SOUTH : Direction.NORTH);
            BridgeAim approach = new BridgeAim(takeoff, side, back);
            Vec3d eye = predictedAirEye(back, until);
            float preferredPitch = flatJump ? pitch : runner.getPitch();
            float firstPitch = approach.pitch(world, runner, eye, approach.flatFace(0),
                    runner.getRotationVector(0, yaw), faceHeights[0], preferredPitch);
            if (Float.isFinite(firstPitch)) pitch = firstPitch;
        }
        if (opening) {
            // Predict the eye at the end of the approach turn, then sight above
            // the actual slab, stair tread or full-block face the opener can use.
            Vec3d eye = runner.getEyePos(), velocity = runner.getVelocity();
            for (int tick = 0; tick < Math.round((raisedAt - sample) / (float) STEP); tick++) {
                eye = eye.add(velocity);
                velocity = new Vec3d(velocity.x, (velocity.y - 0.08) * 0.98, velocity.z);
            }
            var aim = openingLedge.find(world, runner, eye, flatEntryYaw, false, faceHeights[0]);
            if (aim != null) {
                var ray = runner.getRotationVector(aim.pitch(), aim.yaw()).multiply(runner.getBlockInteractionRange());
                var face = world.raycast(new RaycastContext(eye, eye.add(ray),
                        RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, runner));
                highPoint = face.getPos().add(0, openingLift, 0);
                Vec3d above = highPoint.subtract(eye);
                yaw = aim.yaw();
                pitch = (float) Math.toDegrees(Math.atan2(-above.y, above.horizontalLength()));
                double topPitch = Math.toDegrees(Math.atan2(-(above.y + 1.75 - openingLift), above.horizontalLength()));
                openingCornerRadius = Math.min(2.3 + 2 * faceHeights[1] + offset(OPEN_CORNER), Math.max(0, pitch - topPitch));
            }
        }
        if (opening && pitchArc.active()) pitchArc.settle(start, raisedAt, pitch);
        if (flatJump) {
            flatTurnEnd = start + duration;
            flatTurnPitch = pitch;
        }
        float end = directedYaw(yaw, -returnSign);
        sweep.begin(start, duration, runner.getYaw(), runner.getPitch(),
                end, pitch, 0, placementPeak, 0);
        if (openingFlatChain && !opening) {
            // A repeated flat has its own takeoff face and a shorter return.
            // Sight above that face on the way to the scheduled first contact.
            double crest = .65 + .03 * faceHeights[0] + offset(FLAT_CREST);
            Vec3d back = runner.getRotationVector(0, placementYaw);
            Vec3d eye = predictedAirEye(back, Math.max(1, (int)Math.round(duration * crest / STEP)));
            Direction out = Direction.fromHorizontalDegrees(forwardYaw);
            Vec3d target = Vec3d.ofCenter(takeoff).add(out.getDoubleVector().multiply(.5))
                    .add(0, openingLift + faceHeights[0] - .5, 0);
            Vec3d sight = target.subtract(eye);
            float raisedPitch = (float)Math.toDegrees(Math.atan2(-sight.y, sight.horizontalLength()));
            sweep.passThroughPitch(crest, raisedPitch);
        }
        if (opening) sweep.useSweepSpeed(placementPeak + .23);
        else if (flatJump) sweep.useSweepSpeed(placementPeak);
        else if (!flatJump) sweep.useEvenSpeed();
        sweep.setRhythm(offset(flatJump ? FLAT_RHYTHM : SPEED_RHYTHM) * (2 * strokeLean - 1));
        facingBack = true;
        returning = false;
    }

    private static float openingHeading(float requested) {
        // The first face is farthest away. At a lateral runway start, keep the entire
        // stroke inside the lane instead of steering back to individual blocks.
        Vec3d side = runner.getRotationVector(0, placementYaw + 90);
        double lateral = runner.getEntityPos().subtract(Vec3d.ofCenter(openingLedge.ledge())).dotProduct(side);
        double lateralSpeed = runner.getVelocity().dotProduct(side);
        // At takeoff the sprint impulse still lies ahead. Account for its
        // sideways travel before choosing the fixed entry arc from an angled runway.
        double offset = runner.isOnGround()
                ? lateral + 4.5 * (lateralSpeed + .3274 * runner.getRotationVector(0, runner.getYaw()).dotProduct(side))
                : lateral + 3 * lateralSpeed;
        double left = Math.toDegrees(Math.atan2(-.46 - offset, 3.4));
        double right = Math.toDegrees(Math.atan2(.46 - offset, 3.4));
        return placementYaw + (float)MathHelper.clamp(MathHelper.wrapDegrees(requested - placementYaw), left, right);
    }

    private static void beginOpeningStroke() {
        if (flatLine != null || bridgeAim == null) return;
        openingLowered = true;
        sweep.clear();
        long move = beforePhysics ? tickSample : tickSample + STEP;
        // Plan the first contact and the stroke against the same descent.
        clicks.start(move + Math.round(STEP * offset(FLAT_CLICK)), 1);
        float destination = openingHeading(placementYaw + sideBias);
        float end = near(runner.getYaw(), destination);
        if (segmentGroup == Group.FIVE) {
            if (world.isAir(flat.block(5)) && (runner.getAbilities().creativeMode || runner.getMainHandStack().getCount() >= 5)) {
                flatLine = FlatStrokePlanner.plan(runner, bridgeAim, sample, move, end, rowBow, 0, clicks, false, 5, false);
                if (flatLine != null) flatBlocks = 5;
            }
            if (flatLine == null) {
                segmentGroup = Group.FLAT;
                if (FlatBridge.ticksToFloor(runner, takeoff.getY()+1) > 5) return;
                clicks.start(move + Math.round(STEP * offset(FLAT_CLICK)), 1);
            }
        }
        if (flatLine == null)
            flatLine = FlatStrokePlanner.plan(runner, bridgeAim, sample, move, end, rowBow, 0, clicks, false, 4, false);
        joinFlatStroke();
    }

    private static void joinFlatStroke() {
        if (flatLine == null || flatTurnEnd == 0) return;
        double elapsed = Math.max(0, (sample - flatTurnEnd) / (double)STEP);
        double decay = 1 + elapsed * .5;
        flatEntry = flatLine.entry(sample, runner.getPitch(), flatEntryRate / (decay * decay),
                clicks.nextContact(), queueNextTickSelected());
        flatTurnEnd = 0;
    }

    private static void planChainedStroke(long start) {
        float yaw = runner.getYaw();
        Vec3d side = runner.getRotationVector(0, forwardYaw + 90);
        double lastSide = returnSign * runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                .add(runner.getVelocity().multiply(3)).dotProduct(side);
        // The fourth face is close to the eye horizontally. When the feet overhang
        // the side, the same continuous stroke needs to look farther into the row.
        double inward = Math.toDegrees(Math.atan2(lastSide - .42, .55));
        double offset = Math.max(returnSign * sideBias, Math.min(25, 1.4 * inward));
        float end = near(yaw, placementYaw + returnSign * (float)offset);
        end = returnSign > 0 ? Math.max(yaw, end) : Math.min(yaw, end);
        long nextMovement = beforePhysics ? tickSample : tickSample + STEP;
        flatLine = FlatStrokePlanner.plan(runner, bridgeAim, start, nextMovement, end, rowBow, 1, clicks, false);
    }

    private static float near(float from, float target) {
        return from + MathHelper.wrapDegrees(target - from);
    }

    // Draw once when the final Classic is released. Every render sample of
    // that turnout then interpolates toward the same heading.
    private static float releaseHeading() {
        double spread = offset(RELEASE_SPREAD);
        return spread == 0 ? forwardYaw : forwardYaw + (float)(spread * ThreadLocalRandom.current().nextDouble(-1, 1));
    }

    // A release can arrive after the fifth click has already started the ordinary
    // turnout. Blend the remaining yaw onto the bridge axis without restarting it.
    private static void finishClassicOnAxis() {
        releasedTurnout = true;
        float heading = releaseHeading();
        pendingEntryStart = -1;
        if (sweep.active()) {
            float end = sweep.yaw(1);
            releaseYawDelta = near(end, heading) - end;
            releaseBlendStart = sample;
        } else {
            float current = runner.getYaw(), target = near(current, heading);
            if (Math.abs(target - current) > .01f) {
                sweep.begin(sample, 2 * STEP, current, runner.getPitch(), target, runner.getPitch());
            }
        }
    }

    private static void turnForward() {
        if (returning) return;
        normalExitInputs = ordinarySpeed && !fourBlockSpeed && !recoveringFromFour && !skippingCap() && missStart < 0;
        boolean platformFinish = false;
        if (normalExitInputs && CYCLE.stage() == Stage.STOPPED && runner.isOnGround() && bridgeAim != null) {
            BlockPos end = bridgeAim.speedFace(3).destination();
            BlockPos next = end.offset(bridgeAim.outward());
            platformFinish = runner.supportingBlockPos.filter(p -> !placed.contains(p)
                    && (p.equals(end) || p.equals(next) || p.equals(next.offset(bridgeAim.outward())))).isPresent();
        }
        classicTurnout = ordinarySpeed && (placed.size() == speedBlockCount() || platformFinish) && missStart < 0;
        releasedTurnout = false;
        releaseYawDelta = 0;
        // The last use can arrive before this tick polls the modifier. A short tap
        // must select the same destination for the sprint impulse and the next jump.
        if (!flatWasHeld) {
            while (flats.wasPressed()) queuedFlat = true;
            if (flats.isPressed()) {
                queuedFlat = true;
                flatWasHeld = true;
            }
        }
        if (openingLedge != null && placed.size() == flatBlocks) {
            // A flat row has a fixed axis. Carry that axis into the speed chain so
            // a small error in the original view does not compound on each jump.
            forwardYaw = near(forwardYaw, openingLedge.outward().getPositiveHorizontalDegrees());
        }
        Vec3d right = runner.getRotationVector(0, forwardYaw + 90);
        double lanePosition = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(right)
                + 4 * runner.getVelocity().dotProduct(right);
        boolean classicSelected = !flats.isPressed() && !queuedFlat;
        boolean nextIsSpeed = classicSelected && activate.isPressed();
        // Releasing mid-Classic still finishes this turn. Use the same lane and
        // landing target we would have used with the key held through block five.
        boolean completedClassic = ordinarySpeed && placed.size() == speedBlockCount() && missStart < 0;
        boolean planClassicHeading = nextIsSpeed || (completedClassic && classicSelected);
        // The sprint impulse is chosen on the preceding turnout. Center that
        // impulse too, then return to the player's lane as recovery finishes.
        boolean pendingFour = fourBlockQueued || fourBlockKeyDown;
        boolean nextCentered = planClassicHeading && (centeredSelected || pendingFour || fourBlockSpeed || recoveringFromFour);
        boolean offsetLane = !nextCentered && (!offsets.enabled || placementTurnAmount > 0 || flatJump) && planClassicHeading && missStart < 0
                && (ordinarySpeed || flatJump && placed.size() == flatBlocks);
        double laneTarget = 0;
        if (offsetLane && targetFace != null) {
            Vec3d toBlock = Vec3d.ofCenter(targetFace.anchor()).subtract(runner.getEyePos());
            Vec3d viewRight = new Vec3d(-toBlock.z, 0, toBlock.x).normalize();
            // Opposite the turnout as seen from the player looking at this block.
            // Project onto the row so the side preference adds no forward displacement.
            double distance = flatJump ? .15 + .026 * (strokeLean - .5)
                    : (.235 + .026 * (strokeLean - .5)) * placementStrength();
            laneTarget = -returnSign * (distance + offset(flatJump ? FLAT_LANE : LANE)) * viewRight.dotProduct(right);
        }
        double drift = lanePosition - laneTarget;
        float correction = (float) -Math.toDegrees(Math.atan2(drift, offsetLane && flatJump ? 1.8 : 2.8));
        if (!flats.isPressed() && !queuedFlat) {
            var random = ThreadLocalRandom.current();
            float variation;
            if (counterNext) {
                variation = -headingBias * (float) random.nextDouble(0.78, 1.13);
            } else {
                float sign = random.nextBoolean() ? 1 : -1;
                if (Math.abs(drift) > 0.09) sign = -Math.signum((float) drift);
                variation = sign * (float) random.nextDouble(3.5, 9.5);
            }
            counterNext = !counterNext;
            // The sprint impulse carries a lateral component through the whole jump.
            // Limit its projected excursion around the chosen position across the lane.
            double spread = offsetLane ? .09 : .21;
            double low = Math.toDegrees(Math.atan2(-spread - drift, 1.9));
            double high = Math.toDegrees(Math.atan2(spread - drift, 1.9));
            correction = (float) MathHelper.clamp(correction + variation * (flatJump ? .45 : 1), low, high);
            headingBias = MathHelper.clamp(correction, -10, 10);
        } else {
            counterNext = false;
        }
        correction = MathHelper.clamp(correction, -10, 10);
        if (flatJump && openingLedge == null && missStart < 0) {
            // End a level row with room to aim at either another row or a raised Classic.
            // Uncorrected sideways velocity at this handoff can carry the following ray outside the row.
            double targetSide = nextCentered ? 0 : .22 + .045 * (strokeLean - .5) + offset(FLAT_LANE);
            correction = (float)Math.clamp(Math.toDegrees(Math.atan2(returnSign * targetSide - lanePosition, 2.7)), -12, 12);
        }
        float current = runner.getYaw();
        float travel = Math.min(returnSign * (directedYaw(forwardYaw + correction, returnSign) - current), 189.9f);
        float end = current + returnSign * (travel + (flatJump ? (float)offset(FLAT_TURNOUT) : 0));
        if (ordinarySpeed || flatJump) {
            // The last contacts of Two Supports can already have moved a few degrees
            // into the return. A two-tick spectator sample can include that lead-in.
            float back = near(current, flatJump ? flatEntryYaw : speedYaw);
            float furthestBack = returnSign > 0 ? Math.min(current, back) : Math.max(current, back);
            end = TurnPath.boundedHeading(furthestBack, end);
            if (ordinarySpeed) {
                float lead = (float)ThreadLocalRandom.current().nextDouble(3.5, 5.5);
                lead += (float)offset(TURN_YAW);
                float extended = TurnPath.boundedHeading(furthestBack, end + returnSign * lead);
                end = extended;
            }
        }
        // A wide forward finish also limits where the next backwards turn can reach.
        // Reserve the angle needed to keep its first ray inside this one-block lane.
        float laneLimit = Float.POSITIVE_INFINITY;
        if (planClassicHeading && missStart < 0) {
            double room = Math.max(0, .5 + returnSign * lanePosition - (offsetLane ? .16 : .11));
            laneLimit = (float)Math.toDegrees(Math.atan2(room, 2.35)) - (180 - TurnPath.MAX_SAMPLED_SWEEP) - 1;
            float forward = near(end, forwardYaw);
            end -= returnSign * Math.max(0, returnSign * (end - forward) - laneLimit);
        }
        // The next movement sample is the sprint-jump deadline on a grounded rebound.
        int movesToSupport = runner.isOnGround() ? 1 : FlatBridge.ticksToFloor(runner, takeoff.getY() + (flatJump ? 1 : 2));
        long deadline = tickSample + (long)(movesToSupport + (beforePhysics ? 0 : 1)) * STEP;
        if (flatJump && runner.isOnGround()) deadline = beforePhysics ? tickSample + 1 : tickSample + STEP;
        if (CYCLE.jump() || finishOnThisTick && !lateGroundClick()) {
            deadline = tickSample + STEP;
        }
        int duration = (int)Math.max(1, Math.min(turnSamples, deadline - sample));
        if (flatJump) duration = Math.min(duration, STEP * 7 / 4);
        if (missStart >= 0) duration = Math.max(duration, 2 * STEP);
        // Start at the confirmed last use. A late fifth block may leave only
        // one tick before takeoff; keep animating through that rebound.
        tightRebound = ordinarySpeed && duration < 2 * STEP;
        if (ordinarySpeed && !tightRebound) duration = 2 * STEP;
        double impulseFraction = .9;
        if (tightRebound) {
            duration = 2 * STEP;
            Vec3d along = runner.getRotationVector(0, forwardYaw);
            Vec3d position = runner.getEntityPos().subtract(Vec3d.ofCenter(fourBlockSpeed ? bridgeAim.fourBlockExtension().destination() : bridgeAim.speedFace(3).destination()));
            double z = position.dotProduct(along), x = returnSign * position.dotProduct(right);
            double vz = runner.getVelocity().dotProduct(along), vx = returnSign * runner.getVelocity().dotProduct(right);
            float forward = near(end, forwardYaw);
            double relativeYaw = returnSign * (current - forward);
            if (!runner.isOnGround()) {
                // The fifth click usually precedes touchdown by one movement sample.
                double direction = Math.toRadians(relativeYaw + 180
                        - (gainingWithDiagonal && diagonalCloserToForward(Math.abs(relativeYaw)) ? 45 : 0));
                if (!landingCoastAt(coastLandingEnd)) {
                    vz += .0196 * Math.cos(direction);
                    vx += .0196 * Math.sin(direction);
                }
                z += vz;
                x += vx;
                vz *= .91;
                vx *= .91;
            }
            // Reserve part of the same sweep for the airborne tick after the impulse.
            // The movement forecast includes both headings before choosing the launch.
            double laneRoom = Math.clamp((x - .20) / .23, 0, 1);
            double tail = ThreadLocalRandom.current().nextDouble(3.2 + 1.2 * laneRoom, 4.6 + 2.9 * laneRoom);
            double placementHeading = returnSign * (near(current, speedYaw) - forward);
            double runway = z + 4 * (vz - .25);
            // The earlier entry can leave this first rebound closer to the middle.
            // Give its sprint impulse room to bring the following speed into the lane.
            double laneCorrection = classicAfterFlat ? Math.clamp((.32 - x - 3 * vx) * 85, 0, 23) : 0;
            // The shorter diagonal turnout is useful in the side lane. An S-only
            // launch near the center needs room to finish facing down the row.
            double allowedTurn = classicAfterFlat && !nextCentered
                    ? Math.clamp(153 + 325 * (.49 - runway) + laneCorrection, 150, TurnPath.MAX_SAMPLED_SWEEP)
                    : TurnPath.MAX_SAMPLED_SWEEP;
            double maxYaw = Math.min(14, placementHeading + allowedTurn - tail);
            // A flat travels four level blocks. Carry the sprint along the row
            // and bring the feet back inside it before the first side contact.
            var launch = flats.isPressed() || queuedFlat
                    ? new ClassicRebound.Launch(Math.clamp(Math.toDegrees(Math.atan2(.16 - x - 5 * vx, 2.8)),
                            -22, Math.min(14, placementHeading + TurnPath.MAX_SAMPLED_SWEEP - tail)), false, false, false, false)
                    : ClassicRebound.choose(z, x, vz, vx, maxYaw, tail,
                            nextCentered ? 0 : .49 + .025 * (strokeLean - .5) + offset(flatJump ? FLAT_LANE : LANE), 7 + .08 * segmentTurnAmount,
                            nextCentered ? 0 : placementHeading + 135 + offset(flatJump ? FLAT_TURNOUT : TURN_YAW) - tail, planClassicHeading ? nextClassicInset + offset(LANDING) - reachableLandingExtension(z) : Double.NaN, nextCentered);
            reboundDiagonal = launch.diagonal();
            reboundAirDiagonal = launch.firstAirDiagonal();
            reboundAirBack = launch.thirdAirBack();
            reboundAirSide = launch.secondAirSide();
            end = forward + returnSign * (float)(launch.yaw() + tail);
            if (fourBlockSpeed || recoveringFromFour) {
                double projectedSide = x + 4 * vx;
                if (Math.abs(projectedSide) > .16) {
                    double steer = Math.toDegrees(Math.atan2(-projectedSide, 2.0));
                    end = forward + returnSign * (float)Math.max(-5, Math.min(5, steer + tail));
                }

                // The recovery lane correction above can change the takeoff heading
                // after the original key choice. Re-evaluate the diagonal at that heading.
                double angle = Math.toRadians(returnSign * (end - forward) - tail);
                double sideAtLaunch = x + 4 * vx + 3 * .2 * Math.sin(angle);
                double straightExit = sideAtLaunch + 3 * .1274 * Math.sin(angle);
                double diagonalExit = sideAtLaunch + 3 * .1274 * Math.sin(angle + Math.PI / 4);
                double target = nextCentered ? 0 : .16;
                if (Math.abs(straightExit - target) <= Math.abs(diagonalExit - target) + .04) {
                    reboundDiagonal = false;
                    if (straightExit > target) reboundAirDiagonal = reboundAirSide = false;
                }
            }
            // The extra support moves the edge a block ahead. Keep the sprint
            // impulse down the lane while the feet are still inside the new block.
            if (fiveRecovery && nextCentered && lastLandingEdge < .30 && classicSelected) {
                double predictedSide = x + 4 * vx;
                double steer = Math.toDegrees(Math.atan2(-predictedSide, 2.25));
                end = forward + returnSign * (float)(Math.max(-9, Math.min(4, steer)) + tail);
                reboundDiagonal = reboundAirDiagonal = reboundAirBack = reboundAirSide = false;
            }
            impulseFraction = 1 - tail / Math.max(1, Math.abs(end - current));
        }
        boolean released = !activate.isPressed() && !flats.isPressed() && !queuedFlat;
        if (classicTurnout && (platformFinish || released)) {
            end = near(end, released ? releaseHeading() : forwardYaw);
            releasedTurnout = true;
        }
        beginTurnKeys(false);
        float endPitch = flatJump && !nextIsSpeed ? forwardPitch : runner.getPitch();
        if (ordinarySpeed) {
            float sight = !fourBlockSpeed && !recoveringFromFour && !skippingCap() && Float.isFinite(classicPitch) ? Math.min(runner.getPitch(), classicPitch) : runner.getPitch();
            endPitch = sight - (float)ThreadLocalRandom.current().nextDouble(.6, 2.6);
            endPitch += (float)offset(RETURN_PITCH);
            if (nextIsSpeed) {
                pitchArc.lift(sample, sample + duration + STEP, runner.getPitch(), endPitch);
            }
        }
        if (flatLine != null && (placed.size() == flatBlocks || missStart >= 0)) {
            long start = sample;
            if (missStart < 0 && queueNextTickSelected() && drainingTickInputs && !beforePhysics) {
                // This press is being delivered just before the new tick. Dating the
                // return to the original poll would skip its first frames.
                start = tickSample + STEP;
                duration = (int)Math.max(1, Math.min(duration, deadline - start));
            }
            // A use contact can arrive between two movement ticks. Even on the ground,
            // the next movement must sample the new support before it schedules the jump.
            // Leave the last face with the stroke's existing velocity, including on chained flats.
            sweep.beginOpeningReturn(start, duration, runner.getYaw(), runner.getPitch(), end, endPitch, flatLine, flatStrokeSample,
                    returnPeak);
            sweep.setOpeningPitchArc(offset(FLAT_RETURN_BOW));
        } else {
            double initialSpeed = flatLine == null ? 0.006 : Math.max(0.001, returnSign * flatLine.yawSpeed(sample));
            sweep.begin(sample, duration, runner.getYaw(), runner.getPitch(), end, endPitch,
                    initialSpeed, returnPeak, returnPitchBow);
            if (tightRebound) {
                double signedTravel = end - current;
                double scale = Math.abs(signedTravel) >= 1 ? duration / signedTravel : 0;
                double incomingYawRate = lastBlockYawRate();
                boolean flowing = (fourBlockSpeed || skippingCap()) && incomingYawRate != 0;
                sweep.useReboundStroke(Math.clamp(impulseFraction, .76, .985), scale * incomingYawRate,
                        scale * duration * lastBlockYawAcceleration(), Math.max(0, Math.min(2, speedStrokeMix + offset(RETURN_PEAK) * 8)), flowing);
            }
            else if (ordinarySpeed) {
                sweep.useReferenceStroke(false, Math.max(0, Math.min(2, ThreadLocalRandom.current().nextDouble(2) + offset(RETURN_PEAK) * 8)));
                sweep.continueReferenceStroke(lastBlockYawRate(), lastBlockYawAcceleration());
            }
            else if (!flatJump) sweep.useEvenSpeed(.36);
        }
        flatLine = null;
        sweep.setRhythm(offset(flatJump ? FLAT_RHYTHM : SPEED_RHYTHM) * (1 - 2 * strokeLean));
        returning = true;
        facingBack = false;
    }

    private static boolean aimAtTakeoffFace() {
        flatCoast = false;
        // Pick the exposed face along the same leftward heading that movement and use will see.
        Vec3d eye = runner.getEyePos();
        double yaw = Math.toRadians(placementYaw);
        if (openingLedge != null) {
            bridgeAim = new BridgeAim(openingLedge.ledge(), openingLedge.outward(),
                    new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw)));
            flat = new FlatBridge(bridgeAim);
            int ticks = FlatBridge.ticksToFloor(runner, takeoff.getY() + 1);
            boolean level = !OpeningLedge.partial(world, runner, openingLedge.ledge());
            boolean legacyLanding = offsets.usesLegacyLanding(segmentGroup);
            if (facingBack && sample < raisedAt) {
                flatCoast = legacyLanding && level && ticks >= 10 && flat.wouldOvershoot(runner, ticks, Double.NaN, false);
                return false;
            }
            if (ticks >= 5 && level && (legacyLanding || turnAngle() >= 22.5))
                flatCoast = flat.wouldOvershoot(runner, ticks, flatLandingTarget() + flatTargetCorrection, carryingFlatMomentum());
            if (ticks > (segmentGroup == Group.FIVE ? 6 : 5)) return false;
            var aim = openingLedge.find(world, runner, eye, flatEntryYaw, true, faceHeights[0]);
            if (ticks >= 5 && aim == null) return false;
            if (aim == null) {
                abandonOpeningLedge("First attachment face out of reach");
                return false;
            }
            if (flatLine == null) beginOpeningStroke();
            if (flatLine == null) return false;
            targetFace = bridgeAim.flatFace(0);
            return true;
        }
        double reach = runner.getBlockInteractionRange();
        // Find the takeoff face even if the player's feet overhang the side of the row.
        // The timing forecast and the actual click still use the real eye position.
        boolean alongZ = Math.abs(Math.cos(yaw)) > Math.abs(Math.sin(yaw));
        double faceY = takeoff.getY() + .25;
        Vec3d start = alongZ
                ? new Vec3d(MathHelper.clamp(eye.x, takeoff.getX() + .05, takeoff.getX() + .95), faceY, eye.z)
                : new Vec3d(eye.x, faceY, MathHelper.clamp(eye.z, takeoff.getZ() + .05, takeoff.getZ() + .95));
        if (ordinarySpeed || flatJump) {
            Vec3d outward = alongZ ? new Vec3d(0, 0, -Math.signum(Math.cos(yaw)))
                    : new Vec3d(Math.signum(Math.sin(yaw)), 0, 0);
            double along = start.subtract(Vec3d.ofCenter(takeoff)).dotProduct(outward);
            if (along < .51) start = start.add(outward.multiply(.51 - along));
        }
        Vec3d end = start.add(-Math.sin(yaw) * reach, 0, Math.cos(yaw) * reach);
        BlockHitResult face = world.raycast(new RaycastContext(start, end,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, runner));
        if (face.getType() != HitResult.Type.BLOCK || face.isInsideBlock()
                || !face.getSide().getAxis().isHorizontal()
                || (!flatJump && eye.squaredDistanceTo(face.getPos()) > reach * reach)) return false;
        if (!flatJump) {
            Direction side = face.getSide();
            boolean xFace = side.getOffsetX() != 0;
            double along = xFace ? eye.z - takeoff.getZ() : eye.x - takeoff.getX();
            if (!ordinarySpeed && (along < 0.16 || along > 0.84)) {
                Vec3d point = Vec3d.ofCenter(face.getBlockPos()).add(side.getDoubleVector().multiply(0.5));
                if (!flatSpeed) {
                    double lane = MathHelper.clamp(along,0.08,0.92)-0.5;
                    point = point.add(xFace ? 0 : lane,0,xFace ? lane : 0);
                }
                Vec3d offset = point.subtract(eye);
                speedYaw = ordinaryPlacementHeading(near(placementYaw,(float)Math.toDegrees(Math.atan2(-offset.x,offset.z))));
            }
        }
        if (flatJump) {
            bridgeAim = new BridgeAim(face.getBlockPos(), face.getSide(), new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw)));
            flat = new FlatBridge(bridgeAim);
            int ticks = FlatBridge.ticksToFloor(runner, takeoff.getY() + 1);
            if (ticks > (earlyFlatContacts || !queueNextTickSelected() ? 5 : 4)) {
                flatCoast = flat.wouldOvershoot(runner, ticks, flatLandingTarget() + flatTargetCorrection, carryingFlatMomentum());
                return false;
            }
            return aimNextBlock();
        }
        double horizontal = Math.hypot(face.getPos().x - eye.x, face.getPos().z - eye.z);
        // Start during the last few ticks of ascent. When a landing carries us past the
        // edge, start sooner if another forward tick would leave only a shallow angle.
        Vec3d velocity = runner.getVelocity();
        double nextRise = eye.y + velocity.y - face.getPos().y;
        double nextRun = horizontal + velocity.horizontalLength();
        if ((flatSpeed && !ordinarySpeed) && velocity.y > 0.10
                && nextRise > nextRun * Math.tan(Math.toRadians(62))) return false;
        if (!ordinarySpeed && horizontal < 0.3 && runner.getVelocity().y > 0) return false;
        Vec3d back = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
        preview = new LandingPreview(world, runner, back, takeoff.getY(), false,
                forwardYaw - placementYaw);
        shapedSpeed = true;
        bridgeAim = new BridgeAim(takeoff, face.getSide(), back);
        return aimNextBlock();
    }

    private static boolean carryOpeningMomentum() {
        return rebuildClassic;
    }

    private static boolean aimNextBlock() {
        targetFace = null;
        if (openingLedge != null && placed.isEmpty()) {
            targetFace = bridgeAim.flatFace(0);
            if (flatLine == null) beginOpeningStroke();
            return flatLine != null;
        }
        if (fourBlockSpeed && placed.size() == 5) {
            targetFace = bridgeAim.fourBlockExtension();
            return true;
        }
        if (placed.size() >= (flatJump ? flatBlocks : speedBlockCount())) return false;
        if (!flatJump && !flatSpeed) {
            // Plan the steady sight and its last downward contact before the first press.
            if (placed.isEmpty() && !Float.isFinite(classicPitch)) {
                if (ordinarySpeed && !classicAfterFlat && tightRebound && !runner.isOnGround()) {
                    if (reboundAirDiagonal) sideAirEnd = tickSample + STEP;
                    if (reboundAirSide) approachSideTick = tickSample + 2L * STEP;
                    if (reboundAirBack) approachBackTick = tickSample + 3L * STEP;
                }
                if (ordinarySpeed && classicAfterFlat && !runner.isOnGround()) {
                    // Enter the diagonal lane on the first speed after a flat.
                    // These are airborne approach inputs; the flat has already ended.
                    Vec3d along = runner.getRotationVector(0, forwardYaw);
                    if (runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(along) > 1.02 && offset(EDGE_TRAVEL) == 0)
                        sideAirEnd = tickSample + STEP;
                }
                float preferredYaw = speedYaw;
                ClassicPlan plan = null;
                if (ordinarySpeed) {
                    if (classicAfterFlat) {
                        // Keep the lateral approach if the earlier contact still leaves
                        // enough forward reach for the next launch.
                        long previousSideEnd = sideAirEnd;
                        plan = chooseClassicHeading(preferredYaw, true);
                        if (plan == null && previousSideEnd >= tickSample) {
                            sideAirEnd = -1;
                            plan = chooseClassicHeading(preferredYaw, true);
                            if (plan == null) sideAirEnd = previousSideEnd;
                        }
                        earlyClassicAfterFlat = plan != null;
                        if (offset(EDGE_TRAVEL) > 0) {
                            // On the first raised jump the flat's level-flight schedule no longer fits.
                            // Compare the two existing contact windows and their first airborne input.
                            float bestYaw = speedYaw;
                            long bestSideEnd = sideAirEnd;
                            double best = plan == null ? Double.POSITIVE_INFINITY : postFlatCost(plan);
                            for (int option = 0; option < 4; option++) {
                                boolean early = option < 2;
                                sideAirEnd = (option & 1) == 0 ? -1 : tickSample + STEP;
                                if (early && sideAirEnd == bestSideEnd && plan != null && earlyClassicAfterFlat) continue;
                                ClassicPlan candidate = chooseClassicHeading(preferredYaw, early);
                                if (candidate == null || candidate.look().turnTicks() != (early ? ENTRY_TICKS : FIRST_CONTACT_TICKS)) continue;
                                double cost = postFlatCost(candidate);
                                if (cost + .006 < best) {
                                    best = cost;
                                    bestYaw = speedYaw;
                                    bestSideEnd = sideAirEnd;
                                    earlyClassicAfterFlat = early;
                                    plan = candidate;
                                }
                            }
                            speedYaw = bestYaw;
                            sideAirEnd = bestSideEnd;
                        }
                    }
                    if (plan == null) plan = chooseClassicHeading(preferredYaw, false);
                } else {
                    plan = planClassic();
                }
                if (plan == null && approachSideTick >= tickSample) {
                    approachSideTick = -1;
                    plan = planClassic();
                }
                if (plan == null && sideAirEnd >= tickSample) {
                    // On a shallow launch the early W+D step can cost the clearance
                    // for the raised center. Test the straight W approach before turning.
                    sideAirEnd = -1;
                    plan = planClassic();
                }
                if (plan == null && approachBackTick >= tickSample) {
                    approachBackTick = -1;
                    plan = planClassic();
                }
                if (plan == null && ordinarySpeed) {
                    // Pick an in-lane heading before the first render sample of the turn.
                    Vec3d cross = runner.getRotationVector(0, placementYaw + 90);
                    double lateral = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                            .add(runner.getVelocity().multiply(5)).dotProduct(cross);
                    float laneYaw = ordinaryPlacementHeading(placementYaw - (float)Math.toDegrees(Math.atan2(lateral, 1.9)));
                    if (Math.abs(MathHelper.wrapDegrees(laneYaw - preferredYaw)) > .25) {
                        speedYaw = laneYaw;
                        plan = planClassic();
                    }
                }
                if (plan == null && !centeredClassic && (straightPlacement || classicAfterFlat || secondSpeedAfterFlat)) {
                    // On a short rebound the diagonal can cost the few centimeters
                    // needed to clear the cap. Test the same stroke with straight S.
                    boolean original = straightPlacement;
                    straightPlacement = !original;
                    plan = chooseClassicHeading(preferredYaw, classicAfterFlat);
                    if (classicAfterFlat && plan != null) earlyClassicAfterFlat = true;
                    else if (classicAfterFlat) plan = chooseClassicHeading(preferredYaw, false);
                    if (plan == null) straightPlacement = original;
                }
                if (plan == null && fourBlockSpeed) {
                    fourBlockQueued |= fourBlockFromTap;
                    fourBlockSpeed = false;
                    speedYaw = preferredYaw;
                    plan = chooseClassicHeading(preferredYaw, false);
                }
                // After the extra flat, try nearby headings that leave time for the
                // sprint turn before accepting a stroke that costs a grounded tick.
                if (plan == null && ordinarySpeed && reboundingFromFive)
                    plan = findRecovery(preferredYaw, 4, true);
                if (plan == null && ordinarySpeed) plan = findRecovery(preferredYaw, 26, false);
                if (plan == null && ordinarySpeed) plan = supportOnlyClassic(preferredYaw);
                if (plan == null) {
                    speedYaw = preferredYaw;
                    return false;
                }
                var look = plan.look();
                capLast = look.capLast();
                gradualFinalDip = look.gradualDip();
                finalDip = look.dip();
                finalDipStart = tickSample + (long)look.dipFrom() * STEP;
                finalDipEnd = tickSample + (long)look.dipUntil() * STEP;
                classicPitch = look.pitch();
                int turnDuration = Math.min(turnSamples, look.turnTicks() * STEP);
                int firstClickTicks = look.turnTicks();
                speedCoastStart = plan.coastDelay() == 0 ? tickSample : tickSample + (long)(plan.coastDelay() + 1) * STEP;
                speedCoastUntil = plan.earlyCoast() == 0 ? 0 : tickSample + (long)(plan.coastDelay() + plan.earlyCoast()) * STEP;
                coastLandingEnd = tickSample + (long)plan.landingTicks() * STEP;
                coastBeforeLanding = plan.lateCoast() == 0 ? Long.MAX_VALUE : coastLandingEnd - (long)(plan.lateCoast()-1) * STEP;
                classicBrakeUntil = plan.brake() == 0 ? 0 : tickSample + (long)plan.brake() * STEP;
                if (!classicAfterFlat) rebuildClassic = false;
                if (ordinarySpeed) {
                    scheduleSpeedEntry(firstClickTicks, classicPitch);
                } else {
                    beginTurnKeys(true);
                    sweep.begin(sample, turnDuration, runner.getYaw(), runner.getPitch(),
                            directedYaw(speedYaw, -returnSign), classicPitch, 0, placementPeak, 0);
                    sweep.useEvenSpeed();
                    facingBack = true;
                    returning = false;
                }
            }
            targetFace = null;
            for (int index : capLast ? new int[]{0,1,2,3,4} : new int[]{0,1,2,4,3}) {
                if (skippingCap() && recoveryStroke.ticks.length == 4) {
                    targetFace = bridgeAim.recoveryFace(placed.size(), recoveryStroke.rise);
                    return true;
                }
                if (index == 4 && skippingCap()) continue;
                var face = bridgeAim.speedFace(index);
                if (!placed.contains(face.destination())) { targetFace = face; break; }
            }
            return targetFace != null;
        }
        if (!flatJump) return false;

        int index = placed.size();
        var face = bridgeAim.flatFace(index);
        targetFace = face;
        if (index > 0) return flatLine != null;

        boolean queued = queueNextTickSelected();
        float yaw = flatEntryYaw;
        // Keep the ongoing approach when its endpoint already hits the first face.
        if (facingBack && sweep.active() && sweep.finished(sample + STEP)
                && Math.abs(MathHelper.wrapDegrees(sweep.yaw(1) - yaw)) < 0.1f
                && hits(face, yaw, sweep.pitch(1))) return true;
        float height = queued ? 0.35f + faceHeights[0] * 0.36f : faceHeights[0];
        float current = runner.getPitch();
        float pitch = hits(face, yaw, current) ? current : bridgeAim.pitch(world, runner, face,
                runner.getRotationVector(0, yaw), height);
        if (!Float.isFinite(pitch)) {
            yaw = placementYaw;
            pitch = bridgeAim.pitch(world, runner, face, bridgeAim.back(), height);
        }
        if (!Float.isFinite(pitch)) return false;
        aimAtFlatEntry(yaw, pitch, queued ? STEP : STEP / 3);
        return true;
    }

    private record ClassicPlan(SpeedFinish.ClassicLook look, int earlyCoast, int coastDelay, int lateCoast, int brake,
                               int landingTicks, double launchReserve, double sideCost, double landingAdvance, double landingSpeed) {}

    private static double postFlatCost(ClassicPlan plan) {
        // The fixed-heading forecast ends at touchdown. If block five arrives sooner,
        // one airborne input is spent turning out of placement before the rebound.
        int turnoutTicks = Math.max(0, plan.landingTicks() - plan.look().dipUntil());
        return classicLandingError(plan.landingAdvance(), plan.launchReserve(), plan.landingSpeed())
                + plan.sideCost() + .0196 * turnoutTicks;
    }

    private static ClassicPlan chooseClassicHeading(float preferred, boolean immediate) {
        float bestYaw = preferred;
        ClassicPlan best = null;
        double bestError = Double.POSITIVE_INFINITY;
        double variation = .5 + 2.8 * (firstFaceFraction - .5);
        float previousYaw = Float.NaN;
        int firstOffset = immediate ? 17 : 11;
        for (int step = 0; 2 * step <= firstOffset + 8; step++) {
            int offset = centeredClassic ? (step % 2 == 0 ? -step : step + 1) : firstOffset - 2 * step;
            speedYaw = ordinaryPlacementHeading(preferred + returnSign * (float)(offset + variation));
            if (speedYaw == previousYaw) continue;
            previousYaw = speedYaw;
            ClassicPlan fit = planClassic(immediate);
            if (fit == null || immediate && fit.launchReserve() < -.115) continue;
            double error = buildingLandingMomentum && landingReach == 0 ? -fit.launchReserve()
                    : classicLandingError(fit.landingAdvance(), fit.launchReserve(), fit.landingSpeed()) + fit.sideCost();
            if (error < bestError) {
                best = fit;
                bestError = error;
                bestYaw = speedYaw;
                if (buildingLandingMomentum && landingReach == 0 ? fit.launchReserve() >= -.045 : bestError < .006) break;
            }
        }
        speedYaw = best == null ? preferred : bestYaw;
        return best;
    }

    private static ClassicPlan findRecovery(float preferredYaw, int trials, boolean airborneOnly) {
        for (int trial = 0; trial <= trials; trial++) {
            int degrees = ((trial + 1) / 2) * 3 * ((trial & 1) == 0 ? 1 : -1);
            speedYaw = preferredYaw + degrees;
            ClassicPlan plan = recoveryClassic(airborneOnly);
            if (plan != null) return plan;
        }
        speedYaw = preferredYaw;
        return null;
    }

    private static ClassicPlan recoveryClassic(boolean airborneOnly) {
        ClassicPlan best = null;
        double lowestCost = Double.POSITIVE_INFINITY;
        for (int entry = FIRST_CONTACT_TICKS + 1; entry >= ENTRY_TICKS; entry--) {
            SpeedFinish model = new SpeedFinish(bridgeAim, runner, speedYaw, 0, 0, 0, 0,
                    straightPlacement ? 0 : returnSign, sightFraction, preferredDip, predictEntryInputs(entry - ENTRY_TICKS));
            // Use the airborne finish when the predicted stride also gains ground.
            // A short diagonal landing can otherwise drift farther back on every rebound.
            double nextEdge = model.landingAdvance() - BridgeAim.CLASSIC_FRONT_EDGE;
            // Immediately after 5BF a short, steady sight can cost a few hundredths
            // on one step but keeps the airborne schedule. Require real support.
            double minimumEdge = Math.max(-.59, lastLandingEdge + (fiveRecovery ? -.045 : .02));
            boolean quick = recoveringFromFour && model.hasLandingFooting() && nextEdge > minimumEdge;
            if (airborneOnly && !quick) continue;
            SpeedFinish.Recovery stroke = model.recovery(entry, quick, fiveRecovery);
            if (stroke == null || (airborneOnly && stroke.turnoutTick > model.ticksToLanding())) continue;
            double cost;
            if (quick && fiveRecovery) {
                cost = model.openerCost(stroke) + .35 * Math.abs(entry - FIRST_CONTACT_TICKS)
                        - 12 * model.landingAdvance() - 16 * model.forwardSpeedAtLanding();
            } else if (quick) {
                cost = model.recoveryCost(stroke) + .85 * (FIRST_CONTACT_TICKS + 1 - entry)
                        - 2 * model.landingAdvance() - 8 * model.forwardSpeedAtLanding();
            } else {
                cost = stroke.peakDip() + .12 * Math.abs(stroke.pitch[0] - runner.getPitch())
                        + .3 * (FIRST_CONTACT_TICKS + 1 - entry);
                if (recoveringFromFour) cost += 14;
            }
            if (cost >= lowestCost) continue;
            lowestCost = cost;
            recoveryStroke = stroke;
            recoveryStart = tickSample;
            SpeedFinish.ClassicLook look = new SpeedFinish.ClassicLook(stroke.pitch[0], entry, 0, stroke.capLast,
                    stroke.ticks[3], stroke.turnoutTick, stroke.ticks[3]);
            best = new ClassicPlan(look, 0, 0, 0, 0, model.ticksToLanding(), 0, 0, model.landingAdvance(), model.forwardSpeedAtLanding());
        }
        return best;
    }

    private static ClassicPlan supportOnlyClassic(float preferredYaw) {
        boolean originalStraight = straightPlacement;
        boolean bestStraight = originalStraight;
        float bestYaw = preferredYaw;
        ClassicPlan best = null;
        SpeedFinish.Recovery bestStroke = null;
        double bestCost = Double.POSITIVE_INFINITY;
        // Evaluate the exit as well as the current landing. A sight that reaches
        // block four can still point the next sprint impulse outside the row.
        int styles = centeredClassic ? 1 : 2;
        for (int style = 0; style < styles; style++) {
            straightPlacement = style == 0 ? originalStraight : !originalStraight;
            for (int trial = 0; trial <= 26; trial++) {
                int degrees = ((trial + 1) / 2) * 3 * ((trial & 1) == 0 ? 1 : -1);
                speedYaw = preferredYaw + degrees;
                for (int entry = FIRST_CONTACT_TICKS + 1; entry >= ENTRY_TICKS; entry--) {
                    SpeedFinish model = new SpeedFinish(bridgeAim, runner, speedYaw, 0, 0, 0, 0,
                            straightPlacement ? 0 : returnSign, sightFraction, preferredDip, predictEntryInputs(entry - ENTRY_TICKS));
                    for (int choice = 1; choice <= 4; choice++) {
                        int rise = choice % 4;
                        SpeedFinish.Recovery stroke = model.supportsOnly(entry, rise);
                        if (stroke == null) continue;
                        double side = model.sideExitCost(returnSign, true);
                        double cost = .15 * (choice - 1) + 10 * side + .035 * Math.abs(degrees) + .20 * style
                                + .08 * (stroke.pitch[3] - stroke.pitch[0]) + .06 * Math.abs(entry - FIRST_CONTACT_TICKS)
                                + 1.6 * Math.max(0, BridgeAim.CLASSIC_FRONT_EDGE - landingInset - model.landingAdvance());
                        if (cost >= bestCost) continue;
                        bestCost = cost;
                        bestStroke = stroke;
                        bestStraight = straightPlacement;
                        bestYaw = speedYaw;
                        SpeedFinish.ClassicLook look = new SpeedFinish.ClassicLook(stroke.pitch[0], entry,
                                stroke.pitch[3] - stroke.pitch[0], true, stroke.ticks[2], stroke.ticks[3], stroke.ticks[3]);
                        best = new ClassicPlan(look, 0, 0, 0, 0, model.ticksToLanding(), 0, side,
                                model.landingAdvance(), model.forwardSpeedAtLanding());
                    }
                }
            }
        }
        straightPlacement = bestStraight;
        speedYaw = bestYaw;
        recoveryStroke = bestStroke;
        recoveryStart = tickSample;
        return best;
    }

    private static ClassicPlan planClassic() {
        return planClassic(false);
    }

    private static double classicLandingError(double advance, double launchReserve, double landingSpeed) {
        // The final click turns the player slightly forward before touchdown.
        double target = BridgeAim.CLASSIC_FRONT_EDGE - landingInset - .003;
        double limit = BridgeAim.CLASSIC_FRONT_EDGE + .5 * runner.getWidth() - MIN_FOOT_OVERLAP;
        limit += landingReach;
        // On the first raised jump, prefer a supported landing that retains
        // forward speed for the next impulse as well as reaching the requested edge.
        double carryPenalty = classicAfterFlat && offset(EDGE_TRAVEL) > 0
                ? 11.2 * Math.max(0, .264 - landingSpeed) : 0;
        return carryPenalty + Math.abs(advance - target) + 6 * Math.max(0, advance - limit)
                + 4 * Math.max(0, -.10 - launchReserve);
    }

    private static ClassicPlan planClassic(boolean immediate) {
        int oldBrake = straightPlacement || recoveringAfterFlat || carryOpeningMomentum()
                ? 0 : preview.brakeDuration(takeoff, preview.touchdown(takeoff));
        int entryTicks = ordinarySpeed ? (immediate || fourBlockSpeed ? ENTRY_TICKS : FIRST_CONTACT_TICKS) : 0;
        SpeedFinish.FirstContact contact = immediate || ordinarySpeed ? SpeedFinish.FirstContact.EXACT : SpeedFinish.FirstContact.WIDEST;
        Vec3d[] turningInputs = ordinarySpeed ? predictEntryInputs(entryTicks - ENTRY_TICKS) : null;
        Vec3d[] delayedInputs = ordinarySpeed && !immediate ? predictEntryInputs(FIRST_CONTACT_TICKS + 1 - ENTRY_TICKS) : null;
        ClassicPlan best = null;
        double bestError = Double.POSITIVE_INFINITY;
        int lastInput = ordinarySpeed && !buildingLandingMomentum ? 8 : 4;
        // A first-tick coast gives up sprint acceleration for the rest of the entry.
        // On a fast flat exit, also try coasting for one later pre-placement tick.
        int delayedCoasts = classicAfterFlat && landingReach > 0 ? entryTicks - 2 : 0;
        for (int input = -oldBrake; input <= lastInput + delayedCoasts; input++) {
            int coastDelay = Math.max(0, input - lastInput);
            int brake = Math.max(0, -input);
            int earlyCoast = coastDelay > 0 ? 1 : input <= 4 ? Math.max(0, input) : (input - 5) / 2;
            int lateCoast = coastDelay > 0 || input <= 4 ? 0 : 1 + (input - 5) % 2;
            int strafeDirection = straightPlacement ? 0 : returnSign;
            var model = new SpeedFinish(bridgeAim, runner, speedYaw, earlyCoast, coastDelay, lateCoast, brake, strafeDirection,
                    ordinarySpeed ? sightFraction : .5f, ordinarySpeed ? preferredDip : 1.8f, turningInputs);
            var look = model.classicLook(entryTicks, contact, fourBlockSpeed);
            double timingCost = 0;
            if (delayedInputs != null && look == null) {
                model = new SpeedFinish(bridgeAim, runner, speedYaw, earlyCoast, coastDelay, lateCoast, brake, strafeDirection,
                        sightFraction, preferredDip, delayedInputs);
                look = model.classicLook(FIRST_CONTACT_TICKS + 1, contact, fourBlockSpeed);
                timingCost = 5 - offset(SPEED_CLICK);
            }
            if (look == null) continue;
            // Center Classics keep S through all five clicks. Only coast at the
            // end of the flight if the last placement has already finished.
            if (centeredClassic && lateCoast > 0 && look.dipUntil() > model.ticksToLanding() - lateCoast) continue;
            double advance = model.landingAdvance();
            double landingSpeed = model.forwardSpeedAtLanding();
            double launchMargin = advance - BridgeAim.CLASSIC_FRONT_EDGE + 4 * (landingSpeed - .255);
            double sideCost = ordinarySpeed ? model.sideExitCost(returnSign, centeredClassic) : 0;
            double error = timingCost;
            if (landingReach > 0 && !model.hasLandingFooting()) error += 40;
            if (ordinarySpeed) {
                error += classicLandingError(advance, launchMargin, landingSpeed) + sideCost + .002 * (earlyCoast + lateCoast);
                error += 10 * Math.max(0, .245 - landingSpeed);
                if (recoveringFromFour) {
                    double target = offsets.hasLandingTarget(segmentGroup) ? offsets.level(segmentGroup, EDGE_TRAVEL) / 1000.0 : .27;
                    error += 12 * Math.max(0, BridgeAim.CLASSIC_FRONT_EDGE + Math.min(target, FOUR_BLOCK_THRESHOLD) - advance)
                            + 15 * Math.max(0, .27 - landingSpeed);
                }
                if (buildingLandingMomentum)
                    error += 4 * Math.max(0, .14 - launchMargin) + (classicAfterFlat && landingReach == 0 ? 8 : .012) * earlyCoast;
                error += .75 * Math.max(0, look.dipUntil() - (model.ticksToLanding() - 1));
            } else error += Math.abs(advance - 3.58) + .012 * earlyCoast;
            if (error < bestError) {
                bestError = error;
                best = new ClassicPlan(look, earlyCoast, coastDelay, lateCoast, brake, model.ticksToLanding(), launchMargin, sideCost, advance, landingSpeed);
            }
        }
        return best;
    }

    private static float placementStrength() { return Math.min(1f, segmentTurnAmount / (float)DEFAULT_PLACEMENT_TURN); }

    private static void scheduleSpeedEntry(int ticksToContact, float pitch) {
        speedEntryContact = tickSample + (long) ticksToContact * STEP;
        int duration = ENTRY_TICKS * STEP;
        long start = speedEntryContact - duration;
        if (start > sample) {
            pendingEntryStart = start;
            pendingEntryPitch = pitch;
            return;
        }
        beginSpeedEntry(start, pitch);
    }

    private static double entryTimeBias(boolean waited) {
        // Both replay endpoints need a visible change after angle quantization.
        return offset(SPEED_ENTRY) + (.11 + offset(SPEED_VAR)) * (speedStrokeMix - 1) + (classicAfterFlat ? (waited ? -.20 : .10) : 0);
    }

    private static int postFlatLeadIn(boolean waited) {
        // Put back about 15 ms of forward sight while keeping the first use on tick three.
        return classicAfterFlat && !waited && !reboundingFromFive ? (int)Math.round(STEP * (.28 + .04 * firstFaceFraction + offset(POST_FLAT))) : 0;
    }

    private static Vec3d[] predictEntryInputs(int waitTicks) {
        if (Double.isNaN(speedStrokeMix)) speedStrokeMix = ThreadLocalRandom.current().nextDouble(2);
        TurnPath path = new TurnPath();
        long start = (long)waitTicks * STEP;
        float initialYaw = waitTicks > 0 && sweep.active() ? sweep.yawAt(tickSample + start) : runner.getYaw();
        float end = directedYaw(initialYaw, speedYaw, -returnSign);
        int leadIn = postFlatLeadIn(waitTicks > 0);
        path.begin(start + leadIn, ENTRY_TICKS * STEP - leadIn, initialYaw, 0, end, 0);
        path.usePlacementStroke(speedStrokeMix, centeredClassic && !classicAfterFlat);
        path.setRhythm(offset(SPEED_RHYTHM) * (2 * strokeLean - 1));
        path.setTimeBias(entryTimeBias(waitTicks > 0));
        if (returning && tightRebound && sweep.active()) {
            long handoff = tickSample + start;
            path.roundReversal(sweep.yawAt(handoff) - sweep.yawAt(handoff - 1),
                    sweep.yaw(1) - sweep.yawAt(handoff));
        }
        Vec3d[] inputs = new Vec3d[ENTRY_TICKS + waitTicks];
        boolean sprint = runner.isSprinting();
        for (int i = 0; i < inputs.length; i++) {
            long time = (long)(i + 1) * STEP;
            float yaw = time <= start && sweep.active() ? sweep.yawAt(tickSample + time) : path.yawAt(time);
            int sector = Math.round(Math.abs(MathHelper.wrapDegrees(yaw - forwardYaw)) / 45);
            sector = Math.max(sector, approachSideSector(Math.abs(MathHelper.wrapDegrees(yaw - forwardYaw)), tickSample + time));
            if (tickSample + time == approachSideTick) sector = 2;
            if (tickSample + time == approachBackTick) sector = 4;
            if (sector >= 2) sprint = false;
            inputs[i] = runner.getRotationVector(0, yaw + returnSign * sector * 45)
                    .multiply(sprint ? .02548 : .0196);
        }
        return inputs;
    }

    private static void beginSpeedEntry(long start, float pitch) {
        boolean fromRebound = returning && tightRebound && sweep.active();
        tightRebound = false;
        // Both endpoints belong to one continuous curve. Frames between ticks sample
        // its absolute progress, so resampling a frame cannot restart the turn.
        int duration = Math.toIntExact(speedEntryContact - start);
        int leadIn = postFlatLeadIn(!earlyClassicAfterFlat);
        long motionStart = start + leadIn;
        double incomingRate = returning && sweep.active() ? sweep.yawAt(start) - sweep.yawAt(start - 1) : 0;
        double remainingYaw = fromRebound ? sweep.yaw(1) - sweep.yawAt(start) : 0;
        beginTurnKeys(true);
        sweep.begin(motionStart, duration - leadIn, runner.getYaw(), runner.getPitch(), directedYaw(speedYaw, -returnSign),
                pitch, 0, placementPeak, 0);
        var random = ThreadLocalRandom.current();
        sweep.usePlacementStroke(speedStrokeMix, centeredClassic && !classicAfterFlat);
        sweep.setRhythm(offset(SPEED_RHYTHM) * (2 * strokeLean - 1));
        sweep.setTimeBias(entryTimeBias(!earlyClassicAfterFlat));
        if (fromRebound) sweep.roundReversal(incomingRate, remainingYaw);
        else sweep.carryYawRate(incomingRate);
        long descent = motionStart + (long)((duration - leadIn) * (random.nextDouble(.20, .39) + offset(SPEED_DIP_TIME)));
        if (pitchArc.active()) {
            pitchArc.settle(recoveringFromFour ? motionStart : descent, speedEntryContact, pitch);
        } else {
            // On the first speed after a flat the camera is already coming from
            // below. Follow the existing turn directly to its chosen placement sight.
            pitchArc.approach(motionStart, speedEntryContact, runner.getPitch(), pitch, random.nextDouble(-.16, .16) + offset(SPEED_PITCH_ARC));
        }
        facingBack = true;
        returning = false;
    }

    private static float ordinaryPlacementHeading(float target) {
        return ordinarySpeed ? TurnPath.boundedHeading(speedForwardEnd, target) : target;
    }

    private static Vec3d predictedAirEye(Vec3d heading, int ticks) {
        Vec3d eye = runner.getEyePos(), velocity = runner.getVelocity();
        Vec3d acceleration = ordinarySpeed
                ? runner.getRotationVector(0, speedYaw + 180 - (straightPlacement ? 0 : returnSign * 45)).multiply(.0196)
                : heading.multiply(-.0196);
        for (int i = 0; i < ticks; i++) {
            boolean coast = ordinarySpeed && landingCoastAt(tickSample + (i + 1L) * STEP);
            Vec3d movement = coast ? velocity : velocity.add(acceleration);
            eye = eye.add(movement);
            velocity = new Vec3d(movement.x * 0.91, (movement.y - 0.08) * 0.98, movement.z * 0.91);
        }
        return eye;
    }

    private static boolean hits(BridgeAim.Face face, float yaw, float pitch) {
        return hits(face,runner.getEyePos(),yaw,pitch);
    }

    private static boolean hits(BridgeAim.Face face, Vec3d eye, float yaw, float pitch) {
        Vec3d ray = runner.getRotationVector(pitch, yaw).multiply(runner.getBlockInteractionRange());
        return face.matches(world.raycast(new RaycastContext(eye, eye.add(ray),
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, runner)));
    }

    private static void aimAtFlatEntry(float yaw, float pitch, int duration) {
        flatTurnPitch = pitch;
        flatTurnEnd = sample + duration;
        if (!facingBack || returning) beginTurnKeys(true);
        sweep.begin(sample, duration, runner.getYaw(), runner.getPitch(), directedYaw(yaw, -returnSign), pitch);
        facingBack = true;
        returning = false;
    }

    private static float directedYaw(float target, int direction) {
        return directedYaw(runner.getYaw(), target, direction);
    }

    private static float directedYaw(float current, float target, int direction) {
        float end = near(current, target);
        return direction * (end - current) < -90 ? end + direction * 360 : end;
    }



    private static void applyLook(float yaw, float pitch) {
        // changeLookDirection consumes scaled mouse deltas (0.15 degrees per unit).
        if (!flatJump && CYCLE.backward() && !returning && !placed.isEmpty()) {
            pitch = Math.max(pitch, runner.getPitch());
        }
        float delta = yaw - runner.getYaw();
        runner.changeLookDirection(delta / 0.15, (pitch - runner.getPitch()) / 0.15);
        turnKeys.update(sample, turnAngle());
    }

    private static void logOpeningStop(MinecraftClient client, String reason) {
        var stack = client.player.getMainHandStack();
        int count = runner == null ? 0 : placed.size();
        if (count == flatBlocks) reason = "Placed locally; missed rebound";
        else if (!(stack.getItem() instanceof BlockItem)) reason = "No block selected in main hand";
        lastOpenerResult = count + "/" + flatBlocks + "  " + reason;
        com.mojang.logging.LogUtils.getLogger().info(
                "Speed Telly opener stopped: {}; blocks={}, opener={}, placement={}, mainKey={}, useKey={}, item={}, count={}",
                reason, count, "current", "next-tick",
                activate.getBoundKeyTranslationKey(), client.options.useKey.getBoundKeyTranslationKey(), stack.getItem(), stack.getCount());
    }

    private static void abandonOpeningLedge(String reason) {
        logOpeningStop(MinecraftClient.getInstance(), reason);
        if (CYCLE.backward()) turnForward();
        clear();
        waitForRelease = true;
    }

    private static boolean beforeInput(MinecraftClient client) {
        candidate = null;
        if (!held() || !CYCLE.backward() || missStart >= 0) return false;
        if (recoveryStroke != null && placed.size() < speedBlockCount()
                && tickSample < recoveryStart + (long)recoveryStroke.contactTick(placed.size()) * STEP) return false;
        if (ordinarySpeed && placed.isEmpty()) {
            if (tickSample < speedEntryContact) return false;
            if (tickSample > speedEntryContact) {
                // If the first use was interrupted, its planned face and eye
                // position are no longer valid. Give control back to the player.
                clear();
                waitForRelease = true;
                return false;
            }
        }
        if (!flatJump && !flatSpeed && placed.isEmpty() && sweep.active()) return false;
        if (lastUseTick == clientTick) return false;
        if (placed.size() >= speedBlockCount()) return false;
        if ((changeBlocks && !blockStacks.update(runner.getInventory(), clientTick))
                || !(runner.getMainHandStack().getItem() instanceof BlockItem)) {
            if (openingLedge != null) {
                abandonOpeningLedge("No usable block stack");
                return false;
            }
            turnForward();
            CYCLE.stop();
            return false;
        }

        BlockHitResult hit = client.crosshairTarget instanceof BlockHitResult block
                && block.getType() == HitResult.Type.BLOCK ? block : null;
        if ((flatJump || shapedSpeed) && (targetFace == null || !targetFace.matches(hit))) {
            if (openingLedge != null) {
                String reason = targetFace == null ? "No attachment face selected"
                        : client.crosshairTarget != null && client.crosshairTarget.getType() == HitResult.Type.ENTITY ? "Entity under crosshair"
                        : hit == null ? "Crosshair missed the block"
                        : targetFace.anchor().equals(hit.getBlockPos()) ? "Crosshair hit the wrong face" : "Crosshair hit a different block";
                if (flatLine == null && !sweep.active() && placed.isEmpty() && targetFace != null) abandonOpeningLedge(reason);
                else noteOpeningIssue(reason);
            }
            return false;
        }
        if (openingLedge != null && placed.isEmpty() && !openingLedge.placeable(runner, hit, true)) {
            if (flatLine == null && !sweep.active()) abandonOpeningLedge("Block cannot attach here");
            else noteOpeningIssue("Block cannot attach here");
            return false;
        }
        if (shapedSpeed && placed.size() == 4 && targetFace != null && runner.getBoundingBox().intersects(
                new Box(targetFace.destination()))) return false;
        if (hit == null) return false;
        var context = new ItemPlacementContext(runner, Hand.MAIN_HAND, runner.getMainHandStack(), hit);
        candidate = context.getBlockPos().toImmutable();
        if ((flatJump || shapedSpeed) && !candidate.equals(targetFace.destination())) {
            noteOpeningIssue("Item targets a different block");
            candidate = null;
            return false;
        }
        if (missThisSegment) {
            candidate = null;
            beginMiss();
            return false;
        }
        beforeUse = world.getBlockState(candidate);
        lastUseTick = clientTick;
        return true;
    }

    private static void beginMiss() {
        missStart = flatLine == null ? sample : Math.max(sample, flatStrokeWall);
        missYaw = runner.getYaw();
        missPitch = runner.getPitch();
        missedClick = false;
        if (flatJump && flatLine == null) planChainedStroke(missStart);
        missExit = flatLine != null ? Math.max(missStart + STEP, flatLine.lastSample(queueNextTickSelected()))
                : missStart + (flatJump ? 3L : 4L) * STEP;
        lastUseTick = clientTick;
        if (openingLedge != null) lastOpenerResult = "0/" + flatBlocks + "  Queued miss";
        if (!flatJump) { lastSpeed = "Queued miss"; lastSpeedBlocks = 0; }
    }

    private static void animateMiss() {
        if (!returning) {
            long now = Math.clamp(sample, missStart, missExit);
            double progress = (now - missStart) / (double)(missExit - missStart);
            double glide = progress * progress * (3 - 2 * progress);
            float yaw = missYaw, pitch = missPitch;
            if (flatLine != null) {
                flatStrokeSample = Math.max(flatStrokeSample, flatLine.hasContactSchedule()
                        ? flatLine.queuedSample(now, Long.MAX_VALUE) : now);
                pitch = flatLine.pitch(flatStrokeSample);
                yaw = flatLine.yaw(pitch);
            } else if (flatJump) {
                pitch += (float)((Math.max(77, missPitch) - missPitch) * glide);
            } else {
                double dip = Math.max(0, 2 * progress - 1);
                pitch += (float)(1.7 * dip * dip * (3 - 2 * dip));
            }
            applyLook(yaw + (float)(missOffset * glide), pitch);
            if (sample < missExit) return;
            turnForward();
        }
        applyLook(sweep.yawAt(sample), pitchArc.active() ? pitchArc.at(sample) : sweep.pitchAt(sample));
        if (sweep.finished(sample)) {
            clear();
            waitForRelease = true;
        }
    }

    private static void tryLateClick(MinecraftClient client) {
        if (missedClick || sample < missStart + 2L * STEP || !runner.getOffHandStack().isEmpty()
                || !(runner.getMainHandStack().getItem() instanceof BlockItem) || runner.isUsingItem()
                || client.options.useKey.isPressed()) return;
        client.gameRenderer.updateCrosshairTarget(1);
        if (client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.MISS) return;
        if (UseClick.press(client)) {
            missedClick = true;
            if (client.options.useKey.wasPressed()) ((ClientUseAccessor)client).sprintbridge$use();
            UseClick.release(client);
        }
    }

    private static void afterInput(MinecraftClient client) {
        observeUse(client);
        if (!finishOnThisTick || placed.size() != speedBlockCount()) return;
        boolean waitForMovement = lateGroundClick();
        finishOnThisTick = false;
        if (!held()) {
            clear();
            return;
        }
        turnForward();
        // If the contact arrived on the physics boundary, the new surface and
        // forward turn must be sampled before the rebound can take its impulse.
        if (waitForMovement) return;
        CYCLE.tick(true, runner.getVelocity().y, false, true, false);
        startSegment();
    }


    private static boolean lateGroundClick() {
        if (beforePhysics) return true;
        if (tickSample + STEP - sample >= STEP / 2 || bridgeAim == null) return false;
        Box support = new Box(bridgeAim.speedFace(3).destination());
        Box next = runner.getBoundingBox().offset(runner.getVelocity());
        return next.maxX > support.minX && next.minX < support.maxX
                && next.maxZ > support.minZ && next.minZ < support.maxZ;
    }

    // A low takeoff may only fit the four load-bearing blocks. Keep that
    // stroke's original quadratic curve at neutral and vary its easing without
    // changing either contact time or the selected end angle.
    private static double supportEase() {
        return segmentGroup == Group.BUILDUP ? offset(EASE) : 0;
    }

    private static float supportLead() {
        double scale = segmentGroup == Group.BUILDUP ? segmentTurnAmount / 100.0 : 1;
        return (float)((55 + 8 * firstFaceFraction) * scale);
    }

    private static float lastBlockYaw(long time) {
        if (finalLeadStart < 0) return speedYaw;
        double t = placementFraction(time);
        double progress = (skippingCap() || fourBlockSpeed)
                ? t*t * (1 + supportEase() * (1 - t)) : SpeedFinish.placementProgress(t, placementEase);
        return finalDipFromYaw + finalYawLead * (float)progress;
    }

    private static double placementFraction(long time) {
        return Math.clamp((time - finalLeadStart) / (double)Math.max(1, finalLeadEnd - finalLeadStart), 0, 1);
    }

    private static double lastBlockYawRate() {
        if (finalLeadStart < 0 || sample > finalLeadEnd || finalLeadEnd <= finalLeadStart) return 0;
        double span = finalLeadEnd - finalLeadStart;
        double t = placementFraction(sample);
        double rate = (skippingCap() || fourBlockSpeed)
                ? 2*t + supportEase() * t * (2 - 3*t) : SpeedFinish.placementSlope(t, placementEase);
        return finalYawLead * rate / span;
    }

    private static double lastBlockYawAcceleration() {
        if (finalLeadStart < 0 || sample > finalLeadEnd || finalLeadEnd <= finalLeadStart) return 0;
        double span = finalLeadEnd - finalLeadStart;
        double t = placementFraction(sample);
        double acceleration = (skippingCap() || fourBlockSpeed)
                ? 2 + supportEase() * (2 - 6*t) : SpeedFinish.placementAcceleration(t, placementEase);
        return finalYawLead * acceleration / (span * span);
    }

    private static void leadIntoLastSupport() {
        int contact = recoveryStroke.contactTick(3);
        if (contact != recoveryStroke.turnoutTick) return;
        long due = recoveryStart + (long)contact * STEP;
        int moves = (int)((due - tickSample) / STEP);
        if (moves < 1) return;
        BridgeAim.Face face = recoveryStroke.ticks.length == 4 ? bridgeAim.recoveryFace(3, recoveryStroke.rise)
                : bridgeAim.speedFace(3);
        Vec3d eye = predictedAirEye(runner.getRotationVector(0, speedYaw), moves);
        // The last contact may be on a tick already supported by the preceding block.
        // The air-only extrapolation would put the eye below that landing surface.
        double landingEye = takeoff.getY() + 2 + runner.getEyePos().y - runner.getY();
        if (eye.y < landingEye) eye = new Vec3d(eye.x, landingEye, eye.z);
        float pitch = recoveryStroke.pitchAt(contact);
        float previous = recoveryStroke.pitchAt(contact - 1);
        for (float lead = supportLead(); lead >= 4; lead -= 4) {
            float yaw = speedYaw + returnSign * lead;
            SpeedFinish.Window window = SpeedFinish.window(bridgeAim, face, eye, runner.getRotationVector(0, yaw), runner.getBlockInteractionRange(), .07, .085);
            if (window == null) continue;
            float lo = Math.max(previous, window.low() + .05f), hi = Math.min(pitch + 2, window.high() - .05f);
            if (lo > hi) continue;
            float sight = Math.max(lo, Math.min(pitch, hi));
            if (!hits(face, eye, yaw, sight)) continue;
            recoveryStroke.setLandingPitch(sight);
            finalDipFromYaw = speedYaw;
            finalYawLead = returnSign * lead;
            finalLeadStart = Math.max(sample, due - STEP);
            finalLeadEnd = due;
            return;
        }
    }

    private static void planLastClassicClick() {
        long remaining = finalDipEnd - sample;
        if (fourBlockSpeed || recoveryStroke != null) return; // Keep the placement heading for the extra side face.
        if (remaining <= 0) return;
        int ticks = (int)Math.max(1, (finalDipEnd - tickSample + STEP - 1) / STEP);
        var face = bridgeAim.speedFace(capLast ? 4 : 3);
        float from = runner.getYaw();
        Vec3d eye = predictedAirEye(runner.getRotationVector(0, speedYaw), ticks);
        float maxLead = (float)((12 + 4 * firstFaceFraction) + (6 + 3 * firstFaceFraction) * segmentTurnAmount / 100);
        // The fourth block now exists. Fit the small lead-in against its actual
        // neighbor before beginning the fifth-block stroke.
        for (float lead = maxLead; ; lead = Math.max(0, lead - 1)) {
            float yaw = from + returnSign * lead;
            var window = SpeedFinish.window(bridgeAim, face, eye, runner.getRotationVector(0, yaw),
                    runner.getBlockInteractionRange(), .07, .10);
            if (window != null) {
                float low = Math.max(runner.getPitch(), Math.max(classicPitch, window.low()));
                float high = Math.min(classicPitch + 12, window.high());
                if (low <= high) {
                    float margin = Math.min(.35f, (high - low) / 4);
                    float pitch = MathHelper.clamp(classicPitch + finalDip, low + margin, high - margin);
                    if (hits(face, eye, yaw, pitch)) {
                        finalDip = pitch - classicPitch;
                        if (!gradualFinalDip) finalDipStart = sample;
                        finalDipFromYaw = from;
                        finalYawLead = returnSign * lead;
                        finalLeadStart = sample;
                        finalLeadEnd = finalDipEnd;
                        return;
                    }
                }
            }
            if (lead == 0) return;
        }
    }

    private static void observeUse(MinecraftClient client) {
        if (candidate == null || world != client.world) return;
        if (!held()) {
            if (client.currentScreen != null) noteOpeningIssue("Use opened a screen");
            return;
        }
        BlockState after = world.getBlockState(candidate);
        if (!after.equals(beforeUse) && !after.getCollisionShape(world, candidate).isEmpty()) {
            placed.add(candidate);
            if (openingLedge != null) {
                openingUseIssue = null;
                if (placed.size() == flatBlocks) lastOpenerResult = flatBlocks + "/" + flatBlocks + "  Placed on client";
            }
            if (changeBlocks) blockStacks.placed(runner.getInventory(), clientTick, runner.getAbilities().creativeMode);
            inputReady = false;
            if (skippingCap() && placed.size() == 3) leadIntoLastSupport();
            if (ordinarySpeed && placed.size() == 4) {
                if (waitingForTurnout()) {
                    // The landing block is already placed. Lead into the forward
                    // turn throughout the spare contact tick, on the same camera.
                    finalDipFromYaw = runner.getYaw();
                    finalYawLead = returnSign * supportLead();
                    finalLeadStart = sample;
                    finalLeadEnd = recoveryStart + (long)recoveryStroke.turnoutTick * STEP;
                } else planLastClassicClick();
            }
            if (fourBlockSpeed && placed.size() == 5) {
                float configuredLead = (float)offset(GAIN_HEADING);
                float yawLead = configuredLead;
                Vec3d heading = runner.getRotationVector(0, runner.getYaw() + configuredLead);
                Vec3d eye = predictedAirEye(heading, 1);
                BridgeAim.Face extension = bridgeAim.fourBlockExtension();
                float endPitch = bridgeAim.pitch(world, runner, eye, extension, heading, .55 + offset(GAIN_HEIGHT), Float.NaN);
                // Spend part of the sixth-block dip turning forward only while its
                // actual face stays inside the player's reach with room on both sides.
                if (Float.isFinite(endPitch)) {
                    for (float lead = (float)((33 + 5 * firstFaceFraction) * segmentTurnAmount / 100.0); lead >= 4; lead -= 4) {
                        float trial = configuredLead + returnSign * lead;
                        Vec3d direction = runner.getRotationVector(0, runner.getYaw() + trial);
                        SpeedFinish.Window window = SpeedFinish.window(bridgeAim, extension, eye, direction, runner.getBlockInteractionRange(), .12, .13);
                        if (window == null) continue;
                        float low = Math.max(window.low(), runner.getPitch());
                        if (low + .2f > window.high()) continue;
                        float sight = Math.max(low, Math.min(endPitch, window.high() - .1f));
                        if (hits(extension, eye, runner.getYaw() + trial, sight)) {
                            yawLead = trial;
                            endPitch = sight;
                            break;
                        }
                    }
                }
                if (Float.isFinite(endPitch)) {
                    classicPitch = runner.getPitch();
                    finalDip = Math.max(0, endPitch - classicPitch);
                    finalDipStart = sample;
                    finalDipEnd = tickSample + STEP;
                    finalDipFromYaw = runner.getYaw();
                    finalYawLead = yawLead;
                    finalLeadStart = sample;
                    finalLeadEnd = finalDipEnd;
                    targetFace = bridgeAim.fourBlockExtension();
                } else {
                    fourBlockQueued |= fourBlockFromTap;
                    fourBlockSpeed = false;
                }
            }
            if (!flatJump) {
                lastSpeed = fourBlockSpeed ? "4B speed" : skippingCap() ? "Recovery" : flatSpeed ? "Two supports" : "Classic";
                lastSpeedBlocks = placed.size();
            }
            if (openingLedge != null && flatLine != null && flatLine.hasContactSchedule() && placed.size() < flatBlocks) {
                targetFace = bridgeAim.flatFace(placed.size());
                inputReady = true;
            } else if (flatJump && flatLine == null && placed.size() == 1) {
                sweep.clear();
                // Continue the placement stroke toward the upcoming return.
                planChainedStroke(sample);
                joinFlatStroke();
            }
            // Fixed aim can finish the middle row before the player clears its center.
            // Reserve the fifth click for that top face before turning for the rebound.
            if (!flatJump && !shapedSpeed
                    && bridgeAim != null && bridgeAim.needsCenterBlock(placed)) {
                shapedSpeed = true;
            }
            if (placementComplete() && !waitingForTurnout()) {
                CYCLE.foundSupport();
                turnForward();
            }
        } else if (openingLedge != null) {
            // The ray and hand passed validation. This is more specific than an earlier missed ray.
            if (client.interactionManager != null && client.interactionManager.isBreakingBlock()) {
                openingUseIssue = "Mining blocked Use";
            } else if (!runner.getAbilities().allowModifyWorld && !runner.getMainHandStack().canPlaceOn(
                    new CachedBlockPosition(world, targetFace.anchor(), false))) {
                openingUseIssue = "Item lacks build permission here";
            } else {
                openingUseIssue = "Use ran; no local block appeared";
            }
        }
        candidate = null;
    }

    private static boolean skippingCap() {
        return recoveryStroke != null && recoveryStroke.skipCap;
    }

    private static int speedBlockCount() {
        return fourBlockSpeed ? 6 : skippingCap() ? 4 : 5;
    }

    private static boolean placementComplete() {
        if (flatJump) return placed.size() == flatBlocks;
        if (shapedSpeed || flatSpeed) return placed.size() == speedBlockCount();
        return !shapedSpeed && landingSupportBelow();
    }


    private static boolean landingSupportBelow() {
        // A block directly below at the apex may be several blocks behind us at touchdown.
        // Keep extending until the descending feet can actually reach a new block this tick.
        double nextFootY = runner.getY() + runner.getVelocity().y;
        for (BlockPos pos : placed) {
            if (pos.getX() != runner.getBlockX() || pos.getZ() != runner.getBlockZ()) continue;
            var shape = world.getBlockState(pos).getCollisionShape(world, pos);
            for (var box : shape.getBoundingBoxes()) {
                double x = runner.getX() - pos.getX(), z = runner.getZ() - pos.getZ();
                if (x >= box.minX && x <= box.maxX && z >= box.minZ && z <= box.maxZ
                        && nextFootY <= pos.getY() + box.maxY
                        && pos.getY() + box.maxY <= runner.getY() + 1.0e-5) return true;
            }
        }
        return false;
    }
}
