package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the server's /surge report and counts down only while the client is in a world. */
public final class SurgeCountdown {
    private static final Pattern TIME_PART = Pattern.compile("(?i)(\\d+)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)\\b");
    private static final long MAX_SECONDS = 365L * 24 * 60 * 60;
    private static long remainingTicks;
    private static long lastWorldTime = -1;
    private static boolean receivedReport;
    private static boolean noSurge;

    private SurgeCountdown() {}

    public static void onChatMessage(String message, Minecraft minecraft) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("no surge will gather around this soul")) {
            setNoSurge();
            return;
        }
        int marker = lower.indexOf("pool near this soul");
        if (marker < 0) return;

        Matcher matcher = TIME_PART.matcher(message.substring(marker));
        long seconds = 0;
        boolean found = false;
        try {
            while (matcher.find()) {
                long amount = Long.parseLong(matcher.group(1));
                String unit = matcher.group(2).toLowerCase(Locale.ROOT);
                long multiplier = unit.startsWith("h") ? 3600 : unit.startsWith("m") ? 60 : 1;
                long part = amount > MAX_SECONDS / multiplier ? MAX_SECONDS : amount * multiplier;
                seconds = Math.min(MAX_SECONDS, seconds + part);
                found = true;
            }
        } catch (NumberFormatException ignored) {
            return;
        }
        if (!found) return;

        remainingTicks = seconds * 20;
        receivedReport = true;
        noSurge = false;
        lastWorldTime = minecraft.level == null ? -1 : minecraft.level.getGameTime();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            lastWorldTime = -1;
            return;
        }
        long worldTime = minecraft.level.getGameTime();
        if (lastWorldTime < 0 || worldTime < lastWorldTime) {
            lastWorldTime = worldTime;
            return;
        }
        long elapsed = worldTime - lastWorldTime;
        if (elapsed > 0) {
            remainingTicks = Math.max(0, remainingTicks - elapsed);
            lastWorldTime = worldTime;
        }
    }

    public static String displayText() {
        if (!receivedReport) return null;
        if (noSurge) return "Surge: -";
        if (remainingTicks <= 0) return "Surge: now";
        long totalMinutes = (remainingTicks + 1_199) / 1_200;
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        if (hours > 0) return minutes > 0 ? "Surge In: " + hours + "h " + minutes + "m" : "Surge In: " + hours + "h";
        return "Surge In: " + totalMinutes + "m";
    }

    public static void setApiRemainingSeconds(long seconds, Minecraft minecraft) {
        remainingTicks = Math.max(0, Math.min(MAX_SECONDS, seconds)) * 20;
        receivedReport = true;
        noSurge = false;
        lastWorldTime = minecraft.level == null ? -1 : minecraft.level.getGameTime();
    }

    public static void setNoSurge() {
        remainingTicks = 0;
        receivedReport = true;
        noSurge = true;
        lastWorldTime = -1;
    }

    public static void clear() {
        remainingTicks = 0;
        receivedReport = false;
        noSurge = false;
        lastWorldTime = -1;
    }
}
