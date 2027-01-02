package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;

/** Shared availability check for dungeon automation. */
final class DungeonAccess {
    private DungeonAccess() {}

    static boolean active(Minecraft mc) {
        return mc.level != null && mc.player != null
            && mc.level.dimension().location().toString().equals("thesystem:chaos_dungeon");
    }
}
