package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Local fallback shown when a public skill wiki page is unavailable. */
public final class SkillDetailsFallbackScreen extends HelperScreen {
    private final Screen parent;
    private final SkillToggleApi.SkillInfo skill;
    private final String status;

    public SkillDetailsFallbackScreen(Screen parent, SkillToggleApi.SkillInfo skill, String status) {
        super(Component.literal(skill.label()));
        this.parent = parent;
        this.skill = skill;
        this.status = status;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int panelWidth = Math.min(420, width - 32);
        int x = (width - panelWidth) / 2;
        int y = height / 2 - 90;
        graphics.fill(x, y, x + panelWidth, y + 180, 0xF0081828);
        graphics.fill(x, y, x + panelWidth, y + 2, 0xFF32DFFF);
        graphics.fill(x, y + 179, x + panelWidth, y + 180, 0xFF32DFFF);
        graphics.fill(x, y, x + 1, y + 180, 0xFF32DFFF);
        graphics.fill(x + panelWidth - 1, y, x + panelWidth, y + 180, 0xFF32DFFF);
        graphics.drawCenteredString(font, skill.label(), width / 2, y + 12, 0xFFE5F9FF);
        graphics.drawCenteredString(font, status, width / 2, y + 34, 0xFF9BEFFF);
        String description = skill.description().isBlank()
            ? "The game does not provide a description for this skill."
            : skill.description();
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(description), panelWidth - 28);
        int textY = y + 58;
        for (int i = 0; i < Math.min(lines.size(), 7); i++) {
            graphics.drawString(font, lines.get(i), x + 14, textY + i * 13, 0xFFE5F9FF, false);
        }
        graphics.drawCenteredString(font, "Press Esc to return", width / 2, y + 160, 0xFF85E8F7);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
