package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-game skill information panel opened by middle-clicking a skill. */
public final class SkillDetailsScreen extends HelperScreen {
    private static final Pattern SCRIPT_STYLE = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    private static final Pattern TAGS = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b[^>]*href\\s*=\\s*(['\\\"])(.*?)\\1[^>]*>(.*?)</a\\s*>");
    private static final Pattern SKILL_HREF = Pattern.compile("(?i)(?:https?://[^/]+)?/skill/([^/]+)/([^/?#]+?)(?:\\.html)?(?:[?#].*)?$");
    private static final Pattern LINK_TOKEN = Pattern.compile("\\uE000THSKILL\\|([^|]+)\\|([^\\uE001]+)\\uE001");
    private static final Pattern MAGICULE_AMOUNT = Pattern.compile("(?i)\\b\\d[\\d,.]*(?:\\s*[kmb])?\\s+magicules?\\b");
    private static final Pattern COOLDOWN_AMOUNT = Pattern.compile("(?i)\\b(?:cooldown|cd)\\s*:?\\s*\\d+(?:\\.\\d+)?\\s*(?:s|sec(?:ond)?s?|m|min(?:ute)?s?)\\b|\\b\\d+(?:\\.\\d+)?\\s*(?:s|sec(?:ond)?s?|m|min(?:ute)?s?)\\s+cooldown\\b");
    private static final HttpClient WIKI_CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final Screen parent;
    private final SkillToggleApi.SkillInfo skill;
    private final String rawInfo;
    private final String source;
    private final List<InfoSection> sections = new ArrayList<>();
    private final List<AcquisitionCard> acquisition = new ArrayList<>();
    private String description = "";
    private int scroll;
    private int panelX, panelY, panelW, panelH, contentHeight;
    private List<LinkTarget> renderedLinks = List.of();
    private List<WrappedLine> wrappedLines = List.of();

    private record InfoSection(String title, List<String> lines, int accent) {}
    private record AcquisitionCard(String value, String caption, int accent) {}
    private record TextSpan(int start, int end, int color, String skillId) {}
    private record WrappedLine(String text, int color, boolean centered, int top, List<TextSpan> spans,
                               int badgeColor) {}
    private record LinkTarget(String skillId, int left, int top, int right, int bottom) {}

    public SkillDetailsScreen(Screen parent, SkillToggleApi.SkillInfo skill, String info, String source) {
        super(Component.literal(skill.label()));
        this.parent = parent;
        this.skill = skill;
        this.rawInfo = info == null ? "" : info;
        this.source = source;
    }

    public static String cleanWebsiteText(String html, String skillName) {
        if (html == null || html.isBlank()) return "";
        String text = SCRIPT_STYLE.matcher(html).replaceAll(" ");
        Matcher anchors = ANCHOR.matcher(text);
        StringBuffer linkedText = new StringBuffer();
        while (anchors.find()) {
            String href = anchors.group(2).replace("&amp;", "&");
            String label = decodeWebsiteEntities(TAGS.matcher(anchors.group(3)).replaceAll(" ").trim());
            Matcher skillHref = SKILL_HREF.matcher(href);
            String replacement = label;
            if (skillHref.find()) {
                String id = skillHref.group(1) + ":" + skillHref.group(2).replaceAll("(?i)\\.html$", "");
                replacement = "\uE000THSKILL|" + id + "|" + label + "\uE001";
            }
            anchors.appendReplacement(linkedText, Matcher.quoteReplacement(replacement));
        }
        anchors.appendTail(linkedText);
        text = linkedText.toString();
        text = text.replaceAll("(?i)<\\s*br\\s*/?\\s*>", "\n")
            .replaceAll("(?i)</(p|li|h[1-6]|section|article|div|tr)>\\s*", "\n")
            .replaceAll("(?i)<li[^>]*>", "\n• ");
        text = TAGS.matcher(text).replaceAll(" ");
        text = decodeWebsiteEntities(text);
        text = text.replaceAll("&#(\\d+);", " ").replaceAll("&#x[0-9a-fA-F]+;", " ")
            .replaceAll("[\\t\\x0B\\f\\r ]+", " ")
            .replaceAll(" *\n+ *", "\n").trim();

        // The site's header, links and footer appear before/after the actual skill record.
        String needle = "[" + skillName + "]";
        int title = text.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
        if (title >= 0) text = text.substring(title);
        int footer = text.indexOf("--------------------------------------------------------------------------------");
        if (footer >= 0) text = text.substring(0, footer);
        return text.trim();
    }

    private static String decodeWebsiteEntities(String text) {
        return text.replace("&nbsp;", " ").replace("&#160;", " ").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&apos;", "'");
    }

    @Override
    protected void init() {
        panelW = Math.min(width - 28, 940);
        panelH = Math.min(height - 28, 650);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        parseInfo();
        wrappedLines = buildWrappedLines(panelW - 90);
    }

    private void parseInfo() {
        sections.clear();
        acquisition.clear();
        description = "";
        if (rawInfo.isBlank()) {
            if (!skill.description().isBlank()) description = skill.description();
            else description = "No wiki page or in-game description is available for this skill.";
            sections.add(new InfoSection("DESCRIPTION", List.of(description), 0xFF35DFF0));
            return;
        }

        String[] lines = rawInfo.split("\\n");
        List<String> currentLines = new ArrayList<>();
        String currentTitle = "";
        int currentAccent = 0xFF35DFF0;
        boolean foundDescription = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.equalsIgnoreCase("Skills · Tensura Reincarnated")) continue;
            if (line.equalsIgnoreCase("[" + skill.label() + "]") || line.equalsIgnoreCase(skill.label())) continue;
            if (line.equalsIgnoreCase("Ultimate") || line.equalsIgnoreCase("Unique")
                || line.equalsIgnoreCase("Extra") || line.equalsIgnoreCase("Intrinsic")
                || line.equalsIgnoreCase("Common") || line.equalsIgnoreCase("Magic")
                || line.equalsIgnoreCase("Battlewill") || line.equalsIgnoreCase("Resistance")) continue;

            String header = sectionHeader(line);
            if (header != null) {
                if (!currentTitle.isEmpty()) sections.add(new InfoSection(currentTitle, List.copyOf(currentLines), currentAccent));
                currentLines.clear();
                currentTitle = header;
                currentAccent = header.equals("DAMAGE IT DEALS") ? 0xFFFF766D
                    : header.equals("HOW IT IS OBTAINED") ? 0xFFFFC45C
                    : header.equals("EVOLUTION") ? 0xFF61C6FF
                    : header.equals("MODES") ? 0xFFB88CFF : 0xFF42E2CE;
                continue;
            }

            if (currentTitle.isEmpty()) {
                if (line.toLowerCase(Locale.ROOT).contains("to acquire")
                    || line.toLowerCase(Locale.ROOT).contains("to master")
                    || line.toLowerCase(Locale.ROOT).contains("reincarnation roll")) {
                    acquisition.add(acquisitionCard(line));
                } else if (!line.startsWith("Sealed") && !line.startsWith("<<Notice:")) {
                    if (!foundDescription) {
                        description = line;
                        foundDescription = true;
                    }
                }
            } else {
                if (currentTitle.equals("DAMAGE IT DEALS") && (line.equalsIgnoreCase("Every mode")
                    || line.startsWith("Read from the mods' code:"))) continue;
                currentLines.add(line);
            }
        }
        if (!currentTitle.isEmpty()) sections.add(new InfoSection(currentTitle, List.copyOf(currentLines), currentAccent));

        String modDescription = sections.stream().filter(section -> section.title().equals("DESCRIPTION"))
            .flatMap(section -> section.lines().stream()).reduce((a, b) -> a + " " + b).orElse("");
        if (!modDescription.isBlank()) description = description.isBlank()
            ? modDescription : description + "\n" + modDescription;

        List<InfoSection> ordered = new ArrayList<>();
        if (!description.isBlank()) ordered.add(new InfoSection("DESCRIPTION", description.lines().toList(), 0xFF35DFF0));
        for (String title : List.of("EVOLUTION", "HOW IT IS OBTAINED", "MODES", "DAMAGE IT DEALS")) {
            sections.stream().filter(section -> section.title().equals(title)).forEach(ordered::add);
        }
        sections.clear();
        sections.addAll(ordered);
        if (description.isBlank() && sections.isEmpty() && !skill.description().isBlank()) {
            sections.add(new InfoSection("DESCRIPTION", List.of(skill.description()), 0xFF35DFF0));
        }
        if (sections.isEmpty()) sections.add(new InfoSection("SKILL INFORMATION", List.of("No readable details were found."), 0xFF35DFF0));
    }

