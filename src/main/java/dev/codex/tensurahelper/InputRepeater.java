package dev.codex.tensurahelper;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Key;
import com.mojang.blaze3d.platform.InputConstants.Type;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Client-side toggle that queues clicks for one configured keyboard key or mouse button. */
public final class InputRepeater {
    private static final double[] PRESSES_PER_SECOND = {20.0, 15.0, 10.0, 5.0, 1.0, 0.5, 1.0 / 3.0};
    private static final String[] RATE_LABELS = {"20/1", "15/1", "10/1", "5/1", "1/1", "1/2", "1/3"};
    private static boolean active;
    private static double rateAccumulator;
    private static final List<KeyMapping> HELD_KEYS = new ArrayList<>();
    private static boolean justReleased;

    private InputRepeater() {}

    public static boolean isActive() {
        return active;
    }

    public static boolean hasInput() {
        return ModuleSettings.repeaterInputCode >= 0;
    }

    public static String rateLabel() {
        int index = Math.max(0, Math.min(RATE_LABELS.length - 1, ModuleSettings.repeaterRateIndex));
        return RATE_LABELS[index];
    }

    public static String inputLabel() {
        if (!hasInput()) return "Not set";
        InputConstants.Type type = ModuleSettings.repeaterUsesMouse ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM;
        return type.getOrCreate(ModuleSettings.repeaterInputCode).getDisplayName().getString();
    }

    public static boolean setInput(boolean mouse, int code) {
        if (ClientKeybinds.isInputRepeaterToggle(mouse, code)) return false;
        ModuleSettings.repeaterUsesMouse = mouse;
        ModuleSettings.repeaterInputCode = code;
        ModuleSettings.save();
        return true;
    }

    public static void adjustRate(int amount) {
        ModuleSettings.repeaterRateIndex = Math.max(0,
            Math.min(RATE_LABELS.length - 1, ModuleSettings.repeaterRateIndex + amount));
        ModuleSettings.save();
    }

    public static void toggle(Minecraft minecraft) {
        if (active) {
            active = false;
            rateAccumulator = 0;
            ClientMessages.send(minecraft, "Input Repeater OFF");
            return;
        }
        if (!hasInput()) {
            ClientMessages.send(minecraft, "Set a repeated input in Tensura Helper settings first.");
            return;
        }
        active = true;
        rateAccumulator = 0;
        ClientMessages.send(minecraft, "Input Repeater ON: " + inputLabel() + " at " + rateLabel());
    }

    public static void tick(Minecraft minecraft) {
        releaseHeldKeys();
        if (!active) return;
        if (minecraft.player == null || minecraft.getConnection() == null) {
            active = false;
            rateAccumulator = 0;
            return;
        }
        if (minecraft.screen != null || !hasInput()) return;

        rateAccumulator += PRESSES_PER_SECOND[Math.max(0,
            Math.min(PRESSES_PER_SECOND.length - 1, ModuleSettings.repeaterRateIndex))];
        if (rateAccumulator < 20.0) return;
        rateAccumulator -= 20.0;
        press(minecraft, ModuleSettings.repeaterUsesMouse, ModuleSettings.repeaterInputCode);
    }

    /** Sends a short press that also works with Tensura ability keys, which poll isDown(). */
    static void press(Minecraft minecraft, boolean mouse, int code) {
        Key key = (mouse ? Type.MOUSE : Type.KEYSYM).getOrCreate(code);
        KeyMapping.click(key);
        if (!justReleased) {
            for (KeyMapping mapping : minecraft.options.keyMappings) {
                if (mapping.getKey().equals(key) && mapping != minecraft.options.keyAttack
                    && mapping != minecraft.options.keyUse && mapping != minecraft.options.keyPickItem) {
                    mapping.setDown(true);
                    HELD_KEYS.add(mapping);
                }
            }
        }
    }

    private static void releaseHeldKeys() {
        justReleased = !HELD_KEYS.isEmpty();
        HELD_KEYS.forEach(mapping -> mapping.setDown(false));
        HELD_KEYS.clear();
    }
}
