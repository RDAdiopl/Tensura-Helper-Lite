package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/** Search and filter the chat received during this connection. */
public final class ChatLogsScreen extends HelperScreen {
    private static final int LINE_HEIGHT = 12;
    private final Screen parent;
    private final EnumSet<SessionChatLog.Kind> enabled = EnumSet.of(
        SessionChatLog.Kind.PLAYER, SessionChatLog.Kind.SYSTEM);
    private final List<Line> lines = new ArrayList<>();
    private final List<Button> filters = new ArrayList<>();
    private EditBox search;
    private Button copy;
    private Button jump;
    private boolean draggingScrollbar;
    private String query = "";
    private SessionChatLog.Entry selected;
    private long revision = -1;
    private boolean dirty = true;
    private int x, y, w, h, listTop, listBottom, scroll;

    private record Line(SessionChatLog.Entry entry, FormattedCharSequence text) {}

    public ChatLogsScreen(Screen parent) {
        super(Component.literal("Chat Logs"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        w = Math.min(720, width - 12);
        h = height - 12;
        x = (width - w) / 2;
        y = 6;
        listTop = y + 84;
        listBottom = y + h - 30;
        filters.clear();
        search = new EditBox(font, x + 10, y + 30, w - 20, 20, Component.literal("Search messages"));
        search.setMaxLength(200);
        search.setHint(Component.literal("Search messages..."));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            resetView();
        });
        addRenderableWidget(search);
        int buttonWidth = (w - 28) / 3;
        int index = 0;
        for (var kind : SessionChatLog.Kind.values()) {
            Button button = Button.builder(Component.literal(""), b -> {
                if (!enabled.remove(kind)) enabled.add(kind);
                updateFilters();
                resetView();
            }).bounds(x + 10 + index++ * (buttonWidth + 4), y + 54, buttonWidth, 20).build();
            filters.add(button);
            addRenderableWidget(button);
        }
        updateFilters();
        copy = Button.builder(Component.literal("Copy selected"), b -> {
            if (selected != null) Minecraft.getInstance().keyboardHandler.setClipboard(selected.message());
        }).bounds(x + 10, y + h - 24, 108, 18).build();
        copy.active = selected != null;
        addRenderableWidget(copy);
        jump = Button.builder(Component.literal("Jump to"), b -> jumpToSelected())
            .bounds(x + 122, y + h - 24, 64, 18).build();
        jump.active = selected != null;
        addRenderableWidget(jump);
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
            .bounds(x + w - 74, y + h - 24, 64, 18).build());
        dirty = true;
    }

    private void updateFilters() {
        for (var kind : SessionChatLog.Kind.values()) {
            String label = switch (kind) {
                case PLAYER -> "Players";
                case SYSTEM -> "System";
                case OVERLAY -> "Overlay";
            };
            filters.get(kind.ordinal()).setMessage(Component.literal(label + ": " + (enabled.contains(kind) ? "ON" : "OFF")));
        }
    }

    private void resetView() {
        dirty = true;
        scroll = 0;
        selected = null;
        if (copy != null) copy.active = false;
        if (jump != null) jump.active = false;
    }

    private void jumpToSelected() {
        if (selected == null) return;
        var target = selected;
        query = "";
        search.setValue("");
        enabled.addAll(EnumSet.allOf(SessionChatLog.Kind.class));
        updateFilters();
        dirty = true;
        refresh();
        selected = target;
        copy.active = true;
        jump.active = true;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).entry() == selected) {
                scroll = Math.max(0, Math.min(lines.size() - visibleLines(), lines.size() - i - visibleLines()));
                break;
            }
        }
    }

    private int maxScroll() { return Math.max(0, lines.size() - visibleLines()); }

    private int thumbHeight() {
        int track = listBottom - listTop;
        return Math.min(track, Math.max(14, track * visibleLines() / Math.max(1, lines.size())));
    }

    private void dragScrollbar(double mouseY) {
        int travel = listBottom - listTop - thumbHeight();
        if (travel > 0) scroll = Math.max(0, Math.min(maxScroll(),
            (int) Math.round((1.0 - (mouseY - listTop - thumbHeight() / 2.0) / travel) * maxScroll())));
    }

    private int visibleLines() { return Math.max(1, (listBottom - listTop) / LINE_HEIGHT); }

    private void refresh() {
        long current = SessionChatLog.revision();
        if (!dirty && revision == current) return;
        int oldSize = lines.size();
        lines.clear();
        String needle = query.trim().toLowerCase(Locale.ROOT);
        for (var entry : SessionChatLog.snapshot()) {
            if (!enabled.contains(entry.kind())) continue;
            Component text = ChatLogFormatting.format(entry, enabled.size() > 1);
            if (!text.getString().toLowerCase(Locale.ROOT).contains(needle)
                && !entry.message().toLowerCase(Locale.ROOT).contains(needle)) continue;
            for (var line : font.split(text, Math.max(20, w - 40))) lines.add(new Line(entry, line));
        }
        if (!dirty && scroll > 0) scroll += Math.max(0, lines.size() - oldSize);
        scroll = Math.min(scroll, Math.max(0, lines.size() - visibleLines()));
        revision = current;
        dirty = false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();
        renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(x, y, x + w, y + h, 0xEF081828);
        g.fill(x, y, x + w, y + 2, 0xFF32DFFF);
        g.fill(x, y + h - 2, x + w, y + h, 0xFF32DFFF);
        g.fill(x, y, x + 2, y + h, 0xFF32DFFF);
        g.fill(x + w - 2, y, x + w, y + h, 0xFF32DFFF);
        g.fill(x + 2, y + 2, x + w - 2, y + 25, 0xE0103550);
        g.drawCenteredString(font, "CHAT LOGS", width / 2, y + 9, 0xFFE5F9FF);
        g.fill(x + 10, listTop - 4, x + w - 10, listBottom, 0x90101D2C);
        int end = Math.max(0, lines.size() - scroll);
        int start = Math.max(0, end - visibleLines());
        if (lines.isEmpty()) g.drawString(font, "No matching messages", x + 15, listTop + 3, 0xFF9AAAB8, false);
        for (int i = start; i < end; i++) {
            Line line = lines.get(i);
            int rowY = listTop + (i - start) * LINE_HEIGHT;
            if (line.entry() == selected) g.fill(x + 12, rowY - 1, x + w - 12, rowY + LINE_HEIGHT, 0xA0266862);
            g.drawString(font, line.text(), x + 15, rowY + 1, 0xFFFFFFFF, false);
        }
        int barX = x + w - 18;
        g.fill(barX, listTop, barX + 6, listBottom, 0xFF10293A);
        int thumb = thumbHeight();
        int thumbY = listTop + (maxScroll() == 0 ? 0
            : (int) ((listBottom - listTop - thumb) * (1.0 - (double) scroll / maxScroll())));
        g.fill(barX, thumbY, barX + 6, thumbY + thumb, 0xFF55C9DD);
        if (w > 330) g.drawString(font, "Session only", x + 194, y + h - 19, 0xFF83DFF0, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= x + w - 22 && mx < x + w - 8 && my >= listTop && my < listBottom) {
            refresh();
            draggingScrollbar = true;
            dragScrollbar(my);
            return true;
        }
        if (button == 0 && mx >= x + 10 && mx < x + w - 10 && my >= listTop && my < listBottom) {
            refresh();
            int row = ((int) my - listTop) / LINE_HEIGHT;
            int index = Math.max(0, lines.size() - scroll - visibleLines()) + row;
            if (row < visibleLines() && index < lines.size()) {
                selected = lines.get(index).entry();
                copy.active = true;
                jump.active = true;
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingScrollbar && button == 0) {
            dragScrollbar(my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx >= x && mx < x + w && my >= listTop && my < listBottom && dy != 0) {
            refresh();
            scroll = Math.max(0, Math.min(Math.max(0, lines.size() - visibleLines()), scroll + (dy > 0 ? 3 : -3)));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