    private AcquisitionCard acquisitionCard(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        if (lower.contains("magicules to acquire"))
            return new AcquisitionCard(line.replaceFirst("(?i)\\s*magicules to acquire.*$", ""), "MAGICULES TO ACQUIRE", 0xFF65D8FF);
        if (lower.contains("soul energy to acquire"))
            return new AcquisitionCard(line.replaceFirst("(?i)\\s*soul energy to acquire.*$", ""), "SOUL ENERGY TO ACQUIRE", 0xFFFFB94D);
        if (lower.contains("mastery to master"))
            return new AcquisitionCard(line.replaceFirst("(?i)\\s*mastery to master.*$", ""), "MASTERY TO MASTER", 0xFFFFD16A);
        String value = line.replaceFirst("(?i)\\s*reincarnation roll.*$", "").trim();
        return new AcquisitionCard(value, "REINCARNATION ROLL", 0xFFFFD16A);
    }

    private String sectionHeader(String line) {
        String value = line.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").trim();
        if (value.startsWith("evolution")) return "EVOLUTION";
        if (value.startsWith("how it is obtained")) return "HOW IT IS OBTAINED";
        if (value.startsWith("modes")) return "MODES";
        if (value.startsWith("damage it deals")) return "DAMAGE IT DEALS";
        if (value.startsWith("as its mod records it") || value.equals("the power")) return "DESCRIPTION";
        return null;
    }

