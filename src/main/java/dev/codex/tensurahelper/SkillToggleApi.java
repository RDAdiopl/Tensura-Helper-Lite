package dev.codex.tensurahelper;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Reflection bridge to ManasCore's live skill registry and client skill-toggle packet. */
public final class SkillToggleApi {
    private static final String SKILL_API = "io.github.manasmods.manascore.skill.api.SkillAPI";

    private SkillToggleApi() {}

    public record SkillInfo(String id, String label, String description, String category, String magicNature, String magicSchool, boolean learned, boolean toggleable,
                            boolean toggled, boolean resistance, boolean learning, boolean slottable) {}

    public static List<SkillInfo> catalog(Player player) {
        return catalogFor(player);
    }

    static List<SkillInfo> catalogFor(LivingEntity player) {
        List<SkillInfo> result = new ArrayList<>();
        if (player == null) return result;
        try {
            Class<?> api = Class.forName(SKILL_API);
            Object registrar = api.getMethod("getSkillRegistry").invoke(null);
            Object storage = api.getMethod("getSkillsFrom", net.minecraft.world.entity.LivingEntity.class)
                .invoke(null, player);
            Method getLearned = storage.getClass().getMethod("getLearnedSkills");
            Map<String, Object> learned = new HashMap<>();
            for (Object instance : (Collection<?>) getLearned.invoke(storage)) {
                Object id = instance.getClass().getMethod("getSkillId").invoke(instance);
                learned.put(String.valueOf(id), instance);
            }
            Class<?> registrarType = Class.forName("dev.architectury.registry.registries.Registrar");
            Collection<?> ids = (Collection<?>) registrarType.getMethod("getIds").invoke(registrar);
            Method getSkill = registrarType.getMethod("get", ResourceLocation.class);
            for (Object rawId : ids) {
                String id = String.valueOf(rawId);
                Object skill = getSkill.invoke(registrar, rawId);
                Object instance = learned.get(id);
                String label = id;
                try {
                    Object component = skill.getClass().getMethod("getName").invoke(skill);
                    label = String.valueOf(component.getClass().getMethod("getString").invoke(component));
                }
                catch (ReflectiveOperationException ignored) {
                    int colon = id.indexOf(':');
                    label = (colon >= 0 ? id.substring(colon + 1) : id).replace('_', ' ');
                }
                boolean toggleable = false;
                boolean toggled = false;
                boolean learning = false;
                boolean slottable = false;
                if (instance != null) {
                    learning = ((Number) instance.getClass().getMethod("getMastery").invoke(instance)).doubleValue() < 0.0;
                    slottable = canBeSlotted(skill, instance, player);
                    toggleable = (boolean) instance.getClass()
                        .getMethod("canBeToggled", net.minecraft.world.entity.LivingEntity.class).invoke(instance, player);
                    toggled = (boolean) instance.getClass().getMethod("isToggled").invoke(instance);
                }
                String path = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
                boolean resistance = path.contains("resistance") || path.contains("nullification")
                    || path.contains("resist_") || path.startsWith("resist/");
                String category = categoryOf(skill, id, label, resistance);
                result.add(new SkillInfo(id, label, descriptionOf(skill), category, magicNatureOf(skill), magicSchoolOf(skill, id, label),
                    instance != null && !learning, toggleable, toggled, resistance, learning, slottable));
            }
            result.sort(Comparator.comparing(SkillInfo::label, String.CASE_INSENSITIVE_ORDER));
        } catch (ReflectiveOperationException | ClassCastException ignored) {
            result.clear();
        }
        return result;
    }

    private static boolean canBeSlotted(Object skill, Object instance, LivingEntity player) {
        try {
            Class<?> tensuraSkill = Class.forName("io.github.manasmods.tensura.ability.TensuraSkill");
            Class<?> instanceType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            return !tensuraSkill.isInstance(skill)
                || (boolean) tensuraSkill.getMethod("canBeSlotted", instanceType,
                    net.minecraft.world.entity.LivingEntity.class, int.class).invoke(skill, instance, player, 0);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return true;
        }
    }

