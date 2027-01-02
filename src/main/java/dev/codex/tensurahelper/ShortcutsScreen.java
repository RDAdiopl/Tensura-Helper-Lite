package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Edit inventory pins. Positions are percentages of the available screen space. */
public final class ShortcutsScreen extends HelperScreen {
    private final Screen parent;
    private int selected = -1, actionIndex, offset;
    private EditBox name, xField, yField, sizeField, widthField;
    private String[] draft;
    private int left, top, rows;

    public ShortcutsScreen(Screen parent) { super(Component.literal("Shortcuts")); this.parent = parent; }

    private void rebuild() { clearWidgets(); init(); }
    private Button button(String text, int x, int y, int w, Runnable action) {
        Button b = Button.builder(Component.literal(text), ignored -> action.run()).bounds(x, y, w, 20).build();
        addRenderableWidget(b);
        return b;
    }
    private EditBox field(String value, int x, int y, int w, int max) {
        EditBox b = new EditBox(font, x, y, w, 20, Component.literal("Value"));
        b.setMaxLength(max); b.setValue(value); addRenderableWidget(b); return b;
    }
    private void select(int index) {
        selected = index;
        if (index >= 0) actionIndex = InventoryShortcuts.pins.get(index).action().ordinal();
        rebuild();
    }
    @Override protected void init() {
        left = Math.max(4, width / 2 - 174);
        top = Math.max(4, height / 2 - 120);
        rows = Math.max(1, Math.min(7, (height - 75) / 22));
        if (selected >= InventoryShortcuts.pins.size()) selected = -1;
        for (int i = offset; i < Math.min(offset + rows, InventoryShortcuts.pins.size()); i++) {
            int index = i;
            var pin = InventoryShortcuts.pins.get(i);
            button((i == selected ? "> " : "") + pin.name(), left, top + 32 + (i - offset) * 22, 126,
                () -> select(index));
        }
        int rx = left + 140, rw = Math.min(208, width - rx - 5);
        var pin = selected < 0 ? null : InventoryShortcuts.pins.get(selected);
        button("<", rx, top + 32, 24, () -> changeAction(-1));
        button(HelperAction.values()[actionIndex].label, rx + 26, top + 32, rw - 52, this::chooseAction);
        button(">", rx + rw - 24, top + 32, 24, () -> changeAction(1));
        name = field(pin == null ? "" : pin.name(), rx, top + 60, rw, 24);
        int fieldWidth = (rw - 12) / 4;
        xField = field(positionText(pin == null ? 5000 : pin.x()), rx, top + 91, fieldWidth, 6);
        yField = field(positionText(pin == null ? 5000 : pin.y()), rx + fieldWidth + 4, top + 91, fieldWidth, 6);
        sizeField = field(pin == null ? "100" : "" + pin.size(), rx + 2 * (fieldWidth + 4), top + 91, fieldWidth, 3);
        widthField = field(pin == null ? "90" : "" + pin.width(), rx + 3 * (fieldWidth + 4), top + 91, fieldWidth, 3);
        if (draft != null) {
            name.setValue(draft[0]); xField.setValue(draft[1]); yField.setValue(draft[2]); sizeField.setValue(draft[3]);
            widthField.setValue(draft[4]);
            draft = null;
        }
        Button position = button("Edit Position", rx, top + 119, rw, this::editPosition);
        position.active = Minecraft.getInstance().player != null;
        button(pin == null ? "Create pin" : "Save changes", rx, top + 145, rw, this::save);
        button("New", left, top + 190, 60, () -> select(-1));
        Button remove = button("Remove", left + 64, top + 190, 62, () -> {
            if (selected < 0) return;
            InventoryShortcuts.pins.remove(selected); ModuleSettings.save();
            offset = Math.min(offset, Math.max(0, InventoryShortcuts.pins.size() - rows)); select(-1);
        });
        remove.active = selected >= 0;
        button("Back", rx, top + 190, rw, this::onClose);
    }
    private void chooseAction() {
        rememberDraft();
        Minecraft.getInstance().setScreen(new ShortcutActionScreen(this));
    }
    private void rememberDraft() {
        draft = new String[] { name.getValue(), xField.getValue(), yField.getValue(), sizeField.getValue(), widthField.getValue() };
    }
    private static String positionText(int value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value / 100.0);
    }
    private static int positionValue(EditBox field, int fallback) {
        try {
            double value = Double.parseDouble(field.getValue());
            return Double.isFinite(value) ? Math.max(0, Math.min(10000, (int) Math.round(value * 100))) : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }
    private void editPosition() {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        rememberDraft();
        var pin = new InventoryShortcuts.Pin(HelperAction.values()[actionIndex],
            name.getValue().isBlank() ? HelperAction.values()[actionIndex].label : name.getValue(),
            positionValue(xField, 5000), positionValue(yField, 5000), number(sizeField, 100, 50, 200),
            number(widthField, 90, 24, 300));
        mc.setScreen(new ShortcutPositionScreen(this, mc.player, pin, selected));
    }
    void finishPosition(int x, int y) {
        if (draft != null) {
            draft[1] = positionText(x);
            draft[2] = positionText(y);
        }
        Minecraft.getInstance().setScreen(this);
    }
    void choose(HelperAction action) {
        actionIndex = action.ordinal();
        Minecraft.getInstance().setScreen(this);
    }
    private void changeAction(int delta) {
        actionIndex = Math.floorMod(actionIndex + delta, HelperAction.values().length);
        rememberDraft();
        rebuild();
    }
    private int number(EditBox field, int fallback, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(field.getValue()))); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    private void save() {
        HelperAction action = HelperAction.values()[actionIndex];
        String label = name.getValue().isBlank() ? action.label : name.getValue().trim();
        var pin = new InventoryShortcuts.Pin(action, label, positionValue(xField, 5000),
            positionValue(yField, 5000), number(sizeField, 100, 50, 200), number(widthField, 90, 24, 300));
        if (selected < 0) {
            InventoryShortcuts.pins.add(pin); selected = InventoryShortcuts.pins.size() - 1;
        } else InventoryShortcuts.pins.set(selected, pin);
        offset = Math.max(0, selected - rows + 1);
        ModuleSettings.save(); rebuild();
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= left && x <= left + 126 && dy != 0) {
            offset = Math.max(0, Math.min(Math.max(0, InventoryShortcuts.pins.size() - rows), offset + (dy < 0 ? 1 : -1)));
            rebuild(); return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g, mx, my, partial);
        g.fill(left - 8, top, left + 356, top + 218, 0xEF081828);
        g.drawCenteredString(font, "SHORTCUTS", width / 2, top + 10, 0xFF83DFF0);
        g.drawString(font, "Name", left + 140, top + 51, 0xFF83DFF0);
        int rx = left + 140, rw = Math.min(208, width - rx - 5), step = (rw - 12) / 4 + 4;
        for (int i = 0; i < 4; i++) g.drawString(font, new String[]{"X %", "Y %", "H %", "Width"}[i],
            rx + i * step, top + 82, 0xFF83DFF0);
        super.render(g, mx, my, partial);
    }
    @Override public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
