package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Displays the same maximum EP value used by Tensura's status screen. */
public final class BaseEpHud {
    private static Method maxEp;

    private BaseEpHud() {}

    public static String label() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "…";
        try {
            if (maxEp == null) maxEp = Class.forName("io.github.manasmods.tensura.util.EnergyHelper")
                .getMethod("getMaxEP", LivingEntity.class);
            double value = ((Number) maxEp.invoke(null, mc.player)).doubleValue();
            return Double.isFinite(value) && value >= 0 ? format(value) : "…";
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return "…";
        }
    }

    private static String format(double value) {
        double scaled = value;
        String suffix = "";
        if (value >= 1_000_000_000_000.0) { scaled /= 1_000_000_000_000.0; suffix = "t"; }
        else if (value >= 1_000_000_000.0) { scaled /= 1_000_000_000.0; suffix = "b"; }
        else if (value >= 1_000_000.0) { scaled /= 1_000_000.0; suffix = "m"; }
        else if (value >= 1_000.0) { scaled /= 1_000.0; suffix = "k"; }
        return new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(scaled) + suffix;
    }
}
