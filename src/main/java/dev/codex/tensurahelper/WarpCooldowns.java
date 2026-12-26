package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Real-time cooldown tracking for warps in enabled categories. */
public final class WarpCooldowns {
    private static final long COOLDOWN_MILLIS = 30L * 60L * 1000L;
    private static final long TELEPORT_CONFIRM_TIMEOUT_MILLIS = 30_000L;
    private static PendingWarp pending;
    private static long lastPruneMillis;

    private WarpCooldowns() {}

    public static boolean isCategoryEnabled(String categoryKey) {
        return ModuleSettings.warpCooldownCategories.contains(categoryKey.toLowerCase(Locale.ROOT));
    }

    public static void toggleCategory(String categoryKey) {
        String normalized = categoryKey.toLowerCase(Locale.ROOT);
        if (ModuleSettings.warpCooldownCategories.remove(normalized)) {
            for (SavedWarp warp : ModuleSettings.savedWarps) {
                if (normalized.equals(WarpsScreen.cooldownCategoryFor(warp))) {
                    ModuleSettings.warpCooldownUntil.remove(warpKey(warp));
                }
            }
            if (pending != null && pending.category().equals(normalized)) pending = null;
        } else {
            ModuleSettings.warpCooldownCategories.add(normalized);
        }
        ModuleSettings.save();
    }

    /** Call after the warp packet was sent; the cooldown begins after the client reaches that destination. */
    public static void onWarpRequested(Minecraft minecraft, SavedWarp warp) {
        String category = WarpsScreen.cooldownCategoryFor(warp);
        pending = null;
        if (category == null || !isCategoryEnabled(category) || minecraft.player == null || minecraft.level == null) return;
        pending = new PendingWarp(warpKey(warp), category, warp.x(), warp.y(), warp.z(), warp.dimension(),
            System.currentTimeMillis());
    }

    public static void tick(Minecraft minecraft) {
        long now = System.currentTimeMillis();
        if (pending != null) {
            if (!isCategoryEnabled(pending.category()) || minecraft.player == null || minecraft.level == null
                || minecraft.getConnection() == null) {
                pending = null;
            } else if (now - pending.requestedAt() > TELEPORT_CONFIRM_TIMEOUT_MILLIS) {
                pending = null;
            } else if (minecraft.level.dimension().location().toString().equals(pending.dimension())
                && Math.abs(minecraft.player.getX() - pending.x()) <= 24.0
                && Math.abs(minecraft.player.getZ() - pending.z()) <= 24.0
                && Math.abs(minecraft.player.getY() - pending.y()) <= 40.0) {
                ModuleSettings.warpCooldownUntil.put(pending.key(), now + COOLDOWN_MILLIS);
                ModuleSettings.save();
                pending = null;
            }
        }

        if (now - lastPruneMillis < 30_000L) return;
        lastPruneMillis = now;
        List<String> expired = new ArrayList<>();
        for (Map.Entry<String, Long> entry : ModuleSettings.warpCooldownUntil.entrySet()) {
            if (entry.getValue() <= now) expired.add(entry.getKey());
        }
        if (!expired.isEmpty()) {
            expired.forEach(ModuleSettings.warpCooldownUntil::remove);
            ModuleSettings.save();
        }
    }

    public static long remainingMillis(SavedWarp warp) {
        return Math.max(0L, ModuleSettings.warpCooldownUntil.getOrDefault(warpKey(warp), 0L)
            - System.currentTimeMillis());
    }

    public static void resetWarp(SavedWarp warp) {
        ModuleSettings.warpCooldownUntil.remove(warpKey(warp));
        if (pending != null && pending.key().equals(warpKey(warp))) pending = null;
        ModuleSettings.save();
    }

    public static int colorFor(long remainingMillis) {
        if (remainingMillis <= 0) return 0xFFE9F7FF;
        if (remainingMillis > 20L * 60L * 1000L) return 0xFFFF5555;
        if (remainingMillis > 10L * 60L * 1000L) return 0xFFFFD34D;
        return 0xFF55FF68;
    }

    public static String formatRemaining(long remainingMillis) {
        if (remainingMillis <= 0) return "";
        long seconds = (remainingMillis + 999L) / 1000L;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private static String warpKey(SavedWarp warp) {
        return warp.name().trim().toLowerCase(Locale.ROOT) + "|" + warp.dimension() + "|"
            + Double.toHexString(warp.x()) + "|" + Double.toHexString(warp.y()) + "|" + Double.toHexString(warp.z());
    }

    private record PendingWarp(String key, String category, double x, double y, double z, String dimension,
                               long requestedAt) {}
}
