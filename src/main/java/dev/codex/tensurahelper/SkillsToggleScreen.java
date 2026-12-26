package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;

/** Configure normal and held-toggle input independently for each skill mode. */
public final class SkillsToggleScreen extends HelperScreen {
    private static final int ROW = 22;
    private final Screen parent;
    private final List<SkillToggleApi.SkillInfo> catalog;
    private final Map<String, List<SkillToggleRules.Mode>> modeCache = new HashMap<>();
    private int indexed;
    private List<SkillToggleRules.Mode> modes = List.of();
    private SkillToggleApi.SkillInfo selected;
    private EditBox search;
    private int x, y, w, h, split, listY, bottom, skillScroll, modeScroll;

    public SkillsToggleScreen(Screen parent) {
        super(Component.literal("Skills Toggle"));
        this.parent = parent;
        catalog = SkillToggleApi.catalog(Minecraft.getInstance().player);
    }

    @Override
    protected void init() {
        w = Math.min(780, width - 16);
        h = height - 16;
        x = (width - w) / 2;
        y = 8;
        split = x + w * 46 / 100;
        listY = y + 72;
        bottom = y + h - 32;
        search = new EditBox(font, x + 12, y + 34, split - x - 24, 20, Component.literal("Search skills"));
        search.setHint(Component.literal("Search skills..."));
        search.setMaxLength(100);
        search.setResponder(value -> skillScroll = 0);
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> onClose())
            .bounds(x + w - 76, y + h - 25, 64, 18).build());
    }

    private List<SkillToggleApi.SkillInfo> filtered() {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        return catalog.stream().filter(skill -> query.isEmpty() || skill.label().toLowerCase(Locale.ROOT).contains(query)
            || skill.id().toLowerCase(Locale.ROOT).contains(query)
            || modeCache.getOrDefault(skill.id(), List.of()).stream()
                .anyMatch(mode -> mode.name().toLowerCase(Locale.ROOT).contains(query))).toList();
    }

    @Override
    public void tick() {
        super.tick();
        if (search == null || search.getValue().trim().length() < 2) return;
        for (int i = 0; i < 12 && indexed < catalog.size(); i++) {
            String id = catalog.get(indexed++).id();
            modeCache.computeIfAbsent(id, key -> SkillToggleRules.modes(Minecraft.getInstance().player, key));
        }
    }

    private int rows() { return Math.max(1, (bottom - listY) / ROW); }

    private void select(SkillToggleApi.SkillInfo skill) {
        selected = skill;
        modes = modeCache.computeIfAbsent(skill.id(), key -> SkillToggleRules.modes(Minecraft.getInstance().player, key));
        modeScroll = 0;
    }

    private String fit(String text, int pixels) {
        if (font.width(text) <= pixels) return text;
        return font.plainSubstrByWidth(text, Math.max(0, pixels - font.width("…"))) + "…";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(x, y, x + w, y + h, 0xEC081828);
        g.fill(x, y, x + w, y + 2, 0xFF32DFFF);
        g.fill(x, y + h - 2, x + w, y + h, 0xFF32DFFF);
        g.fill(x, y, x + 2, y + h, 0xFF32DFFF);
        g.fill(x + w - 2, y, x + w, y + h, 0xFF32DFFF);
        g.fill(x + 2, y + 2, x + w - 2, y + 27, 0xE0103550);
        g.drawCenteredString(font, "SKILLS TOGGLE", width / 2, y + 9, 0xFFE5F9FF);
        g.drawString(font, "Skills", x + 12, listY - 13, 0xFF85E8F7, false);
        if (search != null && search.getValue().trim().length() >= 2 && indexed < catalog.size()) {
            g.drawString(font, "Searching modes...", x + 54, listY - 13, 0xFF85E8F7, false);
        }
        g.drawString(font, selected == null ? "Select a skill" : fit(selected.label() + " · Modes", x + w - split - 24),
            split + 10, listY - 13, 0xFF85E8F7, false);
        g.fill(split, listY, split + 1, bottom, 0x8032DFFF);
        var skills = filtered();
        skillScroll = Math.min(skillScroll, Math.max(0, skills.size() - rows()));
        for (int row = 0; row < rows() && skillScroll + row < skills.size(); row++) {
            var skill = skills.get(skillScroll + row);
            int ry = listY + row * ROW;
            g.fill(x + 12, ry, split - 8, ry + ROW - 2, skill.equals(selected) ? 0xB02B8C88 : 0x70101D2C);
            g.drawString(font, fit(skill.label(), split - x - 30), x + 18, ry + 6,
                skill.learned() ? 0xFFEAFBFF : 0xFF9AAAB8, false);
        }
        modeScroll = Math.min(modeScroll, Math.max(0, modes.size() - rows()));
        for (int row = 0; row < rows() && modeScroll + row < modes.size(); row++) {
            var mode = modes.get(modeScroll + row);
            int ry = listY + row * ROW;
            boolean toggle = SkillToggleRules.isToggle(selected.id(), mode.index());
            g.fill(split + 9, ry, x + w - 12, ry + ROW - 2, 0x70101D2C);
            g.drawString(font, fit(mode.name(), x + w - split - 108), split + 15, ry + 6, 0xFFEAFBFF, false);
            int bx = x + w - 88;
            g.fill(bx, ry + 2, x + w - 15, ry + ROW - 4, toggle ? 0xFF20685F : 0xFF18364A);
            g.drawCenteredString(font, toggle ? "Toggle" : "Once", bx + 36, ry + 6, toggle ? 0xFF7CFFB0 : 0xFFFFD879);
        }
        if (selected != null && modes.isEmpty()) {
            g.drawString(font, "Mode information unavailable", split + 12, listY + 5, 0xFFFFD879, false);
        }
        g.drawString(font, "Once uses normal input. Toggle stays active until pressed again.", x + 12, y + h - 20,
            0xFF85E8F7, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && my >= listY && my < bottom) {
            int row = ((int) my - listY) / ROW;
            if (mx >= x + 12 && mx < split - 8) {
                var skills = filtered();
                if (skillScroll + row < skills.size()) select(skills.get(skillScroll + row));
                return true;
            }
            if (mx >= split + 9 && mx < x + w - 12 && selected != null && modeScroll + row < modes.size()) {
                var mode = modes.get(modeScroll + row);
                SkillToggleRules.setToggle(selected.id(), mode.index(), !SkillToggleRules.isToggle(selected.id(), mode.index()));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (my >= listY && my < bottom && mx >= x && mx < x + w && dy != 0) {
            int delta = dy < 0 ? 1 : -1;
            if (mx < split) skillScroll = Math.max(0, Math.min(Math.max(0, filtered().size() - rows()), skillScroll + delta));
            else modeScroll = Math.max(0, Math.min(Math.max(0, modes.size() - rows()), modeScroll + delta));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
