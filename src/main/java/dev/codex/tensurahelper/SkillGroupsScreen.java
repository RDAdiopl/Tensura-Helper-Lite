package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.net.URI;
import java.util.Set;
import org.lwjgl.glfw.GLFW;

/** Skill category browser and persistent, named skill presets. */
public final class SkillGroupsScreen extends HelperScreen {
    private static final int ROW_HEIGHT = 20;
    private static final List<String> CATEGORY_ORDER = List.of("Ultimate", "Unique", "Extra", "Intrinsic",
        "Common", "Resistances", "Aspectual Magic", "Spiritual Magic", "Battlewill", "Other");
    private static final HttpClient WIKI_CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private final Screen parent;
    private EditBox search;
    private EditBox presetName;
    private Button presetPicker;
    private Button pinButton;
    private Button addVisibleButton;
    private Button removeVisibleButton;
    private Button learnedOnlyButton;
    private Button activeOnlyButton;
    private Button presetOnlyButton;
    private Button deletePresetButton;
    private Button loadButton;
    private List<SkillToggleApi.SkillInfo> catalog = List.of();
    private final Set<String> selectedSkills = new LinkedHashSet<>();
    private boolean startupSelected;
    private boolean buffsSelected;
    private boolean creatingPreset;
    private String selectedCategory = "All skills";
    private boolean learnedOnly;
    private boolean activeOnly;
    private boolean presetOnly;
    private int categoryScroll;
    private int skillScroll;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int listY;
    private int listBottom;
    private int categoryListBottom;
    private int refreshTicks;
    private final List<ActionNotice> actionNotices = new ArrayList<>();

    private static final class ActionNotice {
        private final String fixedText;
        private final int fixedColor;
        private final boolean added;
        private final String preset;
        private String skillName;
        private int count;
        private int ticks = 100;

        private ActionNotice(boolean added, String preset, String skillName, int count) {
            this.fixedText = null;
            this.fixedColor = 0;
            this.added = added;
            this.preset = preset;
            this.skillName = skillName;
            this.count = count;
        }

        private ActionNotice(String text, int color) {
            this.fixedText = text;
            this.fixedColor = color;
            this.added = false;
            this.preset = "";
            this.skillName = "";
            this.count = 1;
        }

        private String text() {
            if (fixedText != null) return fixedText;
            String verb = added ? "Added" : "Removed";
            String destination = added ? "to" : "from";
            if (count > 1) return (added ? "+ " : "- ") + verb + " multiple skills (" + count + ") "
                + destination + " " + preset + " Preset";
            return (added ? "+ " : "- ") + verb + " " + skillName + " " + destination + " " + preset + " Preset";
        }

        private int color() { return fixedText != null ? fixedColor : added ? 0xFF55FF75 : 0xFFFF626E; }
    }

    public SkillGroupsScreen(Screen parent) {
        super(Component.literal("Skill Groups"));
        this.parent = parent;
        refreshCatalog();
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        if (preset != null) selectedSkills.addAll(preset.skills());
        else {
            startupSelected = true;
            selectedSkills.addAll(SkillToggleProfiles.startupSkills());
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.max(360, Math.min(900, width - 20));
        panelHeight = Math.max(240, height - 20);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        SkillLockStatus.request(Minecraft.getInstance());
        int innerLeft = left + 12;
        int innerWidth = panelWidth - 24;
        int leftColumn = Math.max(130, innerWidth * 34 / 100);
        int rightLeft = innerLeft + leftColumn + 12;
        int rightWidth = innerWidth - leftColumn - 12;

        int buttonWidth = (innerWidth - 18) / 4;
        addRenderableWidget(Button.builder(Component.literal("All Res ON"), button -> {
            int changed = countChanges("Resistances", true);
            SkillToggleApi.setAllResistances(Minecraft.getInstance().player, true);
            if (changed > 0) recordFeedback("Toggled on (" + changed + ") resistances", 0xFF55FF75);
            refreshCatalog();
        }).bounds(innerLeft, top + 29, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("All Res OFF"), button -> {
            int changed = countChanges("Resistances", false);
            SkillToggleApi.setAllResistances(Minecraft.getInstance().player, false);
            if (changed > 0) recordFeedback("Toggled off (" + changed + ") resistances", 0xFFFF7777);
            refreshCatalog();
        }).bounds(innerLeft + buttonWidth + 6, top + 29, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Category ON"), button -> {
            int changed = countChanges(selectedCategory, true);
            SkillToggleApi.setCategoryEnabled(Minecraft.getInstance().player, catalog, selectedCategory, true);
            if (changed > 0) recordFeedback("Toggled on (" + changed + ") " + categoryNoun(selectedCategory), 0xFF55FF75);
            refreshCatalog();
        }).bounds(innerLeft + (buttonWidth + 6) * 2, top + 29, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Category OFF"), button -> {
            int changed = countChanges(selectedCategory, false);
            SkillToggleApi.setCategoryEnabled(Minecraft.getInstance().player, catalog, selectedCategory, false);
            if (changed > 0) recordFeedback("Toggled off (" + changed + ") " + categoryNoun(selectedCategory), 0xFFFF7777);
            refreshCatalog();
        }).bounds(innerLeft + (buttonWidth + 6) * 3, top + 29, buttonWidth, 20).build());