    public static boolean toggle(Player player, String id, boolean enabled) {
        if (player == null || id == null) return false;
        try {
            ResourceLocation skillId = ResourceLocation.tryParse(id);
            if (skillId == null) return false;
            Class<?> api = Class.forName(SKILL_API);
            Object storage = api.getMethod("getSkillsFrom", net.minecraft.world.entity.LivingEntity.class)
                .invoke(null, player);
            Object skill = storage.getClass().getMethod("getSkill", ResourceLocation.class)
                .invoke(storage, skillId);
            if (!(skill instanceof Optional<?> optional) || optional.isEmpty()) return false;
            Object instance = optional.get();
            boolean allowed = (boolean) instance.getClass()
                .getMethod("canBeToggled", net.minecraft.world.entity.LivingEntity.class).invoke(instance, player);
            boolean current = (boolean) instance.getClass().getMethod("isToggled").invoke(instance);
            if (!allowed || current == enabled) return false;
            api.getMethod("skillTogglePacket", ResourceLocation.class).invoke(null, skillId);
            return true;
        } catch (ReflectiveOperationException | IllegalArgumentException ignored) {
            return false;
        }
    }

    public static void setGroupEnabled(Player player, SkillToggleProfiles.Group group, boolean enabled) {
        if (group == null) return;
        for (String id : List.copyOf(group.skills())) toggle(player, id, enabled);
        SkillToggleProfiles.setGroupEnabled(group, enabled);
    }

    public static void setAllGroupsEnabled(Player player, boolean enabled) {
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (SkillToggleProfiles.Group group : SkillToggleProfiles.groups()) {
            ids.addAll(group.skills());
            SkillToggleProfiles.setGroupEnabled(group, enabled);
        }
        for (String id : ids) toggle(player, id, enabled);
    }

    public static void setAllResistances(Player player, boolean enabled) {
        for (SkillInfo skill : catalog(player)) {
            if (skill.resistance() && skill.learned() && skill.toggleable()) toggle(player, skill.id(), enabled);
        }
    }

    public static void setCategoryEnabled(Player player, List<SkillInfo> skills, String category, boolean enabled) {
        for (SkillInfo skill : skills) {
            if (skill.learned() && skill.toggleable()
                && ("All skills".equals(category) || skill.category().equals(category))) {
                toggle(player, skill.id(), enabled);
            }
        }
    }

    public static void toggleCategory(Player player, List<SkillInfo> skills, String category) {
        boolean enable = false;
        for (SkillInfo skill : skills) {
            if (skill.learned() && skill.toggleable()
                && ("All skills".equals(category) || skill.category().equals(category)) && !skill.toggled()) {
                enable = true;
                break;
            }
        }
        setCategoryEnabled(player, skills, category, enable);
    }

    public static void applyPreset(Player player, List<SkillInfo> skills, java.util.Set<String> selected) {
        for (SkillInfo skill : skills) {
            if (skill.learned() && skill.toggleable()) toggle(player, skill.id(), selected.contains(skill.id()));
        }
    }

