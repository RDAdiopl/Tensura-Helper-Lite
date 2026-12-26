package dev.codex.tensurahelper;

import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/** Local, persistent skill groups and presets. Skill ids remain saved when a skill is not currently learned. */
public final class SkillToggleProfiles {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("tensurahelper-skill-groups.properties");
    private static final List<Group> GROUPS = new ArrayList<>();
    private static final List<Preset> PRESETS = new ArrayList<>();
    private static final Set<String> STARTUP_SKILLS = new LinkedHashSet<>();
    private static final Set<String> BUFF_SKILLS = new LinkedHashSet<>();
    private static final String[] PINNED_PRESETS = new String[]{"", "", "", "", "", ""};
    private static int selectedGroup = -1;
    private static int selectedPreset = -1;
    private static boolean loaded;

    private SkillToggleProfiles() {}

    public static final class Group {
        private String name;
        private final Set<String> skills = new LinkedHashSet<>();
        private boolean enabled;

        private Group(String name) { this.name = name; }
        public String name() { return name; }
        public Set<String> skills() { return skills; }
        public boolean enabled() { return enabled; }
        public void setEnabled(boolean value) { enabled = value; }
    }

    public static final class Preset {
        private String name;
        private final Set<String> skills = new LinkedHashSet<>();
        private Preset(String name) { this.name = name; }
        public String name() { return name; }
        public Set<String> skills() { return skills; }
    }

    public static void load() {
        if (loaded) return;
        loaded = true;
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (var reader = Files.newBufferedReader(FILE)) {
            p.load(reader);
            int count = Math.max(0, Math.min(256, Integer.parseInt(p.getProperty("groups", "0"))));
            for (int i = 0; i < count; i++) {
                String name = decode(p.getProperty("group." + i + ".name", ""));
                if (name.isBlank()) continue;
                Group group = new Group(name);
                group.enabled = Boolean.parseBoolean(p.getProperty("group." + i + ".enabled", "false"));
                for (String id : decodeList(p.getProperty("group." + i + ".skills", ""))) group.skills.add(id);
                GROUPS.add(group);
            }
            count = Math.max(0, Math.min(256, Integer.parseInt(p.getProperty("presets", "0"))));
            for (int i = 0; i < count; i++) {
                String name = decode(p.getProperty("preset." + i + ".name", ""));
                if (name.isBlank()) continue;
                Preset preset = new Preset(name);
                String savedSkills = p.getProperty("preset." + i + ".skills");
                if (savedSkills != null) preset.skills.addAll(decodeList(savedSkills));
                else {
                    // Convert the previous group-state preset into a direct skill selection.
                    for (String groupName : decodeList(p.getProperty("preset." + i + ".groups", ""))) {
                        for (Group group : GROUPS) if (group.name.equalsIgnoreCase(groupName)) preset.skills.addAll(group.skills);
                    }
                }
                PRESETS.add(preset);
            }
            selectedGroup = parseIndex(p.getProperty("selectedGroup", "-1"), GROUPS.size());
            selectedPreset = parseIndex(p.getProperty("selectedPreset", "-1"), PRESETS.size());
            for (int i = 0; i < PINNED_PRESETS.length; i++) {
                PINNED_PRESETS[i] = decode(p.getProperty("pinned." + i, ""));
            }
            STARTUP_SKILLS.addAll(decodeList(p.getProperty("startup.skills", "")));
            BUFF_SKILLS.addAll(decodeList(p.getProperty("buffs.skills", "")));
            while (STARTUP_SKILLS.size() > 3) STARTUP_SKILLS.remove(STARTUP_SKILLS.size() - 1);
        } catch (IOException | NumberFormatException ignored) {
            GROUPS.clear();
            PRESETS.clear();
            selectedGroup = -1;
            selectedPreset = -1;
        }
    }

    public static List<Group> groups() { load(); return GROUPS; }
    public static List<Preset> presets() { load(); return PRESETS; }
    public static int selectedGroupIndex() { load(); return selectedGroup; }
    public static Group selectedGroup() {
        load();
        return selectedGroup >= 0 && selectedGroup < GROUPS.size() ? GROUPS.get(selectedGroup) : null;
    }
    public static int selectedPresetIndex() { load(); return selectedPreset; }
    public static Set<String> startupSkills() { load(); return STARTUP_SKILLS; }
    public static Set<String> buffSkills() { load(); return BUFF_SKILLS; }
    public static void saveBuffSkills(Iterable<String> skills) {
        load();
        BUFF_SKILLS.clear();
        for (String id : skills) BUFF_SKILLS.add(id);
        save();
    }
    public static void saveStartupSkills(Iterable<String> skills) {
        load();
        STARTUP_SKILLS.clear();
        for (String id : skills) {
            if (STARTUP_SKILLS.size() >= 3) break;
            STARTUP_SKILLS.add(id);
        }
        save();
    }

    public static boolean selectGroup(int index) {
        load();
        if (index < 0 || index >= GROUPS.size()) return false;
        selectedGroup = index;
        save();
        return true;
    }

