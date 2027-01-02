package dev.codex.tensurahelper;

import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

public final class ModuleSettings {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("tensurahelper-client.properties");
    public static boolean autoDecraft;
    public static boolean massBreed;
    public static boolean massNaming;
    public static boolean bonemealSpray = true;
    public static double chestCollectorRange = -1;
    public static boolean showMessages = true;
    public static boolean questCompletionSound = true;
    public static float questCompletionVolume = 1.8F;
    public static int questCompletionSoundType = 1;
    public static String surgeApiKey = "";
    public static boolean repeaterUsesMouse;
    public static int repeaterInputCode = -1;
    public static int repeaterRateIndex;
    public static List<String> pinnedRequiredQuests = new ArrayList<>();
    public static int pinnedQuestX = 6;
    public static int pinnedQuestY = 220;
    public static int pinnedHudWidth = 220;
    public static int pinnedHudRowHeight = 20;
    public static int pinnedHudOpacity = 75;
    public static int pinnedHudScale = 100;
    public static List<SavedWarp> savedWarps = new ArrayList<>();
    public static Set<String> warpCooldownCategories = new HashSet<>();
    public static Map<String, Long> warpCooldownUntil = new HashMap<>();
    public static boolean prestigeInfoCollapsed;
    public static boolean prestigeInfoPinned;
    public static List<String> trackedEntityIds = new ArrayList<>();
    public static int entityTrackerX = 6;
    public static int entityTrackerY = 100;
    public static boolean entityTrackerHighlight;
    public static boolean entityTrackerAlert;
    public static int entityTrackerAlertMode;
    public static float entityTrackerAlertVolume = 1.5F;
    public static int entityTrackerScale = 100;
    public static String entityTrackerHighlightColor = "RED";

    private ModuleSettings() {}

