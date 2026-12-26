package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Search entity types by name or mod, then pin them to the tracker HUD. */
public final class EntityTrackerScreen extends HelperScreen {
    private static final int PANEL_WIDTH = 380;
    private static final int PANEL_HEIGHT = 310;
    private static final int VISIBLE_ENTITIES = 4;
    private static final int VISIBLE_PINS = 4;
    private final Screen parent;
    private final List<EntityEntry> entities = new ArrayList<>();
    private final List<String> categories = new ArrayList<>();
    private final List<AbstractWidget> rows = new ArrayList<>();
    private final List<AbstractWidget> categoryWidgets = new ArrayList<>();
    private EditBox search;
    private Button categoryButton;
    private Button colorButton;
    private Button scaleButton;
    private Button moveButton;
    private String query = "";
    private String selectedCategory = "All mods";
    private boolean categoryDropdownOpen;
    private int categoryOffset;
    private int entityOffset;
    private int pinOffset;
    private int left;
    private int top;

    private record EntityEntry(String id, String label, String mod) {}

    public EntityTrackerScreen(Screen parent) {
        super(Component.literal("Entity Tracker"));
        this.parent = parent;
        loadEntities();
    }

    private void loadEntities() {
        Set<String> mods = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            EntityType<?> type = entry.getValue();
            if (id == null || type == null) continue;
            if (id.toString().equals("minecraft:player")) continue;
            entities.add(new EntityEntry(id.toString(), type.getDescription().getString(), id.getNamespace()));
            mods.add(id.getNamespace());
        }
        entities.sort(Comparator.comparing(EntityEntry::mod, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(EntityEntry::label, String.CASE_INSENSITIVE_ORDER));
        categories.add("All mods");
        categories.addAll(mods);
    }

