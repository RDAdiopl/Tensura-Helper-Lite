package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local Great Sage-style bookmark list for Tensura spatial warps. */
public final class WarpsScreen extends HelperScreen {
    private static final int VISIBLE_ROWS = 5;
    private static final int CATEGORY_THRESHOLD = 5;
    private static final double NEAR_WARP_DISTANCE = 50.0;
    private static final Pattern NUMBERED_WARP = Pattern.compile("^(.*?)(?:\\s*#?\\d+)$");
    private static final Set<String> expandedCategories = new LinkedHashSet<>();
    private final Screen parent;
    private int scrollOffset;
    private EditBox nameField;
    private EditBox searchField;
    private String searchQuery = "";
    private String pendingAction;
    private SavedWarp pendingWarp;
    private long pendingActionUntil;
    private int pendingButtonX;
    private int pendingButtonY;
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();

    private record DisplayRow(Integer warpIndex, String category, int groupSize) {
        static DisplayRow warp(int index) { return new DisplayRow(index, null, 0); }
        static DisplayRow category(String name, int size) { return new DisplayRow(null, name, size); }
        boolean isCategory() { return category != null; }
    }

    public WarpsScreen(Screen parent) {
        this(parent, 0);
    }

    private WarpsScreen(Screen parent, int scrollOffset) {
        super(Component.literal("Warps"));
        this.parent = parent;
        this.scrollOffset = Math.max(0, scrollOffset);
    }

