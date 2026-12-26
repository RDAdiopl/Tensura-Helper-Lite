package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Binds learned skills to Tensura's Z/X/C slots on any of its nine ability presets. */
public final class SkillAbilityBindingScreen extends HelperScreen {
    private static final int ROW_HEIGHT = 20;
    private static final List<String> CATEGORY_ORDER = List.of("Ultimate", "Unique", "Extra", "Intrinsic",
        "Common", "Resistances", "Aspectual Magic", "Spiritual Magic", "Battlewill", "Other");
    private final Screen parent;
    private final List<Button> presetButtons = new ArrayList<>();
    private final List<Button> slotButtons = new ArrayList<>();
    private EditBox search;
    private int selectedPreset;
    private int selectedSlot;
    private String selectedCategory = "All skills";
    private int categoryScroll;
    private int categoryWidth;
    private int listLeft;
    private int listWidth;
    private int listTop;
    private int listBottom;
    private int scroll;
    private int ticks;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private List<SkillToggleApi.SkillInfo> learnedSkills = List.of();

    public SkillAbilityBindingScreen(Screen parent) {
        super(Component.literal("Ability Slots"));
        this.parent = parent;
        this.learnedSkills = learnedSkills();
        this.selectedPreset = activePreset();
        if (selectedPreset < 0 || selectedPreset > 8) selectedPreset = 0;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(780, width - 24);
        panelHeight = height - 20;
        panelX = (width - panelWidth) / 2;
        panelY = 10;
        int innerX = panelX + 16;
        int innerWidth = panelWidth - 32;
        categoryWidth = Math.max(130, innerWidth * 27 / 100);
        listLeft = innerX + categoryWidth + 12;
        listWidth = panelX + panelWidth - 16 - listLeft;
        int presetGap = 5;
        int presetWidth = (innerWidth - presetGap * 8) / 9;
        for (int i = 0; i < 9; i++) {
            final int preset = i;
            Button button = Button.builder(Component.literal(Integer.toString(i + 1)), clicked -> {
                selectedPreset = preset;
                scroll = 0;
                refreshButtons();
            }).bounds(innerX + i * (presetWidth + presetGap), panelY + 36, presetWidth, 20).build();
            presetButtons.add(button);
            addRenderableWidget(button);
        }

        int slotGap = 8;
        int slotWidth = (innerWidth - slotGap * 2 - 90) / 3;
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            Button button = Button.builder(Component.literal(slotLabel(i)), clicked -> {
                selectedSlot = slot;
                refreshButtons();
            }).bounds(innerX + i * (slotWidth + slotGap), panelY + 62, slotWidth, 24).build();
            slotButtons.add(button);
            addRenderableWidget(button);
        }
        addRenderableWidget(Button.builder(Component.literal("Clear"), button -> {
            if (sendSlot(selectedPreset, selectedSlot, null)) {
                ClientMessages.send(Minecraft.getInstance(), "Cleared " + slotKey(selectedSlot)
                    + " on ability preset " + (selectedPreset + 1) + ".");
            }
            refreshButtons();
        }).bounds(innerX + innerWidth - 86, panelY + 62, 86, 24).build());