    public static boolean addGroup(String rawName) {
        load();
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || containsGroup(name)) return false;
        GROUPS.add(new Group(name));
        selectedGroup = GROUPS.size() - 1;
        save();
        return true;
    }

    public static void removeSelectedGroup() {
        load();
        if (selectedGroup < 0 || selectedGroup >= GROUPS.size()) return;
        GROUPS.remove(selectedGroup);
        selectedGroup = GROUPS.isEmpty() ? -1 : Math.min(selectedGroup, GROUPS.size() - 1);
        save();
    }

    public static void toggleMember(String skillId) {
        Group group = selectedGroup();
        if (group == null) return;
        if (!group.skills.remove(skillId)) group.skills.add(skillId);
        save();
    }

    public static void setGroupEnabled(Group group, boolean enabled) {
        load();
        group.enabled = enabled;
        save();
    }

    public static void savePreset(String rawName, Iterable<String> skillIds) {
        load();
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) return;
        Preset preset = PRESETS.stream().filter(p -> p.name.equalsIgnoreCase(name)).findFirst().orElse(null);
        if (preset == null) {
            preset = new Preset(name);
            PRESETS.add(preset);
        }
        preset.skills.clear();
        for (String id : skillIds) preset.skills.add(id);
        selectedPreset = PRESETS.indexOf(preset);
        save();
    }

    public static boolean selectPreset(int index) {
        load();
        if (index < 0 || index >= PRESETS.size()) return false;
        selectedPreset = index;
        save();
        return true;
    }

    public static Preset selectedPreset() {
        load();
        return selectedPreset >= 0 && selectedPreset < PRESETS.size() ? PRESETS.get(selectedPreset) : null;
    }

    public static String pinnedPresetName(int slot) {
        load();
        return slot >= 0 && slot < PINNED_PRESETS.length ? PINNED_PRESETS[slot] : "";
    }

    public static Preset pinnedPreset(int slot) {
        String name = pinnedPresetName(slot);
        return name.isBlank() ? null : PRESETS.stream().filter(preset -> preset.name.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    public static int pinnedSlot(String name) {
        load();
        for (int i = 0; i < PINNED_PRESETS.length; i++)
            if (PINNED_PRESETS[i] != null && PINNED_PRESETS[i].equalsIgnoreCase(name)) return i;
        return -1;
    }

    public static int pinPreset(String name) {
        load();
        if (name == null || name.isBlank()) return -1;
        int existing = pinnedSlot(name);
        if (existing >= 0) return existing;
        for (int i = 0; i < PINNED_PRESETS.length; i++) {
            if (PINNED_PRESETS[i] == null || PINNED_PRESETS[i].isBlank()) {
                PINNED_PRESETS[i] = name;
                save();
                return i;
            }
        }
        return -1;
    }

    public static void unpinPreset(String name) {
        load();
        if (name == null) return;
        for (int i = 0; i < PINNED_PRESETS.length; i++)
            if (PINNED_PRESETS[i] != null && PINNED_PRESETS[i].equalsIgnoreCase(name)) PINNED_PRESETS[i] = "";
        save();
    }

    public static void removeSelectedPreset() {
        load();
        if (selectedPreset < 0 || selectedPreset >= PRESETS.size()) return;
        String removed = PRESETS.remove(selectedPreset).name;
        unpinPreset(removed);
        selectedPreset = PRESETS.isEmpty() ? -1 : Math.min(selectedPreset, PRESETS.size() - 1);
        save();
    }

    public static void save() {
        load();
        Properties p = new Properties();
        p.setProperty("groups", Integer.toString(GROUPS.size()));
        p.setProperty("presets", Integer.toString(PRESETS.size()));
        p.setProperty("selectedGroup", Integer.toString(selectedGroup));
        p.setProperty("selectedPreset", Integer.toString(selectedPreset));
        p.setProperty("startup.skills", encodeList(STARTUP_SKILLS));
        p.setProperty("buffs.skills", encodeList(BUFF_SKILLS));
        for (int i = 0; i < PINNED_PRESETS.length; i++)
            p.setProperty("pinned." + i, encode(PINNED_PRESETS[i] == null ? "" : PINNED_PRESETS[i]));
        for (int i = 0; i < GROUPS.size(); i++) {
            Group group = GROUPS.get(i);
            p.setProperty("group." + i + ".name", encode(group.name));
            p.setProperty("group." + i + ".enabled", Boolean.toString(group.enabled));
            p.setProperty("group." + i + ".skills", encodeList(group.skills));
        }
        for (int i = 0; i < PRESETS.size(); i++) {
            Preset preset = PRESETS.get(i);
            p.setProperty("preset." + i + ".name", encode(preset.name));
            p.setProperty("preset." + i + ".skills", encodeList(preset.skills));
        }
        try {
            Files.createDirectories(FILE.getParent());
            try (var writer = Files.newBufferedWriter(FILE)) { p.store(writer, "Tensura Helper skill groups and presets"); }
        } catch (IOException ignored) {}
    }

    private static boolean containsGroup(String name) {
        return GROUPS.stream().anyMatch(group -> group.name.equalsIgnoreCase(name));
    }

    private static int parseIndex(String value, int size) {
        try { int index = Integer.parseInt(value); return index >= 0 && index < size ? index : -1; }
        catch (NumberFormatException ignored) { return -1; }
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        try { return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8); }
        catch (IllegalArgumentException ignored) { return ""; }
    }

    private static String encodeList(Iterable<String> values) {
        List<String> encoded = new ArrayList<>();
        for (String value : values) encoded.add(encode(value));
        return String.join(",", encoded);
    }

    private static List<String> decodeList(String value) {
        List<String> decoded = new ArrayList<>();
        if (value == null || value.isBlank()) return decoded;
        for (String item : value.split(",")) {
            String decodedItem = decode(item);
            if (!decodedItem.isEmpty()) decoded.add(decodedItem);
        }
        return decoded;
    }
}
