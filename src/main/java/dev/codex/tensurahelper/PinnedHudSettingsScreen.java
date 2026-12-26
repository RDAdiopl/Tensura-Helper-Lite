package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Small client-side controls for sizing and fading the pinned prestige HUD. */
public final class PinnedHudSettingsScreen extends HelperScreen {
    private final Screen parent;

    public PinnedHudSettingsScreen(Screen parent) {
        super(Component.literal("Pinned HUD Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        addAdjustRow(center, 54, "Width", -10, 160, 310,
            () -> ModuleSettings.pinnedHudWidth, value -> ModuleSettings.pinnedHudWidth = value);
        addAdjustRow(center, 88, "Quest row height", -1, 18, 26,
            () -> ModuleSettings.pinnedHudRowHeight, value -> ModuleSettings.pinnedHudRowHeight = value);
        addAdjustRow(center, 122, "UI opacity", -10, 20, 100,
            () -> ModuleSettings.pinnedHudOpacity, value -> ModuleSettings.pinnedHudOpacity = value);
        addAdjustRow(center, 156, "Scale", -5, 50, 150,
            () -> ModuleSettings.pinnedHudScale, value -> ModuleSettings.pinnedHudScale = value);
        addRenderableWidget(Button.builder(Component.literal("Reset"), button -> {
            ModuleSettings.pinnedHudWidth = 220;
            ModuleSettings.pinnedHudRowHeight = 20;
            ModuleSettings.pinnedHudOpacity = 75;
            ModuleSettings.pinnedHudScale = 100;
            saveAndRefresh();
        }).bounds(center - 104, height - 34, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(center + 8, height - 34, 96, 20).build());
    }

    private void addAdjustRow(int center, int y, String label, int step, int min, int max,
                              IntGetter getter, IntSetter setter) {
        addRenderableWidget(Button.builder(Component.literal("-"), button -> {
            setter.set(Math.max(min, getter.get() + step));
            saveAndRefresh();
        }).bounds(center - 116, y, 34, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), button -> {
            setter.set(Math.min(max, getter.get() - step));
            saveAndRefresh();
        }).bounds(center + 82, y, 34, 20).build());
    }

    private void saveAndRefresh() {
        ModuleSettings.save();
        Minecraft.getInstance().setScreen(new PinnedHudSettingsScreen(parent));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 22, 0xFFE5F9FF);
        int center = width / 2;
        graphics.drawCenteredString(font, "Width: " + ModuleSettings.pinnedHudWidth, center, 60, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Quest row height: " + ModuleSettings.pinnedHudRowHeight, center, 94, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "UI opacity: " + ModuleSettings.pinnedHudOpacity + "%", center, 128, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Scale: " + ModuleSettings.pinnedHudScale + "%", center, 162, 0xFFFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        ModuleSettings.save();
        Minecraft.getInstance().setScreen(parent);
    }

    @FunctionalInterface private interface IntGetter { int get(); }
    @FunctionalInterface private interface IntSetter { void set(int value); }
}
