package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Compact inventory-side searchable category browser for learned toggleable skills. */
public final class QuickSkillScreen extends HelperScreen {
    private static final int ROW_HEIGHT = 16;
    private static final List<String> CATEGORY_ORDER = List.of("Ultimate", "Unique", "Extra", "Intrinsic",
        "Common", "Resistances", "Aspectual Magic", "Spiritual Magic", "Battlewill", "Other");
    private final Screen parent;
    private EditBox search;
    private Button toggleableFilterButton;
    private Button editPresetButton;
    private List<SkillToggleApi.SkillInfo> catalog = List.of();
    private String selectedCategory = "All skills";
    private int x, y, w, h, listTop, listBottom, scroll, categoryScroll;
    private int refreshTicks;
    private String feedback = "";
    private int feedbackColor = 0xFF8FDCEB;
    private int selectedAbilityPreset;
    private int selectedAbilitySlot;
    private boolean toggleableOnly = true;
    private boolean editPresetMode;
    private final List<Button> abilityPresetButtons = new ArrayList<>();
    private final List<Button> abilitySlotButtons = new ArrayList<>();

    public QuickSkillScreen(Screen parent) {
        this(parent, false);
    }

    private QuickSkillScreen(Screen parent, boolean editPresetMode) {
        super(Component.literal("Quick Skills"));
        this.parent = parent;
        this.editPresetMode = editPresetMode;
        this.toggleableOnly = !editPresetMode;
        refreshCatalog();
        selectedAbilityPreset = Math.max(0, Math.min(8, activeAbilityPreset()));
    }

