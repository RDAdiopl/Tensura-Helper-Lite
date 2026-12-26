package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Sends ordinary LOW-tier Tensura naming requests for nearby mobs without opening its screen. */
public final class MobNamingAutomation {
    private static final double RANGE = 16.0;
    private static final int REQUEST_DELAY_TICKS = 6;
    private static final Set<UUID> namedThisSession = new HashSet<>();
    private static final Set<UUID> rejectedThisSession = new HashSet<>();
    private static Level activeLevel;
    private static Object lowNamingType;
    private static int delayTicks;
    private static int requestsSent;
    private static int clientTicks;
    private static Level recentlyNamedLevel;
    private static final Map<String, Integer> recentlyNamedMobExpirations = new HashMap<>();
    private static final String[] DEATH_WORDS = {
        "slain", "killed", "kill", "blown up", "incinerated", "executed", "shot", "squashed",
        "burned", "burnt", "suffocated", "drowned", "pricked", "impaled", "fell", "fireballed",
        "pummeled", "struck", "froze", "frozen", "starved", "withered", "devoured", "died",
        "went up in flames", "hit the ground"
    };

    private MobNamingAutomation() {}

    public static void setEnabled(Minecraft minecraft, boolean enabled) {
        ModuleSettings.massNaming = enabled;
        ModuleSettings.save();
        if (enabled) {
            namedThisSession.clear();
            rejectedThisSession.clear();
            activeLevel = minecraft.level;
            delayTicks = 0;
            requestsSent = 0;
            if (minecraft.player != null) {
                message(minecraft, "Mass Naming ON using the lowest tier (LOW), within 16 blocks.");
            }
        } else {
            int sent = requestsSent;
            reset();
            if (minecraft.player != null) message(minecraft, "Mass Naming OFF. Sent " + sent + " requests.");
        }
        ClientGameEvents.refreshMassNaming();
    }

    public static boolean shouldHideChatMessage(String message) {
        if (message == null) return false;
        String normalized = message.replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
        boolean namingSpam = ModuleSettings.massNaming
            && ((normalized.contains("has acquired [") && normalized.contains("] through learning"))
            || normalized.contains("the target is already named")
            || normalized.contains("the target cannot be named"));
        return namingSpam || isRecentNamedMobDeath(normalized);
    }

    public static void tick(Minecraft minecraft) {
        clientTicks++;
        if (recentlyNamedLevel != null && minecraft.level != recentlyNamedLevel) {
            recentlyNamedMobExpirations.clear();
            recentlyNamedLevel = null;
        }
        if (!ModuleSettings.massNaming) return;
        if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) {
            ModuleSettings.massNaming = false;
            ModuleSettings.save();
            reset();
            ClientGameEvents.refreshMassNaming();
            return;
        }
        if (minecraft.level != activeLevel) {
            namedThisSession.clear();
            rejectedThisSession.clear();
            activeLevel = minecraft.level;
        }
        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        Player player = minecraft.player;
        var candidates = minecraft.level.getEntitiesOfClass(LivingEntity.class,
            player.getBoundingBox().inflate(RANGE), entity -> entity != player
                && !(entity instanceof Player) && entity.isAlive()
                && !namedThisSession.contains(entity.getUUID())
                && !rejectedThisSession.contains(entity.getUUID())
                && entity.distanceToSqr(player) <= RANGE * RANGE
                && isNameable(player, entity));
        candidates.sort(Comparator.comparingDouble(player::distanceToSqr));
        if (candidates.isEmpty()) return;

