package dev.sprintbridge.client;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.HashMap;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;

final class MenuArt {
    private static final Identifier TEXT = Identifier.of("sprintbridge", "textures/gui/labels.png");
    private static final Identifier CIRCLE = Identifier.of("sprintbridge", "textures/gui/circle.png");
    private record Region(int x, int y, int w, int h) {}
    private static final Map<String, Region> LABELS = new HashMap<>();
    private static final int HEIGHT;
    static {
        try (var reader = new BufferedReader(new InputStreamReader(
                MenuArt.class.getResourceAsStream("/assets/sprintbridge/textures/gui/labels.txt"), StandardCharsets.UTF_8))) {
            HEIGHT = Integer.parseInt(reader.readLine());
            String line;
            while ((line = reader.readLine()) != null) {
                String[] p = line.split(" ", 5);
                LABELS.put(p[4], new Region(Integer.parseInt(p[0]), Integer.parseInt(p[1]),
                        Integer.parseInt(p[2]), Integer.parseInt(p[3])));
            }
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    static int width(String text) {
        Region r = LABELS.get(text);
        return r == null ? -1 : r.w / 4;
    }

    static boolean label(DrawContext ctx, String text, int x, int y, int color) {
        Region r = LABELS.get(text);
        if (r == null) return false;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEXT, x, y - 2, r.x, r.y, r.w / 4, r.h / 4,
                r.w, r.h, 2048, HEIGHT, color);
        return true;
    }

    static void rounded(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) { ctx.fill(x, y, x + w, y + h, color); return; }
        ctx.fill(x + r, y, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + r, y + h - r, color);
        ctx.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < 4; i++) {
            boolean right = (i & 1) != 0, bottom = (i & 2) != 0;
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, CIRCLE, right ? x + w - r : x, bottom ? y + h - r : y,
                    right ? 64 : 0, bottom ? 64 : 0, r, r, 64, 64, 128, 128, color);
        }
    }

    static void knob(DrawContext ctx, float center, int top, int color) {
        var matrices = ctx.getMatrices();
        matrices.pushMatrix();
        matrices.translate(center - 5, top);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, CIRCLE, 0, 0, 0, 0, 10, 10, 128, 128, 128, 128, color);
        matrices.popMatrix();
    }
}