    @Override
    protected void init() {
        w = Math.min(360, width - 18);
        h = Math.min(260, height - 18);
        x = (width - w) / 2;
        y = (height - h) / 2;
        int buttonGap = 4;
        int buttonW = (w - 24 - buttonGap * 3) / 4;
        addRenderableWidget(Button.builder(Component.literal("All ON"), button -> setGroup("All skills", true))
            .bounds(x + 12, y + 29, buttonW, 17).build());
        addRenderableWidget(Button.builder(Component.literal("All OFF"), button -> setGroup("All skills", false))
            .bounds(x + 12 + buttonW + buttonGap, y + 29, buttonW, 17).build());
        addRenderableWidget(Button.builder(Component.literal("Cat ON"), button -> setGroup(selectedCategory, true))
            .bounds(x + 12 + (buttonW + buttonGap) * 2, y + 29, buttonW, 17).build());
        addRenderableWidget(Button.builder(Component.literal("Cat OFF"), button -> setGroup(selectedCategory, false))
            .bounds(x + 12 + (buttonW + buttonGap) * 3, y + 29, buttonW, 17).build());

        int filterWidth = 78;
        int modeWidth = 96;
        search = new EditBox(font, x + 12, y + 50, w - 24 - filterWidth - modeWidth - 12, 18, Component.literal("Search learned skills"));
        search.setMaxLength(80);
        search.setHint(Component.literal("Search skills..."));
        search.setResponder(value -> scroll = 0);
        addRenderableWidget(search);
        toggleableFilterButton = Button.builder(Component.literal(toggleableFilterLabel()), button -> {
            toggleableOnly = !toggleableOnly;
            scroll = 0;
            categoryScroll = 0;
            if (!categories().contains(selectedCategory)) selectedCategory = "All skills";
            button.setMessage(Component.literal(toggleableFilterLabel()));
        }).bounds(x + w - 12 - filterWidth, y + 50, filterWidth, 18).build();
        addRenderableWidget(toggleableFilterButton);
        editPresetButton = Button.builder(Component.literal(editPresetLabel()), button ->
            Minecraft.getInstance().setScreen(new QuickSkillScreen(parent, !editPresetMode)))
            .bounds(x + w - 12 - filterWidth - 6 - modeWidth, y + 50, modeWidth, 18).build();
        addRenderableWidget(editPresetButton);
        if (editPresetMode) {
            int presetGap = 2;
            int presetWidth = (w - 24 - presetGap * 8) / 9;
            for (int i = 0; i < 9; i++) {
                final int preset = i;
                Button button = Button.builder(Component.literal(Integer.toString(i + 1)), b -> {
                    selectedAbilityPreset = preset;
                    feedback = "";
                    feedbackColor = 0xFF8FDCEB;
                    refreshAbilityButtons();
                }).bounds(x + 12 + i * (presetWidth + presetGap), y + 70, presetWidth, 14).build();
                abilityPresetButtons.add(button);
                addRenderableWidget(button);
            }
            int slotGap = 3;
            int clearWidth = 36;
            int slotWidth = (w - 24 - clearWidth - slotGap * 3) / 3;
            for (int i = 0; i < 3; i++) {
                final int slot = i;
                Button button = Button.builder(Component.literal(slotKey(i)), b -> {
                    selectedAbilitySlot = slot;
                    feedback = "";
                    feedbackColor = 0xFF8FDCEB;
                    refreshAbilityButtons();
                }).bounds(x + 12 + i * (slotWidth + slotGap), y + 86, slotWidth, 16).build();
                abilitySlotButtons.add(button);
                addRenderableWidget(button);
            }
            addRenderableWidget(Button.builder(Component.literal("Clear"), button -> clearSlot())
                .bounds(x + w - 12 - clearWidth, y + 86, clearWidth, 16).build());
        }
        listTop = y + (editPresetMode ? 114 : 82);
        listBottom = y + h - 29;
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(x + w - 66, y + h - 23, 54, 16).build());
        if (editPresetMode) refreshAbilityButtons();
    }

    private void refreshCatalog() { catalog = SkillToggleApi.catalog(Minecraft.getInstance().player); }

    private List<SkillToggleApi.SkillInfo> availableSkills() {
        List<SkillToggleApi.SkillInfo> result = new ArrayList<>();
        for (SkillToggleApi.SkillInfo skill : catalog)
            if (editPresetMode ? skill.slottable() : skill.learned()) result.add(skill);
        return result;
    }

    private List<SkillToggleApi.SkillInfo> toggleableSkills() {
        return availableSkills().stream().filter(SkillToggleApi.SkillInfo::toggleable).toList();
    }

    private List<SkillToggleApi.SkillInfo> filteredSkills() {
        return toggleableOnly ? toggleableSkills() : availableSkills();
    }

    private String toggleableFilterLabel() { return toggleableOnly ? "Toggle: ON" : "Toggle: OFF"; }
    private String editPresetLabel() { return editPresetMode ? "Edit Preset: ON" : "Edit Preset: OFF"; }

    private int activeAbilityPreset() {
        try {
            Object storage = abilityStorage();
            return ((Number) storage.getClass().getMethod("getActivePreset").invoke(storage)).intValue();
        } catch (ReflectiveOperationException | RuntimeException ignored) { return 0; }
    }

    private Object abilityStorage() throws ReflectiveOperationException {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return null;
        Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
        return storages.getMethod("getAbilityFrom", net.minecraft.world.entity.LivingEntity.class)
            .invoke(null, minecraft.player);
    }

    private String slotKey(int slot) { return switch (slot) { case 0 -> "Z"; case 1 -> "X"; default -> "C"; }; }

    private String slotLabel(int slot) {
        String skillName = "empty";
        try {
            Object storage = abilityStorage();
            if (storage == null) return slotKey(slot) + ": empty";
            Object abilitySlot = storage.getClass().getMethod("getAbilitySlot", int.class, int.class)
                .invoke(storage, selectedAbilityPreset, slot);
            Object skill = abilitySlot.getClass().getMethod("getSkill").invoke(abilitySlot);
            if (skill != null) {
                Object component = skill.getClass().getMethod("getName").invoke(skill);
                skillName = String.valueOf(component.getClass().getMethod("getString").invoke(component));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        String label = (selectedAbilitySlot == slot ? "» " : "") + slotKey(slot) + ": " + skillName;
        int max = Math.max(8, (w - 70) / 18);
        return label.length() > max ? label.substring(0, max - 1) + "…" : label;
    }

    private void refreshAbilityButtons() {
        int active = activeAbilityPreset();
        for (int i = 0; i < abilityPresetButtons.size(); i++) {
            abilityPresetButtons.get(i).setMessage(Component.literal((i + 1) + (i == selectedAbilityPreset ? " •" : "")
                + (i == active && i != selectedAbilityPreset ? " *" : "")));
        }
        for (int i = 0; i < abilitySlotButtons.size(); i++) {
            abilitySlotButtons.get(i).setMessage(Component.literal(slotLabel(i)));
        }
    }

    private void sendSlot(ResourceLocation id) throws ReflectiveOperationException {
        Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
        Object payload = packet.getMethod("changeAbilityPacket", int.class, int.class, ResourceLocation.class, int.class)
            .invoke(null, selectedAbilitySlot, selectedAbilityPreset, id, 0);
        Class<?> manager = Class.forName("dev.architectury.networking.NetworkManager");
        Class<?> customPayload = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
        manager.getMethod("sendToServer", customPayload).invoke(null, payload);
    }

    private void clearSlot() {
        try {
            sendSlot(null);
            feedback = "Cleared " + slotKey(selectedAbilitySlot) + " on ability preset " + (selectedAbilityPreset + 1);
            feedbackColor = 0xFF67E9FF;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            feedback = "Could not clear that ability slot";
            feedbackColor = 0xFFFF7777;
        }
    }

    private boolean bindSkill(SkillToggleApi.SkillInfo skill) {
        try {
            ResourceLocation id = ResourceLocation.tryParse(skill.id());
            if (id == null) return false;
            sendSlot(id);
            feedback = "Bound " + skill.label() + " to " + slotKey(selectedAbilitySlot)
                + " on ability preset " + (selectedAbilityPreset + 1);
            feedbackColor = 0xFF67E9FF;
            if (editPresetMode) refreshAbilityButtons();
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            feedback = "Could not bind that skill to the ability slot";
            feedbackColor = 0xFFFF7777;
            return false;
        }
    }

    private List<String> categories() {
        Set<String> found = new LinkedHashSet<>();
        for (SkillToggleApi.SkillInfo skill : filteredSkills()) found.add(skill.category());
        List<String> result = new ArrayList<>();
        result.add("All skills");
        for (String category : CATEGORY_ORDER) if (found.remove(category)) result.add(category);
        result.addAll(found);
        return result;
    }

    private int categoryCount(String category) {
        int count = 0;
        for (SkillToggleApi.SkillInfo skill : filteredSkills())
            if (category.equals("All skills") || skill.category().equals(category)) count++;
        return count;
    }

    private List<SkillToggleApi.SkillInfo> shownSkills() {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<SkillToggleApi.SkillInfo> result = new ArrayList<>();
        for (SkillToggleApi.SkillInfo skill : filteredSkills()) {
            if (!selectedCategory.equals("All skills") && !skill.category().equals(selectedCategory)) continue;
            if (query.isEmpty() || skill.label().toLowerCase(Locale.ROOT).contains(query)
                || skill.id().toLowerCase(Locale.ROOT).contains(query)
                || skill.category().toLowerCase(Locale.ROOT).contains(query)) result.add(skill);
        }
        return result;
    }

    private void setGroup(String category, boolean enabled) {
        int changed = 0;
        for (SkillToggleApi.SkillInfo skill : catalog) {
            if (!skill.learned() || !skill.toggleable()) continue;
            if (!category.equals("All skills") && !skill.category().equals(category)) continue;
            if (skill.toggled() != enabled) changed++;
        }
        SkillToggleApi.setCategoryEnabled(Minecraft.getInstance().player, catalog, category, enabled);
        feedback = changed == 0 ? (enabled ? "Already on" : "Already off")
            : "Toggled " + (enabled ? "on " : "off ") + changed + " "
                + (category.equals("All skills") ? "skills" : category);
        feedbackColor = enabled ? 0xFF55FF75 : 0xFFFF7777;
        refreshCatalog();
        refreshAbilityButtons();
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 10) {
            refreshTicks = 0;
            refreshCatalog();
            if (!categories().contains(selectedCategory)) selectedCategory = "All skills";
            refreshAbilityButtons();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(x, y, x + w, y + h, 0xF00A1724);
        graphics.fill(x, y, x + w, y + 2, 0xFF31F1FF);
        graphics.fill(x, y + h - 2, x + w, y + h, 0xFF31F1FF);
        graphics.fill(x, y, x + 2, y + h, 0xFF31F1FF);
        graphics.fill(x + w - 2, y, x + w, y + h, 0xFF31F1FF);
        graphics.fill(x + 2, y + 2, x + w - 2, y + 24, 0xE0103045);
        graphics.drawCenteredString(font, Component.literal("QUICK SKILLS").withColor(0xFF65F2FF), x + w / 2, y + 7, 0xFFFFFFFF);

        int categoryX = x + 10;
        int categoryW = 100;
        int dividerX = categoryX + categoryW + 5;
        int skillX = dividerX + 8;
        int skillW = x + w - 10 - skillX;
        graphics.fill(dividerX, listTop - 1, dividerX + 1, listBottom, 0x9032DFFF);
        graphics.drawString(font, "CATEGORIES", categoryX + 3, listTop - 12, 0xFF80DEEA, false);
        graphics.drawString(font, "SKILLS  " + categoryCount(selectedCategory), skillX + 2, listTop - 12, 0xFF80DEEA, false);

        List<String> categories = categories();
        int visibleCategories = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        categoryScroll = Math.min(categoryScroll, Math.max(0, categories.size() - visibleCategories));
        for (int row = 0; row < visibleCategories && row + categoryScroll < categories.size(); row++) {
            String category = categories.get(row + categoryScroll);
            int rowY = listTop + row * ROW_HEIGHT;
            if (category.equals(selectedCategory)) graphics.fill(categoryX, rowY, categoryX + categoryW, rowY + ROW_HEIGHT - 1, 0xA0277777);
            String label = font.plainSubstrByWidth(category, categoryW - 8);
            graphics.drawString(font, label, categoryX + 4, rowY + 4, categoryColor(category), false);
            String count = Integer.toString(categoryCount(category));
            graphics.drawString(font, count, categoryX + categoryW - font.width(count) - 4, rowY + 4, 0xFF8FAEB9, false);
        }

        List<SkillToggleApi.SkillInfo> skills = shownSkills();
        int visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        scroll = Math.min(scroll, Math.max(0, skills.size() - visibleRows));
        for (int row = 0; row < visibleRows && row + scroll < skills.size(); row++) {
            SkillToggleApi.SkillInfo skill = skills.get(row + scroll);
            int rowY = listTop + row * ROW_HEIGHT;
            graphics.fill(skillX, rowY, skillX + skillW, rowY + ROW_HEIGHT - 1,
                skill.toggled() ? 0x8B1B5849 : 0x80101D2C);
            int color = skillColor(skill);
            String label = skill.label() + (skill.learning() ? " (learning)" : "");
            label = font.plainSubstrByWidth(label, Math.max(30, skillW - 39));
            graphics.drawString(font, label, skillX + 5, rowY + 4, color, false);
            String state = skill.toggled() ? "ON" : "OFF";
            int stateColor = !skill.toggleable() ? 0xFF667783 : skill.toggled() ? 0xFF55FF75 : 0xFF82909A;
            graphics.drawString(font, Component.literal(skill.toggleable() ? state : "—").withColor(stateColor),
                skillX + skillW - font.width(state) - 5, rowY + 4, 0xFFFFFFFF, false);
        }
        String hint = editPresetMode ? "Click skill to bind to " + slotKey(selectedAbilitySlot)
            : "Click a skill to toggle it";
        graphics.drawString(font, font.plainSubstrByWidth(feedback.isEmpty() ? hint : hint + " · " + feedback, w - 88),
            x + 12, y + h - 19, feedback.isEmpty() ? 0xFF8FDCEB : feedbackColor, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private int categoryColor(String category) {
        return switch (category) {
            case "Ultimate" -> 0xFFFF5555;
            case "Unique" -> 0xFFFF9C45;
            case "Extra" -> 0xFFFFD84D;
            case "Common" -> 0xFF55FF75;
            case "Intrinsic" -> 0xFF63C8FF;
            case "Resistances" -> 0xFFFFFFFF;
            case "Battlewill" -> 0xFFFF8C55;
            case "Aspectual Magic" -> 0xFF48E9FF;
            case "Spiritual Magic" -> 0xFFBE82FF;
            default -> 0xFFC5D6E0;
        };
    }

    private int skillColor(SkillToggleApi.SkillInfo skill) {
        if (skill.category().endsWith("Magic") && skill.magicSchool() != null) {
            return switch (skill.magicSchool().toLowerCase(Locale.ROOT)) {
                case "fire" -> 0xFFFF7043;
                case "water" -> 0xFF42A5F5;
                case "earth" -> 0xFFB88A5A;
                case "wind" -> 0xFF8EE6C2;
                case "light" -> 0xFFFFF176;
                case "space" -> 0xFFB39DDB;
                case "darkness" -> 0xFF9C7AC7;
                case "lightning" -> 0xFFFFFF66;
                case "ice" -> 0xFF80DEEA;
                case "recovery" -> 0xFF72E69A;
                case "gravity" -> 0xFFBC8AFF;
                case "explosion" -> 0xFFFF965C;
                case "mental", "illusion" -> 0xFFFF80C8;
                case "necromancy" -> 0xFFB68CFF;
                case "barrier" -> 0xFF67C8FF;
                default -> categoryColor(skill.category());
            };
        }
        return categoryColor(skill.category());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if ((button == 0 || button == 1) && mouseY >= listTop && mouseY < listBottom) {
            int row = ((int) mouseY - listTop) / ROW_HEIGHT;
            int categoryW = 100;
            int dividerX = x + 10 + categoryW + 5;
            if (button == 0 && mouseX >= x + 10 && mouseX < x + 10 + categoryW) {
                List<String> categories = categories();
                int index = row + categoryScroll;
                if (index >= 0 && index < categories.size()) {
                    selectedCategory = categories.get(index);
                    scroll = 0;
                    return true;
                }
            } else if (mouseX > dividerX) {
                List<SkillToggleApi.SkillInfo> skills = shownSkills();
                int index = row + scroll;
                if (index >= 0 && index < skills.size()) {
                    SkillToggleApi.SkillInfo skill = skills.get(index);
                    if (editPresetMode && button == 0) {
                        bindSkill(skill);
                    } else if (!editPresetMode && button == 0 && !skill.toggleable()) {
                        feedback = "Not toggleable: " + skill.label();
                        feedbackColor = 0xFFFFC45B;
                    } else if (!editPresetMode && button == 0) {
                        boolean enabled = !skill.toggled();
                        if (SkillToggleApi.toggle(Minecraft.getInstance().player, skill.id(), enabled)) {
                            feedback = "Toggled " + (enabled ? "on " : "off ") + skill.label();
                            feedbackColor = enabled ? 0xFF55FF75 : 0xFFFF7777;
                            refreshCatalog();
                        }
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int direction = deltaY < 0 ? 1 : -1;
        int rows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        if (mouseX < x + 116) {
            categoryScroll = Math.max(0, Math.min(Math.max(0, categories().size() - rows), categoryScroll + direction));
        } else {
            scroll = Math.max(0, Math.min(Math.max(0, shownSkills().size() - rows), scroll + direction));
        }
        return true;
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
