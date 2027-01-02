package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class ChestCollectorScreen extends HelperScreen {
    private final Screen parent;

    public ChestCollectorScreen(Screen parent) {
        super(Component.literal("Chest Collector"));
        this.parent = parent;
    }

    @Override
    public void tick() {
        if (!DungeonAccess.active(Minecraft.getInstance())) onClose();
        else super.tick();
    }

    @Override
    protected void init() {
        int x = width / 2;
        int y = height / 2;
        addRenderableWidget(Button.builder(Component.literal(toggleLabel()), button -> {
            ChestCollector.toggle(Minecraft.getInstance());
            button.setMessage(Component.literal(toggleLabel()));
        }).bounds(x - 90, y - 45, 180, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−"), button -> changeRange(-0.5))
            .bounds(x - 90, y + 1, 26, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), button -> changeRange(0.5))
            .bounds(x + 64, y + 1, 26, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Max range"), button -> ChestCollector.useMaxRange())
            .bounds(x - 90, y + 27, 180, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> onClose())
            .bounds(x - 90, y + 55, 180, 20).build());
    }

    private static String toggleLabel() {
        return "Chest Collector: " + (ChestCollector.enabled() ? "ON" : "OFF");
    }

    private static void changeRange(double delta) {
        ChestCollector.changeRange(Minecraft.getInstance(), delta);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = width / 2;
        int y = height / 2;
        graphics.fill(x - 108, y - 78, x + 108, y + 87, 0xE8081828);
        graphics.fill(x - 108, y - 78, x + 108, y - 77, 0xFF32DFFF);
        graphics.fill(x - 108, y + 86, x + 108, y + 87, 0xFF32DFFF);
        graphics.drawCenteredString(font, "CHEST COLLECTOR", x, y - 67, 0xFFE5F9FF);
        Minecraft minecraft = Minecraft.getInstance();
        String range = String.format(Locale.ROOT, "%.1f / %.1f", ChestCollector.range(minecraft), ChestCollector.maxRange(minecraft));
        graphics.drawCenteredString(font, "Range  " + range, x, y - 16, 0xFF85E8F7);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
