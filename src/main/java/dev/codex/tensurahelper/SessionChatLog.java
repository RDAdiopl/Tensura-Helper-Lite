package dev.codex.tensurahelper;

import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** In-memory chat history for the current connection. Never written to disk. */
final class SessionChatLog {
    enum Kind { PLAYER, SYSTEM, OVERLAY }

    record Entry(Kind kind, String time, String message) {}

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    // Some servers send formatted player chat as a system message.
    private static final Pattern SERVER_PLAYER_CHAT = Pattern.compile(
        "^\\s*<[A-Za-z0-9_]{1,16}(?:\\s*\\[[^\\]\\r\\n<>]{1,64}\\])*\\s*>\\s*");
    private static final Pattern LEGACY_FORMAT = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static long revision;

    private SessionChatLog() {}

    static synchronized void receive(ClientChatReceivedEvent event) {
        String message = event.getMessage().getString();
        String plain = LEGACY_FORMAT.matcher(message).replaceAll("");
        boolean whisper = WhisperAlerts.isIncomingWhisper(plain)
            || plain.toLowerCase(java.util.Locale.ROOT).startsWith("you whisper to ");
        Kind kind = whisper ? Kind.PLAYER : event instanceof ClientChatReceivedEvent.System system && system.isOverlay()
            ? Kind.OVERLAY : !event.isSystem() || SERVER_PLAYER_CHAT.matcher(
                LEGACY_FORMAT.matcher(message).replaceAll("")).find() ? Kind.PLAYER : Kind.SYSTEM;
        ENTRIES.add(new Entry(kind, LocalTime.now().format(CLOCK), message));
        revision++;
    }

    static synchronized void clear() {
        ENTRIES.clear();
        revision++;
    }

    static synchronized long revision() { return revision; }

    static synchronized List<Entry> snapshot() { return List.copyOf(ENTRIES); }
}
