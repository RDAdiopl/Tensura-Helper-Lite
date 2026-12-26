package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Temporarily replaces the active preset's slots with startup skills, then restores every original slot. */
public final class StartupAbilityRoutine {
    private static final int ASSIGN_WAIT = 8;
    private static final int ACTIVATE_WAIT = 5;
    private static UUID handledPlayer;
    private static int phase;
    private static int waitTicks;
    private static int previousPreset = -1;
    private static List<ResourceLocation> startupIds = List.of();
    private static List<SlotSnapshot> originalSlots = List.of();

    private record SlotSnapshot(ResourceLocation skill, int mode) {}

    private StartupAbilityRoutine() {}

    public static boolean isRunning() { return phase == 1 || phase == 2; }

    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) {
            handledPlayer = null;
            phase = 0;
            return;
        }
        UUID current = minecraft.player.getUUID();
        if (handledPlayer == null || !handledPlayer.equals(current)) {
            handledPlayer = current;
            phase = 0;
            waitTicks = 30; // Let server storage and learned skills finish syncing after login.
        }
        if (phase == 4) return;
        if (phase == 0) {
            if (--waitTicks > 0) return;
            if (BuffAbilityRoutine.isRunning()) return;
            if (SkillToggleProfiles.startupSkills().isEmpty()) phase = 4;
            else begin(minecraft);
            return;
        }
        if (--waitTicks > 0) return;
        if (phase == 1) {
            for (int slot = 0; slot < startupIds.size(); slot++)
                sendSkill("skillActivationPacket", startupIds.get(slot), slot, 0);
            phase = 2;
            waitTicks = ACTIVATE_WAIT;
        } else if (phase == 2) {
            restore(minecraft);
        }
    }

    public static void start(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.getConnection() == null) return;
        if (BuffAbilityRoutine.isRunning()) {
            ClientMessages.send(minecraft, "Stop Buffs first."); return;
        }
        if (phase >= 1 && phase <= 2) {
            ClientMessages.send(minecraft, "The Start up preset is already running.");
            return;
        }
        begin(minecraft);
    }

    private static void begin(Minecraft minecraft) {
        List<ResourceLocation> ids = learnedStartupIds(minecraft);
        if (ids.isEmpty()) {
            phase = 4;
            if (minecraft.screen != null) ClientMessages.send(minecraft, "Start up preset has no learned skills to use.");
            return;
        }
        int active = activePreset(minecraft);
        if (active < 0) {
            phase = 4;
            ClientMessages.send(minecraft, "Could not read the active Tensura ability preset.");
            return;
        }
        List<SlotSnapshot> snapshot = snapshotSlots(minecraft, active);
        if (snapshot.size() != 3) {
            phase = 4;
            ClientMessages.send(minecraft, "Could not save your active ability slots; Start up preset was skipped.");
            return;
        }
        previousPreset = active;
        startupIds = ids;
        originalSlots = snapshot;
        for (int slot = 0; slot < 3; slot++) {
            ResourceLocation id = slot < ids.size() ? ids.get(slot) : null;
            if (!sendAssignment(active, slot, id, 0)) {
                restore(minecraft);
                ClientMessages.send(minecraft, "Could not prepare Start up preset; your active preset was restored.");
                return;
            }
        }
        phase = 1;
        waitTicks = ASSIGN_WAIT;
        if (minecraft.screen != null) ClientMessages.send(minecraft, "Running Start up preset.");
    }

    private static List<ResourceLocation> learnedStartupIds(Minecraft minecraft) {
        List<ResourceLocation> result = new ArrayList<>();
        for (String id : SkillToggleProfiles.startupSkills()) {
            ResourceLocation parsed = ResourceLocation.tryParse(id);
            if (parsed == null) continue;
            boolean learned = SkillToggleApi.catalog(minecraft.player).stream()
                .anyMatch(skill -> skill.id().equals(id) && skill.learned());
            if (learned) result.add(parsed);
        }
        return result;
    }

    private static List<SlotSnapshot> snapshotSlots(Minecraft minecraft, int preset) {
        List<SlotSnapshot> result = new ArrayList<>();
        try {
            Object ability = abilityStorage(minecraft);
            Object rawSlots = ability.getClass().getMethod("getAbilitySlots", int.class).invoke(ability, preset);
            if (!(rawSlots instanceof List<?> slots) || slots.size() < 3) return result;
            for (int slot = 0; slot < 3; slot++) {
                Object item = slots.get(slot);
                Object skill = item.getClass().getMethod("getSkill").invoke(item);
                Object id = skill == null ? null : skill.getClass().getMethod("getRegistryName").invoke(skill);
                int mode = ((Number) item.getClass().getMethod("getMode").invoke(item)).intValue();
                result.add(new SlotSnapshot(id instanceof ResourceLocation resource ? resource : null, mode));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return result;
    }

    private static int activePreset(Minecraft minecraft) {
        try { return ((Number) abilityStorage(minecraft).getClass().getMethod("getActivePreset").invoke(abilityStorage(minecraft))).intValue(); }
        catch (ReflectiveOperationException | RuntimeException ignored) { return -1; }
    }

    private static Object abilityStorage(Minecraft minecraft) throws ReflectiveOperationException {
        Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
        return storages.getMethod("getAbilityFrom", net.minecraft.world.entity.LivingEntity.class).invoke(null, minecraft.player);
    }

    private static boolean sendAssignment(int preset, int slot, ResourceLocation id, int mode) {
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
            Object payload = packet.getMethod("changeAbilityPacket", int.class, int.class, ResourceLocation.class, int.class)
                .invoke(null, slot, preset, id, mode);
            sendPayload(payload);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }

    private static void sendPayload(Object payload) throws ReflectiveOperationException {
        Class<?> manager = Class.forName("dev.architectury.networking.NetworkManager");
        Class<?> customPayload = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
        manager.getMethod("sendToServer", customPayload).invoke(null, payload);
    }

    private static void sendSkill(String methodName, ResourceLocation skill, int slot, int mode) {
        try {
            Class<?> api = Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI");
            api.getMethod(methodName, ResourceLocation.class, int.class, int.class).invoke(null, skill, slot, mode);
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
    }

    private static void restore(Minecraft minecraft) {
        if (previousPreset >= 0 && minecraft.player != null && minecraft.getConnection() != null) {
            for (int slot = 0; slot < originalSlots.size(); slot++) {
                SlotSnapshot original = originalSlots.get(slot);
                sendAssignment(previousPreset, slot, original.skill(), Math.max(0, original.mode()));
            }
        }
        previousPreset = -1;
        startupIds = List.of();
        originalSlots = List.of();
        phase = 4;
        if (minecraft.screen != null) ClientMessages.send(minecraft, "Start up preset finished; restored your active preset.");
    }
}
