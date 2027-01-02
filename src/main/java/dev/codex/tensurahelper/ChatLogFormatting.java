package dev.codex.tensurahelper;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Presentation for session chat entries. */
final class ChatLogFormatting {
    private static final int TIME = 0xFF9AAAB8;
    private static final int PLAYER = 0xFF69AFFF;
    private static final int SYSTEM = 0xFFAAAAAA;
    private static final int OVERLAY = 0xFFD49AFF;
    private static final int CALAMITY = 0xFFAA0000;
    private static final int DEATH = 0xFFE06B70;
    private static final int PURPLE = 0xFFAA00AA;
    private static final int GOLD = 0xFFFFAA00;
    private static final int WHISPER_LABEL = 0xFFFFC857;
    private static final int WHISPER_TEXT = 0xFFFFE9A6;
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final Pattern PLAYER_LINE = Pattern.compile(
        "^\\s*<([A-Za-z0-9_]{1,16})((?:\\s*\\[[^\\]\\r\\n<>]{1,64}\\])*)\\s*>\\s*(.*)$",
        Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("\\[([^\\]]+)\\]");
    private static final Pattern DEATH_MESSAGE = Pattern.compile(
        "(?i)^\\s*[A-Za-z0-9_]{1,16}(?:\\s*\\[[^\\]]+\\])*\\s+(?:"
            + "was (?:slain|killed|shot|blown up|burnt|burned|squashed|impaled|pricked|pummeled|roasted|struck|stung|obliterated|poked|skewered)"
            + "|fell (?:from|off|out|into|while|too|accidentally|from a high place)"
            + "|drowned|burned to death|burnt to death|died|blew up|hit the ground|went up in flames"
            + "|tried to swim in lava|experienced kinetic energy|suffocated|starved to death|withered away"
            + "|froze to death|discovered the floor was lava|walked into|left the confines of|didn't want to live"
            + ")\\b.*");

    private ChatLogFormatting() {}

    static Component format(SessionChatLog.Entry entry, boolean showCategory) {
        int color = switch (entry.kind()) {
            case PLAYER -> PLAYER;
            case SYSTEM -> SYSTEM;
            case OVERLAY -> OVERLAY;
        };
        MutableComponent result = Component.empty()
            .append(styled("[" + entry.time() + "] ", TIME, false, false));
        String message = FORMATTING.matcher(entry.message()).replaceAll("");
        if (WhisperAlerts.isIncomingWhisper(message)
            || message.toLowerCase(Locale.ROOT).startsWith("you whisper to ")) {
            return result.append(styled("[WHISPER] ", WHISPER_LABEL, false, false))
                .append(styled(message, WHISPER_TEXT, true, false));
        }
        if (showCategory) {
            String category = switch (entry.kind()) {
                case PLAYER -> "Player: ";
                case SYSTEM -> "System: ";
                case OVERLAY -> "Overlay: ";
            };
            result.append(styled(category, color, false, false));
        }
        if (entry.kind() == SessionChatLog.Kind.PLAYER) {
            Matcher player = PLAYER_LINE.matcher(message);
            if (player.matches()) {
                result.append(styled(player.group(1), PLAYER, false, false));
                Matcher titles = TITLE.matcher(player.group(2));
                while (titles.find()) {
                    String title = titles.group(1);
                    String key = title.trim().toLowerCase(Locale.ROOT);
                    int titleColor = switch (key) {
                        case "calamity" -> CALAMITY;
                        case "demon lord", "true demon lord" -> PURPLE;
                        case "hero", "true hero" -> GOLD;
                        default -> PLAYER;
                    };
                    boolean bold = key.equals("calamity") || key.equals("true demon lord") || key.equals("true hero");
                    result.append(styled(" [" + title + "]", titleColor, false, bold));
                }
                return result.append(styled(":  " + player.group(3), PLAYER, false, false));
            }
        }
        boolean system = entry.kind() == SessionChatLog.Kind.SYSTEM;
        if (system && DEATH_MESSAGE.matcher(message).matches()) color = DEATH;
        return result.append(styled(message, color, system, false));
    }

    private static MutableComponent styled(String text, int color, boolean italic, boolean bold) {
        return Component.literal(text).setStyle(Style.EMPTY.withColor(color & 0xFFFFFF)
            .withItalic(italic).withBold(bold));
    }
}
