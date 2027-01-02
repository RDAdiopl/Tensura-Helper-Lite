package dev.codex.tensurahelper;

import com.mojang.blaze3d.platform.Window;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Client-only entity type tracker and movable HUD. */
public final class EntityTracker {
    public static final int MAX_TRACKED_TYPES = 8;
    private static final int MIN_HUD_WIDTH = 128;
    private static final int MAX_HUD_WIDTH = 360;
    private static final Map<String, TrackedTarget> nearestTargets = new HashMap<>();
    private static final Map<String, LivingEntity> nearestEntities = new HashMap<>();
    private static final Map<Integer, LivingEntity> highlightedEntities = new HashMap<>();
    private static final Map<String, Object> previousTeams = new HashMap<>();
    private static Object highlightScoreboard;
    private static Object highlightTeam;
    private static boolean moveMode;
    private static boolean dragging;
    private static double dragOffsetX;
    private static double dragOffsetY;
    private static int refreshTicks;
    private static boolean autoGrimoire;
    private static Method setSharedFlag;
    private static int lastAlertMode = -1;
    private static boolean oneTimeAlertPlayed;
    private static long nextAlertAt;

    private record TrackedTarget(double distance, String name) {}

    private EntityTracker() {}

    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) {
            autoGrimoire = false;
            nearestTargets.clear();
            nearestEntities.clear();
            restoreHighlights();
            return;
        }
        if (dragging) {
            Window window = minecraft.getWindow();
            int mouseX = (int) (minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth());
            int mouseY = (int) (minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight());
            double scale = hudScale();
            setPosition(mouseX - dragOffsetX * scale, mouseY - dragOffsetY * scale,
                window.getGuiScaledWidth(), window.getGuiScaledHeight());
        }
        boolean trackGrimoire = tracksDungeonGrimoire(minecraft);
        if (++refreshTicks < 10 && autoGrimoire == trackGrimoire) return;
        autoGrimoire = trackGrimoire;
        refreshTicks = 0;
        nearestTargets.clear();
        nearestEntities.clear();
        Set<String> tracked = new HashSet<>(ModuleSettings.trackedEntityIds);
        if (trackGrimoire) tracked.add(DungeonVision.DEATH_TOME);
        if (tracked.isEmpty()) {
            restoreHighlights();
            return;
        }
        Map<Integer, LivingEntity> nextHighlights = new HashMap<>();
        double radius = trackingRadius(minecraft);
        for (LivingEntity entity : minecraft.level.getEntitiesOfClass(LivingEntity.class,
                minecraft.player.getBoundingBox().inflate(radius), candidate -> candidate != minecraft.player
                    && !(candidate instanceof net.minecraft.world.entity.player.Player))) {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if (key == null) continue;
            String id = key.toString();
            if (tracked.contains(id)) considerTarget(minecraft, entity, id, nextHighlights);
        }
        updateHighlights(minecraft, nextHighlights);
        updateAlert(minecraft);
    }

    private static void updateAlert(Minecraft minecraft) {
        int mode = ModuleSettings.entityTrackerAlertMode;
        if (mode != lastAlertMode) {
            lastAlertMode = mode;
            oneTimeAlertPlayed = false;
            nextAlertAt = 0;
        }
        if (nearestTargets.isEmpty()) {
            oneTimeAlertPlayed = false;
            nextAlertAt = 0;
            return;
        }
        if (mode == 0 || ModuleSettings.entityTrackerAlertVolume <= 0) return;
        long now = System.currentTimeMillis();
        if (mode == 1) {
            if (oneTimeAlertPlayed) return;
            oneTimeAlertPlayed = true;
        } else {
            if (now < nextAlertAt) return;
            nextAlertAt = now + 5_000L;
        }
        minecraft.level.playLocalSound(minecraft.player.getX(), minecraft.player.getY(), minecraft.player.getZ(),
            SoundEvents.NOTE_BLOCK_BELL.value(), net.minecraft.sounds.SoundSource.PLAYERS,
            ModuleSettings.entityTrackerAlertVolume, 1.1F, false);
    }

    public static void resetAlert() {
        lastAlertMode = -1;
        oneTimeAlertPlayed = false;
        nextAlertAt = 0;
    }

    private static double trackingRadius(Minecraft minecraft) {
        double renderDistance = minecraft.options.renderDistance().get() * 16.0;
        double entityScale = Math.max(1.0, minecraft.options.entityDistanceScaling().get());
        return Math.max(128.0, renderDistance * entityScale);
    }

    private static void considerTarget(Minecraft minecraft, LivingEntity entity, String id,
                                       Map<Integer, LivingEntity> nextHighlights) {
        double distance = minecraft.player.distanceTo(entity);
        String name = entity.hasCustomName() ? entity.getCustomName().getString() : entity.getName().getString();
        TrackedTarget existing = nearestTargets.get(id);
        if (existing == null || distance < existing.distance()) {
            nearestTargets.put(id, new TrackedTarget(distance, name));
            nearestEntities.put(id, entity);
        }
        if (ModuleSettings.entityTrackerHighlight) nextHighlights.put(entity.getId(), entity);
    }

    private static void updateHighlights(Minecraft minecraft, Map<Integer, LivingEntity> next) {
        Map<Integer, LivingEntity> previous = new HashMap<>(highlightedEntities);
        for (var entry : previous.entrySet()) {
            if (next.get(entry.getKey()) != entry.getValue()) setOutline(entry.getValue(), false);
        }
        highlightedEntities.clear();
        if (!ModuleSettings.entityTrackerHighlight) {
            restoreTeamAssignments();
            return;
        }
        for (var entry : next.entrySet()) {
            LivingEntity entity = entry.getValue();
            // Keep our outline active, but leave entities that glow independently alone.
            if (previous.get(entry.getKey()) == entity || !entity.isCurrentlyGlowing()) {
                setOutline(entity, true);
                highlightedEntities.put(entry.getKey(), entity);
            }
        }
        updateTeamAssignments(minecraft, next.values());
    }

    private static void setOutline(LivingEntity entity, boolean outlined) {
        try {
            if (setSharedFlag == null) {
                Method method = Entity.class.getDeclaredMethod("setSharedFlag", int.class, boolean.class);
                method.setAccessible(true);
                setSharedFlag = method;
            }
            setSharedFlag.invoke(entity, 6, outlined);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static void updateTeamAssignments(Minecraft minecraft, Iterable<LivingEntity> entities) {
        Object scoreboard = minecraft.level.getScoreboard();
        if (highlightScoreboard != null && highlightScoreboard != scoreboard) restoreTeamAssignments();
        if (highlightScoreboard == null) {
            highlightScoreboard = scoreboard;
            String name = "th_tracker";
            int suffix = 0;
            while (invokeScoreboard("getPlayerTeam", String.class, name) != null) name = "th_trk" + suffix++;
            highlightTeam = invokeScoreboard("addPlayerTeam", String.class, name);
        }
        Object color = colorValue(ModuleSettings.entityTrackerHighlightColor);
        invokeTeamColor(color);
        Set<String> currentNames = new HashSet<>();
        for (LivingEntity entity : entities) {
            String name = entity.getScoreboardName();
            currentNames.add(name);
            if (!previousTeams.containsKey(name)) previousTeams.put(name, invokeScoreboard("getPlayersTeam", String.class, name));
            if (invokeScoreboard("getPlayersTeam", String.class, name) != highlightTeam) {
                invokeScoreboard("addPlayerToTeam", new Class<?>[] {String.class, highlightTeam.getClass()}, name, highlightTeam);
            }
        }
        for (String name : new HashSet<>(previousTeams.keySet())) {
            if (!currentNames.contains(name)) restoreTeamMember(name);
        }
    }

    private static void restoreTeamMember(String name) {
        if (highlightScoreboard == null || highlightTeam == null) return;
        if (invokeScoreboard("getPlayersTeam", String.class, name) == highlightTeam) {
            invokeScoreboard("removePlayerFromTeam", new Class<?>[] {String.class, highlightTeam.getClass()}, name, highlightTeam);
        }
        Object previous = previousTeams.remove(name);
        if (previous != null && invoke(previous, "getName") != null
            && invokeScoreboard("getPlayerTeam", String.class, String.valueOf(invoke(previous, "getName"))) == previous) {
            invokeScoreboard("addPlayerToTeam", new Class<?>[] {String.class, previous.getClass()}, name, previous);
        }
    }

    private static Object invokeScoreboard(String method, Class<?> parameter, Object value) {
        return invoke(highlightScoreboard, method, parameter, value);
    }

    private static Object invokeScoreboard(String method, Class<?>[] parameters, Object... values) {
        try {
            return highlightScoreboard.getClass().getMethod(method, parameters).invoke(highlightScoreboard, values);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object invoke(Object target, String method, Class<?> parameter, Object value) {
        try {
            return target.getClass().getMethod(method, parameter).invoke(target, value);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object invoke(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object colorValue(String value) {
        try {
            Class<?> type = Class.forName("net.minecraft.ChatFormatting");
            return Enum.valueOf((Class<? extends Enum>) type, value);
        } catch (ReflectiveOperationException | IllegalArgumentException ignored) {
            try {
                Class<?> type = Class.forName("net.minecraft.ChatFormatting");
                return Enum.valueOf((Class<? extends Enum>) type, "RED");
            } catch (ReflectiveOperationException | IllegalArgumentException unavailable) {
                return null;
            }
        }
    }

    private static void invokeTeamColor(Object color) {
        if (highlightTeam == null || color == null) return;
        try {
            highlightTeam.getClass().getMethod("setColor", color.getClass()).invoke(highlightTeam, color);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static void restoreTeamAssignments() {
        for (String name : new HashSet<>(previousTeams.keySet())) restoreTeamMember(name);
        highlightScoreboard = null;
        highlightTeam = null;
    }

    private static void restoreHighlights() {
        for (LivingEntity entity : highlightedEntities.values()) setOutline(entity, false);
        highlightedEntities.clear();
        restoreTeamAssignments();
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui) return;
        if (minecraft.screen != null || visibleTrackedIds().isEmpty()) return;
        draw(event.getGuiGraphics(), minecraft);
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui
            || nearestEntities.isEmpty()) return;
        var buffers = minecraft.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        for (LivingEntity entity : nearestEntities.values()) {
            if (!entity.isAlive()) continue;
            double x = entity.getX() - camera.x;
            double y = entity.getY() + entity.getBbHeight() + 0.45 - camera.y;
            double z = entity.getZ() - camera.z;
            double dx = minecraft.player.getX() - entity.getX();
            double dz = minecraft.player.getZ() - entity.getZ();
            float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
            var pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-yaw));
            pose.scale(0.65F, 0.65F, 0.65F);
            try {
                Class<?> displayContext = Class.forName("net.minecraft.world.item.ItemDisplayContext");
                Object ground = Enum.valueOf((Class<? extends Enum>) displayContext.asSubclass(Enum.class), "GROUND");
                minecraft.getItemRenderer().getClass().getMethod("renderStatic", ItemStack.class, displayContext,
                    int.class, int.class, com.mojang.blaze3d.vertex.PoseStack.class,
                    net.minecraft.client.renderer.MultiBufferSource.class, net.minecraft.world.level.Level.class, int.class)
                    .invoke(minecraft.getItemRenderer(), new ItemStack(Items.ARROW), ground, LightTexture.FULL_BRIGHT,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, minecraft.level, entity.getId());
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static void draw(GuiGraphics graphics, Minecraft minecraft) {
        int x = ModuleSettings.entityTrackerX;
        int y = ModuleSettings.entityTrackerY;
        int height = hudHeight();
        int hudWidth = hudWidth(minecraft);
        double scale = hudScale();
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale((float) scale, (float) scale, 1.0F);
        int right = hudWidth;
        int bottom = height;
        graphics.fill(0, 0, right, bottom, moveMode ? 0xE8173040 : 0xC9102030);
        int edge = moveMode ? 0xFF67F2FF : 0xD835CDEB;
        graphics.fill(0, 0, right, 2, edge);
        graphics.fill(0, bottom - 2, right, bottom, edge);
        graphics.fill(0, 0, 2, bottom, edge);
        graphics.fill(right - 2, 0, right, bottom, edge);
        graphics.fill(8, 22, right - 8, 23, 0xA837CDEB);
        graphics.drawString(minecraft.font, "TRACKED ENTITIES", 9, 7, 0xFFFFD75E, false);

        int rowY = 29;
        for (String id : visibleTrackedIds()) {
            Component display = displayName(id);
            TrackedTarget target = nearestTargets.get(id);
            String name = trimToWidth(minecraft, target == null ? display.getString() : target.name(), hudWidth - 72);
            String distanceText = target == null ? "—" : String.format(Locale.ROOT, "%.0fm", target.distance());
            graphics.drawString(minecraft.font, name, 22, rowY + 3,
                target == null ? 0xFFB7C7D5 : 0xFFEAFBFF, false);
            int distanceWidth = minecraft.font.width(distanceText);
            graphics.drawString(minecraft.font, distanceText, right - distanceWidth - 10, rowY + 3,
                target == null ? 0xFF8F9DA8 : 0xFF68F28C, false);
            LivingEntity entity = nearestEntities.get(id);
            if (entity != null) drawDirectionArrow(graphics, minecraft, entity, 4, rowY + 1);
            rowY += 18;
        }
        graphics.pose().popPose();
    }

    private static void drawDirectionArrow(GuiGraphics graphics, Minecraft minecraft, LivingEntity entity, int x, int y) {
        double dx = entity.getX() - minecraft.player.getX();
        double dz = entity.getZ() - minecraft.player.getZ();
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float relativeYaw = net.minecraft.util.Mth.wrapDegrees(targetYaw - minecraft.player.getYRot());
        graphics.pose().pushPose();
        graphics.pose().translate(x + 5.0F, y + 7.0F, 0.0F);
        graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(relativeYaw));
        graphics.drawCenteredString(minecraft.font, "↑", 0, -4, 0xFFFFD75E);
        graphics.pose().popPose();
    }

    private static List<String> visibleTrackedIds() {
        List<String> visible = new ArrayList<>();
        for (String id : ModuleSettings.trackedEntityIds) {
            if (nearestTargets.containsKey(id)) visible.add(id);
        }
        if (tracksDungeonGrimoire(Minecraft.getInstance())
            && nearestTargets.containsKey(DungeonVision.DEATH_TOME) && !visible.contains(DungeonVision.DEATH_TOME)) {
            visible.add(DungeonVision.DEATH_TOME);
        }
        return visible;
    }

    private static boolean tracksDungeonGrimoire(Minecraft minecraft) {
        return FeatureSettings.deathTome && DungeonAccess.active(minecraft);
    }

    private static int hudWidth(Minecraft minecraft) {
        int width = minecraft.font.width("TRACKED ENTITIES") + 20;
        for (String id : visibleTrackedIds()) {
            TrackedTarget target = nearestTargets.get(id);
            String name = target == null ? displayName(id).getString() : target.name();
            String distance = target == null ? "—" : String.format(Locale.ROOT, "%.0fm", target.distance());
            width = Math.max(width, minecraft.font.width(name) + minecraft.font.width(distance) + 44);
        }
        return Math.max(MIN_HUD_WIDTH, Math.min(MAX_HUD_WIDTH, width));
    }

    private static int hudHeight() {
        return 28 + visibleTrackedIds().size() * 18;
    }

    private static Component displayName(String id) {

        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return Component.literal(id);
        var type = BuiltInRegistries.ENTITY_TYPE.get(location);
        if (type == null) return Component.literal(id);
        return type.getDescription();
    }

    private static String trimToWidth(Minecraft minecraft, String value, int width) {
        if (minecraft.font.width(value) <= width) return value;
        String ellipsis = "…";
        String result = value;
        while (!result.isEmpty() && minecraft.font.width(result + ellipsis) > width) {
            result = result.substring(0, result.length() - 1);
        }
        return result + ellipsis;
    }

    public static boolean toggleTracked(String id) {
        if (ModuleSettings.trackedEntityIds.remove(id)) {
            ModuleSettings.save();
            return false;
        }
        if (id.startsWith("player:") || id.equals("minecraft:player")) return false;
        if (ModuleSettings.trackedEntityIds.size() >= MAX_TRACKED_TYPES) return false;
        ModuleSettings.trackedEntityIds.add(id);
        ModuleSettings.save();
        return true;
    }

    public static boolean isTracked(String id) {
        return ModuleSettings.trackedEntityIds.contains(id);
    }



    public static void beginMoveMode(Minecraft minecraft) {
        moveMode = true;
        dragging = false;
    }

    public static boolean isMoveMode() {
        return moveMode;
    }

    public static void setMoveMode(boolean enabled) {
        moveMode = enabled;
        dragging = false;
        if (!enabled) ModuleSettings.save();
    }

    public static void renderPreview(GuiGraphics graphics, Minecraft minecraft) {
        if (moveMode && minecraft.player != null) draw(graphics, minecraft);
    }

    public static boolean previewMouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!moveMode || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        double scale = hudScale();
        int height = hudHeight();
        int width = hudWidth(Minecraft.getInstance());
        if (mouseX < ModuleSettings.entityTrackerX || mouseX > ModuleSettings.entityTrackerX + width * scale
            || mouseY < ModuleSettings.entityTrackerY || mouseY > ModuleSettings.entityTrackerY + height * scale) {
            return false;
        }
        dragging = true;
        dragOffsetX = (mouseX - ModuleSettings.entityTrackerX) / scale;
        dragOffsetY = (mouseY - ModuleSettings.entityTrackerY) / scale;
        return true;
    }

    public static boolean previewMouseDragged(double mouseX, double mouseY, int screenWidth, int screenHeight) {
        if (!moveMode || !dragging) return false;
        double scale = hudScale();
        setPosition(mouseX - dragOffsetX * scale, mouseY - dragOffsetY * scale, screenWidth, screenHeight);
        return true;
    }

    public static boolean previewMouseReleased(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !dragging) return false;
        dragging = false;
        ModuleSettings.save();
        return true;
    }

    public static boolean handleMouseButton(InputEvent.MouseButton.Pre event, Minecraft minecraft) {
        if (!moveMode || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        if (minecraft.screen != null
            && !(minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return false;
        Window window = minecraft.getWindow();
        double mouseX = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double mouseY = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        if (event.getAction() == GLFW.GLFW_PRESS) {
            double scale = hudScale();
            int height = hudHeight();
            int width = hudWidth(minecraft);
            if (mouseX >= ModuleSettings.entityTrackerX && mouseX <= ModuleSettings.entityTrackerX + width * scale
                && mouseY >= ModuleSettings.entityTrackerY
                && mouseY <= ModuleSettings.entityTrackerY + height * scale) {
                dragging = true;
                dragOffsetX = (mouseX - ModuleSettings.entityTrackerX) / scale;
                dragOffsetY = (mouseY - ModuleSettings.entityTrackerY) / scale;
            } else {
                moveMode = false;
            }
            event.setCanceled(true);
            return true;
        }
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (dragging) ModuleSettings.save();
            dragging = false;
            moveMode = false;
            event.setCanceled(true);
            return true;
        }
        return false;
    }

    private static void setPosition(double x, double y, int screenWidth, int screenHeight) {
        double scale = hudScale();
        int width = hudWidth(Minecraft.getInstance());
        ModuleSettings.entityTrackerX = Math.max(0, Math.min(screenWidth - (int) (width * scale), (int) x));
        int height = hudHeight();
        ModuleSettings.entityTrackerY = Math.max(0, Math.min(screenHeight - (int) (height * scale), (int) y));
    }

    private static double hudScale() {
        return Math.max(0.5, Math.min(1.0, ModuleSettings.entityTrackerScale / 100.0));
    }

    public static void cycleHighlightColor() {
        List<String> colors = List.of("RED", "GOLD", "YELLOW", "GREEN", "AQUA", "BLUE", "LIGHT_PURPLE", "WHITE");
        int index = colors.indexOf(ModuleSettings.entityTrackerHighlightColor);
        ModuleSettings.entityTrackerHighlightColor = colors.get((index + 1) % colors.size());
        ModuleSettings.save();
    }

    public static String highlightColorLabel() {
        String color = ModuleSettings.entityTrackerHighlightColor.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(color.charAt(0)) + color.substring(1);
    }

    public static List<String> trackedIds() {
        return new ArrayList<>(ModuleSettings.trackedEntityIds);
    }

    public static void renderInventoryOverlay(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!moveMode || minecraft.options.hideGui
            || !(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;
        draw(event.getGuiGraphics(), minecraft);
    }
}
