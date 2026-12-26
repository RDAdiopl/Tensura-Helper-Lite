package dev.codex.tensurahelper;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes plain coordinate pairs and triples in chat open the local Tensura teleport screen. */
public final class ChatCoordinateLinks {
    private static final Pattern COORDINATES = Pattern.compile(
        "(?<![\\p{L}\\p{N}_])(-?\\d+(?:\\.\\d+)?)\\s+(-?\\d+(?:\\.\\d+)?)(?:\\s+(-?\\d+(?:\\.\\d+)?))?(?![\\p{L}\\p{N}_])");
    private static final Pattern PAIR_COMMAND = Pattern.compile("^/th coords (-?\\d+(?:\\.\\d+)?) (-?\\d+(?:\\.\\d+)?)$");
    private static final Pattern TRIPLE_COMMAND = Pattern.compile("^/th coords3 (-?\\d+(?:\\.\\d+)?) (-?\\d+(?:\\.\\d+)?) (-?\\d+(?:\\.\\d+)?)$");

    private record Segment(int start, int end, String text, Style style) {}

    private ChatCoordinateLinks() {}

    public static Component decorate(Component message) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        for (Component part : message.toFlatList(Style.EMPTY)) {
            String text = part.getString();
            if (text.isEmpty()) continue;
            int start = plain.length();
            plain.append(text);
            segments.add(new Segment(start, plain.length(), text, part.getStyle()));
        }
        if (plain.isEmpty()) return message;

        Matcher matcher = COORDINATES.matcher(plain);
        MutableComponent decorated = Component.empty();
        int cursor = 0;
        boolean found = false;
        while (matcher.find()) {
            if (!validCoordinates(matcher) || !looksLikePlace(matcher)) continue;
            found = true;
            appendRange(decorated, segments, cursor, matcher.start(), null);
            String command = matcher.group(3) == null
                ? "/th coords " + matcher.group(1) + " " + matcher.group(2)
                : "/th coords3 " + matcher.group(1) + " " + matcher.group(2) + " " + matcher.group(3);
            ClickEvent click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, command);
            appendRange(decorated, segments, matcher.start(), matcher.end(), click);
            cursor = matcher.end();
        }
        if (!found) return message;
        appendRange(decorated, segments, cursor, plain.length(), null);
        return decorated;
    }

    /** Handles our chat link locally so RUN_COMMAND is never sent to the server. */
    public static boolean handleChatClick(Minecraft minecraft, double mouseX, double mouseY) {
        if (!(minecraft.screen instanceof ChatScreen)) return false;
        Style style = minecraft.gui.getChat().getClickedComponentStyleAt(mouseX, mouseY);
        if (style == null || style.getClickEvent() == null
            || style.getClickEvent().getAction() != ClickEvent.Action.RUN_COMMAND) return false;

        String command = style.getClickEvent().getValue();
        Matcher triple = TRIPLE_COMMAND.matcher(command);
        Matcher pair = PAIR_COMMAND.matcher(command);
        String x;
        String y;
        String z;
        if (triple.matches() && validValues(triple.group(1), triple.group(2), triple.group(3), true)) {
            x = triple.group(1);
            y = triple.group(2);
            z = triple.group(3);
        } else if (pair.matches() && validValues(pair.group(1), null, pair.group(2), false)) {
            x = pair.group(1);
            y = minecraft.player == null ? "0" : Double.toString(minecraft.player.getY());
            z = pair.group(2);
        } else {
            return false;
        }

        minecraft.setScreen(null);
        CompassTeleportLink.openSpatialScreen(minecraft, x, y, z);
        return true;
    }

    private static boolean validValues(String xText, String yText, String zText, boolean includeY) {
        try {
            double x = Double.parseDouble(xText);
            double z = Double.parseDouble(zText);
            if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 30_000_000.0
                || Math.abs(z) > 30_000_000.0) return false;
            if (!includeY) return true;
            double y = Double.parseDouble(yText);
            return Double.isFinite(y) && Math.abs(y) <= 4096.0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean validCoordinates(Matcher matcher) {
        try {
            double x = Double.parseDouble(matcher.group(1));
            double second = Double.parseDouble(matcher.group(2));
            if (Math.abs(x) > 30_000_000.0 || Math.abs(second) > 30_000_000.0) return false;
            if (matcher.group(3) == null) return true;
            double y = second;
            double z = Double.parseDouble(matcher.group(3));
            return Math.abs(y) <= 4096.0 && Math.abs(z) <= 30_000_000.0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    // Avoid turning ordinary counts into links; place-like coordinates include a negative or three-digit value.
    private static boolean looksLikePlace(Matcher matcher) {
        for (int group = 1; group <= 3; group++) {
            String number = matcher.group(group);
            if (number != null && (number.startsWith("-") || Double.parseDouble(number) >= 100.0)) return true;
        }
        return false;
    }

    private static void appendRange(MutableComponent output, List<Segment> segments,
                                    int rangeStart, int rangeEnd, ClickEvent click) {
        if (rangeStart >= rangeEnd) return;
        for (Segment segment : segments) {
            int start = Math.max(rangeStart, segment.start());
            int end = Math.min(rangeEnd, segment.end());
            if (start >= end) continue;
            String part = segment.text().substring(start - segment.start(), end - segment.start());
            Style style = segment.style();
            if (click != null) style = style.withUnderlined(true).withClickEvent(click);
            output.append(Component.literal(part).setStyle(style));
        }
    }
}
