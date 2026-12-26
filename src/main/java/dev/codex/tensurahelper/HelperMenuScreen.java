package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Category menu opened from the compact inventory Tensura Helper button. */
public final class HelperMenuScreen extends HelperScreen {
    private enum Page { HOME, ADDONS, EXTRAS, SETTINGS }
    private static final int ADDON_VISIBLE_ROWS = 4;
    private static final int ADDON_COUNT = 5;

    private final Screen parent;
    private final Page page;
    private final int addonScrollOffset;
    private static Button massBreedButton;
    private static Button massNamingButton;
    private Button moveHudButton;

    public HelperMenuScreen(Screen parent) {
        this(parent, Page.HOME, 0);
    }

    private HelperMenuScreen(Screen parent, Page page) {
        this(parent, page, 0);
    }

    private HelperMenuScreen(Screen parent, Page page, int addonScrollOffset) {
        super(Component.literal("Tensura Helper"));
        this.parent = parent;
        this.page = page;
        this.addonScrollOffset = Math.max(0, addonScrollOffset);
    }

    @Override
    protected void init() {
        int center = width / 2;
        int panelTop = height / 2 - 94;
        int buttonX = center - 92;
        int buttonY = panelTop + 43;
        if (page == Page.HOME) {
            addPageButton(buttonX, buttonY, "Addons", Page.ADDONS);
            addPageButton(buttonX, buttonY + 27, "Extras", Page.EXTRAS);
            addPageButton(buttonX, buttonY + 54, "Settings", Page.SETTINGS);
        } else {
            switch (page) {
                case ADDONS -> addAddons(buttonX, buttonY);
                case EXTRAS -> addExploit(buttonX, buttonY);
                case SETTINGS -> addSettings(buttonX, buttonY);
                default -> { }
            }
            addRenderableWidget(Button.builder(Component.literal("Back"), button -> open(Page.HOME))
                .bounds(buttonX, panelTop + (page == Page.ADDONS ? 147 : 143), 184, 20).build());
        }
    }

    private void addPageButton(int x, int y, String label, Page target) {
        addRenderableWidget(Button.builder(Component.literal(label), button -> open(target))
            .bounds(x, y, 184, 20).build());
    }

    private void addAddons(int x, int y) {
        int rowY = y - 9;
        List<Button> options = new ArrayList<>();
        options.add(Button.builder(Component.literal("Warps"), button ->
            Minecraft.getInstance().setScreen(new WarpsScreen(this)))
            .bounds(x, rowY, 184, 20).build());
        options.add(Button.builder(Component.literal("Entity Tracker"), button ->
            Minecraft.getInstance().setScreen(new EntityTrackerScreen(this)))
            .bounds(x, rowY, 184, 20).build());
        options.add(Button.builder(Component.literal("Skill Groups"), button ->
            Minecraft.getInstance().setScreen(new SkillGroupsScreen(this)))
            .bounds(x, rowY, 184, 20).build());
        options.add(Button.builder(Component.literal("Skills Toggle"), button ->
            Minecraft.getInstance().setScreen(new SkillsToggleScreen(this)))
            .bounds(x, rowY, 184, 20).build());
        options.add(Button.builder(Component.literal("Chest Collector"), button ->
            Minecraft.getInstance().setScreen(new ChestCollectorScreen(this)))
            .bounds(x, rowY, 184, 20).build());

        int start = Math.min(addonScrollOffset, Math.max(0, options.size() - ADDON_VISIBLE_ROWS));
        int end = Math.min(options.size(), start + ADDON_VISIBLE_ROWS);
        for (int i = start; i < end; i++) {
            Button option = options.get(i);
            option.setY(rowY + (i - start) * 22);
            addRenderableWidget(option);
        }
    }



    private void addExploit(int x, int y) {
        massBreedButton = Button.builder(Component.literal("Mass Breed: " + onOff(ModuleSettings.massBreed)), button -> {
            ModuleSettings.massBreed = !ModuleSettings.massBreed;
            if (ModuleSettings.massBreed) AnimalBreeder.start();
            else AnimalBreeder.stop();
            ModuleSettings.save();
            button.setMessage(Component.literal("Mass Breed: " + onOff(ModuleSettings.massBreed)));
        }).bounds(x, y - 13, 184, 20).build();
        addRenderableWidget(massBreedButton);
        massNamingButton = Button.builder(Component.literal("Mass Naming: " + onOff(ModuleSettings.massNaming)), button ->
            MobNamingAutomation.setEnabled(Minecraft.getInstance(), !ModuleSettings.massNaming)
        ).bounds(x, y + 9, 184, 20).build();
        addRenderableWidget(massNamingButton);
        addRenderableWidget(Button.builder(Component.literal("Bone Meal Spray: " + onOff(ModuleSettings.bonemealSpray)), button -> {
            ModuleSettings.bonemealSpray = !ModuleSettings.bonemealSpray;
            ModuleSettings.save();
            button.setMessage(Component.literal("Bone Meal Spray: " + onOff(ModuleSettings.bonemealSpray)));
        }).bounds(x, y + 31, 184, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Input Repeater"), button ->
            Minecraft.getInstance().setScreen(new InputRepeaterSettingsScreen(this)))
            .bounds(x, y + 53, 184, 20).build());

    }

