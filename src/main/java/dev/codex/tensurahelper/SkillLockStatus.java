package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Reads the lock data used by the installed Skill Lock Menu. */
public final class SkillLockStatus {
    private static final String EXTRAS = "org.crypticdev.stextras.storage.STExtarsStorage";
    private static final String EXTRAS_PLAYER = EXTRAS + "$Player";
    private static final Set<String> LOCKED = new LinkedHashSet<>();
    private static Integer locksLeft;
    private static Integer bonusLocks;

    private SkillLockStatus() {}

    public static void request(Minecraft minecraft) {
        refresh(minecraft == null ? null : minecraft.player);
    }

    private static void addIds(Object value) {
        if (value instanceof Iterable<?> ids)
            for (Object id : ids) if (id != null) LOCKED.add(String.valueOf(id));
    }

    public static void refresh(LivingEntity player) {
        LOCKED.clear();
        locksLeft = null;
        bonusLocks = null;
        if (player == null) return;
        try {
            Class<?> storage = Class.forName(EXTRAS);
            Class<?> api = Class.forName(EXTRAS_PLAYER);
            // These are the same synchronized client lists used by the Skill Lock Menu.
            if (storage.getMethod("clientPlayer").invoke(null) == null) return;
            Object normal = api.getMethod("getLockedSkills").invoke(null);
            Object admin = api.getMethod("getAdminLockedSkills").invoke(null);
            int used = normal instanceof List<?> list ? list.size() : 0;
            int level = ((Number) api.getMethod("getSoulGradeLevel").invoke(null)).intValue();
            int maximum = ((Number) api.getMethod("getMaxLocksForSoulGradeLevel", int.class)
                .invoke(null, level)).intValue();
            addIds(normal);
            addIds(admin);
            locksLeft = Math.max(0, maximum - used);
            return;
        } catch (ClassNotFoundException absent) {
            // SlimeThroneExtras is optional. Fall back to Tensura's player data.
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            LOCKED.clear();
            return;
        }
        try {
            Class<?> storage = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object data = storage.getMethod("getPlayerDataFrom", LivingEntity.class).invoke(null, player);
            Class<?> type = Class.forName("io.github.manasmods.tensura.storage.player.ITensuraPlayer");
            bonusLocks = ((Number) type.getMethod("getBonusSkillLock").invoke(data)).intValue();
            addIds(type.getMethod("getLockedSkills").invoke(data));
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            LOCKED.clear();
            bonusLocks = null;
        }
    }

    public static boolean isLocked(String id) { return id != null && LOCKED.contains(id); }

    public static String bonusLabel() {
        if (locksLeft != null) return "Locks left: " + locksLeft;
        return "Bonus locks: " + (bonusLocks == null ? "?" : bonusLocks);
    }

}
