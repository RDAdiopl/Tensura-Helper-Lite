package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

/** Quick Skills-style controls for the subordinate selected in Better Subs. */
public final class SubordinateSkillsScreen extends HelperScreen {
    private static final int ROW = 20;
    private static final List<String> ORDER = List.of("Ultimate", "Unique", "Extra", "Intrinsic", "Common",
        "Resistances", "Aspectual Magic", "Spiritual Magic", "Battlewill", "Other");
    private final Screen parent;
    private final LivingEntity entity;
    private final List<SkillToggleApi.SkillInfo> catalog;
    private final Map<String, Integer> counts = new HashMap<>();
    private Map<String, SubordinateSkillsBridge.State> states = Map.of();
    private final SubordinateSkillsBridge.Slot[] slots = new SubordinateSkillsBridge.Slot[3];
    private final List<Button> slotButtons = new ArrayList<>();
    private final ArrayDeque<String> batch = new ArrayDeque<>();
    private boolean batchValue;
    private int batchDelay, refreshTicks, preset, slot, skillScroll, categoryScroll;
    private String category = "All skills", selected, query = "", feedback = "";
    private int x, y, w, h, split, listTop, listBottom, footerExtra;
    private EditBox search;
    private Button bind, clear, previousMode, nextMode, previousPreset, nextPreset, allOn, allOff, catOn, catOff;

    public SubordinateSkillsScreen(Screen parent, LivingEntity entity) {
        super(Component.literal(entity.getName().getString() + "'s Skills Menu"));
        this.parent = parent;
        this.entity = entity;
        catalog = SkillToggleApi.catalogFor(entity).stream().filter(SkillToggleApi.SkillInfo::learned).toList();
        counts.put("All skills", catalog.size());
        for (var skill : catalog) counts.merge(skill.category(), 1, Integer::sum);
        preset = Math.max(0, Math.min(8, SubordinateSkillsBridge.activePreset(entity)));
        refreshData();
    }

    @Override
    protected void init() {
        w = Math.min(700, width - 12);
        h = height - 12;
        x = (width - w) / 2;
        y = 6;
        split = x + Math.max(86, w * 28 / 100);
        listTop = y + 89;
        footerExtra = w < 360 ? 22 : 0;
        listBottom = y + h - 105 - footerExtra;
        search = new EditBox(font, x + 10, y + 30, w - 20, 19, Component.literal("Search skills"));
        search.setMaxLength(100);
        search.setHint(Component.literal("Search skills..."));
        search.setValue(query);
        search.setResponder(value -> { query = value; skillScroll = 0; });
        addRenderableWidget(search);
        int groupWidth = (w - 32) / 4;
        allOn = button("All ON", x + 10, y + 53, groupWidth, () -> queueGroup(true, false));
        allOff = button("All OFF", x + 14 + groupWidth, y + 53, groupWidth, () -> queueGroup(false, false));
        catOn = button("Cat ON", x + 18 + groupWidth * 2, y + 53, groupWidth, () -> queueGroup(true, true));
        catOff = button("Cat OFF", x + 22 + groupWidth * 3, y + 53, groupWidth, () -> queueGroup(false, true));
        int bottom = y + h;
        previousPreset = button("<", x + 10, bottom - 99 - footerExtra, 22, () -> changePreset(-1));
        nextPreset = button(">", x + 112, bottom - 99 - footerExtra, 22, () -> changePreset(1));
        slotButtons.clear();
        int sw = (w - 28) / 3;
        for (int i = 0; i < 3; i++) {
            final int index = i;
            slotButtons.add(button("", x + 10 + i * (sw + 4), bottom - 76 - footerExtra, sw, () -> {
                slot = index;
                updateButtons();
            }));
        }
        bind = button("Bind selected", x + 10, bottom - 54 - footerExtra, 100, () -> {
            if (selected != null && SubordinateSkillsBridge.bind(entity, preset, slot, selected)) sent();
        });
        clear = button("Clear", x + 114, bottom - 54 - footerExtra, 46, () -> {
            if (SubordinateSkillsBridge.bind(entity, preset, slot, null)) sent();
        });
        previousMode = button("<", x + w - 180, bottom - 54, 24, () -> cycle(true));
        nextMode = button(">", x + w - 34, bottom - 54, 24, () -> cycle(false));
        button("Back", x + w - 74, bottom - 24, 64, this::onClose);
        updateButtons();
    }

