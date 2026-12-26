package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Reads the live Tensura skill-lock data without relying on localized chat output. */
public final class SkillLockStatus {
    private static final Set<String> LOCKED = new LinkedHashSet<>();
    private static final String STORAGE_API = "io.github.manasmods.tensura.storage.TensuraStorages";
    private static final String PLAYER_DATA = "io.github.manasmods.tensura.storage.player.ITensuraPlayer";
    private static int bonusLocks;

    private SkillLockStatus() {}

    public static void request(Minecraft minecraft) {
        refresh(minecraft == null ? null : minecraft.player);
    }

    public static void refresh(LivingEntity player) {
        LOCKED.clear();
        bonusLocks = 0;
        if (player == null) return;
        try {
            Class<?> api = Class.forName(STORAGE_API);
            Method getPlayerData = api.getMethod("getPlayerDataFrom", LivingEntity.class);
            Object data = getPlayerData.invoke(null, player);
            Class<?> dataType = Class.forName(PLAYER_DATA);
            bonusLocks = ((Number) dataType.getMethod("getBonusSkillLock").invoke(data)).intValue();
            Object result = dataType.getMethod("getLockedSkills").invoke(data);
            if (result instanceof Iterable<?> ids) {
                for (Object id : ids) if (id != null) LOCKED.add(String.valueOf(id));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            LOCKED.clear();
            bonusLocks = 0;
        }
    }

    public static boolean isLocked(String id) { return id != null && LOCKED.contains(id); }

    public static boolean hasLockedSkills() { return !LOCKED.isEmpty(); }

    public static String bonusLabel() { return "Bonus locks: " + bonusLocks; }

    public static boolean categoryHasLocked(List<SkillToggleApi.SkillInfo> skills, String category) {
        for (SkillToggleApi.SkillInfo skill : skills) {
            if (isLocked(skill.id()) && ("All skills".equals(category) || "Locked".equals(category)
                || skill.category().equals(category))) return true;
        }
        return false;
    }
}