        search = new EditBox(font, listLeft, panelY + 94, listWidth, 20, Component.literal("Search learned skills"));
        search.setMaxLength(80);
        search.setHint(Component.literal("Search learned skills..."));
        search.setResponder(value -> scroll = 0);
        addRenderableWidget(search);
        listTop = panelY + 120;
        listBottom = panelY + panelHeight - 32;
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> onClose())
            .bounds(panelX + panelWidth - 76, panelY + panelHeight - 26, 60, 18).build());
        refreshButtons();
    }

    private void refreshButtons() {
        int active = activePreset();
        for (int i = 0; i < presetButtons.size(); i++) {
            Button button = presetButtons.get(i);
            button.setMessage(Component.literal((i + 1) + (i == active ? " •" : "")));
            button.active = i != selectedPreset;
        }
        for (int i = 0; i < slotButtons.size(); i++) {
            slotButtons.get(i).setMessage(Component.literal(slotLabel(i)));
            slotButtons.get(i).active = i != selectedSlot;
        }
    }

    private String slotLabel(int slot) {
        String skill = readSlotName(selectedPreset, slot);
        String prefix = (slot == selectedSlot ? "» " : "") + slotKey(slot) + ": ";
        if (skill.isBlank()) return prefix + "(empty)";
        int max = Math.max(8, (panelWidth > 0 ? (panelWidth - 132) / 21 : 18));
        return prefix + (skill.length() > max ? skill.substring(0, max - 1) + "…" : skill);
    }

    private String slotKey(int slot) { return switch (slot) { case 0 -> "Z"; case 1 -> "X"; default -> "C"; }; }

    private String readSlotName(int preset, int slot) {
        Object skill = readSlotSkill(preset, slot);
        if (skill == null) return "";
        try {
            Object name = skill.getClass().getMethod("getName").invoke(skill);
            return (String) name.getClass().getMethod("getString").invoke(name);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return String.valueOf(skill);
        }
    }

    private Object readSlotSkill(int preset, int slot) {
        try {
            Object storage = abilityStorage();
            Object abilitySlot = storage.getClass().getMethod("getAbilitySlot", int.class, int.class)
                .invoke(storage, preset, slot);
            return abilitySlot.getClass().getMethod("getSkill").invoke(abilitySlot);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    private List<SkillToggleApi.SkillInfo> learnedSkills() {
        if (Minecraft.getInstance().player == null) return List.of();
        return SkillToggleApi.catalog(Minecraft.getInstance().player).stream()
            .filter(SkillToggleApi.SkillInfo::learned).toList();
    }

    private int activePreset() {
        try {
            return ((Number) abilityStorage().getClass().getMethod("getActivePreset").invoke(abilityStorage())).intValue();
        } catch (ReflectiveOperationException | RuntimeException ignored) { return -1; }
    }

    private Object abilityStorage() throws ReflectiveOperationException {
        Minecraft minecraft = Minecraft.getInstance();
        Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
        return storages.getMethod("getAbilityFrom", net.minecraft.world.entity.LivingEntity.class)
            .invoke(null, minecraft.player);
    }

    private boolean sendSlot(int preset, int slot, ResourceLocation skill) {
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
            Object payload = packet.getMethod("changeAbilityPacket", int.class, int.class, ResourceLocation.class, int.class)
                .invoke(null, slot, preset, skill, 0);
            Class<?> manager = Class.forName("dev.architectury.networking.NetworkManager");
            Class<?> customPayload = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
            manager.getMethod("sendToServer", customPayload).invoke(null, payload);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }

    private List<SkillToggleApi.SkillInfo> visibleSkills() {
        String filter = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        return learnedSkills.stream()
            .filter(skill -> selectedCategory.equals("All skills") || selectedCategory.equals(skill.category()))
            .filter(skill -> filter.isEmpty() || skill.label().toLowerCase(Locale.ROOT).contains(filter)
                || skill.id().toLowerCase(Locale.ROOT).contains(filter)).toList();
    }

    private List<String> categories() {
        List<String> result = new ArrayList<>();
        result.add("All skills");
        for (String category : CATEGORY_ORDER) {
            if (learnedSkills.stream().anyMatch(skill -> skill.category().equals(category))) result.add(category);
        }
        for (String category : learnedSkills.stream().map(SkillToggleApi.SkillInfo::category).distinct().toList()) {
            if (!result.contains(category)) result.add(category);
        }
        return result;
    }

    private int categoryCount(String category) {
        if (category.equals("All skills")) return learnedSkills.size();
        return (int) learnedSkills.stream().filter(skill -> skill.category().equals(category)).count();
    }

    private int visibleRows() { return Math.max(1, (listBottom - listTop) / ROW_HEIGHT); }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % 20 == 0) {
            learnedSkills = learnedSkills();
            refreshButtons();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xE8081828);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, 0xFF32DFFF);
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF32DFFF);
        graphics.fill(panelX, panelY, panelX + 1, panelY + panelHeight, 0xFF32DFFF);
        graphics.fill(panelX + panelWidth - 1, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF32DFFF);
        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + 26, 0xE0103550);
        graphics.drawCenteredString(font, "ABILITY SLOTS  ·  SELECT PRESET, THEN Z / X / C", width / 2, panelY + 8, 0xFFE5F9FF);
        int innerX = panelX + 16;
        int listTopY = listTop - 18;
        graphics.drawString(font, "Skill categories", innerX, listTopY, 0xFF85E8F7, false);
        graphics.drawString(font, "Learned skills  ·  click to bind to " + slotKey(selectedSlot),
            listLeft, listTopY, 0xFF85E8F7, false);

        List<String> categories = categories();
        int categoryRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        categoryScroll = Math.min(categoryScroll, Math.max(0, categories.size() - categoryRows));
        for (int row = 0; row < categoryRows && categoryScroll + row < categories.size(); row++) {
            String category = categories.get(categoryScroll + row);
            int y = listTop + row * ROW_HEIGHT;
            graphics.fill(innerX, y, innerX + categoryWidth, y + ROW_HEIGHT - 2,
                category.equals(selectedCategory) ? 0xB02B8C88 : 0x70101D2C);
            graphics.drawString(font, category + " (" + categoryCount(category) + ")", innerX + 6, y + 4,
                categoryColor(category), false);
        }
        graphics.fill(listLeft - 7, listTop, listLeft - 6, listBottom, 0x8032DFFF);

        List<SkillToggleApi.SkillInfo> skills = visibleSkills();
        String currentSkillId = String.valueOf(readRegistryName(readSlotSkill(selectedPreset, selectedSlot)));
        scroll = Math.min(scroll, Math.max(0, skills.size() - visibleRows()));
        for (int row = 0; row < visibleRows() && scroll + row < skills.size(); row++) {
            SkillToggleApi.SkillInfo skill = skills.get(scroll + row);
            int y = listTop + row * ROW_HEIGHT;
            boolean inCurrentSlot = skill.id().equals(currentSkillId);
            graphics.fill(listLeft, y, listLeft + listWidth, y + ROW_HEIGHT - 2,
                inCurrentSlot ? 0x9A176050 : 0x70101D2C);
            graphics.drawString(font, skill.label(), listLeft + 8, y + 4,
                categoryColor(skill.category()), false);
        }
        if (skills.isEmpty()) graphics.drawCenteredString(font, "No learned skills match.", listLeft + listWidth / 2, listTop + 8, 0xFFFFC45B);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private int categoryColor(String category) {
        return switch (category) {
            case "Ultimate" -> 0xFFFF5F65;
            case "Unique" -> 0xFFFF9C45;
            case "Extra" -> 0xFFFFD84D;
            case "Common" -> 0xFF55FF75;
            case "Resistances" -> 0xFFFFFFFF;
            case "Intrinsic" -> 0xFF63C8FF;
            case "Aspectual Magic" -> 0xFF48E9FF;
            case "Spiritual Magic" -> 0xFFBE82FF;
            case "All skills" -> 0xFF85E8F7;
            default -> 0xFFE3F4FA;
        };
    }

    private Object readRegistryName(Object skill) {
        if (skill == null) return "";
        try { return skill.getClass().getMethod("getRegistryName").invoke(skill); }
        catch (ReflectiveOperationException | RuntimeException ignored) { return ""; }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseY >= listTop && mouseY < listBottom && mouseX >= panelX + 16 && mouseX < panelX + 16 + categoryWidth) {
            int row = ((int) mouseY - listTop) / ROW_HEIGHT;
            int index = categoryScroll + row;
            List<String> categories = categories();
            if (index >= 0 && index < categories.size()) {
                selectedCategory = categories.get(index);
                scroll = 0;
            }
            return true;
        }
        if (button == 0 && mouseY >= listTop && mouseY < listBottom && mouseX >= listLeft && mouseX < listLeft + listWidth) {
            int index = scroll + ((int) mouseY - listTop) / ROW_HEIGHT;
            List<SkillToggleApi.SkillInfo> skills = visibleSkills();
            if (index >= 0 && index < skills.size()) {
                SkillToggleApi.SkillInfo skill = skills.get(index);
                ResourceLocation id = ResourceLocation.tryParse(skill.id());
                if (id != null && sendSlot(selectedPreset, selectedSlot, id)) {
                    ClientMessages.send(Minecraft.getInstance(), "Bound " + skill.label() + " to " + slotKey(selectedSlot)
                        + " on ability preset " + (selectedPreset + 1) + ".");
                    refreshButtons();
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (mouseY >= listTop && mouseY < listBottom) {
            int direction = deltaY < 0 ? 1 : -1;
            if (mouseX < panelX + 16 + categoryWidth) {
                int maxCategory = Math.max(0, categories().size() - visibleRows());
                categoryScroll = Math.max(0, Math.min(maxCategory, categoryScroll + direction));
                return true;
            }
            if (mouseX >= listLeft) {
                int max = Math.max(0, visibleSkills().size() - visibleRows());
                scroll = Math.max(0, Math.min(max, scroll + direction));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