    private Button button(String text, int bx, int by, int bw, Runnable action) {
        Button button = Button.builder(Component.literal(text), b -> action.run())
            .bounds(bx, by, bw, 19).build();
        addRenderableWidget(button);
        return button;
    }

    private void refreshData() {
        states = SubordinateSkillsBridge.states(entity);
        for (int i = 0; i < 3; i++) slots[i] = SubordinateSkillsBridge.slot(entity, preset, i);
    }

    private void updateButtons() {
        if (bind == null) return;
        for (int i = 0; i < 3; i++) {
            String label = (slot == i ? "> " : "") + new String[] {"Z", "X", "C"}[i] + ": " + slots[i].label();
            slotButtons.get(i).setMessage(Component.literal(fit(label, slotButtons.get(i).getWidth() - 8)));
        }
        bind.active = selected != null && catalog.stream().anyMatch(s -> s.id().equals(selected) && s.slottable());
        clear.active = !slots[slot].id().isEmpty();
        previousMode.active = nextMode.active = slots[slot].modes().size() > 1;
        previousPreset.active = preset > 0;
        nextPreset.active = preset < 8;
        allOn.active = allOff.active = catOn.active = catOff.active = batch.isEmpty();
    }

    private void changePreset(int delta) {
        preset = Math.max(0, Math.min(8, preset + delta));
        refreshData();
        updateButtons();
    }

    private void cycle(boolean backwards) {
        if (SubordinateSkillsBridge.cycleMode(entity, preset, slot, backwards)) sent();
    }

    private void sent() {
        feedback = "Request sent";
        refreshTicks = 0;
    }

    private List<String> categories() {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (var skill : catalog) found.add(skill.category());
        List<String> result = new ArrayList<>();
        result.add("All skills");
        for (String name : ORDER) if (found.remove(name)) result.add(name);
        result.addAll(found);
        return result;
    }

    private List<SkillToggleApi.SkillInfo> shown() {
        String needle = query.trim().toLowerCase(Locale.ROOT);
        return catalog.stream().filter(s -> (category.equals("All skills") || category.equals(s.category()))
            && (needle.isEmpty() || s.label().toLowerCase(Locale.ROOT).contains(needle)
                || s.id().toLowerCase(Locale.ROOT).contains(needle))).toList();
    }

    private void queueGroup(boolean value, boolean categoryOnly) {
        if (!batch.isEmpty()) return;
        batchValue = value;
        for (var skill : catalog) {
            if (categoryOnly && !category.equals("All skills") && !category.equals(skill.category())) continue;
            var state = states.get(skill.id());
            if (state != null && state.toggleable() && state.toggled() != value) batch.add(skill.id());
        }
        batchDelay = 0;
        updateButtons();
    }

    @Override
    public void tick() {
        super.tick();
        if (!SubordinateSkillsBridge.valid(entity)) {
            batch.clear();
            Minecraft.getInstance().setScreen(null);
            return;
        }
        if (++refreshTicks >= 10) {
            refreshTicks = 0;
            refreshData();
            updateButtons();
        }
        if (!batch.isEmpty() && --batchDelay <= 0) {
            String id = batch.removeFirst();
            var state = states.get(id);
            if (state != null && state.toggleable() && state.toggled() != batchValue) {
                SubordinateSkillsBridge.toggle(entity, id);
            }
            batchDelay = 10;
            feedback = batch.isEmpty() ? "Requests sent" : "Sending requests: " + batch.size();
            updateButtons();
        }
    }

    private int rows() { return Math.max(1, (listBottom - listTop) / ROW); }

    private String fit(String text, int max) {
        if (font.width(text) <= max) return text;
        return font.plainSubstrByWidth(text, Math.max(0, max - font.width("..."))) + "...";
    }

