package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/** Uses the ordinary inventory swap and item-use interactions. */
final class AutoConsumables {
    private static Method playerData, magicule, maxMagicule;
    private static int cooldown, stage, delay, source, hotbar;
    private static boolean swapped;
    private static ItemStack original = ItemStack.EMPTY;
    private static String potion = "";
    private static LocalPlayer player;
    private AutoConsumables() {}

    private static double mpFraction(Minecraft mc) {
        try {
            if (playerData == null) {
                playerData = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages")
                    .getMethod("getExistenceFrom", LivingEntity.class);
                magicule = Class.forName("io.github.manasmods.tensura.storage.ep.IExistence").getMethod("getMagicule");
                maxMagicule = Class.forName("io.github.manasmods.tensura.util.EnergyHelper")
                    .getMethod("getMaxMagicule", LivingEntity.class);
            }
            double current = ((Number) magicule.invoke(playerData.invoke(null, mc.player))).doubleValue();
            double max = ((Number) maxMagicule.invoke(null, mc.player)).doubleValue();
            return max > 0 ? current / max : Double.NaN;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return Double.NaN; }
    }
    private static String id(ItemStack stack) {
        if (stack.isEmpty()) return "";
        var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key == null ? "" : key.toString();
    }
    private static int slot(int inventoryIndex) { return inventoryIndex < 9 ? 36 + inventoryIndex : inventoryIndex; }
    private static void swap(Minecraft mc, int menuSlot, int button) {
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, menuSlot, button, ClickType.SWAP, mc.player);
    }
    private static boolean allowedTotem(String id) {
        return FeatureSettings.allowUndying && id.equals("minecraft:totem_of_undying")
            || FeatureSettings.allowChance && (id.equals("chance_totem") || id.endsWith(":chance_totem"));
    }
    private static void totem(Minecraft mc, double hp) {
        if (!FeatureSettings.totems || !FeatureSettings.alwaysOffhand && hp > FeatureSettings.totemPercent / 100.0
            || allowedTotem(id(mc.player.getOffhandItem()))) return;
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (allowedTotem(id(inv.getItem(i)))) { swap(mc, slot(i), 40); cooldown = 10; return; }
        }
    }
    private static int findPotion(Minecraft mc, boolean full) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) {
            String id = id(inv.getItem(i));
            if (full ? id.equals("tensura:full_potion") :
                id.equals("tensura:low_arcane_potion") || id.equals("tensura:medium_arcane_potion")
                    || id.equals("tensura:high_arcane_potion")) return i;
        }
        return -1;
    }
    static void reset() {
        stage = delay = cooldown = 0; swapped = false; original = ItemStack.EMPTY; potion = "";
        player = null;
    }
    private static void restore(Minecraft mc) {
        ItemStack current = mc.player.getInventory().getItem(hotbar);
        if (swapped && (current.isEmpty() || id(current).equals(potion))
            && ItemStack.matches(mc.player.getInventory().getItem(source), original)) {
            swap(mc, slot(source), hotbar);
        }
        stage = 0; swapped = false; cooldown = 20;
    }
    static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) { reset(); return; }
        if (player != mc.player) {
            reset();
            player = mc.player;
        }
        if (mc.screen != null || mc.player.containerMenu != mc.player.inventoryMenu) return;
        if (!DungeonAccess.active(mc)) {
            if (stage != 0) restore(mc);
            return;
        }
        if (stage != 0) {
            if (delay-- > 0) return;
            if (stage == 1) {
                if (mc.player.getInventory().selected != hotbar || !id(mc.player.getMainHandItem()).equals(potion)) {
                    restore(mc); return;
                }
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                stage = 2; delay = 4;
            } else if (mc.player.isUsingItem() && delay > -80) {
                // Wait for the normal drinking animation and server response.
            } else restore(mc);
            return;
        }
        if (cooldown-- > 0 || mc.player.isUsingItem() || !mc.player.isAlive()) return;
        double hp = mc.player.getHealth() / mc.player.getMaxHealth();
        totem(mc, hp);
        if (cooldown > 0) return;
        boolean full = FeatureSettings.full && hp <= FeatureSettings.fullPercent / 100.0;
        if (!full && (!FeatureSettings.arcane || !(mpFraction(mc) <= FeatureSettings.arcanePercent / 100.0))) return;
        int index = findPotion(mc, full);
        if (index < 0 && full && FeatureSettings.arcane
            && mpFraction(mc) <= FeatureSettings.arcanePercent / 100.0) { full = false; index = findPotion(mc, false); }
        if (index < 0) { cooldown = 20; return; }
        // Keep the selected hotbar slot unchanged and restore its contents after drinking.
        hotbar = mc.player.getInventory().selected;
        source = index; potion = id(mc.player.getInventory().getItem(index));
        original = mc.player.getInventory().getItem(hotbar).copy();
        swapped = source != hotbar;
        if (swapped) swap(mc, slot(source), hotbar);
        stage = 1; delay = 2;
    }
}
