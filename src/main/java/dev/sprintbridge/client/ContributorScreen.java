package dev.sprintbridge.client;

import dev.sprintbridge.client.credits.CreditPixels;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

final class ContributorScreen extends Screen {
    private final Screen parent;

    ContributorScreen(Screen parent) {
        super(Text.literal("Credits"));
        this.parent = parent;
    }

    @Override protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"), button -> close())
                .dimensions(width / 2 - 65, height - 30, 130, 20).build());
    }

    @Override public void close() { client.setScreen(parent); }

    @Override public Text getNarratedTitle() {
        return Text.literal("Credits. Developer: DanielAtias. Playtester: GriGlow. Security Guardian: aliaggah.");
    }

    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0xff101318);
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        int card = Math.max(1, Math.min(350, Math.min(width - 16, (height - 65) * CreditPixels.WIDTH / CreditPixels.ROLE_HEIGHT)));
        int cardHeight = Math.round(card * CreditPixels.ROLE_HEIGHT / (float)CreditPixels.WIDTH);
        int y = (height - 20 - cardHeight) / 2;
        ctx.drawCenteredTextWithShadow(textRenderer, getTitle(), width / 2, y - 17, 0xffb5c4cd);
        if (CreditArtwork.available()) {
            CreditArtwork.draw(ctx, width / 2, y, card, CreditPixels.ROLE_Y, CreditPixels.ROLE_HEIGHT);
        } else {
            int row = 0;
            for (String line : new String[]{"Developer: DanielAtias", "Playtester: GriGlow", "Security Guardian: aliaggah", "Credits unverified"}) {
                ctx.drawCenteredTextWithShadow(textRenderer, line, width / 2, y + row++ * 13, 0xffffffff);
            }
        }
        super.render(ctx, mx, my, delta);
    }
}