        int filterButtonsWidth = 250;
        search = new EditBox(font, rightLeft, top + 56, Math.max(50, rightWidth - filterButtonsWidth - 6), 20,
            Component.literal("Filter skills"));
        search.setMaxLength(80);
        search.setHint(Component.literal("Search skills..."));
        search.setResponder(value -> skillScroll = 0);
        addRenderableWidget(search);
        learnedOnlyButton = Button.builder(Component.literal(learnedOnlyLabel()), button -> {
            learnedOnly = !learnedOnly;
            skillScroll = 0;
            if (!categories().contains(selectedCategory)) selectedCategory = "All skills";
            button.setMessage(Component.literal(learnedOnlyLabel()));
        }).bounds(rightLeft + rightWidth - filterButtonsWidth, top + 56, 80, 20).build();
        addRenderableWidget(learnedOnlyButton);
        activeOnlyButton = Button.builder(Component.literal(activeOnlyLabel()), button -> {
            activeOnly = !activeOnly;
            skillScroll = 0;
            if (!categories().contains(selectedCategory)) selectedCategory = "All skills";
            button.setMessage(Component.literal(activeOnlyLabel()));
        }).bounds(rightLeft + rightWidth - 80, top + 56, 80, 20).build();
        addRenderableWidget(activeOnlyButton);
        presetOnlyButton = Button.builder(Component.literal(presetOnlyLabel()), button -> {
            presetOnly = !presetOnly;
            skillScroll = 0;
            if (!categories().contains(selectedCategory)) selectedCategory = "All skills";
            button.setMessage(Component.literal(presetOnlyLabel()));
        }).bounds(rightLeft + rightWidth - 166, top + 56, 80, 20).build();
        addRenderableWidget(presetOnlyButton);

        presetName = new EditBox(font, innerLeft, top + 56, Math.max(70, leftColumn - 64), 20,
            Component.literal("Preset name"));
        presetName.setMaxLength(40);
        presetName.setEditable(true);
        presetName.setHint(Component.literal("Preset name..."));
        presetName.setResponder(this::onPresetNameChanged);
        addRenderableWidget(presetName);
        addRenderableWidget(Button.builder(Component.literal("Create"), button -> createPreset())
            .bounds(innerLeft + leftColumn - 60, top + 56, 60, 20).build());
        loadButton = Button.builder(Component.literal(startupSelected || buffsSelected ? "Run" : "Load"), button -> {
            if (startupSelected) StartupAbilityRoutine.start(Minecraft.getInstance());
            else if (buffsSelected) BuffAbilityRoutine.start(Minecraft.getInstance());
            else {
                SkillToggleApi.applyPreset(Minecraft.getInstance().player, catalog, selectedSkills);
                recordFeedback("Loaded " + currentPresetName() + " Preset", 0xFF67DFFF);
                refreshCatalog();
            }
        }).bounds(rightLeft + rightWidth - 140, top + 81, 56, 20).build();

