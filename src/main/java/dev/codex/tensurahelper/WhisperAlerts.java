package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.Locale;

/** Makes incoming private whispers stand out in chat and plays a brief note-block chime. */
public final class WhisperAlerts {
    private static int nextNoteTicks;
    private static int queuedNotes;

    private WhisperAlerts() {}

    public static boolean isIncomingWhisper(String message) {
        return message != null && message.toLowerCase(Locale.ROOT).contains(" whispers to you");
    }

    public static Component highlight(Component message) {
        return Component.literal("[WHISPER] ")
            .withColor(0xFFC857)
            .append(message.copy().withColor(0xFFE9A6));
    }

    public static void onWhisper(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) return;
        minecraft.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.9F, 1.15F);
        queuedNotes = 2;
        nextNoteTicks = 3;
    }

    public static void tick(Minecraft minecraft) {
        if (queuedNotes <= 0) return;
        if (--nextNoteTicks > 0) return;
        if (minecraft.player != null && minecraft.level != null) {
            float pitch = queuedNotes == 2 ? 1.45F : 1.8F;
            minecraft.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.8F, pitch);
        }
        queuedNotes--;
        nextNoteTicks = 3;
    }
}
