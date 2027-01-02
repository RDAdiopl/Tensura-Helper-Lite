package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

/** Scrollable settings rows with optional increment and decrement controls. */
abstract class OptionsScreen extends HelperScreen {
    protected record Row(Supplier<String> label, Runnable action, Runnable minus, Runnable plus, BooleanSupplier available) {}
    protected final Screen parent;
    protected final List<Row> options = new ArrayList<>();
    private int offset, left, top, count;
    OptionsScreen(String title, Screen parent) { super(Component.literal(title)); this.parent = parent; }
    protected abstract void configure();
    protected String warning() { return ""; }
    protected void option(Supplier<String> label, Runnable action) { options.add(new Row(label, action, null, null, () -> true)); }
    protected void restrictedOption(Supplier<String> label, Runnable action, BooleanSupplier available) {
        options.add(new Row(label, action, null, null, available));
    }
    protected void number(Supplier<String> label, Runnable minus, Runnable plus) { options.add(new Row(label, null, minus, plus, () -> true)); }
    protected static String state(boolean value) { return value ? "ON" : "OFF"; }
    protected void saveRefresh() { ModuleSettings.save(); clearWidgets(); init(); }
    private Button button(String text, int x, int y, int w, Runnable run) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> { run.run(); saveRefresh(); })
            .bounds(x, y, w, 20).build());
    }
    @Override protected void init() {
        options.clear(); configure();
        count = Math.max(1, Math.min(7, (height - 85) / 23));
        left = width / 2 - 110; top = Math.max(2, (height - (count * 23 + 65)) / 2);
        offset = Math.min(offset, Math.max(0, options.size() - count));
        for (int i = offset; i < Math.min(options.size(), offset + count); i++) {
            Row row = options.get(i); int y = top + 28 + (i - offset) * 23;
            if (row.action() != null) button(row.label().get(), left, y, 220, row.action()).active = row.available().getAsBoolean();
            else {
                button("-", left, y, 24, row.minus());
                button(row.label().get(), left + 27, y, 166, () -> {});
                button("+", left + 196, y, 24, row.plus());
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
            .bounds(left + 65, top + 32 + count * 23, 90, 20).build());
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy != 0) {
            offset = Math.max(0, Math.min(Math.max(0, options.size() - count), offset + (dy < 0 ? 1 : -1)));
            clearWidgets(); init(); return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g, mx, my, partial);
        int bottom = top + 57 + count * 23;
        g.fill(left - 8, top, left + 228, bottom, 0xEF081828);
        g.fill(left - 8, top, left + 228, top + 2, 0xFF32DFFF);
        g.drawCenteredString(font, getTitle(), width / 2, top + 9, 0xFF83DFF0);
        super.render(g, mx, my, partial);
        if (!warning().isEmpty()) g.drawCenteredString(font, warning(), width / 2, bottom + 3, 0xFFFFAA55);
    }
    @Override public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
