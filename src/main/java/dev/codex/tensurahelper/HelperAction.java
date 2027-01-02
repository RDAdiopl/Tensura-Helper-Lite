package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Actions shared by the menus and inventory shortcuts. */
enum HelperAction {
    WARPS("Warps"), TRACKER("Entity Tracker"), GROUPS("Skill Groups"),
    SKILLS("Skills Toggle"), CHESTS("Chest Collector"),
    BREED("Mass Breed"), NAMING("Mass Naming"),
    BONE("Bone Meal Spray"), REPEATER("Input Repeater"), CHAT("Chat Logs"),
    DUNGEON("Chaos Dungeon"), CONSUMABLES("Auto Potions & Totems"),
    BUFFS("Buff Reminder");

    final String label;
    HelperAction(String label) { this.label = label; }

    boolean active() {
        return switch (this) {
            case CHESTS -> ChestCollector.enabled();
            case BREED -> ModuleSettings.massBreed;
            case NAMING -> ModuleSettings.massNaming;
            case BONE -> ModuleSettings.bonemealSpray;
            default -> false;
        };
    }

    boolean isToggle() {
        return switch (this) {
            case CHESTS, BREED, NAMING, BONE -> true;
            default -> false;
        };
    }

    boolean available(Minecraft mc) {
        return switch (this) {
            case CHESTS, DUNGEON, CONSUMABLES -> DungeonAccess.active(mc);
            default -> true;
        };
    }

    void toggle() {
        Minecraft mc = Minecraft.getInstance();
        switch (this) {
            case CHESTS -> ChestCollector.toggle(mc);
            case BREED -> {
                ModuleSettings.massBreed = !ModuleSettings.massBreed;
                if (ModuleSettings.massBreed) AnimalBreeder.start(); else AnimalBreeder.stop();
            }
            case NAMING -> MobNamingAutomation.setEnabled(mc, !ModuleSettings.massNaming);
            case BONE -> ModuleSettings.bonemealSpray = !ModuleSettings.bonemealSpray;
            default -> { return; }
        }
        ModuleSettings.save();
    }

    void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (!available(mc)) return;
        Screen screen = switch (this) {
            case WARPS -> new WarpsScreen(parent);
            case TRACKER -> new EntityTrackerScreen(parent);
            case GROUPS -> new SkillGroupsScreen(parent);
            case SKILLS -> new SkillsToggleScreen(parent);
            case CHESTS -> new ChestCollectorScreen(parent);
            case REPEATER -> new InputRepeaterSettingsScreen(parent);
            case CHAT -> new ChatLogsScreen(parent);
            case DUNGEON -> new DungeonSettingsScreen(parent);
            case CONSUMABLES -> new ConsumableSettingsScreen(parent);
            case BUFFS -> new BuffReminderScreen(parent);
            default -> null;
        };
        if (screen != null) mc.setScreen(screen);
        else toggle();
    }
}