    public static void load() {
        massBreed = false;
        massNaming = false;
        bonemealSpray = true;
        chestCollectorRange = -1;
        showMessages = true;
        questCompletionSound = true;
        questCompletionVolume = 1.8F;
        questCompletionSoundType = 1;
        surgeApiKey = "";
        repeaterUsesMouse = false;
        repeaterInputCode = -1;
        repeaterRateIndex = 0;
        pinnedRequiredQuests = new ArrayList<>();
        pinnedQuestX = 6;
        pinnedQuestY = 220;
        pinnedHudWidth = 220;
        pinnedHudRowHeight = 20;
        pinnedHudOpacity = 75;
        pinnedHudScale = 100;
        savedWarps = new ArrayList<>();
        warpCooldownCategories = new HashSet<>();
        warpCooldownUntil = new HashMap<>();
        prestigeInfoCollapsed = false;
        prestigeInfoPinned = false;
        trackedEntityIds = new ArrayList<>();
        entityTrackerX = 6;
        entityTrackerY = 100;
        entityTrackerHighlight = false;
        entityTrackerAlert = false;
        entityTrackerAlertMode = 0;
        entityTrackerAlertVolume = 1.5F;
        entityTrackerScale = 100;
        entityTrackerHighlightColor = "RED";
        Properties properties = new Properties();
        if (Files.exists(FILE)) {
            try (var reader = Files.newBufferedReader(FILE)) {
                properties.load(reader);
                InventoryShortcuts.load(properties.getProperty("inventoryShortcuts", ""));
                FeatureSettings.load(properties);
                autoDecraft = Boolean.parseBoolean(properties.getProperty("autoDecraft", "false"));
                massNaming = Boolean.parseBoolean(properties.getProperty("massNaming", "false"));
                bonemealSpray = Boolean.parseBoolean(properties.getProperty("bonemealSpray", "true"));
                chestCollectorRange = Math.max(-1, Double.parseDouble(properties.getProperty("chestCollectorRange", "-1")));
                showMessages = Boolean.parseBoolean(properties.getProperty("showMessages", "true"));
                questCompletionSound = Boolean.parseBoolean(properties.getProperty("questCompletionSound", "true"));
                questCompletionVolume = Math.max(0.0F, Math.min(3.0F,
                    Float.parseFloat(properties.getProperty("questCompletionVolume", "1.8"))));
                questCompletionSoundType = Math.max(1, Math.min(5,
                    Integer.parseInt(properties.getProperty("questCompletionSoundType", "1"))));
                surgeApiKey = properties.getProperty("surgeApiKey", "").trim();
                repeaterUsesMouse = Boolean.parseBoolean(properties.getProperty("repeaterUsesMouse", "false"));
                repeaterInputCode = Integer.parseInt(properties.getProperty("repeaterInputCode", "-1"));
                repeaterRateIndex = clamp(Integer.parseInt(properties.getProperty("repeaterRateIndex", "0")), 0, 6);
                String pins = properties.getProperty("pinnedRequiredQuests", "");
                if (!pins.isBlank()) pinnedRequiredQuests = new ArrayList<>(List.of(pins.split(",")));
                prestigeInfoPinned = Boolean.parseBoolean(properties.getProperty("prestigeInfoPinned",
                    Boolean.toString(!pinnedRequiredQuests.isEmpty())));
                pinnedQuestX = Integer.parseInt(properties.getProperty("pinnedQuestX", "6"));
                pinnedQuestY = Integer.parseInt(properties.getProperty("pinnedQuestY", "220"));
                pinnedHudWidth = clamp(Integer.parseInt(properties.getProperty("pinnedHudWidth", "220")), 160, 310);
                pinnedHudRowHeight = clamp(Integer.parseInt(properties.getProperty("pinnedHudRowHeight", "20")), 18, 26);
                pinnedHudOpacity = clamp(Integer.parseInt(properties.getProperty("pinnedHudOpacity", "75")), 20, 100);
                pinnedHudScale = clamp(Integer.parseInt(properties.getProperty("pinnedHudScale", "100")), 50, 150);
                savedWarps = decodeWarps(properties.getProperty("savedWarps", ""));
                warpCooldownCategories = decodeStringSet(properties.getProperty("warpCooldownCategories", ""));
                warpCooldownUntil = decodeLongMap(properties.getProperty("warpCooldownUntil", ""));
                prestigeInfoCollapsed = Boolean.parseBoolean(properties.getProperty("prestigeInfoCollapsed", "false"));
                String tracked = properties.getProperty("trackedEntityIds", "");
                if (!tracked.isBlank()) trackedEntityIds = new ArrayList<>(java.util.Arrays.stream(tracked.split(",")).filter(id -> !id.startsWith("player:") && !id.equals("minecraft:player")).toList());
                entityTrackerX = Integer.parseInt(properties.getProperty("entityTrackerX", "6"));
                entityTrackerY = Integer.parseInt(properties.getProperty("entityTrackerY", "100"));
                entityTrackerHighlight = Boolean.parseBoolean(properties.getProperty("entityTrackerHighlight", "false"));
                entityTrackerAlert = Boolean.parseBoolean(properties.getProperty("entityTrackerAlert", "false"));
                entityTrackerAlertMode = clamp(Integer.parseInt(properties.getProperty("entityTrackerAlertMode",
                    entityTrackerAlert ? "2" : "0")), 0, 2);
                entityTrackerAlert = entityTrackerAlertMode != 0;
                entityTrackerAlertVolume = Math.max(0.0F, Math.min(3.0F,
                    Float.parseFloat(properties.getProperty("entityTrackerAlertVolume", "1.5"))));
                entityTrackerScale = clamp(Integer.parseInt(properties.getProperty("entityTrackerScale", "100")), 50, 100);
                entityTrackerHighlightColor = properties.getProperty("entityTrackerHighlightColor", "RED");
            } catch (IOException ignored) {
                autoDecraft = false;
                massNaming = false;
                showMessages = true;
                questCompletionSound = true;
                questCompletionVolume = 1.8F;
                questCompletionSoundType = 1;
            }
        }
    }

