package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Manage tracked effects separately from reminder behavior. */
public final class BuffReminderScreen extends HelperScreen {
    private final Screen parent;
    private boolean tracked;
    private int scroll, left, top, panelWidth, bottom, listTop, listBottom;
    private String query = "";
    private EditBox search;
    private Button enabled, sound, screen, mode, currentTab, trackedTab;
    private List<String> rows = List.of();
    private static final int ROW = 25;

    public BuffReminderScreen(Screen parent) {
        super(Component.literal("Buff Reminder"));
        this.parent = parent;
    }
    private Button button(String text, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> {
            action.run(); ModuleSettings.save(); updateLabels();
        }).bounds(x, y, w, 20).build());
    }
    private static String on(boolean value) { return value ? "ON" : "OFF"; }
    private void updateLabels() {
        enabled.setMessage(Component.literal("Reminder: " + on(FeatureSettings.buffEnabled)));
        sound.setMessage(Component.literal("Sound: " + on(FeatureSettings.buffSound)));
        screen.setMessage(Component.literal("Screen: " + on(FeatureSettings.buffScreen)));
        mode.setMessage(Component.literal(FeatureSettings.waitAll ? "Alert when all expire" : "Alert when any expires"));
        currentTab.active = tracked;
        trackedTab.active = !tracked;
    }
    @Override protected void init() {
        panelWidth = Math.min(560, width - 12);
        left = (width - panelWidth) / 2; top = 6; bottom = height - 6;
        int pad = 12, inner = panelWidth - pad * 2, third = (inner - 8) / 3;
        enabled = button("", left + pad, top + 32, third, () -> FeatureSettings.buffEnabled = !FeatureSettings.buffEnabled);
        screen = button("", left + pad + third + 4, top + 32, third, () -> FeatureSettings.buffScreen = !FeatureSettings.buffScreen);
        sound = button("", left + pad + 2 * (third + 4), top + 32, third, () -> FeatureSettings.buffSound = !FeatureSettings.buffSound);
        mode = button("", left + pad, top + 57, inner, () -> FeatureSettings.waitAll = !FeatureSettings.waitAll);
        int half = (inner - 4) / 2;
        currentTab = button("Current effects", left + pad, top + 88, half, () -> { tracked = false; scroll = 0; });
        trackedTab = button("Tracked effects", left + pad + half + 4, top + 88, half, () -> { tracked = true; scroll = 0; });
        search = new EditBox(font, left + pad, top + 113, inner, 19, Component.literal("Search effects"));
        search.setHint(Component.literal("Search effects..."));
        search.setValue(query);
        search.setResponder(value -> { query = value; scroll = 0; });
        addRenderableWidget(search);
        listTop = top + 139; listBottom = bottom - 30;
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
            .bounds(left + panelWidth / 2 - 45, bottom - 24, 90, 20).build());
        updateLabels();
    }
    private String displayName(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        var effect = key == null ? null : BuiltInRegistries.MOB_EFFECT.getOptional(key).orElse(null);
        return effect == null ? id : Component.translatable(effect.getDescriptionId()).getString();
    }
    private int effectColor(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        var effect = key == null ? null : BuiltInRegistries.MOB_EFFECT.getOptional(key).orElse(null);
        return effect == null ? 0xFF69849A : 0xFF000000 | effect.getColor();
    }
    private void refreshRows() {
        var ids = new TreeSet<>(tracked ? FeatureSettings.buffs : BuffReminder.current(Minecraft.getInstance()));
        var filtered = new ArrayList<String>();
        String needle = query.trim().toLowerCase(Locale.ROOT);
        for (String id : ids) if (id.toLowerCase(Locale.ROOT).contains(needle)
            || displayName(id).toLowerCase(Locale.ROOT).contains(needle)) filtered.add(id);
        rows = filtered;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible())));
    }
    private int visible() { return Math.max(1, (listBottom - listTop) / ROW); }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        refreshRows();
        renderBackground(g, mx, my, partial);
        g.fill(left, top, left + panelWidth, bottom, 0xF0081828);
        g.fill(left, top, left + panelWidth, top + 2, 0xFF32DFFF);
        g.fill(left + 2, top + 2, left + panelWidth - 2, top + 25, 0xFF103550);
        g.drawCenteredString(font, "BUFF REMINDER", width / 2, top + 9, 0xFFB5F5FF);
        int listLeft = left + 12, right = left + panelWidth - 12;
        g.fill(listLeft, listTop, right, listBottom, 0xA0102030);
        if (rows.isEmpty()) g.drawCenteredString(font, tracked ? "No tracked effects" : "No active effects", width / 2,
            listTop + 10, 0xFF9AAAB8);
        for (int i = scroll; i < Math.min(rows.size(), scroll + visible()); i++) {
            String id = rows.get(i);
            int y = listTop + (i - scroll) * ROW;
            boolean selected = FeatureSettings.buffs.contains(id);
            g.fill(listLeft + 2, y + 1, right - 3, y + ROW - 1, selected ? 0xA0215753 : 0x80304758);
            g.fill(listLeft + 7, y + 6, listLeft + 19, y + 18, effectColor(id));
            String name = font.plainSubstrByWidth(displayName(id), Math.max(20, right - listLeft - 52));
            g.drawString(font, name, listLeft + 25, y + 4, 0xFFEAFBFF, false);
            g.drawString(font, font.plainSubstrByWidth(id, Math.max(20, right - listLeft - 52)),
                listLeft + 25, y + 14, 0xFF93A9B8, false);
            g.drawString(font, selected ? "−" : "+", right - 16, y + 8,
                selected ? 0xFFFFB36A : 0xFF68F28C, false);
        }
        g.drawString(font, FeatureSettings.buffs.size() + " tracked", listLeft, bottom - 19, 0xFF83DFF0, false);
        super.render(g, mx, my, partial);
    }
    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= left + 12 && mx < left + panelWidth - 12 && my >= listTop && my < listBottom) {
            refreshRows();
            int row = ((int) my - listTop) / ROW;
            int index = scroll + row;
            if (row < visible() && index < rows.size()) {
                String id = rows.get(index);
                if (!FeatureSettings.buffs.remove(id)) FeatureSettings.buffs.add(id);
                ModuleSettings.save();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (my >= listTop && my < listBottom && dy != 0) {
            scroll += dy < 0 ? 1 : -1; refreshRows(); return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }
    @Override public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
