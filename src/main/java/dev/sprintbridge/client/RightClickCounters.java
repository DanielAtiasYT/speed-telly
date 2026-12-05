package dev.sprintbridge.client;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Reports existing Use presses to client HUDs. Ordinary mouse events already reach event-based HUDs. */
public final class RightClickCounters {
    private static final InputUtil.Key RMB = InputUtil.Type.MOUSE.createFromCode(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    private static final List<Counter> bindingCounters = new ArrayList<>();
    private static final ArrayDeque<Long> polledPresses = new ArrayDeque<>();
    private static boolean supplementPolling;

    private record Counter(String mod, Field owner, Method method, Object[] args) {
        void increment() throws ReflectiveOperationException {
            Object instance = owner == null ? null : owner.get(null);
            if (owner == null || instance != null) method.invoke(instance, args);
        }
    }

    static void initialize() {
        add("modern-keystrokes", "net.marblock.keystrokes.ModernKeystrokesClient", "renderer", "incrementRightClicks");
        add("bettercps", "dev.x1eqn.bettercps.hud.CpsTracker", null, "click", GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        add("keycps", "com.keyshow.KeyTracker", null, "onMouseEvent", GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS);
        add("movablecps", "net.nebula.movablecps.CpsManager", null, "recordRightClick");
        add("tiptapshow", "com.spyxar.tiptapshow.ClickCounter", null, "registerRightClick");
        add("clean-keystrokes", "com.clean.keystrokes.display.hud.KeystrokeHud", "rmbCps", "registerClick");
        add("oneauras-cps-counter", "com.oneaura.cpscounter.CPSManager", null, "recordRightClick");
        add("cpsplus", "dev.trick.cpsplus.util.CpsTracker", null, "onRightClick");
        add("simplecps", "com.eymistaken.simplecps.modules.CpsModule", null, "addRightClick");
        // DuelHUD 1.0.0 polls the held key between events, so a complete press/release
        // within one game call cannot appear in its sampled count.
        supplementPolling = FabricLoader.getInstance().getModContainer("duelhud")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("1.0.0")).orElse(false);
    }

    private static void add(String mod, String typeName, String ownerName, String name, Integer... args) {
        if (!FabricLoader.getInstance().isModLoaded(mod)) return;
        try {
            Class<?> type = Class.forName(typeName, false, RightClickCounters.class.getClassLoader());
            Field owner = ownerName == null ? null : type.getField(ownerName);
            Class<?>[] parameters = new Class<?>[args.length];
            java.util.Arrays.fill(parameters, int.class);
            Method method = (owner == null ? type : owner.getType()).getMethod(name, parameters);
            bindingCounters.add(new Counter(mod, owner, method, args));
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Could not connect to the {} right-click counter", mod, e);
        }
    }

    static void bindingPress(KeyBinding use) {
        if (!RMB.equals(KeyBindingHelper.getBoundKeyOf(use))) return;
        for (var it = bindingCounters.iterator(); it.hasNext();) {
            Counter counter = it.next();
            try {
                counter.increment();
            } catch (ReflectiveOperationException | LinkageError e) {
                it.remove();
                LogUtils.getLogger().warn("Disabled the {} right-click counter integration", counter.mod, e);
            }
        }
        recordPolledPress();
    }

    static void mousePress(InputUtil.Key key) {
        if (supplementPolling && RMB.equals(key)) recordPolledPress();
    }

    private static void recordPolledPress() {
        if (!supplementPolling) return;
        long now = System.nanoTime();
        trim(now);
        polledPresses.addLast(now);
    }

    public static int recentPolledPresses() {
        if (!supplementPolling) return 0;
        trim(System.nanoTime());
        return polledPresses.size();
    }

    private static void trim(long now) {
        while (!polledPresses.isEmpty() && now - polledPresses.getFirst() >= 1_000_000_000L)
            polledPresses.removeFirst();
    }
}