        presetPicker = Button.builder(Component.literal(presetLabel()), button -> cyclePreset())
            .bounds(rightLeft, top + 81, Math.max(50, rightWidth - 144), 20).build();
        addRenderableWidget(presetPicker);
        addRenderableWidget(loadButton);
        pinButton = Button.builder(Component.literal(pinLabel()), button -> pinSelectedPreset())
            .bounds(rightLeft + rightWidth - 80, top + 81, 52, 20).build();
        addRenderableWidget(pinButton);
        deletePresetButton = Button.builder(Component.literal("X"), button -> {
            SkillToggleProfiles.Preset beforeDelete = SkillToggleProfiles.selectedPreset();
            if (startupSelected || buffsSelected || beforeDelete == null || SkillToggleProfiles.pinnedSlot(beforeDelete.name()) >= 0) return;
            String deletedName = beforeDelete == null ? "Preset" : beforeDelete.name() + " Preset";
            SkillToggleProfiles.removeSelectedPreset();
            selectedSkills.clear();
            SkillToggleProfiles.Preset selected = SkillToggleProfiles.selectedPreset();
            if (selected != null) selectedSkills.addAll(selected.skills());
            else {
                startupSelected = true;
                selectedSkills.addAll(SkillToggleProfiles.startupSkills());
            }
            refreshPresetPicker();
            recordFeedback("Deleted " + deletedName, 0xFFFF7777);
        }).bounds(rightLeft + rightWidth - 24, top + 81, 22, 20).build();
        addRenderableWidget(deletePresetButton);
        addVisibleButton = Button.builder(Component.literal("Add shown"), button -> changeVisibleSelection(true))
            .bounds(rightLeft + rightWidth - 128, top + 103, 62, 18).build();
        addRenderableWidget(addVisibleButton);
        removeVisibleButton = Button.builder(Component.literal("Clear shown"), button -> changeVisibleSelection(false))
            .bounds(rightLeft + rightWidth - 62, top + 103, 62, 18).build();
        addRenderableWidget(removeVisibleButton);
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
            .bounds(left + panelWidth - 74, top + panelHeight - 26, 62, 18).build());

        listY = top + 126;
        listBottom = top + panelHeight - 30;
        categoryListBottom = Math.max(listY + ROW_HEIGHT, listBottom - 88);
        refreshPresetPicker();
    }

    private String learnedOnlyLabel() { return learnedOnly ? "Owned: ON" : "Owned: OFF"; }
    private String activeOnlyLabel() { return activeOnly ? "Active: ON" : "Active: OFF"; }
    private String presetOnlyLabel() { return presetOnly ? "In preset: ON" : "In preset: OFF"; }

    private void createPreset() {
        String name = presetName.getValue().trim();
        if (name.isEmpty()) {
            recordFeedback("Enter a preset name first", 0xFFFFC45B);
            return;
        }
        if (name.equalsIgnoreCase("Buffs") || name.equalsIgnoreCase("Start up")) {
            recordFeedback("That preset name is protected", 0xFFFFC45B);
            return;
        }
        if (SkillToggleProfiles.presets().stream().anyMatch(preset -> preset.name().equalsIgnoreCase(name))) {
            recordFeedback("A preset with that name already exists", 0xFFFFC45B);
            return;
        }
        SkillToggleProfiles.savePreset(name, selectedSkills);
        creatingPreset = false;
        startupSelected = false;
        buffsSelected = false;
        SkillToggleProfiles.Preset created = SkillToggleProfiles.selectedPreset();
        if (created != null) {
            selectedSkills.clear();
            selectedSkills.addAll(created.skills());
        }
        presetName.setValue("");
        refreshPresetPicker();
        recordFeedback("Created " + name + " Preset", 0xFF76F1A2);
    }

    private void onPresetNameChanged(String value) {
        boolean hasName = !value.trim().isEmpty();
        if (hasName && !creatingPreset) {
            creatingPreset = true;
        } else if (!hasName && creatingPreset) {
            creatingPreset = false;
            selectedSkills.clear();
            if (startupSelected) selectedSkills.addAll(SkillToggleProfiles.startupSkills());
            else if (buffsSelected) selectedSkills.addAll(SkillToggleProfiles.buffSkills());
            else {
                SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
                if (preset != null) selectedSkills.addAll(preset.skills());
            }
        }
        refreshPresetPicker();
    }

    private String currentPresetName() {
        if (creatingPreset) return presetName.getValue().trim();
        if (startupSelected) return "Start up";
        if (buffsSelected) return "Buffs";
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        return preset == null ? "Draft" : preset.name();
    }

    private void changeVisibleSelection(boolean add) {
        List<SkillToggleApi.SkillInfo> shown = visibleSkills();
        int changed = 0;
        String example = "skills";
        for (SkillToggleApi.SkillInfo skill : shown) {
            if (add) {
                if ((!startupSelected || creatingPreset || selectedSkills.size() < 3) && selectedSkills.add(skill.id())) {
                    changed++;
                    if (changed == 1) example = skill.label();
                }
            } else if (selectedSkills.remove(skill.id())) {
                changed++;
                if (changed == 1) example = skill.label();
            }
        }
        if (changed == 0) return;
        saveSelectedSkills();
        recordAction(add, example, changed);
    }

    private void recordAction(boolean added, String skillName, int count) {
        String presetName = currentPresetName();
        ActionNotice latest = actionNotices.isEmpty() ? null : actionNotices.get(0);
        if (latest != null && latest.added == added && latest.preset.equals(presetName) && latest.ticks > 75) {
            latest.count += count;
            latest.skillName = skillName;
            latest.ticks = 100;
        } else {
            actionNotices.add(0, new ActionNotice(added, presetName, skillName, count));
            while (actionNotices.size() > 7) actionNotices.remove(actionNotices.size() - 1);
        }
    }

    private void recordFeedback(String message, int color) {
        actionNotices.add(0, new ActionNotice(message, color));
        while (actionNotices.size() > 7) actionNotices.remove(actionNotices.size() - 1);
    }

    private int countChanges(String category, boolean enabled) {
        int count = 0;
        for (SkillToggleApi.SkillInfo skill : catalog) {
            if (!skill.learned() || !skill.toggleable()) continue;
            if (!"All skills".equals(category) && !skill.category().equals(category)) continue;
            if (skill.toggled() != enabled) count++;
        }
        return count;
    }

    private String categoryNoun(String category) {
        if (category.equals("All skills")) return "skills";
        if (category.equals("Resistances")) return "resistances";
        return category;
    }

    private void refreshPresetPicker() {
        if (presetPicker != null) presetPicker.setMessage(Component.literal(presetLabel()));
        if (pinButton != null) pinButton.setMessage(Component.literal(pinLabel()));
        if (pinButton != null) pinButton.active = !startupSelected && !buffsSelected && !creatingPreset;
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        boolean pinned = !startupSelected && !buffsSelected && preset != null && SkillToggleProfiles.pinnedSlot(preset.name()) >= 0;
        if (deletePresetButton != null) {
            deletePresetButton.active = !startupSelected && !buffsSelected && !creatingPreset && preset != null && !pinned;
            deletePresetButton.setTooltip(Tooltip.create(Component.literal(
                pinned ? "Unpin this preset before deleting it" : "Delete preset")));
        }
        if (presetName != null) {
            presetName.active = true;
            presetName.setEditable(true);
        }
        if (loadButton != null) {
            loadButton.setMessage(Component.literal(startupSelected || buffsSelected ? "Run" : "Load"));
            loadButton.active = !creatingPreset;
        }
    }

    private String presetLabel() {
        if (creatingPreset) return "New preset: " + presetName.getValue().trim();
        if (startupSelected) return "Preset: Start up (" + selectedSkills.size() + "/3)";
        if (buffsSelected) return "Preset: Buffs (" + selectedSkills.size() + ")";
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        if (preset == null) return "Preset: none";
        int pinnedSlot = SkillToggleProfiles.pinnedSlot(preset.name());
        return "Preset: " + preset.name() + (pinnedSlot >= 0 ? " · Quick " + (pinnedSlot + 1) : "");
    }

    private String pinLabel() {
        if (startupSelected || buffsSelected) return "Protected";
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        int slot = preset == null ? -1 : SkillToggleProfiles.pinnedSlot(preset.name());
        return slot >= 0 ? "Unpin" : "Pin";
    }

    private void pinSelectedPreset() {
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
        if (preset == null) {
            ClientMessages.send(Minecraft.getInstance(), "Save or select a preset before pinning it.");
            return;
        }
        int current = SkillToggleProfiles.pinnedSlot(preset.name());
        if (current >= 0) {
            SkillToggleProfiles.unpinPreset(preset.name());
            recordFeedback("Unpinned " + preset.name() + " Preset", 0xFFFF7777);
            ClientMessages.send(Minecraft.getInstance(), "Unpinned preset from slot " + (current + 1) + ".");
        } else {
            int slot = SkillToggleProfiles.pinPreset(preset.name());
            if (slot >= 0) recordFeedback("Pinned " + preset.name() + " Preset", 0xFF67DFFF);
            ClientMessages.send(Minecraft.getInstance(), slot >= 0
                ? "Pinned preset to inventory slot " + (slot + 1) + "."
                : "All five inventory preset slots are full.");
        }
        refreshPresetPicker();
    }

    private void cyclePreset() {
        if (creatingPreset) {
            presetName.setValue("");
            return;
        }
        List<SkillToggleProfiles.Preset> presets = SkillToggleProfiles.presets();
        if (startupSelected) {
            startupSelected = false;
            buffsSelected = true;
            selectedSkills.clear();
            selectedSkills.addAll(SkillToggleProfiles.buffSkills());
            refreshPresetPicker();
            return;
        } else if (buffsSelected) {
            if (presets.isEmpty()) {
                buffsSelected = false;
                startupSelected = true;
                selectedSkills.clear();
                selectedSkills.addAll(SkillToggleProfiles.startupSkills());
                refreshPresetPicker();
                return;
            }
            buffsSelected = false;
            SkillToggleProfiles.selectPreset(0);
        } else {
            int current = SkillToggleProfiles.selectedPresetIndex();
            if (current + 1 >= presets.size()) {
                startupSelected = true;
                selectedSkills.clear();
                selectedSkills.addAll(SkillToggleProfiles.startupSkills());
                refreshPresetPicker();
                return;
            }
            SkillToggleProfiles.selectPreset(current + 1);
        }
        SkillToggleProfiles.Preset chosen = SkillToggleProfiles.selectedPreset();
        selectedSkills.clear();
        if (chosen != null) selectedSkills.addAll(chosen.skills());
        refreshPresetPicker();
    }

    private void saveSelectedSkills() {
        if (creatingPreset) return;
        if (startupSelected) SkillToggleProfiles.saveStartupSkills(selectedSkills);
        else if (buffsSelected) SkillToggleProfiles.saveBuffSkills(selectedSkills);
        else {
            SkillToggleProfiles.Preset preset = SkillToggleProfiles.selectedPreset();
            if (preset != null) SkillToggleProfiles.savePreset(preset.name(), selectedSkills);
        }
    }

    private void refreshCatalog() {
        var player = Minecraft.getInstance().player;
        catalog = SkillToggleApi.catalog(player);
        SkillLockStatus.refresh(player);
    }

    private int visibleRows() { return Math.max(1, (listBottom - listY) / ROW_HEIGHT); }
    private int visibleCategoryRows() { return Math.max(1, (categoryListBottom - listY) / ROW_HEIGHT); }

    private List<String> categories() {
        Set<String> found = new LinkedHashSet<>();
        for (SkillToggleApi.SkillInfo skill : catalog) {
            if (passesStatusFilters(skill)) found.add(skill.category());
        }
        List<String> result = new ArrayList<>();
        result.add("All skills");
        if (SkillLockStatus.hasLockedSkills() && categoryCount("Locked") > 0) result.add("Locked");
        for (String category : CATEGORY_ORDER) {
            if (found.remove(category) && categoryCount(category) > 0) result.add(category);
        }
        found.removeIf(category -> categoryCount(category) == 0);
        result.addAll(found);
        return result;
    }

    private int categoryCount(String category) {
        if (category.equals("Locked")) {
            int count = 0;
            for (SkillToggleApi.SkillInfo skill : catalog)
                if (SkillLockStatus.isLocked(skill.id()) && passesStatusFilters(skill)) count++;
            return count;
        }
        if (category.equals("All skills")) {
            int count = 0;
            for (SkillToggleApi.SkillInfo skill : catalog)
                if (passesStatusFilters(skill)) count++;
            return count;
        }
        int count = 0;
        for (SkillToggleApi.SkillInfo skill : catalog) {
            if (skill.category().equals(category) && passesStatusFilters(skill)) count++;
        }
        return count;
    }

    private List<SkillToggleApi.SkillInfo> visibleSkills() {
        String filter = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<SkillToggleApi.SkillInfo> result = new ArrayList<>();
        for (SkillToggleApi.SkillInfo info : catalog) {
            if (!passesStatusFilters(info)) continue;
            if (selectedCategory.equals("Locked")) {
                if (!SkillLockStatus.isLocked(info.id())) continue;
            } else if (!selectedCategory.equals("All skills") && !info.category().equals(selectedCategory)) continue;
            if (filter.isEmpty() || info.label().toLowerCase(Locale.ROOT).contains(filter)
                || info.id().toLowerCase(Locale.ROOT).contains(filter)) result.add(info);
        }
        return result;
    }

    private boolean passesStatusFilters(SkillToggleApi.SkillInfo skill) {
        return (!learnedOnly || skill.learned()) && (!activeOnly || skill.toggled())
            && (!presetOnly || selectedSkills.contains(skill.id()));
    }

    @Override
    public void tick() {
        super.tick();
        actionNotices.removeIf(notice -> --notice.ticks <= 0);
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            refreshCatalog();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE8081828);
        graphics.fill(left, top, left + panelWidth, top + 1, 0xFF32DFFF);
        graphics.fill(left, top + panelHeight - 1, left + panelWidth, top + panelHeight, 0xFF32DFFF);
        graphics.fill(left, top, left + 1, top + panelHeight, 0xFF32DFFF);
        graphics.fill(left + panelWidth - 1, top, left + panelWidth, top + panelHeight, 0xFF32DFFF);
        graphics.fill(left + 1, top + 1, left + panelWidth - 1, top + 24, 0xE0103550);
        graphics.drawCenteredString(font, "SKILL GROUPS", width / 2, top + 8, 0xFFE5F9FF);
        String lockText = SkillLockStatus.bonusLabel();
        graphics.drawString(font, lockText, left + panelWidth - font.width(lockText) - 12, top + 8, 0xFFFFD75E, false);

        int innerLeft = left + 12;
        int leftColumn = (panelWidth - 24) * 34 / 100;
        int rightLeft = innerLeft + leftColumn + 12;
        int rightWidth = panelWidth - 24 - leftColumn - 12;
        int separator = rightLeft - 7;
        graphics.fill(separator, listY - 5, separator + 1, listBottom, 0x8032DFFF);
        graphics.drawString(font, "Categories: left select, right toggle", innerLeft, listY - 16,
            0xFF85E8F7, false);
        graphics.drawString(font, "Skills: left select, middle wiki, right toggle", rightLeft + 5, listY - 16,
            0xFF85E8F7, false);

        List<String> categories = categories();
        categoryScroll = Math.min(categoryScroll, Math.max(0, categories.size() - visibleCategoryRows()));
        for (int row = 0; row < visibleCategoryRows() && row + categoryScroll < categories.size(); row++) {
            String category = categories.get(row + categoryScroll);
            int y = listY + row * ROW_HEIGHT;
            boolean selected = category.equals(selectedCategory);
            graphics.fill(innerLeft, y, innerLeft + leftColumn, y + ROW_HEIGHT - 2,
                selected ? 0xB02B8C88 : 0xA0103040);
            graphics.drawString(font, category + " (" + categoryCount(category) + ")", innerLeft + 6,
                y + 4, categoryColor(category), false);
            if (SkillLockStatus.categoryHasLocked(catalog, category)) drawLockIcon(graphics, innerLeft + leftColumn - 13, y + 4);
        }

        int historyX = innerLeft;
        int historyY = categoryListBottom + 4;
        int historyWidth = leftColumn;
        int historyHeight = Math.max(40, listBottom - historyY);
        graphics.fill(historyX, historyY, historyX + historyWidth, historyY + historyHeight, 0x70101D2C);
        graphics.fill(historyX, historyY, historyX + historyWidth, historyY + 1, 0x8032DFFF);
        graphics.fill(historyX, historyY + historyHeight - 1, historyX + historyWidth, historyY + historyHeight, 0x8032DFFF);
        int noticeY = historyY + historyHeight - 15;
        for (ActionNotice notice : actionNotices) {
            if (noticeY < historyY + 5) break;
            graphics.drawString(font, font.plainSubstrByWidth(notice.text(), historyWidth - 12),
                historyX + 6, noticeY, notice.color(), false);
            noticeY -= 14;
        }

        List<SkillToggleApi.SkillInfo> skills = visibleSkills();
        skillScroll = Math.min(skillScroll, Math.max(0, skills.size() - visibleRows()));
        for (int row = 0; row < visibleRows() && row + skillScroll < skills.size(); row++) {
            SkillToggleApi.SkillInfo skill = skills.get(row + skillScroll);
            int y = listY + row * ROW_HEIGHT;
            boolean included = selectedSkills.contains(skill.id());
            graphics.fill(rightLeft, y, rightLeft + rightWidth, y + ROW_HEIGHT - 2,
                included ? 0x9A176050 : 0x70101D2C);
            String categoryMarker = skill.magicNature().isEmpty() ? "" : " [" + skill.magicNature() + "]";
            int skillColor = skill.category().endsWith("Magic")
                ? magicSchoolColor(skill.magicSchool()) : categoryColor(skill.category());
            Component label = Component.literal(included ? "[✓] " : "[ ] ")
                .withColor(included ? 0x55FF75 : 0x9BAAB5)
                .append(Component.literal(skill.label())
                    .setStyle(Style.EMPTY.withItalic(!skill.learned()))
                    .withColor(skill.learned() ? skillColor : 0x8B969C))
                .append(Component.literal(categoryMarker).withColor(skill.magicNature().equals("S")
                    ? 0xFFBE82FF : 0xFF6DEBFF))
                .append(Component.literal(skill.learned() && skill.toggled() ? "  ON" : "")
                    .withColor(0x55FF75));
            int labelX = rightLeft + 5;
            if (SkillLockStatus.isLocked(skill.id())) {
                drawLockIcon(graphics, labelX, y + 4);
                labelX += 12;
            }
            graphics.drawString(font, label, labelX, y + 4, 0xFFFFFFFF, false);
        }
        if (catalog.isEmpty()) graphics.drawString(font, "Tensura skill registry is unavailable.", rightLeft + 6,
            listY + 5, 0xFFFFA56B, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static void drawLockIcon(GuiGraphics graphics, int x, int y) {
        int gold = 0xFFFFD75E;
        int shadow = 0xFF553D12;
        graphics.fill(x + 2, y, x + 7, y + 6, shadow);
        graphics.fill(x + 3, y + 1, x + 6, y + 5, gold);
        graphics.fill(x, y + 4, x + 9, y + 10, shadow);
        graphics.fill(x + 1, y + 5, x + 8, y + 9, gold);
        graphics.fill(x + 4, y + 6, x + 5, y + 8, shadow);
    }

    private int categoryColor(String category) {
        if (category.equals("Ultimate")) return 0xFFFF5555;
        if (category.equals("Unique")) return 0xFFFF9C45;
        if (category.equals("Extra")) return 0xFFFFD84D;
        if (category.equals("Common")) return 0xFF55FF75;
        if (category.equals("Resistances")) return 0xFFFFFFFF;
        if (category.equals("Intrinsic")) return 0xFF63C8FF;
        if (category.equals("Aspectual Magic")) return 0xFF48E9FF;
        if (category.equals("Spiritual Magic")) return 0xFFBE82FF;
        if (category.equals("All skills")) return 0xFF85E8F7;
        return 0xFFC5D6E0;
    }

    private int magicSchoolColor(String school) {
        if (school == null) return 0xFF48E9FF;
        return switch (school.toLowerCase(Locale.ROOT)) {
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
            default -> 0xFF48E9FF;
        };
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (presetName != null && presetName.isFocused()
            && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            createPreset();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (mouseY >= listY && mouseY < listBottom) {
            int row = ((int) mouseY - listY) / ROW_HEIGHT;
            int leftColumnEnd = left + 12 + (panelWidth - 24) * 34 / 100;
            if (mouseY < categoryListBottom && mouseX >= left + 12 && mouseX < leftColumnEnd
                && (button == 0 || button == 1)) {
                List<String> categories = categories();
                int index = categoryScroll + row;
                if (index >= 0 && index < categories.size()) {
                    String category = categories.get(index);
                    if (button == 0) {
                        selectedCategory = category;
                        skillScroll = 0;
                    } else {
                        SkillToggleApi.toggleCategory(Minecraft.getInstance().player, catalog, category);
                        refreshCatalog();
                    }
                    return true;
                }
            }
            int rightLeft = leftColumnEnd + 12;
            if ((button == 0 || button == 1 || button == 2) && mouseX >= rightLeft) {
                List<SkillToggleApi.SkillInfo> skills = visibleSkills();
                int index = skillScroll + row;
                if (index >= 0 && index < skills.size()) {
                    SkillToggleApi.SkillInfo skill = skills.get(index);
                    if (button == 2) {
                        requestSkillWiki(skill);
                    } else if (button == 0) {
                        boolean added;
                        if (selectedSkills.contains(skill.id())) {
                            selectedSkills.remove(skill.id());
                            added = false;
                        } else {
                            if (startupSelected && !creatingPreset && selectedSkills.size() >= 3) {
                                recordFeedback("Start up preset holds only 3 skills", 0xFFFFC45B);
                                return true;
                            }
                            selectedSkills.add(skill.id());
                            added = true;
                        }
                        saveSelectedSkills();
                        recordAction(added, skill.label(), 1);
                        refreshPresetPicker();
                    } else {
                        boolean turningOn = !skill.toggled();
                        boolean changed = SkillToggleApi.toggle(Minecraft.getInstance().player, skill.id(), turningOn);
                        if (changed) recordFeedback("Toggled " + (turningOn ? "on " : "off ") + skill.label(),
                            turningOn ? 0xFF55FF75 : 0xFFFF7777);
                        refreshCatalog();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void requestSkillWiki(SkillToggleApi.SkillInfo skill) {
        ResourceLocation id = ResourceLocation.tryParse(skill.id());
        if (id == null) return;
        URI page = URI.create("https://tensura-anarchy.com/skill/" + id.getNamespace() + "/"
            + id.getPath() + ".html");
        Minecraft minecraft = Minecraft.getInstance();
        HttpRequest request = HttpRequest.newBuilder(page).timeout(Duration.ofSeconds(6)).GET().build();
        CompletableFuture.supplyAsync(() -> {
            try {
                HttpResponse<String> response = WIKI_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 200 && response.statusCode() < 300)
                    return SkillDetailsScreen.cleanWebsiteText(response.body(), skill.label());
                return "";
            } catch (Exception ignored) {
                return "";
            }
        }).thenAccept(pageText -> minecraft.execute(() -> {
            if (minecraft.screen != this) return;
            String info = pageText.isBlank() ? skill.description() : pageText;
            if (info.isBlank() && minecraft.player != null) {
                minecraft.player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.65F, 0.55F);
            }
            minecraft.setScreen(new SkillDetailsScreen(this, skill, info,
                pageText.isBlank() ? "In-game description" : "Info pulled from Tensura Anarchy wiki"));
        }));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int direction = deltaY < 0 ? 1 : -1;
        int maxCategory = Math.max(0, categories().size() - visibleCategoryRows());
        int maxSkill = Math.max(0, visibleSkills().size() - visibleRows());
        if (mouseY >= listY && mouseY < categoryListBottom
            && mouseX < left + 12 + (panelWidth - 24) * 34 / 100) {
            categoryScroll = Math.max(0, Math.min(maxCategory, categoryScroll + direction));
            return true;
        }
        if (mouseY >= listY && mouseY < listBottom
            && mouseX >= left + 12 + (panelWidth - 24) * 34 / 100 + 12) {
            skillScroll = Math.max(0, Math.min(maxSkill, skillScroll + direction));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void onClose() {
        SkillToggleProfiles.save();
        Minecraft.getInstance().setScreen(parent);
    }
}