    private void label(GuiGraphics g, String text, int lx, int ly, int max, int color) {
        g.drawString(font, fit(text, max), lx, ly, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        g.fill(x, y, x + w, y + h, 0xEF081828);
        g.fill(x, y, x + w, y + 2, 0xFF32DFFF);
        g.fill(x, y + h - 2, x + w, y + h, 0xFF32DFFF);
        g.fill(x, y, x + 2, y + h, 0xFF32DFFF);
        g.fill(x + w - 2, y, x + w, y + h, 0xFF32DFFF);
        g.fill(x + 2, y + 2, x + w - 2, y + 25, 0xE0103550);
        g.drawCenteredString(font, fit(getTitle().getString(), w - 24), width / 2, y + 9, 0xFFE5F9FF);
        label(g, "Categories", x + 12, listTop - 13, split - x - 16, 0xFF83DFF0);
        var skills = shown();
        label(g, "Skills (" + skills.size() + ")", split + 13, listTop - 13, w - 20, 0xFF83DFF0);
        g.fill(split, listTop - 2, split + 1, listBottom, 0x8032DFFF);
        var cats = categories();
        categoryScroll = Math.min(categoryScroll, Math.max(0, cats.size() - rows()));
        for (int i = 0; i < rows() && categoryScroll + i < cats.size(); i++) {
            String cat = cats.get(categoryScroll + i);
            int ry = listTop + i * ROW;
            g.fill(x + 10, ry, split - 5, ry + ROW - 2, cat.equals(category) ? 0xB02B8C88 : 0x70101D2C);
            String count = Integer.toString(counts.getOrDefault(cat, 0));
            int countWidth = font.width(count);
            label(g, cat, x + 15, ry + 5, split - x - 29 - countWidth, QuickSkillScreen.categoryColor(cat));
            g.drawString(font, count, split - 10 - countWidth, ry + 5, 0xFF8FAEB9, false);
        }
        skillScroll = Math.min(skillScroll, Math.max(0, skills.size() - rows()));
        for (int i = 0; i < rows() && skillScroll + i < skills.size(); i++) {
            var skill = skills.get(skillScroll + i);
            var state = states.get(skill.id());
            int ry = listTop + i * ROW;
            g.fill(split + 6, ry, x + w - 10, ry + ROW - 2,
                skill.id().equals(selected) ? 0xB02B8C88 : state != null && state.toggled() ? 0x8B1B5849 : 0x70101D2C);
            boolean toggleable = state != null && state.toggleable();
            label(g, skill.label(), split + 12, ry + 5, x + w - split - 64, QuickSkillScreen.skillColor(skill));
            if (toggleable) g.drawString(font, state.toggled() ? "ON" : "OFF", x + w - 40, ry + 5,
                state.toggled() ? 0xFF6EFF9C : 0xFF9AAAB8, false);
        }
        int bottom = y + h;
        g.drawCenteredString(font, "Preset " + (preset + 1), x + 72, bottom - 94 - footerExtra, 0xFF83DFF0);
        String mode = slots[slot].mode() >= 0 && slots[slot].mode() < slots[slot].modes().size()
            ? slots[slot].modes().get(slots[slot].mode()) : "Unavailable";
        g.drawCenteredString(font, fit("Mode: " + mode, 126), x + w - 95, bottom - 49, 0xFFFFD879);
        label(g, feedback.isEmpty() ? "Select a skill to bind. Click ON/OFF to toggle." : feedback,
            x + 10, bottom - 19, w - 92, 0xFF83DFF0);
        super.render(g, mx, my, partialTick);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && my >= listTop && my < listBottom) {
            int row = ((int) my - listTop) / ROW;
            if (row >= rows()) return true;
            if (mx >= x + 10 && mx < split - 5) {
                var cats = categories();
                if (categoryScroll + row < cats.size()) {
                    category = cats.get(categoryScroll + row);
                    skillScroll = 0;
                }
                return true;
            }
            if (mx >= split + 6 && mx < x + w - 10) {
                var skills = shown();
                if (skillScroll + row < skills.size()) {
                    var skill = skills.get(skillScroll + row);
                    selected = skill.id();
                    var state = states.get(selected);
                    if (mx >= x + w - 48 && state != null && state.toggleable() && batch.isEmpty()) {
                        if (SubordinateSkillsBridge.toggle(entity, selected)) sent();
                    }
                    updateButtons();
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (my >= listTop && my < listBottom && mx >= x && mx < x + w && dy != 0) {
            int delta = dy < 0 ? 1 : -1;
            if (mx < split) categoryScroll = Math.max(0, Math.min(Math.max(0, categories().size() - rows()), categoryScroll + delta));
            else skillScroll = Math.max(0, Math.min(Math.max(0, shown().size() - rows()), skillScroll + delta));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void onClose() {
        batch.clear();
        Minecraft.getInstance().setScreen(parent);
    }
}
