package dev.sprintbridge.client;

import dev.sprintbridge.client.credits.CreditPixels;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class CreditScreen extends Screen {
    private static final long RETURN_DELAY = TimeUnit.MINUTES.toNanos(1);
    private static CreditScreen active;
    private static boolean returningToTitle;
    private final ClientWorld world;
    private long returnAt;
    private long displayedSeconds = -1;
    private ButtonWidget returnButton;

    private CreditScreen(ClientWorld world) {
        super(Text.literal("Speed Telly Mod — By DanielAtias"));
        this.world = world;
    }

    public static void open(MinecraftClient client) {
        if (client.world == null || client.player == null || client.currentScreen != null) return;
        active = new CreditScreen(client.world);
        client.setScreen(active);
    }

    public static void tick(MinecraftClient client) {
        if (returningToTitle && client.world == null && !client.isIntegratedServerRunning()) {
            returningToTitle = false;
            if (!(client.currentScreen instanceof TitleScreen)) client.setScreen(new TitleScreen());
        }
        if (active == null) return;
        if (client.world != active.world || client.currentScreen instanceof TitleScreen) {
            active = null;
        } else if (client.currentScreen == null && client.player != null) {
            client.setScreen(active);
        }
    }

    @Override protected void init() {
        int buttonWidth = Math.min(width - 12, 300);
        int x = (width - buttonWidth) / 2;
        returnButton = addDrawableChild(ButtonWidget.builder(Text.literal("Return to title"), b -> {
            if (returnAt == 0) returnAt = System.nanoTime() + RETURN_DELAY;
            updateCountdown();
        }).dimensions(x, height - 26, buttonWidth, 20).build());
        displayedSeconds = -1;
        if (returnAt != 0) updateCountdown();
    }

    private void updateCountdown() {
        long remaining = Math.max(0, returnAt - System.nanoTime());
        long seconds = TimeUnit.NANOSECONDS.toSeconds(remaining + TimeUnit.SECONDS.toNanos(1) - 1);
        if (seconds == displayedSeconds) return;
        displayedSeconds = seconds;
        returnButton.active = false;
        String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        returnButton.setMessage(Text.literal("Returning / Saindo " + time));
    }

    @Override public void tick() {
        if (returnAt == 0) return;
        if (System.nanoTime() - returnAt < 0) {
            updateCountdown();
        } else {
            returnAt = 0;
            client.getAbuseReportContext().tryShowDraftScreen(client, this, () -> {
                active = null;
                returningToTitle = true;
                client.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);
            }, true);
        }
    }

    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override public boolean keyPressed(KeyInput key) {
        if (returnAt == 0 && key.isEscape() && key.hasShift()) {
            active = null;
            close();
            return true;
        }
        return super.keyPressed(key);
    }

    @Override public Text getNarratedTitle() {
        return Text.literal("By DanielAtias. Keep the credits intact. Do not livestream with this mod or claim to be its author. "
                + "Por DanielAtias. Mantenha os créditos. Não transmita este mod ao vivo nem se passe pelo autor.");
    }

    @Override public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xff101318);
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int usable = Math.max(2, height - 36);
        int mid = 4 + usable / 2;
        int cardWidth = Math.max(1, Math.min(Math.min(width - 16, 600), (usable / 2 - 8) * CreditPixels.WIDTH / CreditPixels.SECTION));
        int cardHeight = Math.round(cardWidth * CreditPixels.SECTION / (float) CreditPixels.WIDTH);
        int y = 4 + (usable / 2 - cardHeight) / 2;
        if (CreditArtwork.available()) {
            CreditArtwork.draw(ctx, width / 2, y, cardWidth, CreditPixels.HEADING_HEIGHT, CreditPixels.SECTION);
            CreditArtwork.draw(ctx, width / 2, y + usable / 2, cardWidth, CreditPixels.HEADING_HEIGHT + CreditPixels.SECTION, CreditPixels.SECTION);
        } else {
            ctx.drawCenteredTextWithShadow(textRenderer, "BY DANIELATIAS", width / 2, mid / 2 - 8, 0xffffffff);
            ctx.drawCenteredTextWithShadow(textRenderer, "Credits unverified", width / 2, mid / 2 + 6, 0xffc7d3dc);
            ctx.drawCenteredTextWithShadow(textRenderer, "POR DANIELATIAS", width / 2, mid + mid / 2 - 8, 0xffffffff);
            ctx.drawCenteredTextWithShadow(textRenderer, "Créditos não verificados", width / 2, mid + mid / 2 + 6, 0xffc7d3dc);
        }
        int ruleWidth = Math.min(cardWidth / 3, 84);
        ctx.fill((width - ruleWidth) / 2, mid, (width + ruleWidth) / 2, mid + 1, 0xff61717c);
        super.render(ctx, mouseX, mouseY, delta);
    }
}
