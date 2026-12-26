package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Settings and input capture for the configurable input repeater. */
public final class InputRepeaterSettingsScreen extends HelperScreen {
    private final Screen parent;
    private boolean captureKeyboard;
    private boolean captureMouse;

    public InputRepeaterSettingsScreen(Screen parent) {
        super(Component.literal("Input Repeater"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        int top = height / 2 - 100;
        addRenderableWidget(Button.builder(Component.literal("Capture keyboard key"), button -> {
            captureKeyboard = true;
            captureMouse = false;
        }).bounds(center - 100, top + 50, 200, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Capture mouse button"), button -> {
            captureKeyboard = false;
            captureMouse = true;
        }).bounds(center - 100, top + 78, 200, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−"), button -> {
            InputRepeater.adjustRate(-1);
            refresh();
        }).bounds(center - 100, top + 108, 32, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), button -> {
            InputRepeater.adjustRate(1);
            refresh();
        }).bounds(center + 68, top + 108, 32, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(center - 46, top + 178, 92, 20).build());
    }

    private void refresh() {
        Minecraft.getInstance().setScreen(new InputRepeaterSettingsScreen(parent));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (captureKeyboard) {
            captureKeyboard = false;
            if (!InputRepeater.setInput(false, keyCode)) {
                ClientMessages.send(Minecraft.getInstance(), "Choose a different key from the Input Repeater toggle.");
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (captureMouse) {
            captureMouse = false;
            if (!InputRepeater.setInput(true, button)) {
                ClientMessages.send(Minecraft.getInstance(), "Choose a different mouse button from the Input Repeater toggle.");
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int top = height / 2 - 100;
        int left = center - 120;
        graphics.fill(left, top, left + 240, top + 208, 0xD9081828);
        graphics.fill(left + 2, top + 2, left + 238, top + 25, 0xE0103550);
        graphics.fill(left, top, left + 240, top + 1, 0xFF32DFFF);
        graphics.fill(left, top + 207, left + 240, top + 208, 0xFF32DFFF);
        graphics.fill(left, top, left + 1, top + 208, 0xFF32DFFF);
        graphics.fill(left + 239, top, left + 240, top + 208, 0xFF32DFFF);
        graphics.drawCenteredString(font, "INPUT REPEATER", center, top + 9, 0xFFE5F9FF);
        graphics.drawCenteredString(font, "Repeated input: " + InputRepeater.inputLabel(), center, top + 36, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Presses / seconds: " + InputRepeater.rateLabel(), center, top + 111, 0xFF83EFFF);
        String prompt = captureKeyboard ? "Press any keyboard key..."
            : captureMouse ? "Click any mouse button..." : "Toggle key: Options → Controls → Tensura Helper";
        graphics.drawCenteredString(font, prompt, center, top + 153, 0xFFFFD479);
        graphics.drawCenteredString(font, "Repeating pauses while a menu is open.", center, top + 166, 0xFFA8C9D8);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