    @Override
    protected void init() {
        int center = width / 2;
        int top = Math.max(10, height / 2 - 130);
        int left = center - 162;
        nameField = new EditBox(font, left + 12, top + 32, 196, 20, Component.literal("Warp name"));
        nameField.setMaxLength(40);
        nameField.setHint(Component.literal("Warp name"));
        addRenderableWidget(nameField);
        addRenderableWidget(Button.builder(Component.literal("Save current"), button -> saveCurrentWarp())
            .bounds(left + 214, top + 32, 98, 20).build());
        searchField = new EditBox(font, left + 12, top + 57, 300, 20, Component.literal("Search warps"));
        searchField.setMaxLength(40);
        searchField.setHint(Component.literal("Search warps by name or dimension"));
        searchField.setResponder(value -> {
            searchQuery = value;
            scrollOffset = 0;
            clearPendingAction();
            rebuildRows();
        });
        addRenderableWidget(searchField);
        if (!searchQuery.isEmpty()) searchField.setValue(searchQuery);
        rebuildRows();
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> onClose())
            .bounds(center - 46, top + 232, 92, 20).build());
    }

    private void rebuildRows() {
        for (AbstractWidget widget : rowWidgets) removeWidget(widget);
        rowWidgets.clear();
        List<DisplayRow> rows = displayRows();
        scrollOffset = Math.min(scrollOffset, Math.max(0, rows.size() - VISIBLE_ROWS));
        int center = width / 2;
        int top = Math.max(10, height / 2 - 130);
        int left = center - 162;
        int end = Math.min(rows.size(), scrollOffset + VISIBLE_ROWS);
        for (int row = scrollOffset; row < end; row++) {
            DisplayRow displayRow = rows.get(row);
            int rowY = top + 83 + (row - scrollOffset) * 26;
            if (displayRow.isCategory()) {
                String key = displayRow.category().toLowerCase(Locale.ROOT);
                boolean expanded = expandedCategories.contains(key);
                Button categoryButton = Button.builder(Component.literal((expanded ? "− " : "+ ")
                    + displayRow.category() + " (" + displayRow.groupSize() + ")"), button -> {
                    if (!expandedCategories.add(key)) expandedCategories.remove(key);
                    rebuildRows();
                }).bounds(left + 12, rowY, 238, 20).build();
                Button cooldownButton = Button.builder(Component.literal(""), button -> {
                    WarpCooldowns.toggleCategory(key);
                }).bounds(left + 260, rowY, 50, 20).build();
                rowWidgets.add(categoryButton);
                rowWidgets.add(cooldownButton);
                addRenderableWidget(categoryButton);
                addRenderableWidget(cooldownButton);
                continue;
            }

            int index = displayRow.warpIndex();
            Button warpButton = Button.builder(Component.literal("W"), button -> {
                if (index >= ModuleSettings.savedWarps.size()) return;
                SavedWarp warp = ModuleSettings.savedWarps.get(index);
                if (CompassTeleportLink.requestWarp(Minecraft.getInstance(), warp)) {
                    WarpCooldowns.onWarpRequested(Minecraft.getInstance(), warp);
                    ClientMessages.send(Minecraft.getInstance(), "Warp requested: " + warp.name());
                    Minecraft.getInstance().setScreen(null);
                }
            }).bounds(left + 257, rowY, 18, 20).build();
            SavedWarp rowWarp = ModuleSettings.savedWarps.get(index);
            Button resetButton = Button.builder(Component.literal(isConfirming("reset", rowWarp) ? "?" : "R"), button -> {
                if (confirmOrArm("reset", rowWarp, left + 276, rowY)) {
                    WarpCooldowns.resetWarp(rowWarp);
                    clearPendingAction();
                    rebuildRows();
                }
            }).bounds(left + 276, rowY, 18, 20).build();
            resetButton.active = WarpCooldowns.remainingMillis(rowWarp) > 0;
            Button deleteButton = Button.builder(Component.literal(isConfirming("delete", rowWarp) ? "?" : "X"), button -> {
                if (confirmOrArm("delete", rowWarp, left + 295, rowY)) {
                    ModuleSettings.savedWarps.remove(rowWarp);
                    WarpCooldowns.resetWarp(rowWarp);
                    ModuleSettings.save();
                    clearPendingAction();
                    rebuildRows();
                }
            }).bounds(left + 295, rowY, 18, 20).build();
            rowWidgets.add(warpButton);
            rowWidgets.add(resetButton);
            rowWidgets.add(deleteButton);
            addRenderableWidget(warpButton);
            addRenderableWidget(resetButton);
            addRenderableWidget(deleteButton);
        }
    }

    private boolean confirmOrArm(String action, SavedWarp warp, int buttonX, int buttonY) {
        if (isConfirming(action, warp) && System.currentTimeMillis() <= pendingActionUntil) return true;
        pendingAction = action;
        pendingWarp = warp;
        pendingActionUntil = System.currentTimeMillis() + 3_000L;
        pendingButtonX = buttonX;
        pendingButtonY = buttonY;
        rebuildRows();
        return false;
    }

    private boolean isConfirming(String action, SavedWarp warp) {
        return action.equals(pendingAction) && warp.equals(pendingWarp)
            && System.currentTimeMillis() <= pendingActionUntil;
    }

    private void clearPendingAction() {
        pendingAction = null;
        pendingWarp = null;
        pendingActionUntil = 0;
    }

    private List<DisplayRow> displayRows() {
        String query = searchField == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);
        if (!query.isEmpty()) {
            List<DisplayRow> matching = new ArrayList<>();
            for (int i = 0; i < ModuleSettings.savedWarps.size(); i++) {
                if (matchesSearch(ModuleSettings.savedWarps.get(i), query)) matching.add(DisplayRow.warp(i));
            }
            return matching;
        }

        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (int i = 0; i < ModuleSettings.savedWarps.size(); i++) {
            String base = categoryBase(ModuleSettings.savedWarps.get(i).name());
            if (base == null) continue;
            String key = base.toLowerCase(Locale.ROOT);
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(i);
            labels.putIfAbsent(key, base);
        }

        List<DisplayRow> rows = new ArrayList<>();
        Set<String> renderedGroups = new LinkedHashSet<>();
        for (int i = 0; i < ModuleSettings.savedWarps.size(); i++) {
            String base = categoryBase(ModuleSettings.savedWarps.get(i).name());
            String key = base == null ? null : base.toLowerCase(Locale.ROOT);
            List<Integer> group = key == null ? null : groups.get(key);
            if (group == null || group.size() < CATEGORY_THRESHOLD) {
                rows.add(DisplayRow.warp(i));
                continue;
            }
            if (renderedGroups.add(key)) {
                rows.add(DisplayRow.category(labels.get(key), group.size()));
                if (expandedCategories.contains(key)) {
                    for (int member : group) rows.add(DisplayRow.warp(member));
                }
            }
        }
        return rows;
    }

    private boolean matchesSearch(SavedWarp warp, String query) {
        String searchable = (warp.name() + " " + warp.dimension() + " " + warp.x() + " " + warp.y() + " " + warp.z())
            .toLowerCase(Locale.ROOT);
        return searchable.contains(query);
    }

    private static String categoryBase(String name) {
        Matcher matcher = NUMBERED_WARP.matcher(name.trim());
        if (!matcher.matches()) return null;
        String base = matcher.group(1).trim();
        return base.isEmpty() ? null : base;
    }

    static String cooldownCategoryFor(SavedWarp warp) {
        String base = categoryBase(warp.name());
        if (base == null) return null;
        String key = base.toLowerCase(Locale.ROOT);
        long matchingCount = ModuleSettings.savedWarps.stream()
            .filter(saved -> key.equals(categoryBase(saved.name()) == null ? null
                : categoryBase(saved.name()).toLowerCase(Locale.ROOT))).count();
        return matchingCount >= CATEGORY_THRESHOLD ? key : null;
    }

    private void saveCurrentWarp() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        Vec3 position = minecraft.player.position();
        String entered = nameField.getValue().trim();
        String name = entered.isEmpty() ? "Warp " + (ModuleSettings.savedWarps.size() + 1) : entered;
        String dimension = minecraft.level.dimension().location().toString();
        ModuleSettings.savedWarps.add(new SavedWarp(name, position.x, position.y, position.z, dimension));
        ModuleSettings.save();
        minecraft.setScreen(new WarpsScreen(parent, 0));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (pendingAction != null && System.currentTimeMillis() > pendingActionUntil) {
            clearPendingAction();
            rebuildRows();
        }
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int top = Math.max(10, height / 2 - 130);
        int left = center - 162;
        graphics.fill(left, top, left + 324, top + 260, 0xD9081828);
        graphics.fill(left + 2, top + 2, left + 322, top + 25, 0xE0103550);
        graphics.fill(left, top, left + 324, top + 1, 0xFF32DFFF);
        graphics.fill(left, top + 259, left + 324, top + 260, 0xFF32DFFF);
        graphics.fill(left, top, left + 1, top + 260, 0xFF32DFFF);
        graphics.fill(left + 323, top, left + 324, top + 260, 0xFF32DFFF);
        graphics.drawCenteredString(font, "WARPS", center, top + 9, 0xFFE5F9FF);

        List<DisplayRow> rows = displayRows();
        int start = Math.min(scrollOffset, Math.max(0, rows.size() - VISIBLE_ROWS));
        int end = Math.min(rows.size(), start + VISIBLE_ROWS);
        for (int row = start; row < end; row++) {
            DisplayRow displayRow = rows.get(row);
            int rowY = top + 83 + (row - start) * 26;
            if (displayRow.isCategory()) {
                graphics.fill(left + 9, rowY, left + 314, rowY + 22, 0xB038B8E8);
                graphics.fill(left + 10, rowY + 1, left + 313, rowY + 21, 0xE0103550);
                boolean expanded = expandedCategories.contains(displayRow.category().toLowerCase(Locale.ROOT));
                graphics.drawString(font, (expanded ? "− " : "+ ") + displayRow.category()
                    + " (" + displayRow.groupSize() + ")", left + 16, rowY + 6, 0xFFE9F7FF, true);
                continue;
            }
            SavedWarp warp = ModuleSettings.savedWarps.get(displayRow.warpIndex());
            graphics.fill(left + 9, rowY, left + 314, rowY + 22, 0x8038B8E8);
            graphics.fill(left + 10, rowY + 1, left + 313, rowY + 21, 0xA2081B2B);
            String cooldownCategory = cooldownCategoryFor(warp);
            long cooldownRemaining = cooldownCategory != null && WarpCooldowns.isCategoryEnabled(cooldownCategory)
                ? WarpCooldowns.remainingMillis(warp) : 0L;
            int cooldownColor = WarpCooldowns.colorFor(cooldownRemaining);
            graphics.drawString(font, font.plainSubstrByWidth(warp.name(), 168), left + 15, rowY + 2,
                cooldownColor, true);
            String cooldownText = WarpCooldowns.formatRemaining(cooldownRemaining);
            if (!cooldownText.isEmpty()) graphics.drawString(font, cooldownText, left + 190, rowY + 2,
                cooldownColor, true);
            String coordinates = String.format(Locale.ROOT, "%.1f, %.1f, %.1f",
                warp.x(), warp.y(), warp.z());
            int coordinateColor = isNearAnotherWarp(displayRow.warpIndex()) ? 0xFFFF7777 : 0xFF83DFF0;
            graphics.drawString(font, font.plainSubstrByWidth(coordinates, 145), left + 15, rowY + 12,
                coordinateColor, false);
            int dimensionX = left + 15 + font.width(font.plainSubstrByWidth(coordinates, 145)) + 6;
            graphics.drawString(font, font.plainSubstrByWidth(warp.dimension(), Math.max(0, left + 240 - dimensionX)),
                dimensionX, rowY + 12, 0xFF83DFF0, false);
        }
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, "No matching warps", center, top + 132, 0xFF9BEFFF);
        } else if (rows.size() > VISIBLE_ROWS) {
            graphics.drawCenteredString(font, "Scroll for more (" + (start + 1) + "–" + end + "/"
                + rows.size() + ")", center, top + 219, 0xFF9BEFFF);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        for (int row = start; row < end; row++) {
            DisplayRow displayRow = rows.get(row);
            if (!displayRow.isCategory()) continue;
            int rowY = top + 83 + (row - start) * 26;
            String key = displayRow.category().toLowerCase(Locale.ROOT);
            graphics.drawCenteredString(font, "CD", left + 285, rowY + 6,
                WarpCooldowns.isCategoryEnabled(key) ? 0xFF55FF55 : 0xFFFFFFFF);
        }
    }

    private static boolean isNearAnotherWarp(int warpIndex) {
        if (warpIndex < 0 || warpIndex >= ModuleSettings.savedWarps.size()) return false;
        SavedWarp warp = ModuleSettings.savedWarps.get(warpIndex);
        double limitSquared = NEAR_WARP_DISTANCE * NEAR_WARP_DISTANCE;
        for (int i = 0; i < ModuleSettings.savedWarps.size(); i++) {
            if (i == warpIndex) continue;
            SavedWarp other = ModuleSettings.savedWarps.get(i);
            if (!warp.dimension().equals(other.dimension())) continue;
            double dx = warp.x() - other.x();
            double dy = warp.y() - other.y();
            double dz = warp.z() - other.z();
            if (dx * dx + dy * dy + dz * dz <= limitSquared) return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int max = Math.max(0, displayRows().size() - VISIBLE_ROWS);
        int next = Math.max(0, Math.min(max, scrollOffset + (deltaY < 0 ? 1 : -1)));
        if (next != scrollOffset) {
            clearPendingAction();
            scrollOffset = next;
            rebuildRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean secondClickTarget = pendingAction != null
            && mouseX >= pendingButtonX && mouseX < pendingButtonX + 18
            && mouseY >= pendingButtonY && mouseY < pendingButtonY + 20;
        if (pendingAction != null && !secondClickTarget) {
            clearPendingAction();
            rebuildRows();
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        clearPendingAction();
        Minecraft.getInstance().setScreen(parent);
    }
}
