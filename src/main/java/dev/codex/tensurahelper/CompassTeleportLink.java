package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Opens Tensura's shared spatial movement screen from either compass result. */
public final class CompassTeleportLink {
    private static final String[] COMPASS_ITEMS = {
        "com.chaosthedude.explorerscompass.items.ExplorersCompassItem",
        "com.chaosthedude.naturescompass.items.NaturesCompassItem"
    };
    private static final String SPATIAL_SCREEN = "io.github.manasmods.tensura.client.screen.SpatialMovementScreen";

    private static boolean waitingForScreen;
    private static boolean releaseAbility;
    private static int abilitySlot = -1;
    private static int spatialMode = -1;
    private static String x;
    private static String y;
    private static String z;
    private static boolean fillY;
    private static int timeoutTicks;
    private static ResourceLocation skillId;
    private static PendingWarp pendingWarp;
    private static PendingSpatialScreen pendingSpatialScreen;
    private static boolean spatialScreenOpened;
    private static int returnPreset = -1;
    private static int screenPreset = -1;

    private CompassTeleportLink() {}

    /** Returns true when the left click was consumed to open the spatial movement screen. */
    public static boolean handleLeftClick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.screen != null || waitingForScreen) return false;
        ItemStack compass = heldCompass(minecraft);
        if (compass.isEmpty()) return false;

        int[] coordinates = readCoordinates(compass);
        if (coordinates == null) return false;
        int currentPreset = activePreset(minecraft);
        SpatialAbility ability = findSpatialAbilityInPresets(minecraft, currentPreset, true);
        if (ability == null) {
            message(minecraft, "Equip a Tensura teleport ability in one of your active ability slots first.");
            return true;
        }
        if (!ability.ready()) {
            message(minecraft, wrongMode(ability));
            return true;
        }

        openSpatialScreenWithAbility(minecraft, ability, currentPreset, Integer.toString(coordinates[0]), null,
            Integer.toString(coordinates[1]), false);
        return true;
    }

    /** Opens the spatial UI and fills coordinates, without sending a warp request. */
    public static boolean openSpatialScreen(Minecraft minecraft, String xValue, String yValue, String zValue) {
        if (minecraft.player == null || minecraft.screen != null || waitingForScreen) return false;
        int currentPreset = activePreset(minecraft);
        SpatialAbility ability = findSpatialAbilityInPresets(minecraft, currentPreset, true);
        if (ability == null) {
            message(minecraft, "Equip a spatial transportation ability in an active slot first.");
            return true;
        }
        if (!ability.ready()) {
            message(minecraft, wrongMode(ability));
            return true;
        }
        openSpatialScreenWithAbility(minecraft, ability, currentPreset, xValue, yValue, zValue, true);
        return true;
    }

    private static void openSpatialScreenWithAbility(Minecraft minecraft, SpatialAbility ability, int currentPreset,
                                                       String xValue, String yValue, String zValue, boolean includeY) {
        if (ability.preset() == currentPreset) {
            beginSpatialScreen(minecraft, ability, xValue, yValue, zValue, includeY, currentPreset);
            return;
        }
        pendingSpatialScreen = new PendingSpatialScreen(ability, currentPreset, xValue, yValue, zValue, includeY);
        switchPreset(minecraft, ability.preset() + 1);
    }

    private static void beginSpatialScreen(Minecraft minecraft, SpatialAbility ability,
                                           String xValue, String yValue, String zValue, boolean includeY,
                                           int previousPreset) {
        x = xValue;
        y = yValue;
        z = zValue;
        fillY = includeY;
        abilitySlot = ability.slot();
        spatialMode = ability.mode();
        skillId = ability.id();
        returnPreset = previousPreset;
        screenPreset = ability.preset();
        spatialScreenOpened = false;
        if (!sendSkillPacket("skillActivationPacket")) {
            reset();
            return;
        }
        waitingForScreen = true;
        releaseAbility = true;
        timeoutTicks = 0;
    }

    public static void tick(Minecraft minecraft) {
        if (releaseAbility) {
            sendSkillPacket("skillReleasePacket");
            releaseAbility = false;
        }
        if (pendingSpatialScreen != null) {
            if (minecraft.player == null || minecraft.getConnection() == null) {
                pendingSpatialScreen = null;
            } else if (activePreset(minecraft) == pendingSpatialScreen.ability.preset()) {
                PendingSpatialScreen pending = pendingSpatialScreen;
                pendingSpatialScreen = null;
                beginSpatialScreen(minecraft, pending.ability, pending.x, pending.y, pending.z,
                    pending.includeY, pending.previousPreset);
            } else if (++pendingSpatialScreen.waitTicks > 60) {
                switchPreset(minecraft, pendingSpatialScreen.previousPreset + 1);
                pendingSpatialScreen = null;
                message(minecraft, "Could not switch to the preset with your spatial ability.");
            }
        }
        if (waitingForScreen && (minecraft.player == null || ++timeoutTicks > 100)) {
            if (returnPreset >= 0) switchPreset(minecraft, returnPreset + 1);
            reset();
        }
        if (spatialScreenOpened && (minecraft.screen == null || !minecraft.screen.getClass().getName().equals(SPATIAL_SCREEN))) {
            if (activePreset(minecraft) == screenPreset && returnPreset >= 0 && returnPreset != screenPreset) {
                switchPreset(minecraft, returnPreset + 1);
            }
            reset();
        }
        tickPendingWarp(minecraft);
    }

    /** Sends Tensura's own warp action for an equipped spatial-movement skill. */
    public static boolean requestWarp(Minecraft minecraft, SavedWarp warp) {
        if (minecraft.player == null || minecraft.getConnection() == null) return false;
        if (pendingWarp != null || pendingSpatialScreen != null || waitingForScreen || spatialScreenOpened) {
            message(minecraft, "A warp request is already being prepared.");
            return false;
        }
        int currentPreset = activePreset(minecraft);
        SpatialAbility ability = findSpatialAbilityInPresets(minecraft, currentPreset, false);
        if (ability == null) {
            message(minecraft, "Put a spatial transportation ability in one of your ability presets first.");
            return false;
        }
        if (ability.preset() != currentPreset) {
                pendingWarp = new PendingWarp(warp, ability, currentPreset);
            switchPreset(minecraft, ability.preset() + 1);
            return true;
        }
        return sendWarpRequest(minecraft, ability, warp);
    }

    private static boolean sendWarpRequest(Minecraft minecraft, SpatialAbility ability, SavedWarp warp) {
        try {
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Class<?> packetType = Class.forName("io.github.manasmods.tensura.network.c2s.RequestSpatialActionPacket");
            Object packet = packetType.getMethod("getWarpPacket", skillType, double.class, double.class,
                double.class, String.class, boolean.class).invoke(null, ability.skill(), warp.x(), warp.y(),
                warp.z(), warp.dimension(), false);
            Class<?> payloadType = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
            Class<?> networkManager = Class.forName("dev.architectury.networking.NetworkManager");
            networkManager.getMethod("sendToServer", payloadType).invoke(null, packet);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            message(minecraft, "Could not send Tensura's warp action. Check the active spatial ability.");
            return false;
        }
    }

    private static void tickPendingWarp(Minecraft minecraft) {
        PendingWarp request = pendingWarp;
        if (request == null) return;
        if (minecraft.player == null || minecraft.getConnection() == null) {
            pendingWarp = null;
            return;
        }
        int active = activePreset(minecraft);
        if (!request.sent) {
            if (active == request.ability().preset()) {
                boolean sent = sendWarpRequest(minecraft, request.ability(), request.warp());
                if (!sent) {
                    switchPreset(minecraft, request.previousPreset() + 1);
                    pendingWarp = null;
                    return;
                }
                request.sent = true;
                request.waitTicks = 0;
            } else if (active < 0 || ++request.waitTicks > 60) {
                switchPreset(minecraft, request.previousPreset() + 1);
                pendingWarp = null;
                message(minecraft, "Could not switch to the preset with your spatial ability.");
                return;
            }
        } else if (++request.waitTicks >= 3) {
            switchPreset(minecraft, request.previousPreset() + 1);
            pendingWarp = null;
        }
    }

    public static void onScreenInit(Screen screen) {
        if (!waitingForScreen || !screen.getClass().getName().equals(SPATIAL_SCREEN)) return;
        try {
            setCoordinate(screen, "fieldX", x);
            if (fillY && y != null) setCoordinate(screen, "fieldY", y);
            setCoordinate(screen, "fieldZ", z);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        } finally {
            waitingForScreen = false;
            releaseAbility = false;
            spatialScreenOpened = true;
        }
    }

    private static ItemStack heldCompass(Minecraft minecraft) {
        ItemStack mainHand = minecraft.player.getMainHandItem();
        if (isSupportedCompass(mainHand)) return mainHand;
        ItemStack offHand = minecraft.player.getOffhandItem();
        return isSupportedCompass(offHand) ? offHand : ItemStack.EMPTY;
    }

    private static boolean isSupportedCompass(ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (String className : COMPASS_ITEMS) {
            try {
                if (Class.forName(className).isInstance(stack.getItem())) return true;
            } catch (ClassNotFoundException | RuntimeException ignored) {
            }
        }
        return false;
    }

    private static int[] readCoordinates(ItemStack compass) {
        for (String className : COMPASS_ITEMS) {
            try {
                Class<?> compassClass = Class.forName(className);
                if (!compassClass.isInstance(compass.getItem())) continue;
                Object item = compass.getItem();
                Object state = compassClass.getMethod("getState", ItemStack.class).invoke(item, compass);
                if (state == null || !state.toString().equals("FOUND")) return null;

                String xMethod = className.contains("explorerscompass") ? "getFoundStructureX" : "getFoundBiomeX";
                String zMethod = className.contains("explorerscompass") ? "getFoundStructureZ" : "getFoundBiomeZ";
                int foundX = (int) compassClass.getMethod(xMethod, ItemStack.class).invoke(item, compass);
                int foundZ = (int) compassClass.getMethod(zMethod, ItemStack.class).invoke(item, compass);
                return new int[]{foundX, foundZ};
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static SpatialAbility findSpatialAbility(Minecraft minecraft, boolean needsMode) {
        SpatialAbility first = null;
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object ability = storages.getMethod("getAbilityFrom", LivingEntity.class).invoke(null, minecraft.player);
            Class<?> abilityType = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility");
            Class<?> slotType = Class.forName("io.github.manasmods.tensura.storage.ability.AbilitySlot");
            Class<?> spatialType = Class.forName("io.github.manasmods.tensura.ability.subclass.ISpatialMovement");
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Method getId = skillType.getMethod("getRegistryName");
            Method getMenuMode = spatialType.getMethod("getSpatialMovementModeIndex");
            Method getSlotMode = slotType.getMethod("getMode");

            for (int slot = 0; slot < 3; slot++) {
                Object abilitySlot = abilityType.getMethod("getAbilitySlot", int.class).invoke(ability, slot);
                Object skill = slotType.getMethod("getSkill").invoke(abilitySlot);
                if (skill == null || !spatialType.isInstance(skill)) continue;
                ResourceLocation id = (ResourceLocation) getId.invoke(skill);
                int mode = ((Number) getMenuMode.invoke(skill)).intValue();
                boolean ready = ((Number) getSlotMode.invoke(abilitySlot)).intValue() == mode;
                SpatialAbility found = new SpatialAbility(slot, id, mode, skill, ready, activePreset(minecraft));
                if (ready || !needsMode) return found;
                if (first == null) first = found;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return first;
    }

    private static SpatialAbility findSpatialAbilityInPresets(Minecraft minecraft, int currentPreset, boolean needsMode) {
        if (currentPreset < 0) return null;
        SpatialAbility active = findSpatialAbility(minecraft, false);
        if (active != null && (!needsMode || active.ready())) return new SpatialAbility(active.slot(), active.id(), active.mode(), active.skill(), active.ready(), currentPreset);
        SpatialAbility first = active == null ? null : new SpatialAbility(active.slot(), active.id(), active.mode(), active.skill(), active.ready(), currentPreset);
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object ability = storages.getMethod("getAbilityFrom", LivingEntity.class).invoke(null, minecraft.player);
            Class<?> abilityType = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility");
            Class<?> slotType = Class.forName("io.github.manasmods.tensura.storage.ability.AbilitySlot");
            Class<?> spatialType = Class.forName("io.github.manasmods.tensura.ability.subclass.ISpatialMovement");
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Method getId = skillType.getMethod("getRegistryName");
            Method getMenuMode = spatialType.getMethod("getSpatialMovementModeIndex");
            Method getSlotMode = slotType.getMethod("getMode");
            Method getSlot = abilityType.getMethod("getAbilitySlot", int.class, int.class);
            for (int preset = 0; preset < 9; preset++) {
                if (preset == currentPreset) continue;
                for (int slot = 0; slot < 3; slot++) {
                    Object abilitySlot = getSlot.invoke(ability, preset, slot);
                    Object skill = slotType.getMethod("getSkill").invoke(abilitySlot);
                    if (skill == null || !spatialType.isInstance(skill)) continue;
                    ResourceLocation id = (ResourceLocation) getId.invoke(skill);
                    int mode = ((Number) getMenuMode.invoke(skill)).intValue();
                    boolean ready = ((Number) getSlotMode.invoke(abilitySlot)).intValue() == mode;
                    SpatialAbility found = new SpatialAbility(slot, id, mode, skill, ready, preset);
                    if (!needsMode || ready) return found;
                    if (first == null) first = found;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return first;
    }

    private static int activePreset(Minecraft minecraft) {
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object ability = storages.getMethod("getAbilityFrom", LivingEntity.class).invoke(null, minecraft.player);
            return ((Number) Class.forName("io.github.manasmods.tensura.storage.ability.IAbility")
                .getMethod("getActivePreset").invoke(ability)).intValue();
        } catch (ReflectiveOperationException | RuntimeException ignored) { return -1; }
    }

    private static void switchPreset(Minecraft minecraft, int preset) {
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
            Object payload = packet.getMethod("changePresetPacket", double.class, boolean.class)
                .invoke(null, (double) preset, false);
            Class<?> payloadType = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
            Class<?> manager = Class.forName("dev.architectury.networking.NetworkManager");
            manager.getMethod("sendToServer", payloadType).invoke(null, payload);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            ClientMessages.send(minecraft, "Could not switch to the preset with your spatial ability.");
            pendingWarp = null;
        }
    }

    private static String wrongMode(SpatialAbility ability) {
        String slot = ability.slot() == 0 ? "Z" : ability.slot() == 1 ? "X" : "C";
        try {
            Class<?> instanceType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            Object instance = ability.skill().getClass().getMethod("createDefaultInstance").invoke(ability.skill());
            Component name = (Component) ability.skill().getClass().getMethod("getName").invoke(ability.skill());
            Component mode = (Component) ability.skill().getClass()
                .getMethod("getModeName", instanceType, int.class).invoke(ability.skill(), instance, ability.mode());
            return "Switch " + name.getString() + " in slot " + slot + " to " + mode.getString() + " first.";
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "Switch the teleport ability in slot " + slot + " to its warp mode first.";
        }
    }

    private static boolean sendSkillPacket(String methodName) {
        try {
            Class<?> api = Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI");
            Method method = api.getMethod(methodName, ResourceLocation.class, int.class, int.class);
            method.invoke(null, skillId, abilitySlot, spatialMode);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static void setCoordinate(Screen screen, String fieldName, String value)
        throws ReflectiveOperationException {
        Class<?> type = screen.getClass();
        Field field = null;
        while (type != null && field == null) {
            try {
                field = type.getDeclaredField(fieldName);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        if (field == null) throw new NoSuchFieldException(fieldName);
        field.setAccessible(true);
        Object editBox = field.get(screen);
        editBox.getClass().getMethod("setValue", String.class).invoke(editBox, value);
    }

    private static void message(Minecraft minecraft, String text) {
        ClientMessages.send(minecraft, text);
    }

    private static void reset() {
        waitingForScreen = false;
        releaseAbility = false;
        abilitySlot = -1;
        spatialMode = -1;
        x = null;
        y = null;
        z = null;
        fillY = false;
        timeoutTicks = 0;
        skillId = null;
        spatialScreenOpened = false;
        returnPreset = -1;
        screenPreset = -1;
    }

    private record SpatialAbility(int slot, ResourceLocation id, int mode, Object skill, boolean ready, int preset) {}

    private static final class PendingWarp {
        private final SavedWarp warp;
        private final SpatialAbility ability;
        private final int previousPreset;
        private int waitTicks;
        private boolean sent;

        private PendingWarp(SavedWarp warp, SpatialAbility ability, int previousPreset) {
            this.warp = warp;
            this.ability = ability;
            this.previousPreset = previousPreset;
        }

        private SavedWarp warp() { return warp; }
        private SpatialAbility ability() { return ability; }
        private int previousPreset() { return previousPreset; }
    }

    private static final class PendingSpatialScreen {
        private final SpatialAbility ability;
        private final int previousPreset;
        private final String x, y, z;
        private final boolean includeY;
        private int waitTicks;

        private PendingSpatialScreen(SpatialAbility ability, int previousPreset, String x, String y, String z, boolean includeY) {
            this.ability = ability;
            this.previousPreset = previousPreset;
            this.x = x;
            this.y = y;
            this.z = z;
            this.includeY = includeY;
        }
    }
}
