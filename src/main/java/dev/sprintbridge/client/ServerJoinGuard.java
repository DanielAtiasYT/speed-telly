package dev.sprintbridge.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

/** Check the active destination too, including connections opened by another screen. */
final class ServerJoinGuard {
    private ServerJoinGuard() {}
    private static final boolean READY = ServerPolicy.verified(ConnectScreen.class);
    private static String lastAddress;
    private static boolean restricted;
    private static Object warned;

    static boolean allowed(MinecraftClient client) {
        ServerInfo info = client.getCurrentServerEntry();
        String address = info == null ? null : info.address;
        if (!java.util.Objects.equals(lastAddress, address)) {
            lastAddress = address;
            restricted = ServerPolicy.blocked(address);
        }
        return READY && !restricted;
    }

    static void checkSession() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) { warned = null; return; }
        if (allowed(mc) || warned == mc.player) return;
        warned = mc.player;
        if (restricted && mc.getNetworkHandler() != null)
            mc.getNetworkHandler().getConnection().disconnect(Text.literal(ServerPolicy.BLOCKED));
        else mc.player.sendMessage(Text.literal(ServerPolicy.INVALID), false);
    }
}
