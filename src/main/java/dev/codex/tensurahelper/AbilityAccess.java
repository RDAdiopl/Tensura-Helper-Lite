package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Bridge to Tensura's ability presets and ManasCore's activation packets. */
public final class AbilityAccess {
    public record Slot(ResourceLocation skill, int mode) {}
    private AbilityAccess() {}

    private static Object storage(Minecraft mc) throws ReflectiveOperationException {
        return Class.forName("io.github.manasmods.tensura.storage.TensuraStorages")
            .getMethod("getAbilityFrom", LivingEntity.class).invoke(null, mc.player);
    }
    public static int activePreset(Minecraft mc) {
        try { Object s = storage(mc); return ((Number) s.getClass().getMethod("getActivePreset").invoke(s)).intValue(); }
        catch (ReflectiveOperationException | RuntimeException ignored) { return -1; }
    }
    public static Slot slot(Minecraft mc, int preset, int index) {
        try {
            Object s = storage(mc);
            Object slot = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility")
                .getMethod("getAbilitySlot", int.class, int.class).invoke(s, preset, index);
            Object skill = slot.getClass().getMethod("getSkill").invoke(slot);
            if (skill == null) return null;
            ResourceLocation id = (ResourceLocation) skill.getClass().getMethod("getRegistryName").invoke(skill);
            int mode = ((Number) slot.getClass().getMethod("getMode").invoke(slot)).intValue();
            return id == null ? null : new Slot(id, mode);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }
    /** Returns an empty slot snapshot too, and null only when the slot cannot be read. */
    public static Slot snapshotSlot(Minecraft mc, int preset, int index) {
        try {
            Object s = storage(mc);
            Object slot = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility")
                .getMethod("getAbilitySlot", int.class, int.class).invoke(s, preset, index);
            Object skill = slot.getClass().getMethod("getSkill").invoke(slot);
            ResourceLocation id = skill == null ? null : (ResourceLocation) skill.getClass().getMethod("getRegistryName").invoke(skill);
            int mode = ((Number) slot.getClass().getMethod("getMode").invoke(slot)).intValue();
            return new Slot(id, Math.max(0, mode));
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }
    private static boolean send(Object payload) throws ReflectiveOperationException {
        Class<?> type = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
        Class.forName("dev.architectury.networking.NetworkManager").getMethod("sendToServer", type).invoke(null, payload);
        return true;
    }
    public static boolean switchPreset(int preset) {
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
            return send(packet.getMethod("changePresetPacket", double.class, boolean.class).invoke(null, (double) preset + 1, false));
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }
    public static boolean bind(int preset, int slot, ResourceLocation id, int mode) {
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestAbilityModeChangePacket");
            return send(packet.getMethod("changeAbilityPacket", int.class, int.class, ResourceLocation.class, int.class)
                .invoke(null, slot, preset, id, mode));
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }
    public static boolean skill(String action, Slot slot, int index) {
        try {
            Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI")
                .getMethod(action, ResourceLocation.class, int.class, int.class).invoke(null, slot.skill(), index, slot.mode());
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }
    /** Returns the live spell cast duration in ticks, zero for non-magic, or -1 if unavailable. */
    public static int castingTicks(Minecraft mc, ResourceLocation id) {
        try {
            Class<?> api = Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI");
            Object storage = api.getMethod("getSkillsFrom", LivingEntity.class).invoke(null, mc.player);
            Object result = storage.getClass().getMethod("getSkill", ResourceLocation.class).invoke(storage, id);
            if (!(result instanceof java.util.Optional<?> optional) || optional.isEmpty()) return -1;
            Object instance = optional.get();
            Object skill = instance.getClass().getMethod("getSkill").invoke(instance);
            Class<?> magic = Class.forName("io.github.manasmods.tensura.ability.magic.Magic");
            if (!magic.isInstance(skill)) return 0;
            Class<?> instanceType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            int ticks = ((Number) magic.getMethod("getCastingTime", instanceType, LivingEntity.class)
                .invoke(skill, instance, mc.player)).intValue();
            return Math.max(0, ticks);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return -1; }
    }
    public static String label(Minecraft mc, Slot slot, java.util.List<SkillToggleApi.SkillInfo> catalog) {
        if (slot == null) return "Empty";
        String id = slot.skill().toString();
        String name = catalog.stream().filter(s -> s.id().equals(id))
            .map(SkillToggleApi.SkillInfo::label).findFirst().orElse(id);
        var modes = SkillToggleRules.modes(mc.player, id);
        if (modes.size() > 1 && slot.mode() >= 0 && slot.mode() < modes.size()) name += " · " + modes.get(slot.mode()).name();
        return name;
    }
}
