package dev.codex.tensurahelper;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import net.minecraft.client.Minecraft;

/** Optional integration with the installed Better Subs menu and its server requests. */
final class SubordinateSkillsBridge {
    private static final String MAIN = "com.trbeyond.tensura_better_subs.client.screen.MainScreenSubordinate";
    private static final String PACKET = "com.trbeyond.tensura_better_subs.network.c2s.RequestSubordinateAbilityModeChangePacket";
    private static final String STORAGES = "io.github.manasmods.tensura.storage.TensuraStorages";
    private static final String ABILITY = "io.github.manasmods.tensura.storage.ability.IAbility";
    private static final String SLOT = "io.github.manasmods.tensura.storage.ability.AbilitySlot";
    private static final String SKILLS = "io.github.manasmods.manascore.skill.api.SkillAPI";
    private static final String SKILL = "io.github.manasmods.manascore.skill.api.ManasSkill";
    private static final String INSTANCE = "io.github.manasmods.manascore.skill.api.ManasSkillInstance";

    record Slot(String id, String label, int mode, List<String> modes) {}
    record State(boolean toggleable, boolean toggled) {}

    private SubordinateSkillsBridge() {}

    static LivingEntity target(Screen screen) {
        if (!screen.getClass().getName().equals(MAIN)) return null;
        try {
            return (LivingEntity) field(screen.getClass(), "targetSubordinate").get(screen);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    static int[] menuPosition(Screen screen) {
        try {
            Class<?> base = Class.forName("io.github.manasmods.tensura.client.screen.templates.SimpleScreen");
            return new int[] { field(base, "guiLeft").getInt(null), field(base, "guiTop").getInt(null) };
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    static boolean valid(LivingEntity entity) {
        try {
            var player = Minecraft.getInstance().player;
            if (player == null || !entity.isAlive() || entity.level() != player.level()) return false;
            return (boolean) Class.forName("com.trbeyond.tensura_better_subs.client.screen.ScreenHelperSubordinates")
                .getMethod("isScreenValid", LivingEntity.class, net.minecraft.world.entity.player.Player.class)
                .invoke(null, entity, player);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }

    static Map<String, State> states(LivingEntity entity) {
        Map<String, State> states = new HashMap<>();
        try {
            Object storage = Class.forName(SKILLS).getMethod("getSkillsFrom", LivingEntity.class).invoke(null, entity);
            Class<?> type = Class.forName(INSTANCE);
            for (Object instance : (java.util.Collection<?>) storage.getClass().getMethod("getLearnedSkills").invoke(storage)) {
                String id = String.valueOf(type.getMethod("getSkillId").invoke(instance));
                boolean can = (boolean) type.getMethod("canBeToggled", LivingEntity.class).invoke(instance, entity);
                boolean on = (boolean) type.getMethod("isToggled").invoke(instance);
                states.put(id, new State(can, on));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return states;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Object ability(LivingEntity entity) throws ReflectiveOperationException {
        return Class.forName(STORAGES).getMethod("getAbilityFrom", LivingEntity.class).invoke(null, entity);
    }

    static int activePreset(LivingEntity entity) {
        try {
            return ((Number) Class.forName(ABILITY).getMethod("getActivePreset").invoke(ability(entity))).intValue();
        } catch (ReflectiveOperationException | RuntimeException ignored) { return 0; }
    }

    static Slot slot(LivingEntity entity, int preset, int slot) {
        try {
            Object value = Class.forName(ABILITY).getMethod("getAbilitySlot", int.class, int.class)
                .invoke(ability(entity), preset, slot);
            Object skill = Class.forName(SLOT).getMethod("getSkill").invoke(value);
            if (skill == null) return new Slot("", "Empty", 0, List.of());
            Class<?> skillType = Class.forName(SKILL);
            String id = String.valueOf(skillType.getMethod("getRegistryName").invoke(skill));
            String label = ((Component) skillType.getMethod("getName").invoke(skill)).getString();
            int mode = ((Number) Class.forName(SLOT).getMethod("getMode").invoke(value)).intValue();
            Object storage = Class.forName(SKILLS).getMethod("getSkillsFrom", LivingEntity.class).invoke(null, entity);
            Object found = storage.getClass().getMethod("getSkill", ResourceLocation.class)
                .invoke(storage, ResourceLocation.tryParse(id));
            Object instance = found instanceof Optional<?> optional ? optional.orElse(null) : null;
            if (instance == null) return new Slot(id, label, mode, List.of());
            Class<?> instanceType = Class.forName(INSTANCE);
            int count = ((Number) instanceType.getMethod("getModes").invoke(instance)).intValue();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < Math.min(64, count); i++) {
                String name = "Mode " + (i + 1);
                try {
                    Object component = skill.getClass().getMethod("getModeName", instanceType, int.class)
                        .invoke(skill, instance, i);
                    if (component instanceof Component text && !text.getString().isBlank()) name = text.getString();
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
                names.add(name);
            }
            return new Slot(id, label, mode, List.copyOf(names));
        } catch (ReflectiveOperationException | RuntimeException ignored) { return new Slot("", "Unavailable", 0, List.of()); }
    }

    private static boolean send(String method, Class<?>[] types, Object... args) {
        try {
            Object packet = Class.forName(PACKET).getMethod(method, types).invoke(null, args);
            Class.forName("dev.architectury.networking.NetworkManager")
                .getMethod("sendToServer", Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload"))
                .invoke(null, packet);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }

    static boolean toggle(LivingEntity entity, String id) {
        return send("toggleAbilityPacket", new Class<?>[] { UUID.class, ResourceLocation.class },
            entity.getUUID(), ResourceLocation.tryParse(id));
    }

    static boolean bind(LivingEntity entity, int preset, int slot, String id) {
        return send("changeAbilityPacket", new Class<?>[] { UUID.class, int.class, int.class, ResourceLocation.class },
            entity.getUUID(), slot, preset, id == null ? null : ResourceLocation.tryParse(id));
    }

    static boolean cycleMode(LivingEntity entity, int preset, int slot, boolean backwards) {
        return send("changeModePacket", new Class<?>[] { UUID.class, int.class, int.class, boolean.class },
            entity.getUUID(), slot, preset, backwards);
    }
}
