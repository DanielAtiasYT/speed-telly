package dev.sprintbridge.client;

import dev.sprintbridge.core.BridgeCycle;
import dev.sprintbridge.core.BridgeCycle.Stage;
import dev.sprintbridge.core.ClickCadence;
import dev.sprintbridge.core.FlatLine;
import dev.sprintbridge.core.TurnPath;
import dev.sprintbridge.core.TurnKeys;
import dev.sprintbridge.client.mixin.MouseButtonAccessor;
import dev.sprintbridge.client.mixin.ClientUseAccessor;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.util.InputUtil;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class SprintBridge implements ClientModInitializer {

    public static final BridgeCycle CYCLE = new BridgeCycle();
    private static KeyBinding activate, unbraked, flats, toggleDirection, toggleStyle;
    private static KeyBinding moreMomentum, lessMomentum, longerPause, shorterPause;
    private static KeyBinding toggleOpener, toggleRandomShape;
    private static final Path TURN_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-turn.txt");
    private static final Path STYLE_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-style.txt");
    private static final Path MOMENTUM_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-momentum.txt");
    private static final Path PAUSE_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-forward-pause.txt");
    private static final Path OPENER_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-opener.txt");
    private static final Path AUTO_FIVE_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-auto-five.txt");
    private static final Path USE_TIMING_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-use-timing.txt");
    private static final Path RANDOM_SHAPE_PREFERENCE = FabricLoader.getInstance().getConfigDir().resolve("speed-telly-random-shape.txt");
    private static OpeningStyle openingStyle = OpeningStyle.CURRENT_FOUR;
    private static boolean autoFive, queueNextTick, singleTickOpener;
    private static long lastOpeningPlacementTick;
    private static long lastSpeedUseTick = Long.MIN_VALUE;
    private static long clientTick;
    private static boolean queuedClassicInput, drainingTickInputs;
    static final int MAX_MOMENTUM = 10;
    static final int MAX_PAUSE_MS = 75, PAUSE_STEP_MS = 25;
    private static int extraPauseMs, segmentPauseSamples;
    private static int momentumLevel, segmentMomentum;
    private static boolean placeRight, steeringLeft;
    private static boolean preferTwoSupports;
    private static boolean randomShapes;
    // Positive yaw is right. The return and placement turns use opposite signs.
    private static int returnSign = 1;
    private static boolean finishOnThisTick;
    private static int finishWait;
    private static boolean opener = true, flatJump, queuedFlat, flatWasHeld, shapedSpeed, flatCoast;
    private enum GainPhase { OFF, AFTER_SIX, BUILDING }
    private static GainPhase gainPhase = GainPhase.OFF;
    private static final float PACKED_ANGLE = 360f / 256;
    private static float gainForwardYaw, gainForwardPitch;
    private static boolean flatSpeed, recoveringAfterFlat;
    private static FlatBridge flat;
    private static OpeningLedge openingLedge;
    private static int flatBlocks = 4;
    private static boolean fastOpening;
    private static boolean waitForRelease;
    private static BridgeAim bridgeAim;
    private static BridgeAim.Face targetFace;
    private static ClientWorld world;
    private static ClientPlayerEntity runner;
    private static BlockPos takeoff, firstFace, candidate;
    private static Direction firstSide;
    private static BlockState beforeUse;
    private static final Set<BlockPos> placed = new HashSet<>();
    private static float forwardYaw, forwardPitch, placementYaw, speedForwardEnd;
    private static boolean firstClick, tapAttempted;
    private static LandingPreview preview;
    private static LandingPreview.Tap pendingTap;
    private static float fixedPitch;
    private static final TurnPath sweep = new TurnPath();
    private static final TurnKeys turnKeys = new TurnKeys();
    private static final ClickCadence clicks = new ClickCadence();
    private static long tickSample, sample;
    private static boolean usedGain, leavingGain;
    private static boolean facingBack, returning, inputReady, beforePhysics;
    private static float classicPitch;
    private static BlockPos confirmedLaunch;
    private static long speedCoastAfter, speedCoastUntil, classicBrakeUntil;
    private static float sideBias, flatEntryYaw, speedYaw;
    private static final float[] faceHeights = new float[6];
    private static FlatLine flatLine;
    private static long flatStrokeSample;
    private static double returnPeak, returnPitchBow, placementPeak, openingLift, rowBow;
    private static boolean openingLowered, counterNext;
    private static long raisedAt, dropAt;
    private static int requestedHold;
    private static Vec3d highPoint;
    private static float headingBias;
    private static int turnSamples;
    private static final int STEP = TurnPath.SAMPLES_PER_TICK;
    private static final int CHAIN_FORWARD_PAUSE = STEP / 4;
    private static boolean ordinarySpeed, classicAfterFlat, pairLast, pendingExtension;
    private static boolean afterChainedFlat;
    private static int fiveRecoverySpeeds;
    private static int fiveEntryDelay;
    private static boolean earlyFlatContacts, rebuildClassic;
    private static long speedEntryContact;
    private static final int MIN_ENTRY_SAMPLES = STEP * 2 + 1;
    private static final int MAX_ENTRY_SAMPLES = STEP * 4 - 1;
    private static final int POST_FIVE_RECOVERY_SPEEDS = 4;
    private static final int POST_FIVE_UNBRAKED_SPEEDS = 2;

    public static void tickLook() {
        ++clientTick;
        drainingTickInputs = true;
        if (queuedClassicInput) {
            queuedClassicInput = false;
            prepareInputs(MinecraftClient.getInstance());
        }
        if (queueNextTickSelected() && held() && flatJump && CYCLE.backward()) {
            // All contacts from this interval see the same eye position until the next movement.
            advance(tickSample + STEP - 1);
        }
        tickSample += STEP;
        beforePhysics = true;
        if (pendingExtension && held()) {
            sample = tickSample;
            finishExtension(MinecraftClient.getInstance());
        }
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
        return held() && (sweep.active() || CYCLE.backward());
    }

    public static void frameLook(MinecraftClient client) {
        if (!held()) return;
        advance(tickSample + Math.min(STEP - 1, (int) (client.getRenderTickCounter().getTickProgress(false) * STEP)));
    }

    private static void advance(long now) {
        now = Math.max(sample, now);
        if (!held() || usedGain) {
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
                KeyBinding use = client.options.useKey;
                pressUse(use);
                if (use.wasPressed() && inputReady) useIfReady(client);
                if (!held()) break;
            }
        }
        sample = now;
        if (held()) applySample(client);
    }

    private static void applySample(MinecraftClient client) {
        applySample(client, Long.MAX_VALUE);
    }

    private static void applySample(MinecraftClient client, long press) {
        if (sweep.active()) {
            applyLook(sweep.yawAt(sample), sweep.pitchAt(sample));
            if (sweep.finished(sample)) sweep.clear();
        }
        if (highPoint != null && !openingLowered && CYCLE.stage() == Stage.BRIDGE_FLIGHT && sample >= raisedAt) {
            if (sample >= dropAt) {
                beginOpeningStroke();
            } else {
                double fraction = beforePhysics ? 1 + (sample-tickSample)/(double)STEP : (sample-tickSample)/(double)STEP;
                Vec3d eye = runner.getEyePos().add(runner.getVelocity().multiply(MathHelper.clamp(fraction, 0, 1)));
                Vec3d offset = highPoint.subtract(eye);
                applyLook(near(runner.getYaw(), (float)Math.toDegrees(Math.atan2(-offset.x, offset.z))),
                        (float)Math.toDegrees(Math.atan2(-offset.y, offset.horizontalLength())));
            }
        }
        if (flatLine != null && (CYCLE.backward() || CYCLE.stage() == Stage.BRIDGE_FLIGHT)) {
            long pose = sample;
            if (queueNextTickSelected() && flatLine.hasContactSchedule()) {
                long wallTime = press == Long.MAX_VALUE ? sample : press + Math.floorMod(-press, (long)STEP);
                pose = flatLine.queuedSample(wallTime, press);
            }
            flatStrokeSample = Math.max(flatStrokeSample, pose);
            float pitch = flatLine.pitch(flatStrokeSample);
            applyLook(flatLine.yaw(pitch), pitch);
        }
    }

    public static void nextInputs(MinecraftClient client) {
        if (pairLast && (classicAfterFlat || queueNextTickSelected()) && !pendingExtension && held() && CYCLE.backward()) {
            queuedClassicInput = true;
            return;
        }
        prepareInputs(client);
    }

    private static void prepareInputs(MinecraftClient client) {
        inputReady = false;
        if (pairLast && !pendingExtension && held() && CYCLE.backward()) tickClassicContact(client);
        boolean wasPlacing = CYCLE.backward();
        if (pendingExtension && held()) return;
        beforePick(client);
        if (held() && flatJump && CYCLE.backward()) {
            if (!wasPlacing && flatLine == null) {
                if (queueNextTickSelected() && openingLedge == null) clicks.start(tickSample + STEP, 1);
                else clicks.start(sample);
            }
            inputReady = true;
            advance(sample);
        }
    }

    private static void tickClassicContact(MinecraftClient client) {
        if (lastSpeedUseTick == clientTick || client.options.useKey.isPressed()
                || runner.isUsingItem() || client.getOverlay() != null || placed.size() >= 5) return;
        if (placed.size() == 4) {
            finishExtension(client);
            return;
        }
        if (!aimNextBlock()) return;
        int count = placed.size();
        useClassicContact(client);
        if (count != 3 || placed.size() != 4 || !placed.contains(bridgeAim.speedFace(4).destination())) return;
        pendingExtension = true;
        if (classicAfterFlat && runner.isOnGround()) finishExtension(client);
    }

    private static void finishExtension(MinecraftClient client) {
        if (!classicAfterFlat && lastSpeedUseTick == clientTick) return;
        if (client.currentScreen != null || client.getOverlay() != null || runner.isUsingItem()
                || client.options.useKey.isPressed()) {
            clear();
            return;
        }
        targetFace = bridgeAim.speedFace(3);
        // The two faces share the top outer edge. Only lower the pitch to cross it.
        float pitch = bridgeAim.pitch(world, runner, targetFace, runner.getRotationVector(0, speedYaw), .99);
        if (Float.isFinite(pitch)) {
            applyLook(runner.getYaw(), Math.max(runner.getPitch(), pitch));
            useClassicContact(client);
        }
        pendingExtension = false;
        if (placed.size() != 5) return;
        if (beforePhysics && runner.isOnGround() && CYCLE.stage() == Stage.LANDING) {
            // Movement samples Space later in this very tick. Use the confirmed outer support.
            confirmedLaunch = bridgeAim.speedFace(3).destination();
            advance(tickSample + 1);
            CYCLE.tick(true, runner.getVelocity().y, false, true, false);
            startSegment();
        }
    }

    private static void useClassicContact(MinecraftClient client) {
        client.gameRenderer.updateCrosshairTarget(1);
        if (!beforeInput(client)) return;
        lastSpeedUseTick = clientTick;
        KeyBinding use = client.options.useKey;
        pressUse(use);
        if (use.wasPressed()) ((ClientUseAccessor) client).sprintbridge$use();
        observeUse(client);
    }

    private static void pressUse(KeyBinding use) {
        ((UsePress) use).sprintbridge$pressOnce();
        RightClickCounters.bindingPress(use);
    }

    private static void useIfReady(MinecraftClient client) {
        if (!CYCLE.backward() || client.player.isUsingItem() || client.getOverlay() != null) return;
        client.gameRenderer.updateCrosshairTarget(1);
        if (!beforeInput(client)) return;
        ((ClientUseAccessor) client).sprintbridge$use();
        afterInput(client);
    }

    public static void queueUse(MinecraftClient client) {
        if (flatJump || lastSpeedUseTick == clientTick || pairLast && placed.size() >= 3) return;
        candidate = null;
        if (!held() || !CYCLE.backward() || client.player.isUsingItem() || client.getOverlay() != null
                || client.options.useKey.isPressed()) return;
        client.gameRenderer.updateCrosshairTarget(1);
        if (!beforeInput(client)) return;
        lastSpeedUseTick = clientTick;
        var key = KeyBindingHelper.getBoundKeyOf(client.options.useKey);
        if (key.getCategory() == InputUtil.Type.MOUSE) {
            var mouse = (MouseButtonAccessor) client.mouse;
            var input = new MouseInput(key.getCode(), 0);
            long window = client.getWindow().getHandle();
            mouse.sprintbridge$mouseButton(window, input, GLFW.GLFW_PRESS);
            mouse.sprintbridge$mouseButton(window, input, GLFW.GLFW_RELEASE);
            RightClickCounters.mousePress(key);
        } else {
            KeyBinding.onKeyPressed(key);
        }
    }

    public static void finishUse(MinecraftClient client) {
        if (candidate == null) return;
        beforePhysics = true;
        afterInput(client);
        beforePhysics = false;
    }

    public static boolean keyState(KeyBinding key, boolean physical) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (runner == null || client == null || client.options == null) return physical;
        var options = client.options;
        if (key != options.forwardKey && key != options.backKey && key != options.leftKey
                && key != options.rightKey && key != options.sprintKey && key != options.jumpKey) return physical;
        if (!held() || !CYCLE.moving()) return physical;
        if (key == options.forwardKey) return forward();
        if (key == options.backKey) return backwardKey();
        if (key == options.jumpKey) return jumpKey();
        if (key == options.sprintKey) return true;
        if (steeringSideways()) return key == (steeringLeft ? options.leftKey : options.rightKey);
        if (strafe() > 0) return key == (returnSign > 0 ? options.leftKey : options.rightKey);
        return physical;
    }

    public static boolean jumpKey() { return CYCLE.jump(); }

    private static double turnAngle() {
        return Math.abs(MathHelper.wrapDegrees(runner.getYaw() - forwardYaw));
    }
    private static boolean steering() {
        return !usedGain && takeoff != null && (sweep.active() || facingBack || returning);
    }
    private static boolean coastingSpeed() {
        return ordinarySpeed && CYCLE.backward()
                && !runner.isOnGround() && tickSample > speedCoastAfter && tickSample <= speedCoastUntil;
    }

    public static boolean backwardKey() {
        if (coastingSpeed()) return false;
        return steering() ? turnKeys.back() : CYCLE.backward();
    }
    private static boolean steeringSideways() {
        return !coastingSpeed() && steering() && turnKeys.right();
    }

    private static void beginTurnKeys(boolean toPlacement) {
        steeringLeft = returnSign < 0;
        turnKeys.begin(sample, toPlacement, turnAngle());
    }

    @Override
    public void onInitializeClient() {
        RightClickCounters.initialize();
        activate = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.hold", GLFW.GLFW_KEY_B, KeyBinding.Category.MOVEMENT));
        unbraked = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.unbraked", GLFW.GLFW_KEY_V, KeyBinding.Category.MOVEMENT));
        flats = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sprintbridge.flat", GLFW.GLFW_KEY_N, KeyBinding.Category.MOVEMENT));
        toggleDirection = registerToggle("key.sprintbridge.turn_direction", GLFW.GLFW_KEY_RIGHT_BRACKET, SprintBridge::toggleTurnDirection);
        toggleStyle = registerToggle("key.sprintbridge.speed_style", GLFW.GLFW_KEY_LEFT_BRACKET, SprintBridge::toggleSpeedStyle);
        moreMomentum = registerToggle("key.sprintbridge.more_momentum", GLFW.GLFW_KEY_UP, () -> adjustMomentum(1));
        lessMomentum = registerToggle("key.sprintbridge.less_momentum", GLFW.GLFW_KEY_DOWN, () -> adjustMomentum(-1));
        longerPause = registerToggle("key.sprintbridge.longer_forward_pause", GLFW.GLFW_KEY_RIGHT, () -> adjustForwardPause(PAUSE_STEP_MS));
        shorterPause = registerToggle("key.sprintbridge.shorter_forward_pause", GLFW.GLFW_KEY_LEFT, () -> adjustForwardPause(-PAUSE_STEP_MS));
        toggleOpener = registerToggle("key.sprintbridge.opener", GLFW.GLFW_KEY_BACKSLASH, SprintBridge::toggleOpeningStyle);
        toggleRandomShape = registerToggle("key.sprintbridge.random_shape", GLFW.GLFW_KEY_APOSTROPHE, SprintBridge::toggleRandomShape);
        placeRight = readPreference(TURN_PREFERENCE, "right");
        preferTwoSupports = readPreference(STYLE_PREFERENCE, "two-supports");
        momentumLevel = readLevel(MOMENTUM_PREFERENCE, MAX_MOMENTUM);
        extraPauseMs = readLevel(PAUSE_PREFERENCE, MAX_PAUSE_MS) / PAUSE_STEP_MS * PAUSE_STEP_MS;
        openingStyle = OpeningStyle.fromPreference(readPreferenceValue(OPENER_PREFERENCE));
        autoFive = readPreference(AUTO_FIVE_PREFERENCE, "on");
        queueNextTick = readPreference(USE_TIMING_PREFERENCE, "next-tick");
        randomShapes = readPreference(RANDOM_SHAPE_PREFERENCE, "on");
    }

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

    static void toggleSpeedStyle() {
        preferTwoSupports = !preferTwoSupports;
        savePreference(STYLE_PREFERENCE, preferTwoSupports ? "two-supports" : "classic");
    }

    static void toggleOpeningStyle() {
        openingStyle = openingStyle.next();
        savePreference(OPENER_PREFERENCE, openingStyle.preference);
    }

    enum OpeningStyle {
        CURRENT_FOUR("current"), CLASSIC_FOUR("classic"), FAST_FIVE("five-fast"), STANDARD_FIVE("five"), FAST_FOUR("four-fast");

        final String preference;

        OpeningStyle(String preference) {
            this.preference = preference;
        }

        static OpeningStyle fromPreference(String value) {
            for (OpeningStyle style : values()) if (style.preference.equals(value)) return style;
            return CURRENT_FOUR;
        }

        OpeningStyle next() {
            OpeningStyle[] styles = values();
            return styles[(ordinal() + 1) % styles.length];
        }
    }

    static boolean fiveBlockOpeningSelected() {
        return openingStyle == OpeningStyle.FAST_FIVE || openingStyle == OpeningStyle.STANDARD_FIVE;
    }

    static boolean autoFiveSelected() { return autoFive; }

    static void toggleAutoFive() {
        autoFive = !autoFive;
        savePreference(AUTO_FIVE_PREFERENCE, autoFive ? "on" : "off");
    }

    static boolean fastOpeningSelected() {
        return openingStyle == OpeningStyle.FAST_FIVE || openingStyle == OpeningStyle.FAST_FOUR;
    }

    static boolean classicOpeningSelected() {
        return openingStyle == OpeningStyle.CLASSIC_FOUR;
    }

    static boolean queueNextTickSelected() {
        return queueNextTick;
    }

    static void toggleUseTiming() {
        queueNextTick = !queueNextTick;
        savePreference(USE_TIMING_PREFERENCE, queueNextTick ? "next-tick" : "standard");
    }

    static void toggleRandomShape() {
        randomShapes = !randomShapes;
        savePreference(RANDOM_SHAPE_PREFERENCE, randomShapes ? "on" : "off");
    }



    private static int readLevel(Path path, int maximum) {
        try {
            return Files.exists(path) ? MathHelper.clamp(Integer.parseInt(Files.readString(path).trim()), 0, maximum) : 0;
        } catch (IOException | NumberFormatException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load Speed Telly preference {}", path, e);
            return 0;
        }
    }

    static void adjustMomentum(int change) {
        int next = MathHelper.clamp(momentumLevel + change, 0, MAX_MOMENTUM);
        if (next == momentumLevel) return;
        momentumLevel = next;
        savePreference(MOMENTUM_PREFERENCE, Integer.toString(next));
    }

    static void adjustForwardPause(int changeMs) {
        int next = MathHelper.clamp(extraPauseMs + changeMs, 0, MAX_PAUSE_MS);
        if (next == extraPauseMs) return;
        extraPauseMs = next;
        savePreference(PAUSE_PREFERENCE, Integer.toString(next));
    }

    record Settings(int momentum, int pauseMs, boolean twoSupports, boolean turnRight,
                    OpeningStyle opener, boolean randomShapes, boolean queueNextTick, boolean autoFive) {}

    static Settings settings() {
        return new Settings(momentumLevel, extraPauseMs, preferTwoSupports, placeRight, openingStyle, randomShapes, queueNextTick, autoFive);
    }

    private static String lastSpeed;
    private static int lastSpeedBlocks;

    static String lastSpeed() {
        return lastSpeed == null ? "None yet" : lastSpeed + " / " + lastSpeedBlocks + " blocks";
    }

    private static void savePreference(Path path, String value) {
        try {
            Files.writeString(path, value + "\n");
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not save Speed Telly preference {}", path, e);
        }
    }

    public static boolean forward() {
        return !coastingSpeed() && !(flatJump && CYCLE.stage() == Stage.BRIDGE_FLIGHT && flatCoast)
                && (steering() ? turnKeys.forward() : !CYCLE.backward());
    }

    public static int strafe() {
        return !usedGain && CYCLE.backward() && backwardKey() && !steeringSideways() && !unbraked.isPressed() && (!flatJump && !flatSpeed && tickSample <= classicBrakeUntil) ? 1 : 0;
    }

    private static boolean activeWorld(MinecraftClient client) {
        return activate != null && client.isWindowFocused()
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
        queuedClassicInput = false;
        confirmedLaunch = null;
        CYCLE.reset();
        sweep.clear();
        facingBack = returning = inputReady = false;
        highPoint = null;
        counterNext = false;
        headingBias = 0;
        clicks.start(sample);
        placed.clear();
        takeoff = firstFace = candidate = null;
        firstSide = null;
        beforeUse = null;
        firstClick = tapAttempted = false;
        pendingTap = null;
        preview = null;
        opener = true;
        usedGain = leavingGain = pairLast = pendingExtension = classicAfterFlat = rebuildClassic = false;
        fiveRecoverySpeeds = 0;
        singleTickOpener = false;
        flatJump = queuedFlat = flatWasHeld = shapedSpeed = flatCoast = finishOnThisTick = false;
        gainPhase = GainPhase.OFF;
        recoveringAfterFlat = false;
        flatSpeed = false;
        bridgeAim = null;
        targetFace = null;
        flat = null;
        flatLine = null;
        openingLedge = null;
        flatBlocks = 4;
        fastOpening = false;
        runner = null;
        world = null;
    }

    private static void beforePick(MinecraftClient client) {
        if (toggleDirection != null) while (toggleDirection.wasPressed()) { }
        if (toggleStyle != null) while (toggleStyle.wasPressed()) { }
        if (moreMomentum != null) while (moreMomentum.wasPressed()) { }
        if (lessMomentum != null) while (lessMomentum.wasPressed()) { }
        if (longerPause != null) while (longerPause.wasPressed()) { }
        if (shorterPause != null) while (shorterPause.wasPressed()) { }
        if (toggleOpener != null) while (toggleOpener.wasPressed()) { }
        if (toggleRandomShape != null) while (toggleRandomShape.wasPressed()) { }
        // This binding is level-triggered. Drain its vanilla press counter as well.
        if (activate != null) while (activate.wasPressed()) { }
        if (unbraked != null) while (unbraked.wasPressed()) { }
        boolean flatPress = false;
        if (flats != null) while (flats.wasPressed()) flatPress = true;
        if (activate != null && !activate.isPressed()) waitForRelease = false;
        if (!activeWorld(client)) {
            if (runner != null) clear();
            return;
        }
        if (runner != null && (runner != client.player || world != client.world)) clear();
        boolean mainHeld = activate.isPressed();
        boolean flatHeld = flats.isPressed();
        if (runner == null) {
            if (!mainHeld || waitForRelease || !client.player.isOnGround()) return;
            var upcoming = OpeningLedge.upcoming(client.world, client.player);
            if (upcoming != null && !upcoming.canApproach(client.world, client.player)) {
                waitForRelease = true;
                return;
            }
            runner = client.player;
            world = client.world;
            forwardYaw = runner.getYaw();
            float approachYaw = forwardYaw;
            if (!classicOpeningSelected() && upcoming != null) {
                float laneYaw = near(forwardYaw, upcoming.outward().getPositiveHorizontalDegrees());
                if (Math.abs(laneYaw - forwardYaw) <= 15) {
                    forwardYaw = laneYaw;
                    approachYaw = upcoming.approachYaw(runner, laneYaw);
                }
            }
            float rest = (float) ThreadLocalRandom.current().nextDouble(20, 34);
            sweep.begin(sample, STEP * 3, runner.getYaw(), runner.getPitch(), approachYaw, rest);
            if (upcoming != null && runner.supportingBlockPos.filter(upcoming.ledge()::equals).isPresent()
                    && (OpeningLedge.partial(world, runner, upcoming.ledge())
                    || (autoFiveSelected() || fiveBlockOpeningSelected())
                    && runner.getVelocity().dotProduct(upcoming.outward().getDoubleVector()) > 0.25)) {
                CYCLE.approachLedge();
            }
        }
        // One tap requests one segment. A held modifier is sampled again at each takeoff.
        if (!flatWasHeld && (flatPress || flatHeld)) queuedFlat = true;
        flatWasHeld = flatHeld;
        if (CYCLE.stage() == Stage.STOPPED) {
            queuedFlat = false;
            if (!mainHeld) {
                clear();
                return;
            }
        }
        boolean finish = CYCLE.canFinishOnRelease() || (flatJump && CYCLE.stage() == Stage.BRIDGE_TAKEOFF);
        if (!mainHeld && !flatHeld && !finish && !queuedFlat) {
            clear();
            return;
        }
        // Start the opener close enough to reach the outer face of the fourth block.
        if (opener && CYCLE.stage() == Stage.RUN_UP_FLIGHT && runner.isOnGround()) {
            BlockPos footing = runner.supportingBlockPos.orElseGet(runner::getSteppingPos);
            boolean halfStep = runner.getY() < footing.getY() + 0.99;
            // A full cube leaves room to run nearer its lip. Reserve enough footprint
            // for the next ground movement at the current approach speed.
            double probe = Math.max(0.08, runner.getVelocity().horizontalLength() + 0.035 - runner.getWidth() * 0.32);
            if (OpeningLedge.partial(world, runner, footing)) probe = halfStep ? -0.01 : 0.18;
            Vec3d ahead = runner.getRotationVector(0, runner.getYaw()).multiply(probe);
            var surface = new OpeningLedge.Surface(footing, runner.getY());
            if (OpeningLedge.supportAt(world, runner, runner.getEntityPos().add(ahead), surface) != null) return;
            openingLedge = OpeningLedge.along(footing, runner);
            if (!openingLedge.canApproach(world, runner)) {
                abandonOpeningLedge();
                return;
            }
        }
        Stage previous = CYCLE.stage();
        boolean standingOnPlacement = runner.isOnGround()
                && runner.supportingBlockPos.filter(SprintBridge::isLandingBlock).isPresent();
        if (flatJump && runner.isOnGround() && previous == Stage.LANDING && overlapsFlatEnd()) {
            standingOnPlacement = true;
            confirmedLaunch = flat.block(flatBlocks);
        }
        if (pairLast && runner.isOnGround() && previous == Stage.LANDING && placed.size() == 5) {
            BlockPos end = bridgeAim.speedFace(3).destination();
            if (runner.getBoundingBox().offset(0, -0.01, 0).intersects(new Box(end))) {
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
        if (!usedGain && shapedSpeed && !flatSpeed && previous == Stage.PLACING && standingOnPlacement
                && placed.size() == 4) {
            finishOnThisTick = true;
            aimNextBlock();
            return;
        }
        if (usedGain && shapedSpeed && !flatSpeed && previous == Stage.PLACING && standingOnPlacement && placed.size() == 4) {
            if (++finishWait > 3) {
                turnForward();
                CYCLE.stop();
                return;
            }
            finishOnThisTick = true;
            aimNextBlock();
            return;
        }
        CYCLE.tick(runner.isOnGround(), runner.getVelocity().y, !flatJump && !shapedSpeed && landingSupportBelow(),
                standingOnPlacement, belowBridge);
        if (openingLedge != null && CYCLE.stage() == Stage.STOPPED) {
            if (placed.size() == 1) {
                var hit = client.crosshairTarget instanceof BlockHitResult block ? block : null;
                com.mojang.logging.LogUtils.getLogger().info(
                        "Speed Telly opener stopped after one block: classic={}, facing={}, planned={}, hit={}, side={}, heldItem={}",
                        singleTickOpener, openingLedge.outward(), flatLine != null,
                        hit == null ? "miss" : hit.getType(), hit == null ? null : hit.getSide(), runner.getMainHandStack().getItem());
            }
            if (previous == Stage.PLACING) turnForward();
            abandonOpeningLedge();
            return;
        }

        if (CYCLE.stage() == Stage.BRIDGE_TAKEOFF) {
            if (previous == Stage.PLACING) turnForward();
            startSegment();
        }
        if (CYCLE.stage() == Stage.BRIDGE_FLIGHT) {
            if (aimAtTakeoffFace()) CYCLE.beginPlacement();
            else if (runner != null && !usedGain) anticipatePlacement();
        } else if (CYCLE.backward() && (flatJump || shapedSpeed)) {
            aimNextBlock();
        } else if (CYCLE.backward() && usedGain && placed.size() == 5 && !tapAttempted) {
            pendingTap = preview.liveTap(placed);
            if (pendingTap != null) {
                Vec3d delta = pendingTap.hit().getPos().subtract(runner.getEyePos());
                float yaw = pendingTap.keepYaw() ? placementYaw
                        : (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
                gainLookBack(yaw, (float)Math.toDegrees(Math.atan2(-delta.y, delta.horizontalLength())));
                tapAttempted = true;
            }
        } else if (previous == Stage.PLACING && (CYCLE.stage() == Stage.LANDING || CYCLE.stage() == Stage.STOPPED || CYCLE.jump())) {
            turnForward();
        }
    }

    private static double launchThreshold(int momentum) {
        return .03 + .006 * momentum;
    }

    private static boolean isLandingBlock(BlockPos pos) {
        if (!placed.contains(pos)) return false;
        if (flatJump) return placed.size() == flatBlocks && flat.block(flatBlocks).equals(pos);
        if (flatSpeed) return placed.size() == 5 && bridgeAim.flatSpeedFace(4).destination().equals(pos);
        if (shapedSpeed) return placed.size() >= 4 && bridgeAim.speedFace(3).destination().equals(pos);
        return true;
    }

    private static boolean overlapsFlatEnd() {
        if (flat == null || placed.size() != flatBlocks) return false;
        BlockPos end = flat.block(flatBlocks);
        return placed.contains(end) && runner.getBoundingBox().offset(0, -0.01, 0).intersects(new Box(end));
    }

    private static void startSegment() {
        boolean followsOpener = !opener && openingLedge != null;
        if (followsOpener) {
            openingLedge = null;
        }
        finishWait = 0;
        takeoff = confirmedLaunch != null ? confirmedLaunch : runner.supportingBlockPos.orElseGet(runner::getSteppingPos);
        confirmedLaunch = null;
        classicPitch = Float.NaN;
        speedCoastAfter = speedCoastUntil = classicBrakeUntil = 0;
        var random = ThreadLocalRandom.current();
        boolean previousWasFlat = flatJump;
        int previousReturnSign = returnSign;
        speedEntryContact = 0;
        flatJump = opener || flats.isPressed() || queuedFlat;
        if (flatJump || unbraked.isPressed()) fiveRecoverySpeeds = 0;
        else if (previousWasFlat && flatBlocks == 5) fiveRecoverySpeeds = POST_FIVE_RECOVERY_SPEEDS;
        else if (fiveRecoverySpeeds > 0) fiveRecoverySpeeds--;
        if (flatJump || unbraked.isPressed() || preferTwoSupports || randomShapes) rebuildClassic = false;
        else if (previousWasFlat && flatBlocks == 4 && !fastOpening) rebuildClassic = true;
        boolean openFive = opener && (autoFiveSelected()
                ? openingLedge != null && FlatBridge.canReachFive(runner, openingLedge)
                : fiveBlockOpeningSelected());
        flatBlocks = openFive ? 5 : 4;
        fiveEntryDelay = openFive && openingLedge != null ? FlatBridge.fiveEntryDelay(runner, openingLedge) : 0;
        fastOpening = opener && fastOpeningSelected();
        // A prepared runway can go directly into the first jump. A stopped previous
        // segment may have left its turn keys pointing backward.
        if (flatBlocks == 5) turnKeys.begin(sample, false, 0);
        singleTickOpener = opener && !openFive && classicOpeningSelected();
        lastOpeningPlacementTick = Long.MIN_VALUE;
        returnSign = placeRight ? -1 : 1;
        // Anchor every segment to the launch line, so small variations never accumulate.
        placementYaw = forwardYaw - returnSign * 180;
        forwardPitch = (float) random.nextDouble(20, 34);
        sideBias = returnSign * (float) (openFive ? random.nextDouble(23, 29) : random.nextDouble(6.0, 9.5));
        speedYaw = placementYaw + MathHelper.clamp(returnSign * (float) random.nextDouble(-3.5, 3.5),
                headingBias - 9.8f, headingBias + 9.8f);
        flatEntryYaw = placementYaw - returnSign * (float) random.nextDouble(3.0, 7.5);
        if (flatJump) {
            float from = near(forwardYaw, returning && sweep.active() ? sweep.yaw(1) : runner.getYaw());
            flatEntryYaw = TurnPath.boundedHeading(from, placementYaw + returnSign * (float) random.nextDouble(2.5, 6.5));
        }
        earlyFlatContacts = false;
        if (flatJump && !opener) {
            Vec3d outward = runner.getRotationVector(0, forwardYaw);
            double advance = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(outward);
            double velocity = runner.getVelocity().dotProduct(outward);
            // A deeper launch or more outward velocity exposes face four a move
            // earlier. Reserve that move for the return only on those rows.
            earlyFlatContacts = !queueNextTickSelected() || advance + 4 * (velocity - 0.245) > 0.12;
        }
        openingLowered = false;
        highPoint = null;
        requestedHold = random.nextInt(2400, 4801);
        rowBow = returnSign * random.nextDouble(0.55, 1.3) * (random.nextBoolean() ? 1 : -1);
        openingLift = random.nextDouble(1.3, 1.7);
        placementPeak = random.nextDouble(0.59, 0.69);
        returnPeak = random.nextDouble(0.56, 0.70);
        returnPitchBow = random.nextDouble(-0.42, -0.15);
        for (int i = 0; i < faceHeights.length; i++) {
            faceHeights[i] = (float) random.nextDouble(0.16, 0.86);
        }
        turnSamples = STEP + random.nextInt(STEP, STEP * 2 + 1);
        facingBack = false;
        boolean gainHeld = unbraked.isPressed();
        // On release the new jump is already a normal speed. The previous
        // jump's gain flag is still needed below to preserve its exit velocity.
        ordinarySpeed = !flatJump && !gainHeld;
        afterChainedFlat = ordinarySpeed && previousWasFlat && !followsOpener;
        segmentPauseSamples = ordinarySpeed ? extraPauseMs * STEP / 50 : 0;
        boolean enteringGain = !flatJump && gainHeld && !usedGain;
        leavingGain = !flatJump && !gainHeld && (usedGain || leavingGain);
        usedGain = !flatJump && gainHeld;
        segmentMomentum = flatJump || usedGain ? 0 : momentumLevel;
        if (usedGain) {
            // Straddle the packed heading boundary in the selected direction.
            float packedYaw = Math.round(forwardYaw / PACKED_ANGLE) * PACKED_ANGLE;
            gainForwardYaw = packedYaw - returnSign * 0.01f;
            placementYaw = packedYaw - returnSign * (180 - 0.01f);
            if (returning && sweep.active()) gainForwardPitch = sweep.pitch(1);
            else gainForwardPitch = runner.getPitch();
            sweep.clear();
            // Finish the preceding segment's turnout before the new direction takes effect.
            gainLookForward(previousReturnSign);
        } else if (leavingGain) {
            Vec3d side = runner.getRotationVector(0, forwardYaw + 90);
            double drift = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                    .add(runner.getVelocity().multiply(5)).dotProduct(side);
            // A runner crossing the middle can still carry enough lateral speed to leave the row.
            if (ordinarySpeed && Math.abs(drift) < 0.07 && Math.abs(runner.getVelocity().dotProduct(side)) < 0.006
                    && Math.abs(MathHelper.wrapDegrees(runner.getYaw() - forwardYaw)) < 2)
                leavingGain = false;
            speedYaw = placementYaw + (float)MathHelper.clamp(-Math.toDegrees(Math.atan2(drift, 1.5)), -15, 15);
        }
        if (ordinarySpeed) {
            speedForwardEnd = near(placementYaw + returnSign * 180,
                    returning && sweep.active() ? sweep.yaw(1) : runner.getYaw());
            if (!leavingGain) {
                // Leave the next forward turnout room to correct lateral drift. A fixed
                // placement directly opposite the lane would clip every inward correction
                // on the same side of a long chain.
                Vec3d right = runner.getRotationVector(0, forwardYaw + 90);
                double drift = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff))
                        .add(runner.getVelocity().multiply(4)).dotProduct(right);
                double inward = -Math.toDegrees(Math.atan2(drift, 1.8)) * returnSign;
                double reserve = MathHelper.clamp(6.5 + 0.65 * inward, 3, 10);
                // A fixed oblique ray must still land inside the far edge of the same
                // face when the eye reaches the first Classic contact.
                double lateralRoom = Math.max(0, 0.5 + drift * returnSign - 0.075);
                double faceLimit = Math.toDegrees(Math.atan2(lateralRoom, 2.15));
                double high = Math.min(faceLimit, reserve + 3.5);
                double low = Math.max(0, Math.min(reserve - 3.5, high - 1.0));
                double angle = low + (high - low) * random.nextDouble();
                speedYaw = placementYaw + returnSign * (float)angle;
            }
            speedYaw = ordinaryPlacementHeading(speedYaw);
        }
        // Use the actual five-block finish to decide when normal braking can resume.
        // A queued or repeated flat starts a new recovery on its first following speed.
        if (flatJump || unbraked.isPressed()) recoveringAfterFlat = false;
        else if (previousWasFlat) recoveringAfterFlat = true;
        else if (placed.size() == 5 && placed.contains(takeoff)) recoveringAfterFlat = false;
        if (flatJump) {
            for (int i = 1; i < flatBlocks - 1; i++)
                faceHeights[i] = MathHelper.lerp(i / (float)(flatBlocks - 1), faceHeights[0], faceHeights[flatBlocks - 1]);
        }
        if (flatJump || !unbraked.isPressed()) gainPhase = GainPhase.OFF;
        else if (placed.size() == 6 && placed.contains(takeoff)) gainPhase = GainPhase.AFTER_SIX;
        // A 1.3.2 flat or normal speed can hand over with less runway than a
        // classic jump. Use the same recovery already used after a six-block jump.
        else if (enteringGain || gainPhase == GainPhase.AFTER_SIX) gainPhase = GainPhase.BUILDING;
        // Snapshot the ordinary speed style on takeoff. Gain chooses its own layout from touchdown.
        flatSpeed = !flatJump && !usedGain && (randomShapes ? random.nextBoolean() : preferTwoSupports);
        classicAfterFlat = ordinarySpeed && previousWasFlat && !flatSpeed;
        pairLast = false;
        shapedSpeed = !flatJump && previousWasFlat && !unbraked.isPressed();
        opener = queuedFlat = false;
        bridgeAim = null;
        targetFace = null;
        flat = null;
        flatLine = null;
        flatStrokeSample = 0;
        placed.clear();
        if (!flatJump) lastSpeedBlocks = 0;
        tapAttempted = false;
        pendingTap = null;
    }

    private static void anticipatePlacement() {
        boolean opening = flatJump && openingLedge != null;
        // Delayed Classic starts once, with the pitch and contact time of its five-block plan.
        if (ordinarySpeed || !flatSpeed && segmentPauseSamples > 0) return;
        if (facingBack && (!opening || openingLowered)) return;
        int until;
        if (flatJump) {
            int first = earlyFlatContacts || openingLedge != null && OpeningLedge.partial(world, runner, takeoff) ? 5 : 4;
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
            if (unbraked.isPressed()) duration = duration * 8 / 9;
        }
        long start;
        if (opening) {
            dropAt = sample + Math.max(duration, window - STEP / 2);
            start = Math.max(sample, dropAt - requestedHold - duration);
            // Five contacts need the downward stroke earlier. Keep the small later
            // entry, with enough time to visibly sight above the first attachment.
            if (flatBlocks == 5) start = Math.min(dropAt - duration, start + STEP / 4);
            start += (long) STEP * fiveEntryDelay;
            raisedAt = start + duration;
        } else {
            start = flatJump ? sample + Math.max(0, window - turnSamples) : sample + window - duration;
            if (flatSpeed && ordinarySpeed) {
                start += CHAIN_FORWARD_PAUSE;
                duration = Math.max(STEP, duration - CHAIN_FORWARD_PAUSE);
                int delay = forwardHold(duration - 2 * STEP);
                start += delay;
                duration -= delay;
            }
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
            }
        }
        float end = directedYaw(yaw, -returnSign);
        sweep.begin(start, duration, runner.getYaw(), runner.getPitch(),
                end, pitch, 0, placementPeak, 0);
        if (!flatJump) sweep.useEvenSpeed();
        facingBack = true;
        returning = false;
    }

    // Scale the selected hold to the available room so each slider step remains distinct on short jumps.
    private static int forwardHold(int room) {
        int maximum = MAX_PAUSE_MS * STEP / 50;
        return segmentPauseSamples * Math.clamp(room, 0, maximum) / maximum;
    }

    private static void beginOpeningStroke() {
        if (flatLine != null || bridgeAim == null) return;
        openingLowered = true;
        sweep.clear();
        long move = beforePhysics ? tickSample : tickSample + STEP;
        // Plan the first contact and the stroke against the same descent.
        int contactsPerTick = flatBlocks == 5 ? 3 : fastOpening ? 4 : 0;
        if ((queueNextTickSelected() || singleTickOpener) && flatBlocks == 4 && !fastOpening) {
            clicks.start(queueNextTickSelected() ? move : move + 45, 1);
        }
        else clicks.start(move + 45, contactsPerTick);
        float end = near(runner.getYaw(), placementYaw + sideBias);
        flatLine = FlatStrokePlanner.plan(runner, bridgeAim, sample, move, end, rowBow, 0, clicks, singleTickOpener, flatBlocks, fastOpening);
    }

    private static float near(float from, float target) {
        return from + MathHelper.wrapDegrees(target - from);
    }

    private static void turnForward() {
        if (returning) return;
        if (usedGain) {
            gainLookForward(returnSign);
            return;
        }
        if (openingLedge != null && placed.size() == flatBlocks) {
            // A flat row has a fixed axis. Carry that axis into the speed chain so
            // a small error in the original view does not compound on each jump.
            forwardYaw = near(forwardYaw, openingLedge.outward().getPositiveHorizontalDegrees());
        }
        Vec3d right = runner.getRotationVector(0, forwardYaw + 90);
        double drift = runner.getEntityPos().subtract(Vec3d.ofCenter(takeoff)).dotProduct(right)
                + 4 * runner.getVelocity().dotProduct(right);
        float correction = (float) -Math.toDegrees(Math.atan2(drift, 2.8));
        if (leavingGain) {
            correction = (float)MathHelper.clamp(-Math.toDegrees(Math.atan2(drift, 1.5)), -10, 10);
            headingBias = correction;
            counterNext = false;
        } else if (!flats.isPressed() && !queuedFlat) {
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
            // Limit its projected excursion around the center of this one-block lane.
            double low = Math.toDegrees(Math.atan2(-0.21 - drift, 1.9));
            double high = Math.toDegrees(Math.atan2(0.21 - drift, 1.9));
            correction = (float) MathHelper.clamp(correction + variation, low, high);
            headingBias = MathHelper.clamp(correction, -10, 10);
        } else {
            counterNext = false;
        }
        correction = MathHelper.clamp(correction, -10, 10);
        float current = runner.getYaw();
        float travel = Math.min(returnSign * (directedYaw(forwardYaw + correction, returnSign) - current), 189.9f);
        if (!flatJump && unbraked.isPressed()) {
            travel = MathHelper.clamp(travel, 182, 185);
        }
        float end = current + returnSign * travel;
        if (ordinarySpeed || flatJump) {
            // The last contacts of Two Supports can already have moved a few degrees
            // into the return. A two-tick spectator sample can include that lead-in.
            float back = near(current, flatJump ? flatEntryYaw : speedYaw);
            float furthestBack = returnSign > 0 ? Math.min(current, back) : Math.max(current, back);
            end = TurnPath.boundedHeading(furthestBack, end);
        }
        // The next movement sample is the sprint-jump deadline on a grounded rebound.
        int movesToSupport = runner.isOnGround() ? 1 : FlatBridge.ticksToFloor(runner, takeoff.getY() + (flatJump ? 1 : 2));
        long deadline = tickSample + (long)(movesToSupport + (beforePhysics ? 0 : 1)) * STEP;
        if (flatJump && runner.isOnGround()) deadline = beforePhysics ? tickSample + 1 : tickSample + STEP;
        if (CYCLE.jump() || pairLast && runner.isOnGround() || finishOnThisTick && !lateGroundClick()) {
            deadline = beforePhysics && pairLast ? sample + 1 : tickSample + STEP;
        }
        int duration = (int)Math.max(1, Math.min(turnSamples, deadline - sample));
        if (flatJump && flatBlocks == 4 && !fastOpening) duration = Math.min(duration, STEP * 7 / 4);
        boolean gaining = !flatJump && unbraked.isPressed();
        if (gaining) duration = Math.max(1,duration * 8 / 9);
        beginTurnKeys(false);
        boolean nextIsSpeed = activate.isPressed() && !flats.isPressed() && !queuedFlat && !unbraked.isPressed();
        float endPitch = flatJump && !nextIsSpeed ? forwardPitch : runner.getPitch();
        if (flatLine != null && placed.size() == flatBlocks) {
            long start = sample;
            if (queueNextTickSelected() && drainingTickInputs && !beforePhysics) {
                // This press is being delivered just before the new tick. Dating the
                // return to the original poll would skip its first frames.
                start = tickSample + STEP;
                duration = (int)Math.max(1, Math.min(duration, deadline - start));
            }
            if (flatBlocks == 5) {
                // A fifth face exposed at touchdown can leave zero samples on this clock.
                // Carry the end of the camera arc into the jump; Space follows the support.
                duration = Math.max(duration, STEP * 6 / 5);
            }
            // A use contact can arrive between two movement ticks. Even on the ground,
            // the next movement must sample the new support before it schedules the jump.
            if (openingLedge != null) {
                sweep.beginOpeningReturn(start, duration, runner.getYaw(), runner.getPitch(), end, endPitch, flatLine, flatStrokeSample);
            } else {
                sweep.begin(start, duration, runner.getYaw(), runner.getPitch(), end, endPitch,
                        returnSign * flatLine.yawSpeed(flatStrokeSample), returnPeak, returnPitchBow);
                sweep.useEvenSpeed(0.20);
            }
        } else {
            double initialSpeed = flatLine == null ? 0.006 : Math.max(0.001, returnSign * flatLine.yawSpeed(sample));
            sweep.begin(sample, duration, runner.getYaw(), runner.getPitch(), end, endPitch,
                    initialSpeed, returnPeak, returnPitchBow);
            if (!flatJump) sweep.useEvenSpeed();
        }
        flatLine = null;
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
            if (fiveEntryDelay > 0 && facingBack && sample < raisedAt + STEP / 2) return false;
            int ticks = FlatBridge.ticksToFloor(runner, takeoff.getY() + 1);
            int earliest = flatBlocks == 5 ? 8 : 5;
            if (ticks > earliest) {
                flatCoast = flatBlocks == 4 && fastOpening && flat.wouldOvershoot(runner, ticks);
                return false;
            }
            var aim = openingLedge.find(world, runner, eye, flatEntryYaw, true, faceHeights[0]);
            if (ticks >= 5 && aim == null) {
                flatCoast = flatBlocks == 4 && fastOpening && flat.wouldOvershoot(runner, ticks);
                return false;
            }
            if (aim == null) {
                abandonOpeningLedge();
                return false;
            }
            firstClick = false;
            if (flatLine == null) beginOpeningStroke();
            if (flatBlocks == 5 && flatLine == null) return false;
            targetFace = bridgeAim.flatFace(0);
            return true;
        }
        double reach = runner.getBlockInteractionRange();
        Vec3d start = new Vec3d(eye.x, takeoff.getY() + 0.25, eye.z);
        if (!flatJump) {
            // Identify the launch block even if the player's footprint overhangs the lane.
            // The interaction still has to hit that face from the actual eye position.
            start = Math.abs(Math.cos(yaw)) > Math.abs(Math.sin(yaw))
                    ? new Vec3d(MathHelper.clamp(eye.x,takeoff.getX()+0.05,takeoff.getX()+0.95),start.y,start.z)
                    : new Vec3d(start.x,start.y,MathHelper.clamp(eye.z,takeoff.getZ()+0.05,takeoff.getZ()+0.95));
            if (ordinarySpeed) {
                // Inspect the known takeoff face even while the eye is still above
                // its top. The timing model and every actual press use the real eye.
                Vec3d outward = Math.abs(Math.cos(yaw)) > Math.abs(Math.sin(yaw))
                        ? new Vec3d(0, 0, -Math.signum(Math.cos(yaw)))
                        : new Vec3d(Math.signum(Math.sin(yaw)), 0, 0);
                double along = start.subtract(Vec3d.ofCenter(takeoff)).dotProduct(outward);
                if (along < 0.51) start = start.add(outward.multiply(0.51 - along));
            }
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
            if (along < 0.16 || along > 0.84) {
                Vec3d point = Vec3d.ofCenter(face.getBlockPos()).add(side.getDoubleVector().multiply(0.5));
                if (!flatSpeed || unbraked.isPressed() || leavingGain) {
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
            if (ticks > (earlyFlatContacts ? 5 : 4)) {
                flatCoast = flat.wouldOvershoot(runner, ticks);
                return false;
            }
            firstClick = false;
            return aimNextBlock();
        }
        double horizontal = Math.hypot(face.getPos().x - eye.x, face.getPos().z - eye.z);
        // Start during the last few ticks of ascent. When a landing carries us past the
        // edge, start sooner if another forward tick would leave only a shallow angle.
        Vec3d velocity = runner.getVelocity();
        double nextRise = eye.y + velocity.y - face.getPos().y;
        double nextRun = horizontal + velocity.horizontalLength();
        if ((flatSpeed && !ordinarySpeed || usedGain) && velocity.y > (usedGain ? 0.17 : 0.10)
                && nextRise > nextRun * Math.tan(Math.toRadians(usedGain ? 66 : 62))) return false;
        if (!ordinarySpeed && horizontal < 0.3 && runner.getVelocity().y > 0) return false;
        Vec3d back = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
        preview = new LandingPreview(world, runner, back, takeoff.getY(), usedGain || unbraked.isPressed(),
                (usedGain ? gainForwardYaw : forwardYaw) - placementYaw);
        LandingPreview.Touchdown touchdown = preview.touchdown(takeoff);
        if (usedGain) {
            double advance = touchdown.advanceFromCenter();
            double halfWidth = runner.getWidth() / 2.0;
            shapedSpeed = gainPhase != GainPhase.OFF && advance < 3.5 + halfWidth;
            flatSpeed = shapedSpeed && (gainPhase == GainPhase.AFTER_SIX || advance < 3.5 - halfWidth);
            if (shapedSpeed) {
                bridgeAim = new BridgeAim(takeoff, face.getSide(), back);
                return aimNextBlock();
            }
            fixedPitch = preview.choosePlan(face, horizontal, 0).pitch();
            if (!Float.isFinite(fixedPitch)) return false;
            firstFace = face.getBlockPos();
            firstSide = face.getSide();
            firstClick = true;
            gainLookBack(placementYaw, fixedPitch);
            return true;
        }
        shapedSpeed = true;
        firstClick = false;
        bridgeAim = new BridgeAim(takeoff, face.getSide(), back);
        return aimNextBlock();
    }

    private static boolean carryOpeningMomentum() {
        return rebuildClassic || fiveRecoverySpeeds > POST_FIVE_RECOVERY_SPEEDS - POST_FIVE_UNBRAKED_SPEEDS;
    }

    private static boolean aimNextBlock() {
        targetFace = null;
        if (usedGain) {
            int index = placed.size();
            if (index >= 5 || (!flatSpeed && index == 4 && !finishOnThisTick)) return false;
            var face = flatSpeed ? bridgeAim.flatSpeedFace(index) : bridgeAim.speedFace(index);
            float pitch = bridgeAim.pitch(world, runner, face, bridgeAim.back(), face.side() == Direction.UP ? 0.5 : 0.55);
            if (!Float.isFinite(pitch)) return false;
            targetFace = face;
            gainLookBack(placementYaw, pitch);
            return true;
        }
        if (openingLedge != null && placed.isEmpty()) {
            targetFace = bridgeAim.flatFace(0);
            if (flatLine == null) beginOpeningStroke();
            return true;
        }
        if (placed.size() >= (flatJump ? flatBlocks : 5)) return false;
        if (!flatJump && !flatSpeed) {
            // Set the placement angle before the first press. Later ticks only read the ray.
            if (placed.isEmpty() && !Float.isFinite(classicPitch)) {
                double target = 3.58 + segmentMomentum * .014;
                double bestError = Double.POSITIVE_INFINITY;
                int turnDuration = STEP;
                int firstClickTicks = 0;
                int oldBrake = recoveringAfterFlat || leavingGain || carryOpeningMomentum()
                        ? 0 : preview.brakeDuration(takeoff, preview.touchdown(takeoff));
                // An emergency recovery should still try every legal Classic on the next jump.
                int maxCoast = fiveRecoverySpeeds > POST_FIVE_RECOVERY_SPEEDS - POST_FIVE_UNBRAKED_SPEEDS ? 0 : 4;
                for (int input = -oldBrake; input <= maxCoast; input++) {
                    int coast = Math.max(0, input), brake = Math.max(0, -input);
                    var model = new SpeedFinish(bridgeAim, runner, speedYaw, placed, coast, brake, returnSign);
                    double advance = model.landingAdvance();
                    double error = Math.abs(advance - target) + (classicAfterFlat ? 8 : .012) * coast;
                    if (ordinarySpeed) {
                        // Preserve enough forward speed for an immediate rebound near the edge.
                        double launchMargin = advance - 3.5 + 4 * (model.forwardSpeedAtLanding() - .255);
                        error += 4 * Math.max(0, launchThreshold(segmentMomentum) + .04 - launchMargin);
                    }
                    if (error >= bestError) continue;
                    var look = model.classicLook(false, ordinarySpeed, afterChainedFlat);
                    if (look == null && ordinarySpeed && !classicAfterFlat) {
                        look = model.classicLook(false, true, false, true);
                    }
                    boolean paired = look == null && ordinarySpeed;
                    if (paired) {
                        // Prefer a fixed-angle five-tick plan. The shared-edge finish also works across adjacent ticks.
                        error += afterChainedFlat ? 0.15 : 100;
                        if (error >= bestError) continue;
                        look = model.classicLook(true, ordinarySpeed, afterChainedFlat);
                    }
                    if (afterChainedFlat && look != null) error += 4 * (look.turnTicks() - 3);
                    if (error >= bestError) continue;
                    if (look != null) {
                        pairLast = paired;
                        classicPitch = look.pitch();
                        turnDuration = Math.min(turnSamples, look.turnTicks() * STEP);
                        firstClickTicks = look.turnTicks();
                        speedCoastUntil = coast == 0 ? 0 : tickSample + (long)coast * STEP;
                        classicBrakeUntil = brake == 0 ? 0 : tickSample + (long)brake * STEP;
                        bestError = error;
                    }
                }
                boolean needsSimultaneousFinish = pairLast && ordinarySpeed;
                boolean missedRecoveryWindow = ordinarySpeed && !Float.isFinite(classicPitch)
                        && runner.getVelocity().y < 0.34;
                boolean firstAfterFive = classicAfterFlat && fiveRecoverySpeeds == POST_FIVE_RECOVERY_SPEEDS;
                if (!classicAfterFlat && (needsSimultaneousFinish || missedRecoveryWindow)
                        || firstAfterFive && missedRecoveryWindow) {
                    // Select the full lower layout while its first face is still reachable.
                    pairLast = false;
                    rebuildClassic = needsSimultaneousFinish && !randomShapes && !preferTwoSupports;
                    flatSpeed = true;
                    classicPitch = Float.NaN;
                    speedCoastUntil = classicBrakeUntil = 0;
                    return aimNextBlock();
                }
                if (!Float.isFinite(classicPitch)) return false;
                if (!pairLast && !classicAfterFlat) rebuildClassic = false;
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
            for (int index : new int[]{0,1,2,4,3}) {
                var face = bridgeAim.speedFace(index);
                if (!placed.contains(face.destination())) { targetFace = face; break; }
            }
            return targetFace != null;
        }
        if (!flatJump) return aimFixedTwoSupports();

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

    private static void scheduleSpeedEntry(int ticksToContact, float pitch) {
        speedEntryContact = tickSample + (long) ticksToContact * STEP;
        // Both endpoints belong to one continuous curve. Frames between ticks sample
        // its absolute progress, so resampling a frame cannot restart the turn.
        int available = Math.toIntExact(speedEntryContact - sample);
        int upper = Math.min(MAX_ENTRY_SAMPLES, available);
        int selected = ThreadLocalRandom.current().nextInt(Math.min(MIN_ENTRY_SAMPLES, upper), upper + 1);
        // A later-turn preference spends a larger share of the spare time facing
        // forward. Retain a range of speeds and the same first-use deadline.
        int duration = selected - forwardHold(Math.max(0, selected - MIN_ENTRY_SAMPLES) * 3 / 4);
        if (afterChainedFlat && ticksToContact > 3) {
            // Spend the extra approach to a deeper launch turning toward its face.
            // Keep the regular forward pause and the same contact deadline.
            duration = Math.max(duration, Math.min(upper, available - (3 * STEP / 4 + forwardHold(STEP / 4))));
        }
        long start = speedEntryContact - duration;
        beginTurnKeys(true);
        sweep.begin(start, duration, runner.getYaw(), runner.getPitch(), directedYaw(speedYaw, -returnSign),
                pitch, 0, placementPeak, 0);
        sweep.useEvenSpeed(ThreadLocalRandom.current().nextDouble(0.18, 0.26));
        if (flatSpeed && ticksToContact == 2) sweep.carryForwardIntoEntry();
        facingBack = true;
        returning = false;
    }

    private static boolean aimFixedTwoSupports() {
        targetFace = bridgeAim.flatSpeedFace(placed.size());
        if (speedEntryContact != 0) return true;
        // Choose the movement and the fixed placement angle together. Replanning
        // a coast after each click can discard the acceleration needed for the rebound.
        SpeedFinish.Contact best = null;
        int bestCoast = 0, bestPowered = 0;
        double goal = 3.55 + .014 * segmentMomentum;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int coast = 0; coast <= 5; coast++) {
            int latestStart = coast == 0 ? 0 : 4;
            for (int powered = 0; powered <= latestStart; powered++) {
                var model = new SpeedFinish(bridgeAim, runner, speedYaw, placed, powered, coast, 0,
                        returnSign, runner.isSprinting());
                var contact = model.fixedTwoSupports(Float.NaN, 1, fiveRecoverySpeeds == POST_FIVE_RECOVERY_SPEEDS);
                if (contact == null) continue;
                double score = contact.score() - 8 * Math.abs(model.landingAdvance() - goal)
                        - .65 * coast - .25 * contact.moves();
                if (score > bestScore) {
                    bestScore = score;
                    best = contact;
                    bestCoast = coast;
                    bestPowered = powered;
                }
            }
        }
        if (best == null) return false;
        speedCoastAfter = tickSample + (long) bestPowered * STEP;
        speedCoastUntil = bestCoast == 0 ? 0 : speedCoastAfter + (long) bestCoast * STEP;
        classicPitch = best.pitch();
        scheduleSpeedEntry(best.moves() + 1, classicPitch);
        return true;
    }

    private static float ordinaryPlacementHeading(float target) {
        return ordinarySpeed ? TurnPath.boundedHeading(speedForwardEnd, target) : target;
    }

    private static Vec3d predictedAirEye(Vec3d heading, int ticks) {
        Vec3d eye = runner.getEyePos(), velocity = runner.getVelocity();
        for (int i = 0; i < ticks; i++) {
            Vec3d movement = velocity.subtract(heading.multiply(0.0196));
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
        if (!facingBack || returning) beginTurnKeys(true);
        sweep.begin(sample, duration, runner.getYaw(), runner.getPitch(), directedYaw(yaw, -returnSign), pitch);
        facingBack = true;
        returning = false;
    }

    private static float directedYaw(float target, int direction) {
        float current = runner.getYaw();
        float end = near(current, target);
        return direction * (end - current) < -90 ? end + direction * 360 : end;
    }

    private static void gainLookBack(float yaw, float pitch) {
        float end = facingBack ? near(runner.getYaw(), yaw) : directedYaw(yaw, -returnSign);
        steeringLeft = returnSign < 0;
        applyLook(end, pitch);
        facingBack = true;
        returning = false;
    }

    private static void gainLookForward(int direction) {
        steeringLeft = direction < 0;
        float end = directedYaw(gainForwardYaw, direction);
        applyLook(end, gainForwardPitch);
        facingBack = false;
        returning = true;
    }

    private static void applyLook(float yaw, float pitch) {
        // changeLookDirection consumes scaled mouse deltas (0.15 degrees per unit).
        if (!flatJump && !usedGain && CYCLE.backward() && !returning && !placed.isEmpty()) {
            pitch = Math.max(pitch, runner.getPitch());
        }
        float delta = yaw - runner.getYaw();
        runner.changeLookDirection(delta / 0.15, (pitch - runner.getPitch()) / 0.15);
        turnKeys.update(sample, turnAngle());
    }

    private static void abandonOpeningLedge() {
        if (CYCLE.backward()) turnForward();
        clear();
        waitForRelease = true;
    }

    private static boolean beforeInput(MinecraftClient client) {
        candidate = null;
        if (!held() || !CYCLE.backward()) return false;
        if (ordinarySpeed && placed.isEmpty() && sample < speedEntryContact) return false;
        if (!flatJump && !usedGain && !flatSpeed && placed.isEmpty() && sweep.active()) return false;
        if (singleTickOpener && lastOpeningPlacementTick == clientTick) return false;
        if (placed.size() >= 5 && !usedGain && !unbraked.isPressed()) return false;
        if (!(runner.getMainHandStack().getItem() instanceof BlockItem)) {
            if (openingLedge != null) {
                abandonOpeningLedge();
                return false;
            }
            turnForward();
            CYCLE.stop();
            return false;
        }

        BlockHitResult hit = client.crosshairTarget instanceof BlockHitResult block
                && block.getType() == HitResult.Type.BLOCK ? block : null;
        if (flatLine == null && !sweep.active() && openingLedge != null && placed.isEmpty() && targetFace != null
                && (!targetFace.matches(hit) || !openingLedge.placeable(runner, hit, true))) {
            abandonOpeningLedge();
            return false;
        }
        if ((flatJump || shapedSpeed) && (targetFace == null || !targetFace.matches(hit))) return false;
        if (openingLedge != null && placed.isEmpty() && !openingLedge.placeable(runner,hit,true)) return false;
        if (pendingTap != null && (hit == null || !hit.getBlockPos().equals(pendingTap.hit().getBlockPos())
                || hit.getSide() != pendingTap.hit().getSide())) {
            if (!sweep.active()) finishTap(false);
            return false;
        }
        if (firstClick) {
            if (sweep.active()) return false;
            firstClick = false;
            // Vanilla's actual camera ray must agree with the side and lower half we aimed at.
            if (hit == null || !firstFace.equals(hit.getBlockPos()) || firstSide != hit.getSide()
                    || hit.getPos().y - firstFace.getY() >= 0.5) {
                turnForward();
                CYCLE.stop();
                return false;
            }
        }
        if (shapedSpeed && placed.size() == 4 && targetFace != null && runner.getBoundingBox().intersects(
                new Box(targetFace.destination()))) return false;
        if (hit == null) return false;
        var context = new ItemPlacementContext(runner, Hand.MAIN_HAND, runner.getMainHandStack(), hit);
        candidate = context.getBlockPos().toImmutable();
        if ((flatJump || shapedSpeed) && !candidate.equals(targetFace.destination())) {
            candidate = null;
            return false;
        }
        beforeUse = world.getBlockState(candidate);
        return true;
    }

    private static void afterInput(MinecraftClient client) {
        observeUse(client);
        if (!finishOnThisTick || placed.size() != 5) return;
        boolean waitForMovement = !usedGain && lateGroundClick();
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

    private static void observeUse(MinecraftClient client) {
        if (candidate == null || world != client.world || !held()) return;
        BlockState after = world.getBlockState(candidate);
        if (!after.equals(beforeUse) && !after.getCollisionShape(world, candidate).isEmpty()) {
            placed.add(candidate);
            inputReady = false;
            if (singleTickOpener) lastOpeningPlacementTick = clientTick;
            if (!flatJump) {
                lastSpeed = usedGain ? "Gain" : flatSpeed ? "Two supports" : "Classic";
                lastSpeedBlocks = placed.size();
            }
            if (openingLedge != null && flatLine != null && flatLine.hasContactSchedule() && placed.size() < flatBlocks) {
                targetFace = bridgeAim.flatFace(placed.size());
                inputReady = true;
            } else if (flatJump && flatLine == null && placed.size() == 1) {
                sweep.clear();
                float yaw = runner.getYaw();
                float end = near(yaw, placementYaw + sideBias);
                // Continue the placement stroke toward the upcoming return.
                end = returnSign > 0 ? Math.max(yaw, end) : Math.min(yaw, end);
                long nextMovement = beforePhysics ? tickSample : tickSample + STEP;
                flatLine = FlatStrokePlanner.plan(runner, bridgeAim, sample, nextMovement,
                        end, rowBow, 1, clicks, false);
            }
            // Fixed aim can finish the middle row before the player clears its center.
            // Reserve the fifth click for that top face before turning for the rebound.
            if (!flatJump && !shapedSpeed && !unbraked.isPressed()
                    && bridgeAim != null && bridgeAim.needsCenterBlock(placed)) {
                shapedSpeed = true;
            }
            if (pendingTap != null && candidate.equals(pendingTap.destination())) {
                finishTap(true);
            } else if (placementComplete()) {
                CYCLE.foundSupport();
                turnForward();
            }
        }
        if (pendingTap != null) finishTap(false);
        candidate = null;
    }

    private static boolean placementComplete() {
        if (flatJump) return placed.size() == flatBlocks;
        if (usedGain) return flatSpeed ? placed.size() == 5 : !shapedSpeed && landingSupportBelow();
        if (shapedSpeed || flatSpeed) return placed.size() == 5;
        return !shapedSpeed && landingSupportBelow();
    }

    private static void finishTap(boolean landedBlock) {
        pendingTap = null;
        if (landedBlock) {
            CYCLE.foundSupport();
            turnForward();
        } else {
            gainLookBack(placementYaw, fixedPitch);
        }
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

