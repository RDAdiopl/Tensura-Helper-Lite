package dev.codex.tensurahelper;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/** Local preferences for each skill and ability mode. Unconfigured modes use Tensura's normal input. */
public final class SkillToggleRules {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("tensurahelper-skill-toggles.properties");
    private static final Set<String> TOGGLES = new HashSet<>();
    private static boolean loaded;

    private SkillToggleRules() {}

    public record Mode(int index, String name) {}

    private static String key(String id, int mode) { return id + "|" + mode; }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(FILE)) {
            properties.load(reader);
            for (String name : properties.stringPropertyNames()) {
                if (Boolean.parseBoolean(properties.getProperty(name))) TOGGLES.add(name);
            }
        } catch (IOException ignored) {}
    }

    private static boolean isSoulSteal(String id, int mode) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        return modes(player, id).stream().anyMatch(m -> m.index() == mode
            && m.name().replaceAll("[^A-Za-z]", "").equalsIgnoreCase("SoulSteal"));
    }

    public static boolean isToggle(String id, int mode) {
        load();
        return TOGGLES.contains(key(id, mode)) && !isSoulSteal(id, mode);
    }

    public static void setToggle(String id, int mode, boolean toggle) {
        if (isSoulSteal(id, mode)) return;
        load();
        if (toggle) TOGGLES.add(key(id, mode));
        else TOGGLES.remove(key(id, mode));
        Properties properties = new Properties();
        for (String entry : TOGGLES) properties.setProperty(entry, "true");
        try {
            Files.createDirectories(FILE.getParent());
            try (var writer = Files.newBufferedWriter(FILE)) { properties.store(writer, "Skill toggle modes"); }
        } catch (IOException ignored) {}
    }

    public static List<Mode> modes(Player player, String id) {
        List<Mode> result = new ArrayList<>();
        try {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key == null) return List.of();
            Class<?> api = Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI");
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Class<?> instanceType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            Object registry = api.getMethod("getSkillRegistry").invoke(null);
            Class<?> registrar = Class.forName("dev.architectury.registry.registries.Registrar");
            Object skill = registrar.getMethod("get", ResourceLocation.class).invoke(registry, key);
            if (skill == null) return List.of();
            Object instance = null;
            if (player != null) {
                Object storage = api.getMethod("getSkillsFrom", net.minecraft.world.entity.LivingEntity.class).invoke(null, player);
                Object found = storage.getClass().getMethod("getSkill", ResourceLocation.class).invoke(storage, key);
                if (found instanceof Optional<?> optional) instance = optional.orElse(null);
            }
            if (instance == null) instance = skillType.getMethod("createDefaultInstance").invoke(skill);
            int count = ((Number) skillType.getMethod("getModes", instanceType).invoke(skill, instance)).intValue();
            for (int i = 0; i < Math.max(1, Math.min(64, count)); i++) {
                String name = "Mode " + (i + 1);
                try {
                    Object component = skill.getClass().getMethod("getModeName", instanceType, int.class).invoke(skill, instance, i);
                    if (component instanceof Component text && !text.getString().isBlank()) name = text.getString();
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
                result.add(new Mode(i, name));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return List.copyOf(result);
    }
}
