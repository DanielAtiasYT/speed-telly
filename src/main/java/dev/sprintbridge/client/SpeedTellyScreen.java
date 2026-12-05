package dev.sprintbridge.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.input.AbstractInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

public final class SpeedTellyScreen extends Screen {
    private static final StyleSpriteSource FONT = new StyleSpriteSource.Font(Identifier.of("sprintbridge", "settings"));
    private static final StyleSpriteSource HEADING = new StyleSpriteSource.Font(Identifier.of("sprintbridge", "heading"));
    private final Screen parent;
    private int left, top, panelWidth;
    private static final int PANEL_HEIGHT = 220;

    public SpeedTellyScreen(Screen parent) {
        super(Text.literal("Speed Telly settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(316, width - 8);
        left = (width - panelWidth) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        int x = left + 12;
        int full = panelWidth - 24;
        int half = (full - 4) / 2;
        var settings = SprintBridge.settings();
        addDrawableChild(new SettingSlider(x, top + 50, half, SprintBridge.MAX_MOMENTUM, settings.momentum(),
                "Momentum", level -> level + " / " + SprintBridge.MAX_MOMENTUM,
                level -> SprintBridge.adjustMomentum(level - SprintBridge.settings().momentum())));
        int step = SprintBridge.PAUSE_STEP_MS;
        var delay = new SettingSlider(x + half + 4, top + 50, half, SprintBridge.MAX_PAUSE_MS / step,
                settings.pauseMs() / step, "Turn delay", level -> "+" + level * step + " ms",
                level -> SprintBridge.adjustForwardPause(level * step - SprintBridge.settings().pauseMs()));
        delay.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable("sprintbridge.turn_delay.hint")));
        addDrawableChild(delay);
        option(x, top + 81, half, () -> "Shape: " + (SprintBridge.settings().twoSupports() ? "Two supports" : "Classic"),
                SprintBridge::toggleSpeedStyle);
        option(x + half + 4, top + 81, half, () -> "Place turn: " + (SprintBridge.settings().turnRight() ? "Right" : "Left"),
                SprintBridge::toggleTurnDirection);
        option(x, top + 104, full, () -> Text.translatable(
                        "sprintbridge.opener." + SprintBridge.settings().opener().preference).getString(),
                SprintBridge::toggleOpeningStyle);
        option(x, top + 127, half, () -> "Random shapes: " + (SprintBridge.settings().randomShapes() ? "50/50" : "Off"),
                SprintBridge::toggleRandomShape);
        option(x + half + 4, top + 127, half, () -> Text.translatable(SprintBridge.settings().queueNextTick()
                        ? "sprintbridge.use.next_tick" : "sprintbridge.use.standard").getString(), SprintBridge::toggleUseTiming);
        option(x, top + 150, full, () -> Text.translatable(SprintBridge.settings().autoFive()
                        ? "sprintbridge.auto_five.on" : "sprintbridge.auto_five.off").getString(), SprintBridge::toggleAutoFive);
        option(x, top + 189, full, () -> Text.translatable("gui.done").getString(), this::close);
    }

    private void option(int x, int y, int width, Supplier<String> label, Runnable change) {
        addDrawableChild(new PressableWidget(x, y, width, 20, lettering(label.get())) {
            @Override public void onPress(AbstractInput input) {
                change.run();
                setMessage(lettering(label.get()));
            }

            @Override protected void drawIcon(DrawContext ctx, int mouseX, int mouseY, float delta) {
                boolean highlight = isHovered() || isFocused();
                MenuArt.rounded(ctx, getX(), getY(), getWidth(), getHeight(), 4, highlight ? 0xffeeeeee : 0xff47494c);
                MenuArt.rounded(ctx, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, 3, highlight ? 0xff292a2d : 0xff191a1c);
                Text text = getMessage();
                SpeedTellyScreen.this.drawLabel(ctx, text, getX() + (getWidth() - labelWidth(text)) / 2, getY() + 6, 0xffeeeeee);
            }

            @Override protected void appendClickableNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder builder) {
                appendDefaultNarrations(builder);
            }
        });
    }

    private static Text lettering(String value) {
        return Text.literal(value).styled(style -> style.withFont(FONT));
    }

    private final class SettingSlider extends SliderWidget {
        private final int maximum;
        private final String name;
        private final IntFunction<String> label;
        private final IntConsumer save;
        private double displayedValue;
        private long lastFrame;

        SettingSlider(int x, int y, int width, int maximum, int selected, String name, IntFunction<String> label, IntConsumer save) {
            super(x, y, width, 20, lettering(name + " " + label.apply(selected)), (double) selected / maximum);
            this.maximum = maximum;
            this.name = name;
            this.label = label;
            this.save = save;
        }

        @Override public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), width = getWidth();
            boolean highlight = isHovered() || isFocused();
            drawLabel(ctx, lettering(name), x, y, 0xffeeeeee);
            Text amount = lettering(label.apply(selected()));
            drawLabel(ctx, amount, x + width - labelWidth(amount), y, 0xffdddddd);
            long now = System.nanoTime();
            double elapsed = (now - lastFrame) / 1_000_000_000.0;
            displayedValue = lastFrame == 0 ? value : value + (displayedValue - value) * Math.exp(-elapsed * 42);
            lastFrame = now;
            float thumb = x + 4 + (float)((width - 8) * displayedValue);
            MenuArt.rounded(ctx, x + 3, y + 15, width - 6, 3, 1, highlight ? 0xff76787b : 0xff47494c);
            ctx.fill(x + 3, y + 15, Math.round(thumb), y + 18, 0xffcccccc);
            MenuArt.knob(ctx, thumb, y + 11, highlight ? 0xffffffff : 0xffe1e2e3);
            if (isFocused()) ctx.fill(x, y + 22, x + width, y + 23, 0xff777777);
        }

        @Override public boolean keyPressed(KeyInput input) {
            if (input.key() == GLFW.GLFW_KEY_LEFT || input.key() == GLFW.GLFW_KEY_RIGHT) {
                int next = selected() + (input.key() == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
                setValue(Math.clamp(next, 0, maximum) / (double) maximum);
                return true;
            }
            return super.keyPressed(input);
        }

        private int selected() { return (int) Math.round(value * maximum); }

        @Override protected void updateMessage() { setMessage(lettering(name + " " + label.apply(selected()))); }

        @Override protected void applyValue() { save.accept(selected()); }
    }

    @Override
    public void close() { client.setScreen(parent); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MenuArt.rounded(context, left, top, panelWidth, PANEL_HEIGHT, 9, 0xfff4f4f4);
        MenuArt.rounded(context, left + 1, top + 1, panelWidth - 2, PANEL_HEIGHT - 2, 8, 0xff080808);
        centered(context, Text.literal("By DanielAtias").styled(s -> s.withFont(HEADING)), top + 11, 0xffffffff);
        centered(context, lettering("Speed Telly Mod"), top + 30, 0xffcccccc);
        centered(context, lettering("Last speed: " + SprintBridge.lastSpeed()), top + 175, 0xffdddddd);
        super.render(context, mouseX, mouseY, delta);
    }

    private void centered(DrawContext ctx, Text text, int y, int color) {
        drawLabel(ctx, text, (width - labelWidth(text)) / 2, y, color);
    }

    private int labelWidth(Text text) {
        int width = MenuArt.width(text.getString());
        return width < 0 ? textRenderer.getWidth(text) : width;
    }

    private void drawLabel(DrawContext ctx, Text text, int x, int y, int color) {
        if (!MenuArt.label(ctx, text.getString(), x, y, color)) ctx.drawText(textRenderer, text, x, y, color, false);
    }
}

