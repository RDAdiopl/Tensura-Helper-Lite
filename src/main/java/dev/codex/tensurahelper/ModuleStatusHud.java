package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Small active-module indicators positioned above the hotbar. */
public final class ModuleStatusHud {
    private ModuleStatusHud() {}

    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || minecraft.options.hideGui) return;

        int center = minecraft.getWindow().getGuiScaledWidth() / 2;
        int y = minecraft.getWindow().getGuiScaledHeight() - 69;
        GuiGraphics graphics = event.getGuiGraphics();
        if (ModuleSettings.massNaming) {
            drawIcon(graphics, minecraft, center + 82, y, new ItemStack(Items.NAME_TAG), 0xFFFFC84A);
        }
        if (InputRepeater.isActive()) {
            drawIcon(graphics, minecraft, center + 118, y, new ItemStack(Items.CLOCK), 0xFF42E8FF);
        }

        if (SkillInputToggles.hasConfiguredToggleActive()) {
            drawIcon(graphics, minecraft, center + 46, y, new ItemStack(Items.LEVER), 0xFFFFA74A);
        }
    }

    private static void drawIcon(GuiGraphics graphics, Minecraft minecraft, int x, int y,
                                 ItemStack icon, int borderColor) {
        graphics.fill(x, y, x + 20, y + 20, 0xB0101824);
        graphics.fill(x, y, x + 20, y + 1, borderColor);
        graphics.fill(x, y + 19, x + 20, y + 20, borderColor);
        graphics.fill(x, y + 1, x + 1, y + 19, borderColor);
        graphics.fill(x + 19, y + 1, x + 20, y + 19, borderColor);
        graphics.renderItem(icon, x + 2, y + 2);
    }
}