    private static String categoryOf(Object skill, String id, String label, boolean resistance) {
        String discovered = null;
        String school = null;
        for (Method method : skill.getClass().getMethods()) {
            if (method.getParameterCount() != 0) continue;
            String methodName = method.getName().toLowerCase(Locale.ROOT);
            boolean kindMethod = methodName.contains("category") || methodName.contains("rarity")
                || methodName.contains("skilltype") || methodName.contains("classification")
                || methodName.equals("gettype");
            boolean schoolMethod = methodName.contains("magic") || methodName.contains("element")
                || methodName.contains("school");
            if (!kindMethod && !schoolMethod) continue;
            try {
                Object value = method.invoke(skill);
                if (value == null) continue;
                String raw = String.valueOf(value);
                if (kindMethod && discovered == null) discovered = normalizeKind(raw);
                if (schoolMethod && school == null) school = normalizeMagicSchool(raw);
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        if (resistance) return "Resistances";
        if (discovered != null && !discovered.equals("Other")) {
            if (discovered.equals("Magic")) return natureCategory(magicNatureOf(skill));
            return discovered;
        }
        String text = (id + " " + label).toLowerCase(Locale.ROOT);
        if (text.contains("battlewill")) return "Battlewill";
        if (text.contains("ultimate")) return "Ultimate";
        if (text.contains("unique")) return "Unique";
        if (text.contains("extra")) return "Extra";
        if (text.contains("intrinsic")) return "Intrinsic";
        if (text.contains("common")) return "Common";
        if (text.contains("resistance") || text.contains("nullification")) return "Resistances";
        if (text.contains("magic") || !magicNatureOf(skill).isEmpty()) return natureCategory(magicNatureOf(skill));
        // The public Tensura Anarchy catalogue lists the Solar spells as Magic Light and
        // Space itself as Magic Space. These names fill the gap when the client API omits kind data.
        if (text.contains("solar")) return "Aspectual Magic";
        String skillPath = id.substring(id.indexOf(':') + 1);
        if (label.trim().equalsIgnoreCase("Space") || skillPath.equalsIgnoreCase("space")) return "Aspectual Magic";
        if (discovered != null) return discovered;
        if (isBattlewill(id, label)) return "Battlewill";
        return "Other";
    }

    private static String natureCategory(String nature) {
        return nature.equals("S") ? "Spiritual Magic" : nature.equals("A") ? "Aspectual Magic" : "Other";
    }

    private static boolean isBattlewill(String id, String label) {
        String normalized = (id + " " + label).toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        return List.of("air flight", "aura shield", "aura slash", "aura sword", "battlewill",
            "dark eight palms", "death march dance", "diamond path", "earthshatter kick", "eight petals flash",
            "elephant stampede", "five petals thrust", "formhide", "haze", "heavy slash", "instant move",
            "magic bullet", "maximum magic bullet", "ogre flame", "ogre sword cannon", "ogre sword guillotine",
            "roaring lion punch").stream().anyMatch(normalized::contains);
    }

    private static String normalizeKind(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if (value.contains("battlewill")) return "Battlewill";
        if (value.contains("resist") || value.contains("nullification")) return "Resistances";
        for (String category : List.of("Ultimate", "Unique", "Extra", "Common", "Intrinsic", "Magic", "Other")) {
            if (value.contains(category.toLowerCase(Locale.ROOT))) return category;
        }
        return null;
    }

    private static String normalizeMagicSchool(String raw) {
        String value = raw.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
        for (String school : List.of("Enhancement", "Barrier", "Darkness", "Earth", "Explosion", "Fire",
            "Gravity", "Ice", "Illusion", "Light", "Lightning", "Mental", "Necromancy", "Recovery",
            "Space", "Summoning", "Water", "Wind", "Other")) {
            if (value.contains(school.toLowerCase(Locale.ROOT))) return school;
        }
        return null;
    }

    private static String magicSchoolFromName(String id, String label) {
        String text = (id + " " + label).toLowerCase(Locale.ROOT);
        for (String school : List.of("Enhancement", "Barrier", "Darkness", "Earth", "Explosion", "Fire",
            "Gravity", "Ice", "Illusion", "Light", "Lightning", "Mental", "Necromancy", "Recovery",
            "Space", "Summoning", "Water", "Wind")) {
            if (text.contains(school.toLowerCase(Locale.ROOT))) return school;
        }
        if (text.contains("solar")) return "Light";
        if (text.contains("space") || text.contains("spatial") || text.contains("teleport")
            || text.contains("escape") || text.contains("gate")) return "Space";
        return null;
    }

    private static String magicSchoolOf(Object skill, String id, String label) {
        for (Method method : skill.getClass().getMethods()) {
            if (method.getParameterCount() != 0) continue;
            String name = method.getName().toLowerCase(Locale.ROOT);
            if (!(name.contains("magic") || name.contains("element") || name.contains("school"))) continue;
            try {
                Object value = method.invoke(skill);
                if (value != null) {
                    String normalized = normalizeMagicSchool(String.valueOf(value));
                    if (normalized != null) return normalized;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        return magicSchoolFromName(id, label);
    }

    private static String magicNatureOf(Object skill) {
        for (Method method : skill.getClass().getMethods()) {
            if (method.getParameterCount() != 0) continue;
            String name = method.getName().toLowerCase(Locale.ROOT);
            if (!(name.contains("magic") || name.contains("aspect") || name.contains("spiritual")
                || name.equals("gettype"))) continue;
            try {
                Object value = method.invoke(skill);
                if (value == null) continue;
                String text = String.valueOf(value).toLowerCase(Locale.ROOT);
                if (text.contains("aspectual")) return "A";
                if (text.contains("spiritual")) return "S";
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        return "";
    }

    private static String descriptionOf(Object skill) {
        for (String methodName : List.of("getDescription", "getSkillDescription", "getTooltipDescription")) {
            try {
                Object value = skill.getClass().getMethod(methodName).invoke(skill);
                if (value == null) continue;
                try { return String.valueOf(value.getClass().getMethod("getString").invoke(value)); }
                catch (ReflectiveOperationException ignored) { return String.valueOf(value); }
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        return "";
    }
}
