package dev.sprintbridge.client;

import java.io.IOException;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

final class OffsetScreen extends Screen implements OffsetLayout.View {
    private final Screen parent;
    private final OffsetEditor editor = new OffsetEditor();
    private int x, y, w, step;
    OffsetScreen(Screen parent) { super(Text.literal("Offsets")); this.parent=parent; }
    @Override protected void init() {
        w=Math.min(320,width-18); step=Math.min(22,(height-44)/9);
        x=(width-w)/2; y=(height-9*step)/2;
        OffsetLayout.build(editor,this,w);
    }
    @Override public void button(int dx,int row,int span,String label,OffsetLayout.Action action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label,span-8)),b->{
            try { action.run(); } catch (IOException | SecurityException ex) { editor.status="Error: "+ex.getMessage(); }
            if (client.currentScreen==this) clearAndInit();
        }).dimensions(x+dx,y+row*step,span,step-2).build());
    }
    @Override public void slider(int row,OffsetEditor.Knob axis) {
        addDrawableChild(new SliderWidget(x,y+row*step,w,step-2,Text.literal(axis.caption(axis.get())),(axis.get()-axis.min)/(double)(axis.max-axis.min)) {
            @Override protected void updateMessage() { setMessage(Text.literal(axis.caption(axis.min+(int)Math.round((axis.max-axis.min)*value)))); }
            @Override protected void applyValue() { axis.set(axis.min+(int)Math.round((axis.max-axis.min)*value)); }
            @Override public boolean keyPressed(KeyInput key) {
                int code = key.key();
                int digit = code >= 48 && code <= 57 ? code - 48 : code >= 320 && code <= 329 ? code - 320 : -1;
                if ((code == 46 || code == 330) && editor.decimalPoint(axis)) return true;
                if(digit >= 0) {
                    setValue((editor.typeDigit(axis,digit)-axis.min)/(double)(axis.max-axis.min));
                    return true;
                }
                if(key.key()==263 || key.key()==262) { setValue((Math.clamp(axis.get()+(key.key()==262?1:-1),axis.min,axis.max)-axis.min)/(double)(axis.max-axis.min));return true; }
                return super.keyPressed(key);
            }
        });
    }
    @Override public void render(DrawContext ctx,int mx,int my,float dt) {
        MenuArt.rounded(ctx,x-5,y-17,w+10,step*9+36,5,0xff17171a);
        String title=editor.browsing?"Import · "+(editor.folder==null?"Drives":editor.folder):"Offsets · "+(editor.draft.center?"Center":"Side")+" · Click a slider to type";
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(title,w),width/2,y-13,0xffffffff);
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(editor.status,w),width/2,y+9*step+3,0xffdddddd);
        super.render(ctx,mx,my,dt);
    }
    @Override public void close() { client.setScreen(parent); }
}
