package dev.codex.tensurahelper;

import net.minecraft.client.gui.screens.Screen;

public final class DungeonSettingsScreen extends OptionsScreen {
    public DungeonSettingsScreen(Screen parent) { super("Chaos Dungeon", parent); }
    @Override public void tick() {
        if (!DungeonAccess.active(net.minecraft.client.Minecraft.getInstance())) onClose();
        else super.tick();
    }

    @Override protected void configure() {
        option(() -> "Doors X-ray: " + state(FeatureSettings.doors), () -> FeatureSettings.doors = !FeatureSettings.doors);
        option(() -> "Chest X-ray: " + state(FeatureSettings.chests), () -> FeatureSettings.chests = !FeatureSettings.chests);
        option(() -> "Redstone Lamp X-ray: " + state(FeatureSettings.lamps), () -> FeatureSettings.lamps = !FeatureSettings.lamps);
        option(() -> "Auto search grimoire: " + state(FeatureSettings.deathTome),
            () -> FeatureSettings.deathTome = !FeatureSettings.deathTome);
        option(() -> "Chest Collector: " + state(ChestCollector.enabled()), () ->
            ChestCollector.toggle(net.minecraft.client.Minecraft.getInstance()));
        option(() -> "Chest Collector Settings", () -> HelperAction.CHESTS.open(this));
        option(() -> "Auto Potions & Totems", () -> net.minecraft.client.Minecraft.getInstance()
            .setScreen(new ConsumableSettingsScreen(this)));
    }
}
