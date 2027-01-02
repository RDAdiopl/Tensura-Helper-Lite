package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

/** Real inventory preview with a draggable shortcut. Inventory slots are read-only here. */
final class ShortcutPositionScreen extends InventoryScreen {
    private final ShortcutsScreen parent;
    private final InventoryShortcuts.Pin initial;
    private final int editingIndex;
    private int x, y;
    private double grabX, grabY;
    private boolean dragging;
    private Button done, cancel;

    ShortcutPositionScreen(ShortcutsScreen parent, Player player, InventoryShortcuts.Pin pin, int editingIndex) {
        super(player);
        this.parent = parent;
        this.initial = pin;
        this.editingIndex = editingIndex;
        x = pin.x(); y = pin.y();
    }

    private InventoryShortcuts.Pin preview() {
        return new InventoryShortcuts.Pin(initial.action(), initial.name(), x, y, initial.size(), initial.width());
    }

    @Override protected void init() {
        super.init();
        int cx = width / 2;
        done = addRenderableWidget(Button.builder(Component.literal("Done"), b -> parent.finishPosition(x, y))
            .bounds(cx - 82, 25, 80, 20).build());
        cancel = addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
            .bounds(cx + 2, 25, 80, 20).build());
    }

    private Button ghost(InventoryShortcuts.Pin pin) {
        return Button.builder(InventoryShortcuts.label(pin), b -> {})
            .bounds(InventoryShortcuts.pinX(pin, width), InventoryShortcuts.pinY(pin, height),
                InventoryShortcuts.pinWidth(pin, width), InventoryShortcuts.pinHeight(pin, height)).build();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        for (int i = 0; i < InventoryShortcuts.pins.size(); i++) {
            if (i != editingIndex) ghost(InventoryShortcuts.pins.get(i)).render(g, mx, my, partial);
        }
        Button pin = ghost(preview());
        pin.render(g, mx, my, partial);
        int px = pin.getX(), py = pin.getY(), w = pin.getWidth(), h = pin.getHeight();
        g.fill(px - 1, py - 1, px + w + 1, py, 0xFF55EEFF);
        g.fill(px - 1, py + h, px + w + 1, py + h + 1, 0xFF55EEFF);
        g.fill(px - 1, py, px, py + h, 0xFF55EEFF);
        g.fill(px + w, py, px + w + 1, py + h, 0xFF55EEFF);
        g.drawCenteredString(font, "Drag the highlighted shortcut", width / 2, 10, 0xFF83DFF0);
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return true;
        if (done.mouseClicked(mx, my, button) || cancel.mouseClicked(mx, my, button)) return true;
        Button pin = ghost(preview());
        if (mx >= pin.getX() && mx < pin.getX() + pin.getWidth()
            && my >= pin.getY() && my < pin.getY() + pin.getHeight()) {
            dragging = true;
            grabX = mx - pin.getX(); grabY = my - pin.getY();
        }
        return true;
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && button == 0) {
            var pin = preview();
            int rangeX = width - InventoryShortcuts.pinWidth(pin, width);
            int rangeY = height - InventoryShortcuts.pinHeight(pin, height);
            x = rangeX <= 0 ? 0 : (int) Math.round(Math.max(0, Math.min(1, (mx - grabX) / rangeX)) * 10000);
            y = rangeY <= 0 ? 0 : (int) Math.round(Math.max(0, Math.min(1, (my - grabY) / rangeY)) * 10000);
        }
        return true;
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        dragging = false; return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }
    @Override public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