    @Override
    protected void init() {
        left = Math.max(4, (width - PANEL_WIDTH) / 2);
        top = Math.max(4, (height - PANEL_HEIGHT) / 2);
        search = new EditBox(font, left + 12, top + 32, 222, 20, Component.literal("Search entities"));
        search.setMaxLength(64);
        search.setHint(Component.literal("Search mobs or IDs"));
        search.setResponder(value -> {
            query = value;
            entityOffset = 0;
            rebuildRows();
        });
        if (!query.isEmpty()) search.setValue(query);
        addRenderableWidget(search);
        categoryButton = Button.builder(Component.literal(categoryLabel()), button -> {
            categoryDropdownOpen = !categoryDropdownOpen;
            categoryOffset = 0;
            rebuildCategoryDropdown();
        }).bounds(left + 240, top + 32, 128, 20).build();
        addRenderableWidget(categoryButton);
        colorButton = Button.builder(Component.literal(colorLabel()), button -> {
            EntityTracker.cycleHighlightColor();
            button.setMessage(Component.literal(colorLabel()));
        }).bounds(left + 12, top + 55, 106, 18).build();
        addRenderableWidget(colorButton);
        addRenderableWidget(Button.builder(Component.literal(alertModeLabel()), button -> {
            ModuleSettings.entityTrackerAlertMode = (ModuleSettings.entityTrackerAlertMode + 1) % 3;
            ModuleSettings.entityTrackerAlert = ModuleSettings.entityTrackerAlertMode != 0;
            EntityTracker.resetAlert();
            ModuleSettings.save();
            button.setMessage(Component.literal(alertModeLabel()));
        }).bounds(left + 124, top + 55, 114, 18).build());
        addRenderableWidget(Button.builder(Component.literal("−"), button -> changeAlertVolume(-0.1F))
            .bounds(left + 244, top + 55, 22, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), button -> changeAlertVolume(0.1F))
            .bounds(left + 346, top + 55, 22, 18).build());
        rebuildRows();
        moveButton = Button.builder(Component.literal(moveLabel()), button -> {
            EntityTracker.setMoveMode(!EntityTracker.isMoveMode());
            button.setMessage(Component.literal(moveLabel()));
        }).bounds(left + 8, top + 278, 58, 20).build();
        addRenderableWidget(moveButton);
        addRenderableWidget(Button.builder(Component.literal(highlightLabel()), button -> {
            ModuleSettings.entityTrackerHighlight = !ModuleSettings.entityTrackerHighlight;
            ModuleSettings.save();
            button.setMessage(Component.literal(highlightLabel()));
        }).bounds(left + 68, top + 278, 70, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−"), button -> changeScale(-10))
            .bounds(left + 144, top + 278, 20, 20).build());
        scaleButton = Button.builder(Component.literal(scaleLabel()), button -> {})
            .bounds(left + 168, top + 278, 66, 20).build();
        addRenderableWidget(scaleButton);
        addRenderableWidget(Button.builder(Component.literal("+"), button -> changeScale(10))
            .bounds(left + 238, top + 278, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
            .bounds(left + 264, top + 278, 100, 20).build());
    }

    private String categoryLabel() {
        String category = selectedCategory;
        return category.length() > 17 ? category.substring(0, 16) + "…" : category;
    }

    private String highlightLabel() {
        return "Highlight: " + (ModuleSettings.entityTrackerHighlight ? "ON" : "OFF");
    }

    private String alertModeLabel() {
        return "Alert: " + switch (ModuleSettings.entityTrackerAlertMode) {
            case 1 -> "Once";
            case 2 -> "Repeat";
            default -> "Off";
        };
    }

    private void changeAlertVolume(float delta) {
        ModuleSettings.entityTrackerAlertVolume = Math.max(0, Math.min(3,
            Math.round((ModuleSettings.entityTrackerAlertVolume + delta) * 10.0F) / 10.0F));
        ModuleSettings.save();
    }

    private String moveLabel() {
        return EntityTracker.isMoveMode() ? "Stop Move" : "Move HUD";
    }

    private String colorLabel() {
        return "Glow color: " + EntityTracker.highlightColorLabel();
    }

    private String scaleLabel() {
        return ModuleSettings.entityTrackerScale + "%";
    }

    private void changeScale(int amount) {
        ModuleSettings.entityTrackerScale = Math.max(50, Math.min(100, ModuleSettings.entityTrackerScale + amount));
        ModuleSettings.save();
        if (scaleButton != null) scaleButton.setMessage(Component.literal(scaleLabel()));
    }

    private List<EntityEntry> filteredEntities() {
        String needle = query.trim().toLowerCase(Locale.ROOT);
        String category = selectedCategory;
        List<EntityEntry> matches = new ArrayList<>();
        for (EntityEntry entry : entities) {
            if (!category.equals("All mods") && !entry.mod().equalsIgnoreCase(category)) continue;
            if (!needle.isEmpty() && !entry.label().toLowerCase(Locale.ROOT).contains(needle)
                && !entry.id().toLowerCase(Locale.ROOT).contains(needle)) continue;
            matches.add(entry);
        }
        return matches;
    }

    private void rebuildCategoryDropdown() {
        for (AbstractWidget widget : categoryWidgets) removeWidget(widget);
        categoryWidgets.clear();
        if (!categoryDropdownOpen) return;
        List<String> matches = filteredCategories();
        categoryOffset = Math.min(categoryOffset, Math.max(0, matches.size() - 6));
        int end = Math.min(matches.size(), categoryOffset + 6);
        for (int i = categoryOffset; i < end; i++) {
            String category = matches.get(i);
            int y = top + 75 + (i - categoryOffset) * 18;
            Button option = Button.builder(Component.literal(category), button -> {
                selectedCategory = category;
                categoryDropdownOpen = false;
                entityOffset = 0;
                categoryButton.setMessage(Component.literal(categoryLabel()));
                rebuildCategoryDropdown();
                rebuildRows();
            }).bounds(left + 170, y, PANEL_WIDTH - 182, 18).build();
            categoryWidgets.add(option);
            addRenderableWidget(option);
        }
    }

    private List<String> filteredCategories() {
        return categories;
    }

    private void rebuildRows() {
        for (AbstractWidget row : rows) removeWidget(row);
        rows.clear();
        List<EntityEntry> matches = filteredEntities();
        entityOffset = Math.min(entityOffset, Math.max(0, matches.size() - VISIBLE_ENTITIES));
        int entityEnd = Math.min(matches.size(), entityOffset + VISIBLE_ENTITIES);
        for (int i = entityOffset; i < entityEnd; i++) {
            EntityEntry entry = matches.get(i);
            int y = top + 79 + (i - entityOffset) * 21;
            String label = trim(entry.label(), 265);
            Button name = Button.builder(Component.literal(label), button -> toggle(entry)).
                bounds(left + 12, y, 306, 19).build();
            Button pin = Button.builder(Component.literal(EntityTracker.isTracked(entry.id()) ? "−" : "+"),
                button -> toggle(entry)).bounds(left + 322, y, 46, 19).build();
            rows.add(name);
            rows.add(pin);
            addRenderableWidget(name);
            addRenderableWidget(pin);
        }

        List<String> pins = EntityTracker.trackedIds();
        pinOffset = Math.min(pinOffset, Math.max(0, pins.size() - VISIBLE_PINS));
        int pinEnd = Math.min(pins.size(), pinOffset + VISIBLE_PINS);
        for (int i = pinOffset; i < pinEnd; i++) {
            String id = pins.get(i);
            int y = top + 188 + (i - pinOffset) * 20;
            Button label = Button.builder(Component.literal(trim(resolveName(id) + " · " + id, 265)),
                button -> toggle(new EntityEntry(id, resolveName(id), namespace(id))))
                .bounds(left + 12, y, 306, 18).build();
            Button remove = Button.builder(Component.literal("×"),
                button -> toggle(new EntityEntry(id, resolveName(id), namespace(id))))
                .bounds(left + 322, y, 46, 18).build();
            rows.add(label);
            rows.add(remove);
            addRenderableWidget(label);
            addRenderableWidget(remove);
        }
    }

    private void toggle(EntityEntry entry) {
        boolean wasTracked = EntityTracker.isTracked(entry.id());
        if (!wasTracked && ModuleSettings.trackedEntityIds.size() >= EntityTracker.MAX_TRACKED_TYPES) {
            return;
        }
        EntityTracker.toggleTracked(entry.id());
        rebuildRows();
    }

    private String resolveName(String id) {

        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return id;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(location);
        return type == null ? id : type.getDescription().getString();
    }

    private String namespace(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? "minecraft" : location.getNamespace();
    }

    private String trim(String value, int pixelWidth) {
        if (font.width(value) <= pixelWidth) return value;
        String result = value;
        while (!result.isEmpty() && font.width(result + "…") > pixelWidth) {
            result = result.substring(0, result.length() - 1);
        }
        return result + "…";
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int right = left + PANEL_WIDTH;
        int bottom = top + PANEL_HEIGHT;
        graphics.fill(left, top, right, bottom, 0xE8081A29);
        graphics.fill(left, top, right, top + 2, 0xFF35D6F4);
        graphics.fill(left, bottom - 2, right, bottom, 0xFF35D6F4);
        graphics.fill(left, top, left + 2, bottom, 0xFF35D6F4);
        graphics.fill(right - 2, top, right, bottom, 0xFF35D6F4);
        graphics.fill(left + 2, top + 2, right - 2, top + 25, 0xE0113450);
        graphics.drawCenteredString(font, "ENTITY TRACKER", width / 2, top + 9, 0xFFE7F9FF);
        graphics.drawCenteredString(font, String.format(Locale.ROOT, "Alert volume: %.1f", ModuleSettings.entityTrackerAlertVolume),
            left + 305, top + 60, 0xFFFFD479);
        graphics.drawString(font, "Pinned " + ModuleSettings.trackedEntityIds.size() + "/"
            + EntityTracker.MAX_TRACKED_TYPES + " · nearest loaded match", left + 12, top + 174, 0xFF6CEAFF, false);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (categoryDropdownOpen) {
            int menuLeft = left + 168;
            int menuRight = left + PANEL_WIDTH - 6;
            graphics.fill(menuLeft, top + 73, menuRight, top + 185, 0xFF071522);
            graphics.fill(menuLeft, top + 73, menuRight, top + 74, 0xFF55DDF5);
            graphics.fill(menuLeft, top + 184, menuRight, top + 185, 0xFF55DDF5);
            for (AbstractWidget widget : categoryWidgets) widget.render(graphics, mouseX, mouseY, partialTick);
        }
        EntityTracker.renderPreview(graphics, Minecraft.getInstance());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (EntityTracker.previewMouseClicked(mouseX, mouseY, button, width, height)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (EntityTracker.previewMouseDragged(mouseX, mouseY, width, height)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (EntityTracker.previewMouseReleased(mouseX, mouseY, button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (categoryDropdownOpen && mouseX >= left + 168 && mouseX <= left + PANEL_WIDTH - 6
            && mouseY >= top + 73 && mouseY <= top + 185) {
            int max = Math.max(0, filteredCategories().size() - 6);
            categoryOffset = Math.max(0, Math.min(max, categoryOffset + (deltaY < 0 ? 1 : -1)));
            rebuildCategoryDropdown();
            return true;
        }
        List<EntityEntry> matches = filteredEntities();
        if (mouseX >= left && mouseX <= left + PANEL_WIDTH && mouseY >= top + 78 && mouseY <= top + 164) {
            entityOffset = Math.max(0, Math.min(Math.max(0, matches.size() - VISIBLE_ENTITIES),
                entityOffset + (deltaY < 0 ? 1 : -1)));
            rebuildRows();
            return true;
        }
        if (mouseX >= left && mouseX <= left + PANEL_WIDTH && mouseY >= top + 184 && mouseY <= top + 270) {
            int max = Math.max(0, ModuleSettings.trackedEntityIds.size() - VISIBLE_PINS);
            pinOffset = Math.max(0, Math.min(max, pinOffset + (deltaY < 0 ? 1 : -1)));
            rebuildRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void onClose() {
        EntityTracker.setMoveMode(false);
        Minecraft.getInstance().setScreen(parent);
    }
}
