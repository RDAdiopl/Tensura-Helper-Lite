package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Optional client integration with SlimeThroneExtras' prestige quests and progress. */
public final class PrestigeQuestPins {
    private static final String STATUS_SCREEN = "io.github.manasmods.tensura.client.screen.MainScreen";
    private static final String QUEST_CATEGORY = "org.crypticdev.stextras.quest.definition.QuestCategory";
    private static boolean dragging;
    private static boolean previewDragging;
    private static int dragOffsetX;
    private static int dragOffsetY;
    private static int prestigeSyncTicks;
    private static int namingQuestCheckTicks;
    private static boolean namingQuestWatchActive;
    private static final java.util.Set<String> seenCompletedNamingQuests = new java.util.HashSet<>();
    private static int clientTicks;
    private static int completionSoundDelay;
    private static final int COMPLETED_QUEST_DISPLAY_TICKS = 40;
    private static final Map<String, Integer> completedQuestUntil = new HashMap<>();
    private static Button pinButton;
    private static boolean moveMode;
    private static boolean wasPrestigeReady;
    private static String readyMessage;
    private static int readyMessageColor = 0xFFFF55FF;
    private static final String[] READY_MESSAGES = {
        "It's time...", "I feel the power...", "Prestige is calling.", "Your next evolution awaits.",
        "All checks passed. Try not to break reality.", "That was a lot of bosses.",
        "The quest log has been defeated.", "Your aura is getting impatient.", "Ciel approves.",
        "Power-up queued.", "Ready when you are.", "The next form is waiting.",
        "You've become a bigger problem.", "Even the bosses ran out.", "RE: secured. Ego: rising.",
        "Achievement unlocked: suspiciously powerful.", "The grind is complete. The consequences are yours.",
        "One prestige, coming right up.", "The grind was temporary. My cringe is eternal.",
        "Behold... my final form!", "I was born to prestige.", "The prophecy was about me all along...",
        "My aura is so powerful it needs its own loading screen.", "I alone am the prestige one.",
        "Kneel before my evolution!", "The chosen one has entered the server.",
        "My power level is... concerning.", "Skill issue? Never heard of her.",
        "This is my villain arc. You're all just living in it.", "I have ascended beyond the tutorial.",
        "Witness the birth of my true aura!", "I'm him. I'm literally him.", "Behold, the RE-volution!",
        "My destiny has a health bar, and it's everyone else’s.",
        "They called me cringe. They were right—and powerless.",
        "The next evolution has chosen me. Obviously.", "I have achieved maximum main-character energy.",
        "The bosses were merely my warm-up."
    };
    private static final int[] READY_COLORS = {0xFFFF55FF, 0xFFFFAA00, 0xFF55FFFF, 0xFF80FF55, 0xFFFF66AA};

