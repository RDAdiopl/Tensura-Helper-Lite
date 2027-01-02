package dev.codex.tensurahelper;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;

@EventBusSubscriber(modid = TensuraHelper.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public final class ClientGameEvents {
    private static Button toggleButton;

    static {
        ModuleSettings.load();
    }

    private ClientGameEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        ClientKeybinds.tick(minecraft);
        InputRepeater.tick(minecraft);
        WarpCooldowns.tick(minecraft);
        PrestigeQuestPins.tick(minecraft);
        SurgeCountdown.tick(minecraft);
        SurgeApiClient.tick(minecraft);
        SkillInputToggles.tick(minecraft);
        AutoDecraft.tick(net.minecraft.client.Minecraft.getInstance());
        MobNamingAutomation.tick(net.minecraft.client.Minecraft.getInstance());
        CompassTeleportLink.tick(net.minecraft.client.Minecraft.getInstance());
        AnimalBreeder.tick(net.minecraft.client.Minecraft.getInstance());
        BonemealSpray.tick(net.minecraft.client.Minecraft.getInstance());
        ChestCollector.tick(minecraft);
        EntityTracker.tick(minecraft);
        StartupAbilityRoutine.tick(minecraft);
        BuffAbilityRoutine.tick(minecraft);
        WhisperAlerts.tick(minecraft);
        DungeonVision.tick(minecraft);
        AutoConsumables.tick(minecraft);
        BuffReminder.tick(minecraft);
    }

    @SubscribeEvent
    public static void onChatReceived(ClientChatReceivedEvent event) {
        SessionChatLog.receive(event);
        String message = event.getMessage().getString();
        if (MobNamingAutomation.shouldHideChatMessage(message)) {
            event.setCanceled(true);
            return;
        }
        SurgeCountdown.onChatMessage(message, net.minecraft.client.Minecraft.getInstance());
        var decorated = ChatCoordinateLinks.decorate(event.getMessage());
        if (WhisperAlerts.isIncomingWhisper(message)) {
            WhisperAlerts.onWhisper(net.minecraft.client.Minecraft.getInstance());
            event.setMessage(WhisperAlerts.highlight(decorated));
        } else {
            event.setMessage(decorated);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SessionChatLog.clear();
        AutoConsumables.reset();
    }

    @SubscribeEvent
    public static void registerClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(messageCommand("th"));
        event.getDispatcher().register(messageCommand("tensurahelper"));
        event.getDispatcher().register(Commands.literal("ability")
            .then(Commands.literal("th")
                .then(Commands.argument("slot", IntegerArgumentType.integer(1, 6))
                    .executes(context -> loadPinnedPreset(IntegerArgumentType.getInteger(context, "slot"))))));
    }

    private static int loadPinnedPreset(int slot) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.player == null) return 0;
        if (slot == 6) { BuffAbilityRoutine.start(minecraft); return 1; }
        SkillToggleProfiles.Preset preset = SkillToggleProfiles.pinnedPreset(slot - 1);
        if (preset == null) {
            ClientMessages.send(minecraft, "No skill preset is pinned to slot " + slot + ".");
            return 0;
        }
        SkillToggleApi.applyPreset(minecraft.player, SkillToggleApi.catalog(minecraft.player), preset.skills());
        ClientMessages.send(minecraft, "Loaded " + preset.name() + " Preset from Quick " + slot + ".");
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack>
    messageCommand(String name) {
        return Commands.literal(name)
            .then(Commands.literal("messages")
            .then(Commands.literal("on").executes(context -> {
                ModuleSettings.showMessages = true;
                ModuleSettings.save();
                ClientMessages.send(net.minecraft.client.Minecraft.getInstance(), "Messages enabled.");
                return 1;
            }))
            .then(Commands.literal("off").executes(context -> {
                ModuleSettings.showMessages = false;
                ModuleSettings.save();
                return 1;
            })))
            .then(Commands.literal("sound")
                .then(Commands.literal("on").executes(context -> {
                    ModuleSettings.questCompletionSound = true;
                    ModuleSettings.save();
                    ClientMessages.send(net.minecraft.client.Minecraft.getInstance(), "Quest completion sound enabled.");
                    return 1;
                }))
                .then(Commands.literal("off").executes(context -> {
                    ModuleSettings.questCompletionSound = false;
                    ModuleSettings.save();
                    return 1;
                }))
                .then(Commands.literal("volume")
                    .then(Commands.argument("value", FloatArgumentType.floatArg(0.0F, 3.0F))
                        .executes(context -> {
                            ModuleSettings.questCompletionVolume = FloatArgumentType.getFloat(context, "value");
                            ModuleSettings.save();
                            ClientMessages.send(net.minecraft.client.Minecraft.getInstance(),
                                "Quest completion volume set to " + ModuleSettings.questCompletionVolume + ".");
                            return 1;
                        })))
                .then(Commands.literal("type")
                    .then(Commands.argument("value", IntegerArgumentType.integer(1, 5))
                        .executes(context -> {
                            ModuleSettings.questCompletionSoundType = IntegerArgumentType.getInteger(context, "value");
                            ModuleSettings.save();
                            ClientMessages.send(net.minecraft.client.Minecraft.getInstance(),
                                "Quest completion sound type set to " + ModuleSettings.questCompletionSoundType + ".");
                            return 1;
                        }))));
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (EntityTracker.handleMouseButton(event, minecraft)) return;
        if (event.getButton() == 0 && event.getAction() == 1) {
            var window = minecraft.getWindow();
            double mouseX = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
            double mouseY = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
            if (ChatCoordinateLinks.handleChatClick(minecraft, mouseX, mouseY)) {
                event.setCanceled(true);
                return;
            }
        }
        PrestigeQuestPins.onMouseButton(event);
        if (event.getButton() == 0 && event.getAction() == 1
            && CompassTeleportLink.handleLeftClick(minecraft)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof ShortcutPositionScreen) return;
        CompassTeleportLink.onScreenInit(event.getScreen());
        PrestigeQuestPins.onScreenInit(event);
        Screen screen = event.getScreen();
        var subordinate = SubordinateSkillsBridge.target(screen);
        if (subordinate != null) {
            int[] position = SubordinateSkillsBridge.menuPosition(screen);
            if (position != null) {
                int x = Math.max(2, Math.min(screen.width - 74, position[0] - 74));
                int y = Math.max(2, position[1] + 19);
                event.addListener(Button.builder(Component.literal("Advanced"), button ->
                    net.minecraft.client.Minecraft.getInstance().setScreen(new SubordinateSkillsScreen(screen, subordinate)))
                    .bounds(x, y, 70, 18).build());
            }
        }
        if (screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inventoryScreen) {
            PrestigeQuestPins.beginInventoryMoveMode();
            InventoryShortcuts.addButtons(event, inventoryScreen);
            var minecraft = net.minecraft.client.Minecraft.getInstance();
            if (minecraft.getWindow().getGuiScale() > 2) {
                int x = Math.max(2, (screen.width - 110) / 2);
                int y = Math.max(0, Math.min(screen.height - 38,
                    inventoryScreen.getGuiTop() + inventoryScreen.getYSize() + 3));
                event.addListener(Button.builder(Component.literal("TH"), button ->
                    minecraft.setScreen(new HelperMenuScreen(screen)))
                    .tooltip(Tooltip.create(Component.literal("Tensura Helper")))
                    .bounds(x, y, 26, 18).build());
                event.addListener(Button.builder(Component.literal("QS"), button ->
                    minecraft.setScreen(new QuickSkillScreen(screen)))
                    .tooltip(Tooltip.create(Component.literal("Quick Skills")))
                    .bounds(x, y + 20, 26, 18).build());
                addPinnedSkillPresetButtons(event, x + 28, y, true);
                return;
            }
            int x = Math.max(4, inventoryScreen.getGuiLeft() - 134);
            int y = inventoryScreen.getGuiTop() + 8;
            event.addListener(Button.builder(Component.literal("Tensura Helper ▼"), button ->
                net.minecraft.client.Minecraft.getInstance().setScreen(new HelperMenuScreen(screen)))
                .bounds(x, y, 126, 20).build());
            event.addListener(Button.builder(Component.literal("Quick Skills"), button ->
                net.minecraft.client.Minecraft.getInstance().setScreen(new QuickSkillScreen(screen)))
                .bounds(x, y + 24, 126, 20).build());
            addPinnedSkillPresetButtons(event, Math.max(2, inventoryScreen.getGuiLeft() - 90),
                Math.min(screen.height - 36, inventoryScreen.getGuiTop() + 124), false);
            return;
        }
        if (!screen.getClass().getName().equals("io.github.manasmods.tensura.client.screen.UncraftingScreen")) return;

        if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) return;
        int x = containerScreen.getGuiLeft() + containerScreen.getXSize() + 8;
        int y = containerScreen.getGuiTop() + 8;
        toggleButton = Button.builder(
            Component.literal("Auto Decraft: " + (ModuleSettings.autoDecraft ? "ON" : "OFF")), button -> {
            ModuleSettings.autoDecraft = !ModuleSettings.autoDecraft;
            ModuleSettings.save();
            AutoDecraft.onToggle(ModuleSettings.autoDecraft);
            refreshToggle();
        }).bounds(x, y, 126, 20).build();
        event.addListener(toggleButton);

    }

    private static void addPinnedSkillPresetButtons(ScreenEvent.Init.Post event,
                                                    int baseX, int baseY, boolean compact) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        for (int slot = 0; slot < 6; slot++) {
            final int pinnedSlot = slot;
            SkillToggleProfiles.Preset preset = SkillToggleProfiles.pinnedPreset(slot);
            String label = slot == 5 ? "B" : Integer.toString(slot + 1);
            Button button = Button.builder(Component.literal(label), clicked -> {
                if (pinnedSlot == 5) { BuffAbilityRoutine.start(minecraft); return; }
                SkillToggleProfiles.Preset selected = SkillToggleProfiles.pinnedPreset(pinnedSlot);
                if (selected != null && minecraft.player != null) {
                    SkillToggleApi.applyPreset(minecraft.player, SkillToggleApi.catalog(minecraft.player), selected.skills());
                }
            }).bounds(compact ? baseX + (slot / 2) * 28 : baseX + (slot % 3) * 30,
                compact ? baseY + (slot % 2) * 20 : baseY + (slot / 3) * 18,
                compact ? 26 : 28, compact ? 18 : 16).build();
            button.active = slot == 5 ? !SkillToggleProfiles.buffSkills().isEmpty() : preset != null;
            event.addListener(button);
        }
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (ChestCollector.suppressScreen(event.getNewScreen())
            || AnimalBreeder.suppressInteractionScreen(event.getNewScreen())) event.setCanceled(true);
    }



    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof ShortcutPositionScreen) return;
        PrestigeQuestPins.renderInventoryOverlay(event);
        EntityTracker.renderInventoryOverlay(event);
        Screen screen = event.getScreen();
        if (!screen.getClass().getName().equals("io.github.manasmods.tensura.client.screen.UncraftingScreen")
            || !(screen instanceof AbstractContainerScreen<?> containerScreen)) return;

        // Uncrafting menu slot 45 is inventory slot 35: the bottom-right slot of the third row.
        if (containerScreen.getMenu().slots.size() <= 45) return;
        Slot slot = containerScreen.getMenu().getSlot(45);
        int x = containerScreen.getGuiLeft() + slot.x - 1;
        int y = containerScreen.getGuiTop() + slot.y - 1;
        var graphics = event.getGuiGraphics();
        int color = 0xFFFFD54A;
        graphics.fill(x, y, x + 18, y + 2, color);
        graphics.fill(x, y + 16, x + 18, y + 18, color);
        graphics.fill(x, y + 2, x + 2, y + 16, color);
        graphics.fill(x + 16, y + 2, x + 18, y + 16, color);
    }

    @SubscribeEvent
    public static void onHudRender(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        PrestigeQuestPins.renderHud(event);
        ModuleStatusHud.render(event);
        EntityTracker.renderHud(event);
        BuffReminder.render(event);
    }

    @SubscribeEvent
    public static void onLevelRender(RenderLevelStageEvent event) {
        EntityTracker.renderWorld(event);
        DungeonVision.render(event);
    }

    public static void refreshToggle() {
        if (toggleButton != null) {
            toggleButton.setMessage(Component.literal("Auto Decraft: " + (ModuleSettings.autoDecraft ? "ON" : "OFF")));
        }
    }



    public static void refreshMassBreed() {
        HelperMenuScreen.refreshMassBreed();
    }

    public static void refreshMassNaming() {
        HelperMenuScreen.refreshMassNaming();
    }



}






