package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

final class InventoryShortcuts {
    // Position uses hundredths of a percent of the available screen space.
    record Pin(HelperAction action, String name, int x, int y, int size, int width) {}
    static final List<Pin> pins = new ArrayList<>();
    private InventoryShortcuts() {}

    static String encode() {
        return pins.stream().map(p -> "v3;" + p.action().name() + ";" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(p.name().getBytes(StandardCharsets.UTF_8)) + ";" + p.x() + ";" + p.y() + ";" + p.size() + ";" + p.width())
            .collect(java.util.stream.Collectors.joining(","));
    }

    static void load(String value) {
        pins.clear();
        for (String item : value.split(",")) {
            try {
                String[] parts = item.split(";", -1);
                boolean v3 = parts.length == 7 && parts[0].equals("v3");
                boolean v2 = parts.length == 6 && parts[0].equals("v2");
                if (!v3 && !v2 && parts.length != 5) continue;
                int start = v3 || v2 ? 1 : 0;
                int multiplier = v3 || v2 ? 1 : 100;
                int size = clamp(Integer.parseInt(parts[start + 4]), 50, 200);
                pins.add(new Pin(HelperAction.valueOf(parts[start]),
                    new String(Base64.getUrlDecoder().decode(parts[start + 1]), StandardCharsets.UTF_8),
                    clamp(Integer.parseInt(parts[start + 2]) * multiplier, 0, 10000),
                    clamp(Integer.parseInt(parts[start + 3]) * multiplier, 0, 10000), size,
                    v3 ? clamp(Integer.parseInt(parts[6]), 24, 300) : Math.max(24, 90 * size / 100)));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private static int clamp(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }
    static int pinWidth(Pin pin, int screenWidth) { return Math.min(screenWidth, Math.max(24, pin.width())); }
    static int pinHeight(Pin pin, int screenHeight) { return Math.min(screenHeight, Math.max(12, 20 * pin.size() / 100)); }
    static int pinX(Pin pin, int screenWidth) { return Math.round((screenWidth - pinWidth(pin, screenWidth)) * pin.x() / 10000.0F); }
    static int pinY(Pin pin, int screenHeight) { return Math.round((screenHeight - pinHeight(pin, screenHeight)) * pin.y() / 10000.0F); }
    static Component label(Pin p) {
        String text = p.name().isBlank() ? p.action().label : p.name();
        return Component.literal(text).withColor(p.action().active() ? 0x66FFAA : 0xFFFFFF);
    }

    static void addButtons(ScreenEvent.Init.Post event, InventoryScreen screen) {
        for (Pin pin : pins) {
            int height = pinHeight(pin, screen.height);
            int width = pinWidth(pin, screen.width);
            int x = pinX(pin, screen.width);
            int y = pinY(pin, screen.height);
            Button button = Button.builder(label(pin), b -> {
                if (pin.action().isToggle()) {
                    pin.action().toggle();
                    b.setMessage(label(pin));
                } else pin.action().open(screen);
            }).bounds(x, y, width, height).tooltip(Tooltip.create(Component.literal(pin.action().label))).build();
            button.active = pin.action().available(Minecraft.getInstance());
            event.addListener(button);
        }
    }

}