        LivingEntity target = candidates.get(0);
        if (sendNamingRequest(target.getId(), target.getName().getString())) {
            namedThisSession.add(target.getUUID());
            requestsSent++;
            recentlyNamedMobExpirations.put(target.getName().getString().toLowerCase(java.util.Locale.ROOT), clientTicks + 200);
            recentlyNamedLevel = minecraft.level;
        }
        delayTicks = REQUEST_DELAY_TICKS;
    }

    private static boolean isRecentNamedMobDeath(String normalizedMessage) {
        if (startsWithOnlinePlayerName(normalizedMessage)) return false;
        Iterator<Map.Entry<String, Integer>> iterator = recentlyNamedMobExpirations.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Integer> entry = iterator.next();
            if (clientTicks >= entry.getValue()) {
                iterator.remove();
                continue;
            }
            String name = entry.getKey();
            if (!normalizedMessage.startsWith(name + " ")) continue;
            String deathMessage = normalizedMessage.substring(name.length()).trim();
            for (String deathWord : DEATH_WORDS) {
                if (deathMessage.contains(deathWord)) return true;
            }
        }
        return false;
    }

    private static boolean startsWithOnlinePlayerName(String message) {
        try {
            Object connection = Minecraft.getInstance().getConnection();
            if (connection == null) return false;
            Object onlinePlayers = connection.getClass().getMethod("getOnlinePlayers").invoke(connection);
            if (!(onlinePlayers instanceof Iterable<?> players)) return false;
            for (Object playerInfo : players) {
                Object profile = playerInfo.getClass().getMethod("getProfile").invoke(playerInfo);
                String playerName = String.valueOf(profile.getClass().getMethod("getName").invoke(profile))
                    .toLowerCase(java.util.Locale.ROOT);
                if (!playerName.isBlank() && message.startsWith(playerName + " ")) return true;
            }
        } catch (ReflectiveOperationException ignored) {
            // If the player list API is unavailable, the recent-name filter still behaves normally.
        }
        return false;
    }

    private static boolean isNameable(Player player, LivingEntity entity) {
        if (hasExistingNameOrOwner(entity)) return false;
        try {
            Class<?> packet = Class.forName("io.github.manasmods.tensura.network.c2s.RequestNamingKeyPacket");
            Method canName = packet.getMethod("canName", Player.class, LivingEntity.class);
            boolean canNameTarget = (boolean) canName.invoke(null, player, entity);
            if (!canNameTarget) rejectedThisSession.add(entity.getUUID());
            return canNameTarget;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return true; // Tensura still validates eligibility when it handles the request.
        }
    }

    private static boolean hasExistingNameOrOwner(LivingEntity entity) {
        try {
            Class<?> storage = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Object existence = storage.getMethod("getExistenceFrom", LivingEntity.class).invoke(null, entity);
            Class<?> existenceType = Class.forName("io.github.manasmods.tensura.storage.ep.IExistence");
            Object name = existenceType.getMethod("getName").invoke(existence);
            if (name != null) return true;
            for (String methodName : new String[]{"getPermanentOwner", "getTemporaryOwner", "getSummoner"}) {
                if (existenceType.getMethod(methodName).invoke(existence) != null) return true;
            }
            Object summonedSeconds = existenceType.getMethod("getSummonedSecond").invoke(existence);
            return summonedSeconds instanceof Number number && number.intValue() > 0;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return true;
        }
    }

    private static boolean sendNamingRequest(int entityId, String name) {
        try {
            Class<?> packetClass = Class.forName("io.github.manasmods.tensura.network.c2s.RequestNamingMenuPacket");
            Class<?> typeClass = Class.forName("io.github.manasmods.tensura.network.c2s.RequestNamingMenuPacket$NamingType");
            if (lowNamingType == null) {
                Field lowField = typeClass.getField("LOW");
                lowNamingType = lowField.get(null);
            }
            Constructor<?> constructor = packetClass.getConstructor(int.class, String.class, typeClass);
            Object packet = constructor.newInstance(entityId, name, lowNamingType);
            Class<?> networkManager = Class.forName("dev.architectury.networking.NetworkManager");
            Class<?> payloadClass = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
            networkManager.getMethod("sendToServer", payloadClass).invoke(null, packet);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static void message(Minecraft minecraft, String text) {
        ClientMessages.send(minecraft, text);
    }

    private static void reset() {
        namedThisSession.clear();
        rejectedThisSession.clear();
        activeLevel = null;
        delayTicks = 0;
        requestsSent = 0;
    }
}