    private List<WrappedLine> buildWrappedLines(int bodyWidth) {
        List<WrappedLine> output = new ArrayList<>();
        int y = 0;
        for (InfoSection section : sections) {
            output.add(new WrappedLine(section.title(), section.accent(), true, y, List.of(), 0));
            y += 20;
            for (String paragraph : section.lines()) {
                LinkedText linked = parseLinkedText(paragraph);
                for (int[] range : wrapRanges(linked.text(), bodyWidth)) {
                    List<TextSpan> spans = new ArrayList<>();
                    for (TextSpan span : linked.spans()) {
                        int start = Math.max(range[0], span.start());
                        int end = Math.min(range[1], span.end());
                        if (start < end) spans.add(new TextSpan(start - range[0], end - range[0], span.color(), span.skillId()));
                    }
                    String wrappedText = linked.text().substring(range[0], range[1]);
                    int badgeColor = isModeLabel(section.title(), paragraph) && range[0] == 0 ? 0xFFBE82FF
                        : isPassivesLabel(wrappedText) ? 0xFF48E9FF : 0;
                    int textColor = badgeColor != 0 ? 0xFFF2F7FF
                        : section.title().equals("DAMAGE IT DEALS") ? 0xFFFF7777
                        : paragraph.startsWith("•") ? 0xFFE7F7FA : 0xFFC9DFE9;
                    output.add(new WrappedLine(linked.text().substring(range[0], range[1]),
                        textColor, true, y, spans, badgeColor));
                    y += 14;
                }
                y += 3;
            }
            y += 13;
        }
        contentHeight = y;
        return output;
    }

    private boolean isModeLabel(String section, String text) {
        return section.equals("MODES") && text.strip().matches("\\d+\\s+.+");
    }

    private boolean isPassivesLabel(String text) {
        return text.strip().matches("(?i)passives:?");
    }

    private record LinkedText(String text, List<TextSpan> spans) {}

    private LinkedText parseLinkedText(String paragraph) {
        StringBuilder plain = new StringBuilder();
        List<TextSpan> spans = new ArrayList<>();
        Matcher links = LINK_TOKEN.matcher(paragraph);
        int cursor = 0;
        while (links.find()) {
            String before = paragraph.substring(cursor, links.start());
            int beforeStart = plain.length();
            plain.append(before);
            addColoredSpans(plain, spans, before, beforeStart, null);
            String label = links.group(2);
            int start = plain.length();
            plain.append(label);
            spans.add(new TextSpan(start, plain.length(), 0xFF67E9FF, links.group(1)));
            cursor = links.end();
        }
        String tail = paragraph.substring(cursor);
        int tailStart = plain.length();
        plain.append(tail);
        addColoredSpans(plain, spans, tail, tailStart, null);
        return new LinkedText(plain.toString(), spans);
    }

