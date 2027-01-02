package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Scrollable category menus. */
public final class HelperMenuScreen extends HelperScreen {
    private enum Page { HOME, ADDONS, EXTRAS, SETTINGS }
    private final Screen parent;
    private final Page page;
    private int offset;
    private final List<Button> rows = new ArrayList<>();
    private int top;
    private int panelHeight;

    public HelperMenuScreen(Screen parent) { this(parent, Page.HOME); }
    private HelperMenuScreen(Screen parent, Page page) {
        super(Component.literal("Tensura Helper"));
        this.parent = parent;
        this.page = page;
    }

    private List<HelperAction> actions() {
        return switch (page) {
            case ADDONS -> List.of(HelperAction.WARPS, HelperAction.TRACKER, HelperAction.GROUPS, HelperAction.SKILLS);
            case EXTRAS -> List.of(HelperAction.BREED, HelperAction.NAMING,
                HelperAction.BONE, HelperAction.REPEATER, HelperAction.CHAT,
                HelperAction.DUNGEON, HelperAction.BUFFS);
            default -> List.of();
        };
    }

    private int visible() { return Math.max(1, Math.min(5, (panelHeight - 80) / 22)); }
    private String label(HelperAction action) {
        if (page == Page.EXTRAS && action.isToggle())
            return action.label + ": " + (action.active() ? "ON" : "OFF");
        return action.label;
    }

    @Override protected void init() {
        panelHeight = Math.min(192, height - 4);
        top = (height - panelHeight) / 2;
        rows.clear();
        int x = width / 2 - 92;
        if (page == Page.HOME) {
            int y = top + 36;
            for (Page target : List.of(Page.ADDONS, Page.EXTRAS, Page.SETTINGS)) {
                String name = target == Page.EXTRAS ? "Extras" : target == Page.ADDONS ? "Addons" : "Settings";
                addRenderableWidget(Button.builder(Component.literal(name), b -> open(target)).bounds(x, y, 184, 20).build());
                y += 24;
            }
        } else if (page == Page.SETTINGS) {
            addRenderableWidget(Button.builder(Component.literal("HUD Settings"), b ->
                Minecraft.getInstance().setScreen(new PinnedHudSettingsScreen(this))).bounds(x, top + 32, 184, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Move HUD: " + (PrestigeQuestPins.isMoveMode() ? "ON" : "OFF")), b -> {
                if (ModuleSettings.prestigeInfoPinned) PrestigeQuestPins.setMoveMode(!PrestigeQuestPins.isMoveMode());
                b.setMessage(Component.literal("Move HUD: " + (PrestigeQuestPins.isMoveMode() ? "ON" : "OFF")));
            }).bounds(x, top + 56, 184, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Surge API"), b ->
                Minecraft.getInstance().setScreen(new SurgeApiSettingsScreen(this))).bounds(x, top + 80, 184, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Shortcuts"), b ->
                Minecraft.getInstance().setScreen(new ShortcutsScreen(this))).bounds(x, top + 104, 184, 20).build());
        } else {
            List<HelperAction> actions = actions();
            offset = Math.min(offset, Math.max(0, actions.size() - visible()));
            for (int i = offset; i < Math.min(actions.size(), offset + visible()); i++) {
                HelperAction action = actions.get(i);
                Button button = Button.builder(Component.literal(label(action)), b -> {
                    if (page == Page.EXTRAS && action.isToggle()) {
                        action.toggle();
                        b.setMessage(Component.literal(label(action)));
                    } else action.open(this);
                }).bounds(x, top + 32 + (i - offset) * 22, 184, 20).build();
                button.active = action.available(Minecraft.getInstance());
                rows.add(button);
                addRenderableWidget(button);
            }
        }
        if (page != Page.HOME) addRenderableWidget(Button.builder(Component.literal("Back"), b -> open(Page.HOME))
            .bounds(x, top + panelHeight - 31, 184, 20).build());
    }

    private void open(Page dest) {
        if (dest != Page.SETTINGS) PrestigeQuestPins.setMoveMode(false);
        Minecraft.getInstance().setScreen(new HelperMenuScreen(parent, dest));
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if ((page == Page.ADDONS || page == Page.EXTRAS) && dy != 0) {
            int next = Math.max(0, Math.min(Math.max(0, actions().size() - visible()), offset + (dy < 0 ? 1 : -1)));
            if (next != offset) {
                HelperMenuScreen nextScreen = new HelperMenuScreen(parent, page);
                nextScreen.offset = next;
                Minecraft.getInstance().setScreen(nextScreen);
            }
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    public static void refreshMassNaming() { refreshAction(HelperAction.NAMING); }
    public static void refreshMassBreed() { refreshAction(HelperAction.BREED); }

    private static void refreshAction(HelperAction action) {
        if (!(Minecraft.getInstance().screen instanceof HelperMenuScreen menu)) return;
        int row = menu.actions().indexOf(action) - menu.offset;
        if (row >= 0 && row < menu.rows.size()) {
            menu.rows.get(row).setMessage(Component.literal(menu.label(action)));
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g, mx, my, partial);
        int left = width / 2 - 112;
        g.fill(left, top, left + 224, top + panelHeight, 0xD9081828);
        g.fill(left, top, left + 224, top + 2, 0xFF32DFFF);
        g.fill(left, top + panelHeight - 2, left + 224, top + panelHeight, 0xFF32DFFF);
        g.fill(left, top, left + 1, top + panelHeight, 0xFF32DFFF);
        g.fill(left + 223, top, left + 224, top + panelHeight, 0xFF32DFFF);
        g.fill(left + 2, top + 2, left + 222, top + 25, 0xE0103550);
        String title = switch (page) {
            case HOME -> "TENSURA HELPER";
            case ADDONS -> "ADDONS";
            case EXTRAS -> "EXTRAS";
            case SETTINGS -> "SETTINGS";
        };
        g.drawCenteredString(font, title, width / 2, top + 9, 0xFFE5F9FF);
        if (actions().size() > visible())
            g.drawCenteredString(font, "Scroll  " + (offset + 1) + "–" + Math.min(actions().size(), offset + visible())
                + " / " + actions().size(), width / 2, top + panelHeight - 49, 0xFF83DFF0);
        super.render(g, mx, my, partial);
        if (page == Page.SETTINGS && PrestigeQuestPins.isMoveMode())
            PrestigeQuestPins.renderMovePreview(g, Minecraft.getInstance());
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseClicked(x, y, button)) return true;
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseDragged(x, y, button, width, height)) return true;
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseReleased(button)) return true;
        return super.mouseReleased(x, y, button);
    }
    @Override public void onClose() {
        PrestigeQuestPins.setMoveMode(false);
        Minecraft.getInstance().setScreen(parent);
    }
}
