package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.HashMap;
import java.util.Map;

/** Handles configured ability holds on Tensura's slot keys. */
public final class SkillInputToggles {
    private static final String KEYBINDS = "io.github.manasmods.tensura.client.TensuraKeybinds";
    private static final String[] SLOT_KEYS = {"ACTIVATE_SLOT_1", "ACTIVATE_SLOT_2", "ACTIVATE_SLOT_3"};
    private static final boolean[] HOOKED = new boolean[3];
    private static final int KEY_UP = 0, GAME_PRESS = 1, TOGGLE_PRESS = 2;
    private static final int[] PRESS = new int[3];

    private static final Map<Integer, Candidate> extraToggles = new HashMap<>();

    private SkillInputToggles() {}

    public static boolean hasConfiguredToggleActive() { return !extraToggles.isEmpty(); }

    public static void tick(Minecraft minecraft) {
        installInputHooks();
        for (Candidate candidate : Set.copyOf(extraToggles.values())) {
            if (minecraft.player == null || minecraft.getConnection() == null) {
                extraToggles.remove(candidate.slot());
            } else if (!candidate.equals(findSlot(minecraft.player, candidate.slot()))
                || !SkillToggleRules.isToggle(candidate.skillId().toString(), candidate.mode())) {
                stopExtra(candidate.slot());
            }
        }
    }