    private PrestigeQuestPins() {}

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!isStatusScreen(screen) || !isAddonLoaded()) return;
        int width = 40;
        // Tensura's status panel is centered and is 256 GUI pixels wide.
        // Place the button outside it, clear of the tabs on its right.
        int panelLeft = (screen.width - 256) / 2;
        int panelTop = (screen.height - 163) / 2;
        int x = panelLeft - width - 6;
        int y = Math.max(4, panelTop + 4);
        if (x < 4) {
            x = Math.max(4, (screen.width - width) / 2);
            y = Math.max(4, panelTop - 24);
        }
        pinButton = Button.builder(pinButtonText(), button -> {
            togglePins(Minecraft.getInstance());
            button.setMessage(pinButtonText());
        })
            .bounds(x, y, width, 20).build();
        event.addListener(pinButton);
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || minecraft.options.hideGui) return;
        drawSoulsCounter(event.getGuiGraphics(), minecraft);
        drawEpCounter(event.getGuiGraphics(), minecraft);
        if (!ModuleSettings.prestigeInfoPinned) return;
        drawPinnedPanel(event.getGuiGraphics(), minecraft);
    }

    private static void drawEpCounter(net.minecraft.client.gui.GuiGraphics graphics, Minecraft minecraft) {
        String text = "EP: " + BaseEpHud.label();
        int right = minecraft.getWindow().getGuiScaledWidth() / 2 + 46;
        int x = Math.min(minecraft.getWindow().getGuiScaledWidth() - minecraft.font.width(text) - 4, right);
        int y = Math.max(4, minecraft.getWindow().getGuiScaledHeight() - 49);
        graphics.drawString(minecraft.font, text, x, y, 0xFFFFD75E, true);
    }

    private static void drawSoulsCounter(net.minecraft.client.gui.GuiGraphics graphics, Minecraft minecraft) {
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object existence = storages.getMethod("getExistenceFrom", net.minecraft.world.entity.LivingEntity.class)
                .invoke(null, minecraft.player);
            Object value = Class.forName("io.github.manasmods.tensura.storage.ep.IExistence")
                .getMethod("getSoulPoints").invoke(existence);
            if (value instanceof Number number) {
                // Tensura's status screen displays soul points as tenths of a soul.
                double souls = (number.longValue() / 100) / 10.0;
                String text = "Souls: " + compactCount(souls);
                int x = Math.max(4, minecraft.getWindow().getGuiScaledWidth() / 2 - 84);
                int y = Math.max(4, minecraft.getWindow().getGuiScaledHeight() - 49);
                graphics.drawString(minecraft.font, text, x, y, 0xFF55DDEE, true);
            }
        } catch (ReflectiveOperationException ignored) {
            // Tensura may be unavailable in a non-Tensura instance.
        }
    }

    private static String compactCount(double value) {
        double scaled = value;
        String suffix = "";
        if (value >= 1_000_000_000) {
            scaled /= 1_000_000_000.0;
            suffix = "b";
        } else if (value >= 1_000_000) {
            scaled /= 1_000_000.0;
            suffix = "m";
        } else {
            scaled /= 1_000.0;
            suffix = "k";
        }
        return new java.text.DecimalFormat("0.#", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT))
            .format(scaled) + suffix;
    }

    public static void renderInventoryOverlay(ScreenEvent.Render.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || !ModuleSettings.prestigeInfoPinned
            || !(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;
        drawPinnedPanel(event.getGuiGraphics(), minecraft);
    }

    public static void beginInventoryMoveMode() {
        moveMode = false;
        dragging = false;
    }

    public static boolean toggleMoveMode() {
        moveMode = !moveMode;
        if (!moveMode) dragging = false;
        return moveMode;
    }

    public static boolean isMoveMode() {
        return moveMode;
    }

    public static void setMoveMode(boolean enabled) {
        moveMode = enabled && ModuleSettings.prestigeInfoPinned;
        if (!moveMode) {
            dragging = false;
            previewDragging = false;
        }
    }

    public static void renderMovePreview(net.minecraft.client.gui.GuiGraphics graphics, Minecraft minecraft) {
        if (moveMode && ModuleSettings.prestigeInfoPinned && minecraft.player != null) {
            drawPinnedPanel(graphics, minecraft);
        }
    }

    public static boolean previewMouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !moveMode || !ModuleSettings.prestigeInfoPinned) return false;
        Minecraft minecraft = Minecraft.getInstance();
        int scale = clamp(ModuleSettings.pinnedHudScale, 50, 150);
        int x = ModuleSettings.pinnedQuestX;
        int y = ModuleSettings.pinnedQuestY;
        int width = ModuleSettings.pinnedHudWidth * scale / 100;
        if (mouseX < x || mouseX > x + width || mouseY < y || mouseY > y + 24 * scale / 100) return false;
        previewDragging = true;
        dragOffsetX = (int) mouseX - x;
        dragOffsetY = (int) mouseY - y;
        return true;
    }

    public static boolean previewMouseDragged(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!previewDragging || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        Minecraft minecraft = Minecraft.getInstance();
        int scale = clamp(ModuleSettings.pinnedHudScale, 50, 150);
        int panelWidth = ModuleSettings.pinnedHudWidth * scale / 100;
        int panelHeight = hudPanelHeight(minecraft) * scale / 100;
        ModuleSettings.pinnedQuestX = clamp((int) mouseX - dragOffsetX, 0, Math.max(0, screenWidth - panelWidth));
        ModuleSettings.pinnedQuestY = clamp((int) mouseY - dragOffsetY, 0, Math.max(0, screenHeight - panelHeight));
        return true;
    }

    public static boolean previewMouseReleased(int button) {
        if (!previewDragging || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        previewDragging = false;
        ModuleSettings.save();
        return true;
    }

    private static void drawPinnedPanel(net.minecraft.client.gui.GuiGraphics graphics, Minecraft minecraft) {
        List<String> questLines = pinnedQuestLines();
        List<String> infoLines = prestigeHudLines(minecraft);
        boolean prestigeReady = allRequirementsMet(infoLines);
        updateReadyMessage(prestigeReady);
        List<String> readyLines = readyMessage == null ? List.of() : wrapText(minecraft, readyMessage, 154);
        int infoHeight = infoLines.size() >= 7 ? 67 : 0;
        int separatorHeight = infoHeight > 0 && !questLines.isEmpty() ? 1 : 0;
        int questRows = Math.min(questLines.size(), 12) + (questLines.size() > 12 ? 1 : 0);
        int rowHeight = ModuleSettings.pinnedHudRowHeight;
        int questStart = 15 + infoHeight + separatorHeight;
        int readyHeight = readyLines.isEmpty() ? 0 : 10 + readyLines.size() * 13;
        int height = Math.max(67, questStart + questRows * rowHeight + readyHeight + 8);
        if (questLines.isEmpty() && infoHeight == 0) return;
        int panelWidth = ModuleSettings.pinnedHudWidth;
        int opacity = clamp(ModuleSettings.pinnedHudOpacity, 20, 100);
        float scale = clamp(ModuleSettings.pinnedHudScale, 50, 150) / 100.0F;
        int scaledWidth = Math.round(panelWidth * scale);
        int scaledHeight = Math.round(height * scale);
        int x = clamp(ModuleSettings.pinnedQuestX, 0, Math.max(0, minecraft.getWindow().getGuiScaledWidth() - scaledWidth));
        int y = clamp(ModuleSettings.pinnedQuestY, 0, Math.max(0, minecraft.getWindow().getGuiScaledHeight() - scaledHeight));
        int width = Math.min(panelWidth, minecraft.getWindow().getGuiScaledWidth() - x);
        graphics.pose().pushPose();
        graphics.pose().translate(x * (1.0F - scale), y * (1.0F - scale), 0);
        graphics.pose().scale(scale, scale, 1.0F);
        int glow = 0x5000DFFF | ((clientTicks / 3 & 1) == 0 ? 0x0030 : 0x0000);
        graphics.fill(x + 3, y + 3, x + width - 3, y + height - 3, withOpacity(opacity, 0x091B2A));
        drawHoloFrame(graphics, x, y, width, height, glow);
        graphics.fill(x + 8, y + 5, x + width - 8, y + 22, withOpacity(opacity, 0x103550));
        graphics.drawString(minecraft.font, "GREAT SAGE", x + 12, y + 9, fadeColor(0xFFE5F9FF), false);
        String surgeText = SurgeCountdown.displayText();
        if (surgeText != null) {
            String compactSurge = "SURGE " + surgeText.replace("Surge In: ", "").replace("Surge: ", "");
            graphics.drawString(minecraft.font, compactSurge,
                x + width - 25 - minecraft.font.width(compactSurge), y + 9, fadeColor(0xFFFFC75A), true);
        }
        if (infoHeight > 0) {
            for (int i = 0; i < 5; i++) {
                boolean passed = infoLines.get(i).startsWith("✓");
                graphics.drawString(minecraft.font, passed ? "✓" : "✗", x + 12 + i * 20, y + 31,
                    fadeColor(passed ? 0xFF55FF68 : 0xFFFF5555), true);
            }
            String bossLine = infoLines.get(6);
            boolean enoughBosses = bossLine.contains("✓");
            String bossText = bossLine;
            graphics.drawString(minecraft.font, bossText,
                x + width - 12 - minecraft.font.width(bossText), y + 31,
                fadeColor(enoughBosses ? 0xFF55FF68 : 0xFFFFD479), true);
            String reLine = infoLines.size() > 5 ? infoLines.get(5) : "";
            boolean enoughRe = reLine.contains("✓");
            String reText = enoughRe ? "RE: READY" : "RE: " + currentRe(reLine);
            graphics.drawString(minecraft.font, reText, x + 12, y + 49, fadeColor(enoughRe ? 0xFF55FF68 : 0xFF48E9FF), true);
            String needed = enoughRe ? "" : "Need " + neededRe(reLine);
            graphics.drawString(minecraft.font, needed, x + width - 18 - minecraft.font.width(needed), y + 49, fadeColor(0xFF9BEFFF), false);
            if (enoughRe) drawReadyReBar(graphics, x + 12, y + 61, width - 30);
            else drawQuestProgress(graphics, x + 12, y + 61, width - 30, reProgress(reLine), false);
        }
        if (separatorHeight > 0) {
            int separatorY = y + infoHeight + 4;
            graphics.fill(x + 12, separatorY, x + width - 12, separatorY + 1, fadeColor(0xD936DFFF));
        }
        for (int i = 0; i < Math.min(questLines.size(), 12); i++) {
            String line = questLines.get(i);
            boolean completed = line.startsWith("✓ ");
            int rowY = y + questStart + i * rowHeight;
            graphics.fill(x + 9, rowY - 3, x + width - 9, rowY + rowHeight - 5, withOpacity(opacity, 0x081B2B));
            int progressAt = line.lastIndexOf("  ");
            String title = progressAt > 0 ? line.substring(0, progressAt) : line;
            String progress = progressAt > 0 ? line.substring(progressAt + 2) : "";
            graphics.drawString(minecraft.font, title, x + 14, rowY + 1, fadeColor(completed ? 0xFF64FF91 : 0xFFE9F7FF), true);
            if (!progress.isEmpty()) graphics.drawString(minecraft.font, progress,
                x + width - 14 - minecraft.font.width(progress), rowY + 1, fadeColor(0xFFD8F5FF), true);
            drawQuestProgress(graphics, x + 14, rowY + 11, width - 30, progress, completed);
        }
        if (questLines.size() > 12) graphics.drawString(minecraft.font, "… and " + (questLines.size() - 12) + " more", x + 14, y + questStart + 12 * rowHeight, fadeColor(0xFF9BD8E9), true);
        if (!readyLines.isEmpty()) {
            int readyY = y + questStart + questRows * rowHeight + 7;
            graphics.pose().pushPose();
            graphics.pose().translate(x + 5, readyY, 0);
            graphics.pose().scale(1.35f, 1.35f, 1.0f);
            for (int i = 0; i < readyLines.size(); i++) {
                graphics.drawString(minecraft.font, readyLines.get(i), 0, i * 10, fadeColor(readyMessageColor), false);
            }
            graphics.pose().popPose();
        }
        graphics.pose().popPose();
    }

    private static int withOpacity(int opacity, int rgb) {
        int alpha = clamp(opacity, 0, 100) * 255 / 100;
        return (alpha << 24) | (rgb & 0x00FFFFFF);
    }

    private static int fadeColor(int color) {
        int opacity = clamp(ModuleSettings.pinnedHudOpacity, 0, 100);
        int alpha = (color >>> 24) * opacity / 100;
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static void drawTriangle(net.minecraft.client.gui.GuiGraphics graphics, int x, int y, boolean pointDown, int color) {
        for (int row = 0; row < 5; row++) {
            int inset = pointDown ? row : 4 - row;
            graphics.fill(x + inset, y + row, x + 9 - inset, y + row + 1, color);
        }
    }

    private static void drawHoloFrame(net.minecraft.client.gui.GuiGraphics g, int x, int y, int w, int h, int glow) {
        int c = fadeColor(0xFF32DFFF | glow);
        g.fill(x + 4, y, x + w - 4, y + 1, c);
        g.fill(x + 4, y + h - 1, x + w - 4, y + h, c);
        g.fill(x, y + 5, x + 1, y + h - 5, c);
        g.fill(x + w - 1, y + 5, x + w, y + h - 5, c);
        for (int i = 0; i < 5; i++) {
            g.fill(x + 4 - i, y + 5 - i, x + 6 - i, y + 6 - i, c);
            g.fill(x + w - 6 + i, y + 5 - i, x + w - 4 + i, y + 6 - i, c);
            g.fill(x + 4 - i, y + h - 6 + i, x + 6 - i, y + h - 5 + i, c);
            g.fill(x + w - 6 + i, y + h - 6 + i, x + w - 4 + i, y + h - 5 + i, c);
        }
        g.fill(x + 10, y + h - 2, x + w / 2 - 7, y + h, fadeColor(0xFF8BF5FF));
        g.fill(x + w / 2 + 7, y + h - 2, x + w - 10, y + h, fadeColor(0xFF8BF5FF));
        int cx = x + w / 2;
        g.fill(cx - 1, y + h - 3, cx + 1, y + h + 2, fadeColor(0xFFB5FBFF));
        g.fill(cx - 5, y + h - 2, cx + 5, y + h - 1, fadeColor(0xFF42DFFF));
        g.fill(x + 8, y + 23, x + w - 8, y + 24, fadeColor(0x9032DFFF));
    }

    private static String currentRe(String line) {
        int colon = line.indexOf(':');
        int slash = line.indexOf('/');
        return colon >= 0 && slash > colon ? line.substring(colon + 1, slash).trim() : "?";
    }

    private static String reProgress(String line) {
        int colon = line.indexOf(':');
        int open = line.indexOf('(', colon);
        return colon >= 0 && open > colon ? line.substring(colon + 1, open).trim() : "0/1";
    }

    private static void drawQuestProgress(net.minecraft.client.gui.GuiGraphics g, int x, int y, int w, String progress, boolean complete) {
        if (w <= 0) return;
        g.fill(x, y, x + w, y + 3, fadeColor(0xFF829CAC));
        g.fill(x + 1, y + 1, x + w - 1, y + 2, fadeColor(0xFF071522));
        float fraction = complete ? 1f : 0f;
        int slash = progress.indexOf('/');
        if (slash >= 0) try {
            float current = Float.parseFloat(progress.substring(0, slash).trim());
            float total = Float.parseFloat(progress.substring(slash + 1).trim());
            if (total > 0) fraction = Math.max(0, Math.min(1, current / total));
        } catch (NumberFormatException ignored) {}
        if (fraction > 0) g.fill(x + 1, y + 1, x + 1 + Math.max(1, (int) ((w - 2) * fraction)), y + 2,
            fadeColor(complete ? 0xFF5CFF91 : 0xFF32DFFF));
    }

    private static void drawReadyReBar(net.minecraft.client.gui.GuiGraphics g, int x, int y, int w) {
        if (w <= 2) return;
        float pulse = (float) ((Math.sin(clientTicks * 0.18) + 1.0) * 0.5);
        int haloAlpha = 45 + Math.round(pulse * 90);
        g.fill(x - 1, y - 1, x + w + 1, y + 5, fadeColor((haloAlpha << 24) | 0x002BFF91));
        g.fill(x, y, x + w, y + 4, fadeColor(0xFFE0FFF0));
        g.fill(x + 1, y + 1, x + w - 1, y + 3, fadeColor(0xFF0B2C27));
        int fillGreen = 180 + Math.round(pulse * 75);
        int fillColor = 0xFF00A000 | (fillGreen << 8) | 0x55;
        g.fill(x + 1, y + 1, x + w - 1, y + 3, fadeColor(fillColor));
        g.fill(x + 1, y + 1, x + w - 1, y + 2, fadeColor(0x80C8FFD9));
    }

    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || minecraft.player == null) return;
        int mx = mouseX(minecraft);
        int my = mouseY(minecraft);
        boolean inventoryOpen = minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
        if (event.getAction() == GLFW.GLFW_PRESS && inventoryOpen && moveMode && ModuleSettings.prestigeInfoPinned) {
            List<String> lines = pinnedQuestLines();
            int x = ModuleSettings.pinnedQuestX;
            int y = ModuleSettings.pinnedQuestY;
            int width = Math.min(ModuleSettings.pinnedHudWidth, minecraft.getWindow().getGuiScaledWidth() - x);
            if (mx >= x && mx <= x + width && my >= y && my <= y + 24) {
                dragging = true;
                dragOffsetX = mx - x;
                dragOffsetY = my - y;
                event.setCanceled(true);
            }
        } else if (event.getAction() == GLFW.GLFW_RELEASE && dragging) {
            dragging = false;
            ModuleSettings.save();
            event.setCanceled(true);
        }
    }

    public static void tick(Minecraft minecraft) {
        clientTicks++;
        stopMassNamingWhenQuestCompletes(minecraft);
        removeExpiredCompletedQuests();
        if (completionSoundDelay > 0 && --completionSoundDelay == 0
            && ModuleSettings.questCompletionSound && minecraft.player != null) {
            minecraft.player.playSound(questCompletionSound(), ModuleSettings.questCompletionVolume, 1.55F);
        }
        if (minecraft.player == null || minecraft.getConnection() == null || !ModuleSettings.prestigeInfoPinned) {
            prestigeSyncTicks = 0;
        } else if (++prestigeSyncTicks >= 40) {
            prestigeSyncTicks = 0;
            requestPrestigeSync();
            syncActiveRequiredQuests();
        }
        if (!dragging) return;
        if (minecraft.player == null || !moveMode
            || !(minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) {
            dragging = false;
            return;
        }
        if (GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
            dragging = false;
            ModuleSettings.save();
            return;
        }
        int mx = mouseX(minecraft);
        int my = mouseY(minecraft);
        ModuleSettings.pinnedQuestX = clamp(mx - dragOffsetX, 0, Math.max(0,
            minecraft.getWindow().getGuiScaledWidth() - ModuleSettings.pinnedHudWidth));
        ModuleSettings.pinnedQuestY = clamp(my - dragOffsetY, 0,
            Math.max(0, minecraft.getWindow().getGuiScaledHeight() - hudPanelHeight(minecraft)));
    }

    private static void stopMassNamingWhenQuestCompletes(Minecraft minecraft) {
        if (!ModuleSettings.massNaming || minecraft.player == null || minecraft.getConnection() == null) {
            namingQuestCheckTicks = 0;
            namingQuestWatchActive = false;
            seenCompletedNamingQuests.clear();
            return;
        }
        try {
            Class<?> categoryClass = Class.forName(QUEST_CATEGORY);
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object required = Enum.valueOf((Class<? extends Enum>) categoryClass.asSubclass(Enum.class), "REQUIRED");
            Class<?> questStorage = Class.forName("org.crypticdev.stextras.storage.STExtarsStorage$Quests");
            Object completedValue = questStorage
                .getMethod("completedClient", categoryClass).invoke(null, required);
            if (!(completedValue instanceof Collection<?> completed)) return;

            Class<?> registryClass = Class.forName("org.crypticdev.stextras.quest.registry.QuestRegistry");
            Object registry = registryClass.getField("INSTANCE").get(null);
            Method lookup = registryClass.getMethod("byIdClient", ResourceLocation.class);
            Class<?> questClass = Class.forName("org.crypticdev.stextras.quest.definition.QuestDefinition");
            Field nameField = questClass.getField("name");
            Field amountField = questClass.getField("amount");
            Method progress = questStorage.getMethod("progressClient", ResourceLocation.class);
            java.util.Set<String> completedNamingQuests = new java.util.HashSet<>();
            java.util.Set<String> newlyCompletedNamingQuests = new java.util.HashSet<>();
            for (Object value : completed) {
                String idText = String.valueOf(value);
                ResourceLocation id = ResourceLocation.tryParse(idText);
                Object definition = id == null ? null : lookup.invoke(registry, id);
                String questName = definition == null ? idText : String.valueOf(nameField.get(definition));
                String searchable = (idText + " " + questName).toLowerCase(java.util.Locale.ROOT);
                if (!searchable.contains("name") || id == null || definition == null) continue;
                int amount = amountField.getInt(definition);
                int current = ((Number) progress.invoke(null, id)).intValue();
                if (amount <= 0 || current < amount) continue;
                completedNamingQuests.add(idText);
                if (!seenCompletedNamingQuests.contains(idText)) newlyCompletedNamingQuests.add(idText);
            }
            if (!namingQuestWatchActive) {
                // Snapshot old completions (for example a previous Name Unicorn quest) when
                // Mass Naming is enabled so they cannot immediately turn the feature off.
                seenCompletedNamingQuests.addAll(completedNamingQuests);
                namingQuestWatchActive = true;
            } else {
                if (++namingQuestCheckTicks < 20) return;
                namingQuestCheckTicks = 0;
                if (!newlyCompletedNamingQuests.isEmpty()) {
                    MobNamingAutomation.setEnabled(minecraft, false);
                    return;
                }
                seenCompletedNamingQuests.addAll(completedNamingQuests);
                // Remove IDs that the quest system cleared after a reset, allowing a later
                // completion of the same quest ID to be detected again.
                seenCompletedNamingQuests.retainAll(completedNamingQuests);
            }
        } catch (ReflectiveOperationException ignored) {
            // SlimeThroneExtras is optional; retry on the next check if its quest API is unavailable.
        }
    }

    private static void requestPrestigeSync() {
        try {
            Class<?> packet = Class.forName("org.crypticdev.stextras.net.C2S.OpenPrestigeScreenPacket");
            packet.getMethod("sendToServer").invoke(null);
        } catch (ReflectiveOperationException ignored) {
            // SlimeThroneExtras handles client/server compatibility for this existing sync request.
        }
    }

    /** Keep the pinned list aligned with the add-on's active quest set, including after quest resets. */
    private static void syncActiveRequiredQuests() {
        if (!ModuleSettings.prestigeInfoPinned) return;
        try {
            pinnedQuestLines();
            Class<?> categoryClass = Class.forName(QUEST_CATEGORY);
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object required = Enum.valueOf((Class<? extends Enum>) categoryClass.asSubclass(Enum.class), "REQUIRED");
            Object ids = Class.forName("org.crypticdev.stextras.storage.STExtarsStorage$Quests")
                .getMethod("activeClient", categoryClass).invoke(null, required);
            if (ids instanceof Collection<?> collection) {
                List<String> activeIds = new ArrayList<>();
                for (Object id : collection) activeIds.add(String.valueOf(id));
                for (Map.Entry<String, Integer> entry : completedQuestUntil.entrySet()) {
                    if (clientTicks < entry.getValue() && !activeIds.contains(entry.getKey())) {
                        activeIds.add(entry.getKey());
                    }
                }
                activeIds.sort(String::compareTo);
                if (!activeIds.equals(ModuleSettings.pinnedRequiredQuests)) {
                    ModuleSettings.pinnedRequiredQuests.clear();
                    ModuleSettings.pinnedRequiredQuests.addAll(activeIds);
                    if (pinButton != null) pinButton.setMessage(pinButtonText());
                    ModuleSettings.save();
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // Retry on the next sync tick; the add-on may still be updating its client quest state.
        }
    }

    private static void togglePins(Minecraft minecraft) {
        if (ModuleSettings.prestigeInfoPinned) {
            ModuleSettings.prestigeInfoPinned = false;
            ModuleSettings.pinnedRequiredQuests.clear();
            ModuleSettings.save();
            if (pinButton != null) pinButton.setMessage(pinButtonText());
            return;
        }
        try {
            ModuleSettings.pinnedRequiredQuests.clear();
            Class<?> categoryClass = Class.forName(QUEST_CATEGORY);
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object required = Enum.valueOf((Class<? extends Enum>) categoryClass.asSubclass(Enum.class), "REQUIRED");
            Object ids = Class.forName("org.crypticdev.stextras.storage.STExtarsStorage$Quests")
                .getMethod("activeClient", categoryClass).invoke(null, required);
            if (ids instanceof Collection<?> collection) {
                for (Object id : collection) ModuleSettings.pinnedRequiredQuests.add(String.valueOf(id));
            }
            ModuleSettings.pinnedRequiredQuests.sort(String::compareTo);
            ModuleSettings.prestigeInfoPinned = true;
            ModuleSettings.save();
            if (pinButton != null) pinButton.setMessage(pinButtonText());
        } catch (ReflectiveOperationException exception) {
            ClientMessages.send(minecraft, "Could not read SlimeThroneExtras quest data.");
        }
    }

    private static Component pinButtonText() {
        return Component.literal(ModuleSettings.prestigeInfoPinned ? "Unpin" : "Pin");
    }

    private static List<String> prestigeHudLines(Minecraft minecraft) {
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object playerData = storages.getMethod("getPlayerDataFrom", net.minecraft.world.entity.LivingEntity.class).invoke(null, minecraft.player);
            Object existence = storages.getMethod("getExistenceFrom", net.minecraft.world.entity.LivingEntity.class).invoke(null, minecraft.player);
            Object race = Class.forName("io.github.manasmods.manascore.race.api.RaceAPI")
                .getMethod("getRaceFrom", net.minecraft.world.entity.LivingEntity.class).invoke(null, minecraft.player);
            boolean[] conditions = prestigeConditions(minecraft.player, race, existence, playerData);
            List<String> lines = new ArrayList<>();
            String[] labels = {"Max Evolution", "Awakened", "Enough RE", "Bosses Defeated", "Completed Quests"};
            if (conditions != null) {
                for (int i = 0; i < Math.min(labels.length, conditions.length); i++) {
                    lines.add((conditions[i] ? "✓ " : "✗ ") + labels[i]);
                }
            }
            int level = intCall(playerData, "getResetCounter", 0);
            int currentRe = staticInt("org.crypticdev.stextras.storage.STExtarsStorage$Player", "getReincarnationEssence", 0);
            int cost = staticInt("org.crypticdev.stextras.utils.PrestigeUtils", "getReincarnationEssenceCost", 0, level);
            int bossKills = staticInt("org.crypticdev.stextras.storage.STExtarsStorage$Client", "bossKills", 0);
            int requiredBosses = staticInt("org.crypticdev.stextras.utils.PrestigeUtils", "requiredBossKills", 0, level);
            lines.add(currentRe >= cost ? "RE: ✓" : "RE: " + currentRe + " / " + cost + " (need " + Math.max(0, cost - currentRe) + ")");
            lines.add(bossKills >= requiredBosses ? "Bosses: ✓" : "Bosses: " + bossKills + " / " + requiredBosses);
            return lines;
        } catch (ReflectiveOperationException ignored) {
            return List.of();
        }
    }

    private static String neededRe(String reLine) {
        int needStart = reLine.lastIndexOf("(need ");
        return needStart >= 0 && reLine.endsWith(")")
            ? reLine.substring(needStart + 6, reLine.length() - 1) : "?";
    }

    private static boolean allRequirementsMet(List<String> lines) {
        if (lines.size() < 7) return false;
        for (int i = 0; i < 5; i++) if (!lines.get(i).startsWith("✓")) return false;
        return lines.get(5).contains("✓") && lines.get(6).contains("✓");
    }

    private static void updateReadyMessage(boolean ready) {
        if (!ready) {
            wasPrestigeReady = false;
            readyMessage = null;
            return;
        }
        if (!wasPrestigeReady || readyMessage == null) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            readyMessage = READY_MESSAGES[random.nextInt(READY_MESSAGES.length)];
            readyMessageColor = READY_COLORS[random.nextInt(READY_COLORS.length)];
        }
        wasPrestigeReady = true;
    }

    private static List<String> wrapText(Minecraft minecraft, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && minecraft.font.width(candidate) > maxWidth) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private static List<String> pinnedQuestLines() {
        List<String> lines = new ArrayList<>();
        boolean newlyCompleted = false;
        try {
            Class<?> idClass = ResourceLocation.class;
            Class<?> categoryClass = Class.forName(QUEST_CATEGORY);
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object required = Enum.valueOf((Class<? extends Enum>) categoryClass.asSubclass(Enum.class), "REQUIRED");
            Class<?> questStorage = Class.forName("org.crypticdev.stextras.storage.STExtarsStorage$Quests");
            Object completedValue = questStorage.getMethod("completedClient", categoryClass).invoke(null, required);
            Collection<?> completed = completedValue instanceof Collection<?> values ? values : List.of();
            Class<?> registryClass = Class.forName("org.crypticdev.stextras.quest.registry.QuestRegistry");
            Object registry = registryClass.getField("INSTANCE").get(null);
            Method lookup = registryClass.getMethod("byIdClient", idClass);
            Class<?> questClass = Class.forName("org.crypticdev.stextras.quest.definition.QuestDefinition");
            Field nameField = questClass.getField("name");
            Field amountField = questClass.getField("amount");
            Method progress = questStorage.getMethod("progressClient", idClass);
            List<String> stillPinned = new ArrayList<>();
            boolean removedCompleted = false;
            for (String idText : ModuleSettings.pinnedRequiredQuests) {
                ResourceLocation id = ResourceLocation.tryParse(idText);
                if (id == null) continue;
                Object definition = lookup.invoke(registry, id);
                String name = definition == null ? idText : String.valueOf(nameField.get(definition));
                int amount = definition == null ? 0 : amountField.getInt(definition);
                int current = ((Number) progress.invoke(null, id)).intValue();
                if (completed.contains(id)) {
                    Integer expiresAt = completedQuestUntil.get(idText);
                    if (expiresAt == null) {
                        expiresAt = clientTicks + COMPLETED_QUEST_DISPLAY_TICKS;
                        completedQuestUntil.put(idText, expiresAt);
                        newlyCompleted = true;
                    }
                    if (clientTicks < expiresAt) {
                        stillPinned.add(idText);
                        lines.add("✓ " + (amount > 0 ? name + "  " + amount + " / " + amount : name));
                    } else {
                        completedQuestUntil.remove(idText);
                        removedCompleted = true;
                    }
                } else {
                    completedQuestUntil.remove(idText);
                    stillPinned.add(idText);
                    lines.add(amount > 0 ? name + "  " + Math.min(current, amount) + " / " + amount : name);
                }
            }
            if (removedCompleted) {
                ModuleSettings.pinnedRequiredQuests.clear();
                ModuleSettings.pinnedRequiredQuests.addAll(stillPinned);
                ModuleSettings.save();
                if (pinButton != null) pinButton.setMessage(pinButtonText());
            }
            if (newlyCompleted && ModuleSettings.questCompletionSound && Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.playSound(questCompletionSound(),
                    ModuleSettings.questCompletionVolume, 1.25F);
                completionSoundDelay = 4;
            }
        } catch (ReflectiveOperationException ignored) {
            return List.of("Quest data unavailable");
        }
        return lines;
    }

    private static void removeExpiredCompletedQuests() {
        boolean changed = false;
        var iterator = completedQuestUntil.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Integer> entry = iterator.next();
            if (clientTicks < entry.getValue()) continue;
            changed |= ModuleSettings.pinnedRequiredQuests.remove(entry.getKey());
            iterator.remove();
        }
        if (changed) {
            ModuleSettings.save();
            if (pinButton != null) pinButton.setMessage(pinButtonText());
        }
    }

    private static SoundEvent questCompletionSound() {
        return switch (ModuleSettings.questCompletionSoundType) {
            case 2 -> SoundEvents.NOTE_BLOCK_BELL.value();
            case 3 -> SoundEvents.NOTE_BLOCK_PLING.value();
            case 4 -> SoundEvents.NOTE_BLOCK_HARP.value();
            case 5 -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            default -> SoundEvents.NOTE_BLOCK_CHIME.value();
        };
    }

    private static boolean[] prestigeConditions(Object player, Object race, Object existence, Object playerData) {
        try {
            Class<?> progress = Class.forName("org.crypticdev.stextras.client.screen.prestige.STPrestigeProgress");
            for (Method method : progress.getMethods()) {
                if (method.getName().equals("computeConditions")) return (boolean[]) method.invoke(null, player, race, existence, playerData);
            }
        } catch (ReflectiveOperationException ignored) {}
        return null;
    }

    private static int staticInt(String className, String methodName, int fallback, Object... args) {
        try {
            Class<?> type = Class.forName(className);
            for (Method method : type.getMethods()) {
                if (method.getName().equals(methodName) && method.getParameterCount() == args.length) {
                    Object value = method.invoke(null, args);
                    if (value instanceof Number number) return number.intValue();
                }
            }
        } catch (ReflectiveOperationException ignored) {}
        return fallback;
    }

    private static int intCall(Object target, String methodName, int fallback) {
        try {
            Object value = target.getClass().getMethod(methodName).invoke(target);
            return value instanceof Number number ? number.intValue() : fallback;
        } catch (ReflectiveOperationException ignored) { return fallback; }
    }

    private static Object readField(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                // Continue through Tensura's screen hierarchy.
            } catch (ReflectiveOperationException ignored) { return null; }
        }
        return null;
    }

    private static boolean isStatusScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(STATUS_SCREEN);
    }

    private static boolean isAddonLoaded() {
        try { Class.forName("org.crypticdev.stextras.storage.STExtarsStorage"); return true; }
        catch (ClassNotFoundException ignored) { return false; }
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    private static int mouseX(Minecraft minecraft) {
        return (int) (minecraft.mouseHandler.xpos() * minecraft.getWindow().getGuiScaledWidth() / minecraft.getWindow().getScreenWidth());
    }

    private static int mouseY(Minecraft minecraft) {
        return (int) (minecraft.mouseHandler.ypos() * minecraft.getWindow().getGuiScaledHeight() / minecraft.getWindow().getScreenHeight());
    }

    private static int hudPanelHeight(Minecraft minecraft) {
        List<String> info = prestigeHudLines(minecraft);
        List<String> quests = pinnedQuestLines();
        int infoHeight = info.size() >= 7 ? 67 : 0;
        int separatorHeight = infoHeight > 0 && !quests.isEmpty() ? 9 : 0;
        int questRows = Math.min(quests.size(), 12) + (quests.size() > 12 ? 1 : 0);
        int readyHeight = wasPrestigeReady && readyMessage != null
            ? 10 + wrapText(minecraft, readyMessage, 154).size() * 13 : 0;
        return Math.max(67, 15 + infoHeight + separatorHeight + questRows * ModuleSettings.pinnedHudRowHeight + readyHeight + 8);
    }
}