    private static void addColoredSpans(StringBuilder plain, List<TextSpan> spans, String text, int offset, String ignored) {
        Matcher magicules = MAGICULE_AMOUNT.matcher(text);
        while (magicules.find()) spans.add(new TextSpan(offset + magicules.start(), offset + magicules.end(), 0xFF53BFFF, null));
        Matcher cooldowns = COOLDOWN_AMOUNT.matcher(text);
        while (cooldowns.find()) spans.add(new TextSpan(offset + cooldowns.start(), offset + cooldowns.end(), 0xFF65F17E, null));
    }

    private List<int[]> wrapRanges(String text, int maxWidth) {
        List<int[]> ranges = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
            if (start >= text.length()) break;
            int end = start;
            int lastSpace = -1;
            while (end < text.length()) {
                int next = end + Character.charCount(text.codePointAt(end));
                if (font.width(text.substring(start, next)) > maxWidth && end > start) break;
                if (Character.isWhitespace(text.charAt(end))) lastSpace = end;
                end = next;
            }
            if (end < text.length() && lastSpace > start) end = lastSpace;
            if (end <= start) end = Math.min(text.length(), start + Character.charCount(text.codePointAt(start)));
            ranges.add(new int[]{start, end});
            start = end;
        }
        if (ranges.isEmpty()) ranges.add(new int[]{0, 0});
        return ranges;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xF00A1724);
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 2, 0xFF31F1FF);
        graphics.fill(panelX, panelY + panelH - 2, panelX + panelW, panelY + panelH, 0xFF31F1FF);
        graphics.fill(panelX, panelY, panelX + 2, panelY + panelH, 0xFF31F1FF);
        graphics.fill(panelX + panelW - 2, panelY, panelX + panelW, panelY + panelH, 0xFF31F1FF);
        graphics.fill(panelX + 2, panelY + 2, panelX + panelW - 2, panelY + 72, 0xE0103045);
        graphics.drawCenteredString(font, Component.literal(skill.label()).withColor(0xFF65F2FF),
            panelX + panelW / 2, panelY + 19, 0xFFFFFFFF);
        graphics.drawCenteredString(font, Component.literal(skill.category()).withColor(0xFFFFCA68),
            panelX + panelW / 2, panelY + 38, 0xFFFFFFFF);
        graphics.drawCenteredString(font, Component.literal(source).withColor(0xFF8DDDE7),
            panelX + panelW / 2, panelY + 56, 0xFFFFFFFF);

        int viewportTop = panelY + (acquisition.isEmpty() ? 82 : 166);
        int viewportBottom = panelY + panelH - 26;
        List<LinkTarget> hitTargets = new ArrayList<>();
        int maxScroll = Math.max(0, contentHeight - (viewportBottom - viewportTop));
        scroll = Math.min(scroll, maxScroll);
        for (WrappedLine line : wrappedLines) {
            int y = viewportTop + line.top() - scroll;
            if (y < viewportTop - 16 || y > viewportBottom) continue;
            if (line.centered()) {
                if (line.badgeColor() != 0) {
                    int badgeWidth = font.width(line.text()) + 20;
                    int badgeLeft = panelX + panelW / 2 - badgeWidth / 2;
                    int badgeTop = y - 4;
                    graphics.fill(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeTop + 18, 0xD2102434);
                    graphics.fill(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeTop + 1, line.badgeColor());
                    graphics.fill(badgeLeft, badgeTop + 17, badgeLeft + badgeWidth, badgeTop + 18, line.badgeColor());
                    graphics.fill(badgeLeft, badgeTop, badgeLeft + 1, badgeTop + 18, line.badgeColor());
                    graphics.fill(badgeLeft + badgeWidth - 1, badgeTop, badgeLeft + badgeWidth, badgeTop + 18, line.badgeColor());
                }
                graphics.drawCenteredString(font, Component.literal(line.text()).withColor(line.color()),
                    panelX + panelW / 2, y, 0xFFFFFFFF);
                int lineLeft = panelX + panelW / 2 - font.width(line.text()) / 2;
                for (TextSpan span : line.spans()) {
                    String value = line.text().substring(span.start(), span.end());
                    int spanX = lineLeft + font.width(line.text().substring(0, span.start()));
                    graphics.drawString(font, Component.literal(value).withColor(span.color()), spanX, y, 0xFFFFFFFF);
                    if (span.skillId() != null) {
                        int spanRight = spanX + font.width(value);
                        graphics.fill(spanX, y + 9, spanRight, y + 10, 0xFF67E9FF);
                        hitTargets.add(new LinkTarget(span.skillId(), spanX, y - 2, spanRight, y + 11));
                    }
                }
            } else graphics.drawString(font, line.text(), panelX + 30, y, line.color(), false);
            if (sections.stream().anyMatch(section -> section.title().equals(line.text())))
                graphics.fill(panelX + 32, y + 13, panelX + panelW - 32, y + 14, line.color() & 0x90FFFFFF);
        }
        renderedLinks = hitTargets;
        if (!acquisition.isEmpty()) renderAcquisitionCards(graphics);
        if (maxScroll > 0) {
            int trackX = panelX + panelW - 9;
            int trackTop = viewportTop;
            int trackHeight = viewportBottom - viewportTop;
            graphics.fill(trackX, trackTop, trackX + 2, viewportBottom, 0x704B8294);
            int thumbHeight = Math.max(18, trackHeight * trackHeight / (trackHeight + maxScroll));
            int thumbY = trackTop + (trackHeight - thumbHeight) * scroll / maxScroll;
            graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbHeight, 0xFF43DDEF);
        }
        graphics.drawCenteredString(font, "Esc to return  ·  scroll for more", panelX + panelW / 2,
            panelY + panelH - 17, 0xFF7FA8B9);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderAcquisitionCards(GuiGraphics graphics) {
        int top = panelY + 82;
        int gap = 8;
        int count = acquisition.size();
        int cardW = (panelW - 48 - gap * (count - 1)) / Math.max(1, count);
        for (int i = 0; i < count; i++) {
            AcquisitionCard card = acquisition.get(i);
            int x = panelX + 24 + i * (cardW + gap);
            int y = top;
            graphics.fill(x, y, x + cardW, y + 72, 0xB20C2230);
            graphics.fill(x, y, x + cardW, y + 2, card.accent());
            graphics.fill(x, y, x + 1, y + 72, card.accent() & 0xAFFFFFFF);
            graphics.fill(x + cardW - 1, y, x + cardW, y + 72, card.accent() & 0xAFFFFFFF);
            graphics.drawCenteredString(font, Component.literal(card.value()).withColor(card.accent()),
                x + cardW / 2, y + 21, 0xFFFFFFFF);
            graphics.drawCenteredString(font, Component.literal(card.caption()).withColor(0xFF9AB8C5),
                x + cardW / 2, y + 48, 0xFFFFFFFF);
        }
    }

    private void requestLinkedSkill(String id) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || id == null) return;
        SkillToggleApi.SkillInfo target = SkillToggleApi.catalog(minecraft.player).stream()
            .filter(candidate -> candidate.id().equalsIgnoreCase(id)).findFirst().orElse(null);
        if (target == null) return;
        URI page = URI.create("https://tensura-anarchy.com/skill/" + id.replace(':', '/') + ".html");
        HttpRequest request = HttpRequest.newBuilder(page).timeout(Duration.ofSeconds(6)).GET().build();
        CompletableFuture.supplyAsync(() -> {
            try {
                HttpResponse<String> response = WIKI_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                return response.statusCode() >= 200 && response.statusCode() < 300
                    ? cleanWebsiteText(response.body(), target.label()) : "";
            } catch (Exception ignored) {
                return "";
            }
        }).thenAccept(info -> minecraft.execute(() -> {
            if (minecraft.screen != this) return;
            String pageInfo = info.isBlank() ? target.description() : info;
            if (pageInfo.isBlank()) minecraft.player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.65F, 0.55F);
            minecraft.setScreen(new SkillDetailsScreen(this, target, pageInfo,
                info.isBlank() ? "In-game description" : "Info pulled from Tensura Anarchy wiki"));
        }));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (LinkTarget target : renderedLinks) {
                if (mouseX >= target.left() && mouseX <= target.right()
                    && mouseY >= target.top() && mouseY <= target.bottom()) {
                    requestLinkedSkill(target.skillId());
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        // Keep the wheel limit in sync with the viewport used by render().
        // Acquisition cards take extra room above the body, reducing the actual
        // text viewport and therefore increasing the amount the page can scroll.
        int viewportTop = panelY + (acquisition.isEmpty() ? 82 : 166);
        int viewportBottom = panelY + panelH - 26;
        int maxScroll = Math.max(0, contentHeight - (viewportBottom - viewportTop));
        scroll = Math.max(0, Math.min(maxScroll, scroll + (deltaY < 0 ? 42 : -42)));
        return true;
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