    private void addSettings(int x, int y) {
        addRenderableWidget(Button.builder(Component.literal("HUD Settings"), button ->
            Minecraft.getInstance().setScreen(new PinnedHudSettingsScreen(this)))
            .bounds(x, y, 184, 20).build());
        moveHudButton = Button.builder(Component.literal("Move HUD: "
            + (PrestigeQuestPins.isMoveMode() ? "ON" : "OFF")), button -> {
                if (!ModuleSettings.prestigeInfoPinned) return;
                PrestigeQuestPins.setMoveMode(!PrestigeQuestPins.isMoveMode());
                button.setMessage(Component.literal("Move HUD: "
                    + (PrestigeQuestPins.isMoveMode() ? "ON" : "OFF")));
            }).bounds(x, y + 26, 184, 20).build();
        moveHudButton.active = ModuleSettings.prestigeInfoPinned;
        addRenderableWidget(moveHudButton);
        addRenderableWidget(Button.builder(Component.literal("Surge API"), button ->
            Minecraft.getInstance().setScreen(new SurgeApiSettingsScreen(this)))
            .bounds(x, y + 52, 184, 20).build());
    }

    private void open(Page target) {
        if (target != Page.SETTINGS) PrestigeQuestPins.setMoveMode(false);
        Minecraft.getInstance().setScreen(new HelperMenuScreen(parent, target));
    }

    private static String onOff(boolean enabled) {
        return enabled ? "ON" : "OFF";
    }

    public static void refreshMassNaming() {
        if (massNamingButton != null) massNamingButton.setMessage(
            Component.literal("Mass Naming: " + onOff(ModuleSettings.massNaming)));
    }

    public static void refreshMassBreed() {
        if (massBreedButton != null) massBreedButton.setMessage(
            Component.literal("Mass Breed: " + onOff(ModuleSettings.massBreed)));
    }



    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int top = height / 2 - 94;
        int left = center - 112;
        graphics.fill(left, top, left + 224, top + 172, 0xD9081828);
        graphics.fill(left + 2, top + 2, left + 222, top + 25, 0xE0103550);
        graphics.fill(left, top, left + 224, top + 1, 0xFF32DFFF);
        graphics.fill(left, top + 171, left + 224, top + 172, 0xFF32DFFF);
        graphics.fill(left, top, left + 1, top + 172, 0xFF32DFFF);
        graphics.fill(left + 223, top, left + 224, top + 172, 0xFF32DFFF);
        String header = switch (page) {
            case HOME -> "TENSURA HELPER";
            case ADDONS -> "ADDONS";
            case EXTRAS -> "EXTRAS";
            case SETTINGS -> "SETTINGS";
        };
        graphics.drawCenteredString(font, header, center, top + 9, 0xFFE5F9FF);
        if (page == Page.ADDONS && ADDON_COUNT > ADDON_VISIBLE_ROWS) {
            int first = Math.min(addonScrollOffset, ADDON_COUNT - ADDON_VISIBLE_ROWS) + 1;
            int last = Math.min(ADDON_COUNT, first + ADDON_VISIBLE_ROWS - 1);
            graphics.drawCenteredString(font, "Scroll for more  " + first + "–" + last + " / " + ADDON_COUNT,
                center, top + 128, 0xFF83DFF0);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (page == Page.SETTINGS && PrestigeQuestPins.isMoveMode()) {
            PrestigeQuestPins.renderMovePreview(graphics, Minecraft.getInstance());
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseClicked(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseDragged(mouseX, mouseY, button, width, height)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (page == Page.SETTINGS && PrestigeQuestPins.previewMouseReleased(button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (page == Page.ADDONS) {
            int center = width / 2;
            int panelTop = height / 2 - 94;
            int buttonX = center - 92;
            int startY = panelTop + 34;
            int endY = startY + ADDON_VISIBLE_ROWS * 22;
            int maxOffset = Math.max(0, ADDON_COUNT - ADDON_VISIBLE_ROWS);
            int next = Math.max(0, Math.min(maxOffset, addonScrollOffset + (deltaY < 0 ? 1 : -1)));
            if (mouseX >= buttonX && mouseX <= buttonX + 184 && mouseY >= startY && mouseY <= endY
                && next != addonScrollOffset) {
                Minecraft.getInstance().setScreen(new HelperMenuScreen(parent, Page.ADDONS, next));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void onClose() {
        PrestigeQuestPins.setMoveMode(false);
        Minecraft.getInstance().setScreen(parent);
    }
}
