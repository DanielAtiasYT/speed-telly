package dev.sprintbridge.client;

import java.io.IOException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

final class PresetScreen extends Screen {
    private final Screen parent;
    private PresetBook book;
    private String selection, status = "";
    private TextFieldWidget name;
    private ButtonWidget selected, save, load, rename;
    private int mid, top;

    PresetScreen(Screen parent) {
        super(Text.literal("Speed Telly presets"));
        this.parent = parent;
        try {
            book = new PresetBook(FabricLoader.getInstance().getConfigDir().resolve("speed-telly-presets.json"));
            if (!book.names().isEmpty()) selection = book.names().getFirst();
        } catch (IOException e) {
            status = "Could not read the preset file";
            com.mojang.logging.LogUtils.getLogger().warn(status, e);
        }
    }

    @Override protected void init() {
        mid = width / 2;
        top = height / 2 - 91;
        int left = mid - 117;
        selected = button(left, 28, 234, "", () -> {
            var names = book.names();
            selection = names.get((names.indexOf(selection) + 1) % names.size());
            name.setText(selection);
            status = "";
            refresh();
        });
        name = addDrawableChild(new TextFieldWidget(textRenderer, left, top + 70, 234, 20, Text.literal("Preset name")));
        name.setMaxLength(40);
        name.setText(selection == null ? "" : selection);
        save = button(left, 97, 76, "Save new", () -> edit(false));
        rename = button(left + 79, 97, 76, "Rename", () -> edit(true));
        load = button(left + 158, 97, 76, "Load", () -> { SprintBridge.applyPreset(book.get(selection)); close(); });
        button(left, 145, 234, "Done", this::close);
        name.setChangedListener(s -> refresh());
        refresh();
    }

    private ButtonWidget button(int x, int y, int w, String text, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x, top + y, w, 20).build());
    }

    private void refresh() {
        selected.active = book != null && !book.names().isEmpty();
        selected.setMessage(Text.literal(selection == null ? "No saved presets" : "Selected: " + selection));
        String input = name.getText().strip();
        boolean valid = book != null && PresetBook.validName(input);
        boolean same = input.equals(selection);
        save.setMessage(Text.literal(same ? "Update" : "Save new"));
        save.active = valid && (same || book.get(input) == null);
        rename.active = valid && selection != null && book.get(input) == null;
        load.active = selection != null;
    }

    private void edit(boolean changeName) {
        String input = name.getText().strip();
        try {
            if (changeName) book.rename(selection, input);
            else book.save(input, SprintBridge.presetSnapshot());
            selection = input;
            status = changeName ? "Renamed" : "Saved";
        } catch (IOException e) {
            status = "Could not save presets";
            com.mojang.logging.LogUtils.getLogger().warn(status, e);
        }
        refresh();
    }

    @Override public void close() { client.setScreen(parent); }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        MenuArt.rounded(ctx, mid - 128, top, 256, 177, 8, 0xffeeeeee);
        MenuArt.rounded(ctx, mid - 127, top + 1, 254, 175, 7, 0xff111214);
        ctx.drawCenteredTextWithShadow(textRenderer, title, mid, top + 10, 0xffffffff);
        ctx.drawText(textRenderer, "Preset name", mid - 117, top + 56, 0xffeeeeee, false);
        ctx.drawCenteredTextWithShadow(textRenderer, status, mid, top + 127, 0xffdddddd);
        super.render(ctx, mx, my, delta);
    }
}