    private static void installInputHooks() {
        try {
            Class<?> keybinds = Class.forName(KEYBINDS);
            Class<?> manasKeybinding = Class.forName("io.github.manasmods.manascore.keybind.api.ManasKeybinding");
            Class<?> actionType = Class.forName("io.github.manasmods.manascore.keybind.api.ManasKeybinding$KeyBindingAction");
            Field actionField = manasKeybinding.getDeclaredField("action");
            Field releaseField = manasKeybinding.getDeclaredField("release");
            actionField.setAccessible(true);
            releaseField.setAccessible(true);

            for (int slot = 0; slot < SLOT_KEYS.length; slot++) {
                if (HOOKED[slot]) continue;
                Object binding = keybinds.getField(SLOT_KEYS[slot]).get(null);
                Object originalAction = actionField.get(binding);
                Object originalRelease = releaseField.get(binding);
                if (originalAction == null || !(originalRelease instanceof Runnable release)) continue;

                final int abilitySlot = slot;
                Object wrappedAction = Proxy.newProxyInstance(actionType.getClassLoader(), new Class<?>[]{actionType},
                    (proxy, method, args) -> {
                        if (method.getName().equals("onPress") && (args == null || args.length == 0)) {
                            if (PRESS[abilitySlot] == KEY_UP) {
                                Minecraft minecraft = Minecraft.getInstance();
                                boolean toggle = !isNextAbilityModeDown(minecraft) && onAbilityKeyPressed(minecraft, abilitySlot);
                                PRESS[abilitySlot] = toggle ? TOGGLE_PRESS : GAME_PRESS;
                            }
                            if (PRESS[abilitySlot] == TOGGLE_PRESS) return null;
                        }
                        try {
                            return method.invoke(originalAction, args);
                        } catch (InvocationTargetException exception) {
                            throw exception.getCause();
                        }
                    });
                Runnable wrappedRelease = () -> {
                    int pressType = PRESS[abilitySlot];
                    PRESS[abilitySlot] = KEY_UP;
                    // ManasCore calls this every tick while the key is up. Only
                    // forward a real game press's release once. A configured
                    // toggle owns its activation until stopExtra sends release.
                    if (pressType == GAME_PRESS) release.run();
                };
                actionField.set(binding, wrappedAction);
                releaseField.set(binding, wrappedRelease);
                HOOKED[slot] = true;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Tensura/ManasCore may not be present in other modpacks; retry on the next client tick.
        }
    }

    /** Let Tensura handle its configured Next Ability Mode modifier before handling a configured toggle. */
    private static boolean isNextAbilityModeDown(Minecraft minecraft) {
        if (minecraft.getWindow() == null) return false;
        try {
            Class<?> keybinds = Class.forName(KEYBINDS);
            for (Field field : keybinds.getFields()) {
                String name = field.getName().toLowerCase(Locale.ROOT);
                if (!name.contains("next") || !name.contains("mode")) continue;
                if (isBindingDown(field.get(null), minecraft, 2,
                    Collections.newSetFromMap(new IdentityHashMap<>()))) return true;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // If Tensura changes its keybind API, fall back to allowing the ordinary skill handler.
        }
        return false;
    }

    private static boolean isBindingDown(Object value, Minecraft minecraft, int depth, Set<Object> visited) {
        if (value == null || depth < 0 || !visited.add(value)) return false;
        if (value instanceof KeyMapping mapping && mapping.isDown()) return true;
        if (value instanceof InputConstants.Key key) {
            long window = minecraft.getWindow().getWindow();
            long code = key.getValue();
            return code >= 0 && code <= Integer.MAX_VALUE
                && GLFW.glfwGetKey(window, (int) code) == GLFW.GLFW_PRESS;
        }
        for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals("isDown") || method.getParameterCount() != 0
                    || method.getReturnType() != boolean.class) continue;
                try {
                    method.setAccessible(true);
                    if ((boolean) method.invoke(value)) return true;
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
            if (depth == 0) continue;
            for (Field field : type.getDeclaredFields()) {
                if (field.getType().isPrimitive() || field.getType().getName().startsWith("java.")) continue;
                try {
                    field.setAccessible(true);
                    if (isBindingDown(field.get(value), minecraft, depth - 1, visited)) return true;
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
        }
        return false;
    }

    /** Return true when this press was handled as a configured toggle. */
    private static boolean onAbilityKeyPressed(Minecraft minecraft, int slot) {
        if (minecraft.player == null || minecraft.screen != null) return false;

        if (extraToggles.containsKey(slot)) {
            stopExtra(slot);
            return true;
        }

        Candidate candidate = findSlot(minecraft.player, slot);
        if (candidate == null || !SkillToggleRules.isToggle(candidate.skillId().toString(), candidate.mode())
            || !sendSkillPacket("skillActivationPacket", candidate.skillId(), slot, candidate.mode())) return false;
        extraToggles.put(slot, candidate);
        return true;
    }

    private static void stopExtra(int slot) {
        Candidate candidate = extraToggles.remove(slot);
        if (candidate != null) sendSkillPacket("skillReleasePacket", candidate.skillId(), slot, candidate.mode());
    }

    private static Candidate findSlot(LivingEntity player, int slotIndex) {
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object ability = storages.getMethod("getAbilityFrom", LivingEntity.class).invoke(null, player);
            Class<?> abilityType = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility");
            Class<?> slotType = Class.forName("io.github.manasmods.tensura.storage.ability.AbilitySlot");
            int preset = ((Number) abilityType.getMethod("getActivePreset").invoke(ability)).intValue();
            Object slot = abilityType.getMethod("getAbilitySlot", int.class).invoke(ability, slotIndex);
            Object skill = slotType.getMethod("getSkill").invoke(slot);
            if (skill == null) return null;
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            ResourceLocation id = (ResourceLocation) skillType.getMethod("getRegistryName").invoke(skill);
            if (id == null) return null;
            int mode = ((Number) slotType.getMethod("getMode").invoke(slot)).intValue();
            return new Candidate(id, preset, slotIndex, mode);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static boolean sendSkillPacket(String methodName, ResourceLocation skill, int slot, int mode) {
        try {
            Class<?> api = Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI");
            api.getMethod(methodName, ResourceLocation.class, int.class, int.class).invoke(null, skill, slot, mode);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private record Candidate(ResourceLocation skillId, int preset, int slot, int mode) {}
}