    public static void save() {
        Properties properties = new Properties();
        properties.setProperty("inventoryShortcuts", InventoryShortcuts.encode());
        FeatureSettings.save(properties);
        properties.setProperty("autoDecraft", Boolean.toString(autoDecraft));
        properties.setProperty("massNaming", Boolean.toString(massNaming));
        properties.setProperty("bonemealSpray", Boolean.toString(bonemealSpray));
        properties.setProperty("chestCollectorRange", Double.toString(chestCollectorRange));
        properties.setProperty("showMessages", Boolean.toString(showMessages));
        properties.setProperty("questCompletionSound", Boolean.toString(questCompletionSound));
        properties.setProperty("questCompletionVolume", Float.toString(questCompletionVolume));
        properties.setProperty("questCompletionSoundType", Integer.toString(questCompletionSoundType));
        properties.setProperty("surgeApiKey", surgeApiKey);
        properties.setProperty("repeaterUsesMouse", Boolean.toString(repeaterUsesMouse));
        properties.setProperty("repeaterInputCode", Integer.toString(repeaterInputCode));
        properties.setProperty("repeaterRateIndex", Integer.toString(repeaterRateIndex));
        properties.setProperty("pinnedRequiredQuests", String.join(",", pinnedRequiredQuests));
        properties.setProperty("pinnedQuestX", Integer.toString(pinnedQuestX));
        properties.setProperty("pinnedQuestY", Integer.toString(pinnedQuestY));
        properties.setProperty("pinnedHudWidth", Integer.toString(pinnedHudWidth));
        properties.setProperty("pinnedHudRowHeight", Integer.toString(pinnedHudRowHeight));
        properties.setProperty("pinnedHudOpacity", Integer.toString(pinnedHudOpacity));
        properties.setProperty("pinnedHudScale", Integer.toString(pinnedHudScale));
        properties.setProperty("savedWarps", encodeWarps(savedWarps));
        properties.setProperty("warpCooldownCategories", encodeStringSet(warpCooldownCategories));
        properties.setProperty("warpCooldownUntil", encodeLongMap(warpCooldownUntil));
        properties.setProperty("prestigeInfoCollapsed", Boolean.toString(prestigeInfoCollapsed));
        properties.setProperty("prestigeInfoPinned", Boolean.toString(prestigeInfoPinned));
        properties.setProperty("trackedEntityIds", String.join(",", trackedEntityIds));
        properties.setProperty("entityTrackerX", Integer.toString(entityTrackerX));
        properties.setProperty("entityTrackerY", Integer.toString(entityTrackerY));
        properties.setProperty("entityTrackerHighlight", Boolean.toString(entityTrackerHighlight));
        properties.setProperty("entityTrackerAlert", Boolean.toString(entityTrackerAlert));
        properties.setProperty("entityTrackerAlertMode", Integer.toString(entityTrackerAlertMode));
        properties.setProperty("entityTrackerAlertVolume", Float.toString(entityTrackerAlertVolume));
        properties.setProperty("entityTrackerScale", Integer.toString(entityTrackerScale));
        properties.setProperty("entityTrackerHighlightColor", entityTrackerHighlightColor);
        try {
            Files.createDirectories(FILE.getParent());
            try (var writer = Files.newBufferedWriter(FILE)) {
                properties.store(writer, "Tensura Helper client settings");
            }
        } catch (IOException ignored) {
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String encodeWarps(List<SavedWarp> warps) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        List<String> encoded = new ArrayList<>();
        for (SavedWarp warp : warps) {
            String name = encoder.encodeToString(warp.name().getBytes(StandardCharsets.UTF_8));
            String dimension = encoder.encodeToString(warp.dimension().getBytes(StandardCharsets.UTF_8));
            encoded.add(name + ";" + warp.x() + ";" + warp.y() + ";" + warp.z() + ";" + dimension);
        }
        return String.join(",", encoded);
    }

    private static List<SavedWarp> decodeWarps(String value) {
        List<SavedWarp> decoded = new ArrayList<>();
        if (value == null || value.isBlank()) return decoded;
        Base64.Decoder decoder = Base64.getUrlDecoder();
        for (String item : value.split(",")) {
            try {
                String[] parts = item.split(";", -1);
                if (parts.length != 5) continue;
                String name = new String(decoder.decode(parts[0]), StandardCharsets.UTF_8);
                String dimension = new String(decoder.decode(parts[4]), StandardCharsets.UTF_8);
                decoded.add(new SavedWarp(name, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]), dimension));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return decoded;
    }

    private static String encodeStringSet(Set<String> values) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return values.stream().map(value -> encoder.encodeToString(value.getBytes(StandardCharsets.UTF_8)))
            .collect(java.util.stream.Collectors.joining(","));
    }

    private static Set<String> decodeStringSet(String value) {
        Set<String> decoded = new HashSet<>();
        if (value == null || value.isBlank()) return decoded;
        Base64.Decoder decoder = Base64.getUrlDecoder();
        for (String item : value.split(",")) {
            try {
                decoded.add(new String(decoder.decode(item), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return decoded;
    }

    private static String encodeLongMap(Map<String, Long> values) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        List<String> encoded = new ArrayList<>();
        values.forEach((key, timestamp) -> encoded.add(
            encoder.encodeToString(key.getBytes(StandardCharsets.UTF_8)) + ";" + timestamp));
        return String.join(",", encoded);
    }

    private static Map<String, Long> decodeLongMap(String value) {
        Map<String, Long> decoded = new HashMap<>();
        if (value == null || value.isBlank()) return decoded;
        Base64.Decoder decoder = Base64.getUrlDecoder();
        for (String item : value.split(",")) {
            try {
                String[] parts = item.split(";", 2);
                if (parts.length == 2) decoded.put(new String(decoder.decode(parts[0]), StandardCharsets.UTF_8),
                    Long.parseLong(parts[1]));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return decoded;
    }
}


