package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.HashSet;
import java.util.Set;

final class BuffReminder {
    private static Set<String> previous = new HashSet<>();
    private static String notice = "";
    private static int remaining;
    private BuffReminder() {}
    static Set<String> current(Minecraft mc) {
        Set<String> ids = new HashSet<>();
        if (mc.player != null) for (var effect : mc.player.getActiveEffects()) {
            var key = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
            if (key != null) ids.add(key.toString());
        }
        return ids;
    }
    static void tick(Minecraft mc) {
        if (!FeatureSettings.buffEnabled || mc.player == null || mc.level == null) {
            previous.clear(); remaining = 0; return;
        }
        Set<String> active = current(mc);
        active.retainAll(FeatureSettings.buffs);
        Set<String> ended = new HashSet<>(previous);
        ended.removeAll(active);
        if (!ended.isEmpty() && (!FeatureSettings.waitAll || active.isEmpty())) {
            notice = FeatureSettings.waitAll ? "All selected buffs expired" : "Buff expired: " + String.join(", ", ended);
            remaining = 60;
            if (FeatureSettings.buffSound) mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.9F, 1.5F);
        }
        previous = active;
        if (remaining > 0) remaining--;
    }
    static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!FeatureSettings.buffScreen || !FeatureSettings.buffEnabled || remaining <= 0 || mc.options.hideGui) return;
        var g = event.getGuiGraphics();
        int x = mc.getWindow().getGuiScaledWidth() / 2;
        g.drawCenteredString(mc.font, notice, x, 32, 0xFFFFC857);
    }
}
