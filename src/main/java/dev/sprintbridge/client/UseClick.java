package dev.sprintbridge.client;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import dev.sprintbridge.client.mixin.MouseButtonAccessor;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.Platform;

final class UseClick {
    private static int down = -1;
    private static boolean physicalTakeover;
    private static long releaseAt;
    private static String blocker;
    static String lastBlocker() { return blocker; }

    private static boolean blocked(String reason) {
        blocker = reason;
        return false;
    }

    private UseClick() {}

    static boolean press(MinecraftClient client) {
        release(client);
        KeyBinding use = client.options.useKey;
        if (client.currentScreen != null || client.getOverlay() != null || !client.isWindowFocused())
            return blocked("Game window could not accept input");
        if (use.isUnbound()) return blocked("Use Item/Place Block is unbound");
        if (down >= 0 || use.isPressed()) return blocked("Use Item/Place Block was already held");
        var key = KeyBindingHelper.getBoundKeyOf(use);
        if (key.getCategory() != InputUtil.Type.MOUSE) {
            KeyBinding.onKeyPressed(key);
            return true;
        }
        int button = key.getCode();
        if (nativeRight(button) && Windows.physicallyDown()) return blocked("Physical right mouse button was already held");
        down = button;
        releaseAt = System.nanoTime() + 12_000_000L;
        send(client, button, true);
        return true;
    }

    static void update(MinecraftClient client) {
        if (down >= 0 && (System.nanoTime() >= releaseAt || !client.isWindowFocused() || client.currentScreen != null)) release(client);
    }

    static void release(MinecraftClient client) {
        if (down < 0) return;
        int button = down;
        if (nativeRight(button) && Windows.physicallyDown()) {
            physicalTakeover = true;
            return;
        }
        // A real release in another window won't reach this one. Finish our own
        // pulse in that case, while leaving a release already seen by GLFW alone.
        boolean released = physicalTakeover && GLFW.glfwGetMouseButton(client.getWindow().getHandle(), button) == GLFW.GLFW_RELEASE;
        down = -1;
        physicalTakeover = false;
        if (!released) send(client, button, false);
    }

    private static boolean nativeRight(int button) {
        return button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && Platform.get() == Platform.WINDOWS;
    }

    private static void send(MinecraftClient client, int button, boolean press) {
        long window = client.getWindow().getHandle();
        if (nativeRight(button)) {
            Windows.rightButton(client, window, press);
        } else {
            ((MouseButtonAccessor)client.mouse).sprintbridge$mouseButton(window, new MouseInput(button, 0),
                    press ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE);
        }
    }

    // Loading the Win32 bindings is confined to this platform's RMB path.
    private static final class Windows {
        private static final int VK_RBUTTON = 2, MK_RBUTTON = 2, WM_RBUTTONDOWN = 0x204, WM_RBUTTONUP = 0x205;

        static boolean physicallyDown() {
            return User32.INSTANCE.GetAsyncKeyState(VK_RBUTTON) < 0;
        }

        static void rightButton(MinecraftClient client, long window, boolean press) {
            var hwnd = new HWND(Pointer.createConstant(GLFWNativeWin32.glfwGetWin32Window(window)));
            long position = (((long)client.mouse.getY() & 0xffffL) << 16) | ((long)client.mouse.getX() & 0xffffL);
            // Deliver on the game thread through its own window. GLFW updates the button state
            // and invokes the currently installed callback, including event-based HUD listeners.
            User32.INSTANCE.SendMessage(hwnd, press ? WM_RBUTTONDOWN : WM_RBUTTONUP,
                    new WPARAM(press ? MK_RBUTTON : 0), new LPARAM(position));
        }
    }
}
