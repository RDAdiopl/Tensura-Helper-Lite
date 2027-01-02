package dev.codex.tensurahelper;

import net.minecraft.client.gui.screens.Screen;

public final class ConsumableSettingsScreen extends OptionsScreen {
    public ConsumableSettingsScreen(Screen parent) { super("Auto Potions & Totems", parent); }
    @Override public void tick() {
        if (!DungeonAccess.active(net.minecraft.client.Minecraft.getInstance())) onClose();
        else super.tick();
    }

    private int adjust(int value, int delta) { return Math.max(1, Math.min(100, value + delta)); }
    @Override protected void configure() {
        option(() -> "Auto Arcane: " + state(FeatureSettings.arcane), () -> FeatureSettings.arcane = !FeatureSettings.arcane);
        number(() -> "MP below " + FeatureSettings.arcanePercent + "%", () -> FeatureSettings.arcanePercent = adjust(FeatureSettings.arcanePercent,-5),
            () -> FeatureSettings.arcanePercent = adjust(FeatureSettings.arcanePercent,5));
        option(() -> "Auto Full Potion: " + state(FeatureSettings.full), () -> FeatureSettings.full = !FeatureSettings.full);
        number(() -> "Full below " + FeatureSettings.fullPercent + "% HP", () -> FeatureSettings.fullPercent = adjust(FeatureSettings.fullPercent,-5),
            () -> FeatureSettings.fullPercent = adjust(FeatureSettings.fullPercent,5));
        option(() -> "Auto Totems: " + state(FeatureSettings.totems), () -> FeatureSettings.totems = !FeatureSettings.totems);
        option(() -> "Undying: " + state(FeatureSettings.allowUndying) + "  ·  Rebirth: " + state(FeatureSettings.allowChance), () -> {
            if (FeatureSettings.allowUndying && !FeatureSettings.allowChance) FeatureSettings.allowChance = true;
            else if (FeatureSettings.allowUndying) FeatureSettings.allowUndying = false;
            else { FeatureSettings.allowUndying = true; FeatureSettings.allowChance = false; }
        });
        option(() -> FeatureSettings.alwaysOffhand ? "Always keep in off-hand" : "Hold below threshold",
            () -> FeatureSettings.alwaysOffhand = !FeatureSettings.alwaysOffhand);
        number(() -> "Totem below " + FeatureSettings.totemPercent + "% HP", () -> FeatureSettings.totemPercent = adjust(FeatureSettings.totemPercent,-5),
            () -> FeatureSettings.totemPercent = adjust(FeatureSettings.totemPercent,5));
    }
    @Override protected String warning() { return "Auto Totems replaces your off-hand item."; }
}
