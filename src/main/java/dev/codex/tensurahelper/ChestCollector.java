package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Collects from reachable chests using normal block interactions and inventory clicks. */
public final class ChestCollector {
    private static final Map<BlockPos, Integer> VISITED = new HashMap<>();
    private static final int CLICK_DELAY = 2;
    private static final int SETTLE_DELAY = 8;
    private static final int OPEN_DELAY = 5;
    private static final int EMPTY_WAIT = 20;
    private static final int MAX_PASSES = 3;
    private static boolean enabled;
    private static int ticks;
    private static int openDeadline;
    private static BlockPos chestPosition;
    private static AbstractContainerMenu activeMenu;
    private static int nextSlot;
    private static int menuOpenedAt;
    private static boolean sawItems;
    private static int nextActionAt;
    private static int settleUntil;
    private static int pass;

    private ChestCollector() {}

    public static boolean enabled() { return enabled; }

    /** Vanilla servers validate block interaction with one block of tolerance. */
    public static double maxRange(Minecraft minecraft) {
        return (minecraft.player == null ? 4.5 : minecraft.player.blockInteractionRange()) + 1.0;
    }

    public static double range(Minecraft minecraft) {
        double maximum = maxRange(minecraft);
        return ModuleSettings.chestCollectorRange < 0 ? maximum
            : Math.min(maximum, Math.max(1.0, ModuleSettings.chestCollectorRange));
    }

    public static void changeRange(Minecraft minecraft, double delta) {
        ModuleSettings.chestCollectorRange = Math.min(maxRange(minecraft), Math.max(1.0, range(minecraft) + delta));
        ModuleSettings.save();
    }

    public static void useMaxRange() {
        ModuleSettings.chestCollectorRange = -1;
        ModuleSettings.save();
    }

    public static void toggle(Minecraft minecraft) {
        if (!enabled && !DungeonAccess.active(minecraft)) {
            ClientMessages.send(minecraft, "Chest Collector is available only in Chaos Dungeon.");
            return;
        }
        enabled = !enabled;
        ClientMessages.send(minecraft, "Chest Collector " + (enabled ? "ON" : "OFF"));
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null || minecraft.gameMode == null) {
            enabled = false;
            reset();
            return;
        }
        if (!enabled || !DungeonAccess.active(minecraft)) {
            enabled = false;
            if (activeMenu != null && minecraft.player.containerMenu == activeMenu) minecraft.player.closeContainer();
            reset();
            return;
        }
        ticks++;
        if (activeMenu == null && openDeadline > ticks && chestPosition != null
            && minecraft.player.containerMenu != minecraft.player.inventoryMenu
            && (minecraft.screen == null || minecraft.screen instanceof MenuAccess<?> access
                && access.getMenu() == minecraft.player.containerMenu)) {
            startMenu(minecraft.player.containerMenu);
        }
        if (activeMenu != null) {
            if (minecraft.player.containerMenu != activeMenu) {
                activeMenu = null;
                openDeadline = 0;
                return;
            }
            if (minecraft.screen instanceof MenuAccess<?> access && access.getMenu() == activeMenu) {
                minecraft.setScreen(null);
            }
            if (ticks - menuOpenedAt > 600) {
                finishChest(minecraft);
                return;
            }
            if (ticks - menuOpenedAt < OPEN_DELAY || ticks < nextActionAt) return;
            if (settleUntil != 0) {
                if (ticks < settleUntil) return;
                settleUntil = 0;
                if (pass < MAX_PASSES && hasTransferableItems(minecraft, activeMenu)) {
                    pass++;
                    nextSlot = 0;
                } else {
                    finishChest(minecraft);
                    return;
                }
            }
            int chestSlots = activeMenu.slots.size();
            if (!sawItems) {
                for (int slot = 0; slot < chestSlots; slot++) {
                    if (isContainerSlot(minecraft, activeMenu.getSlot(slot)) && activeMenu.getSlot(slot).hasItem()) {
                        sawItems = true;
                        break;
                    }
                }
                if (!sawItems && ticks - menuOpenedAt < EMPTY_WAIT) return;
            }
            while (nextSlot < chestSlots && (!isContainerSlot(minecraft, activeMenu.getSlot(nextSlot))
                || !activeMenu.getSlot(nextSlot).hasItem() || !activeMenu.getSlot(nextSlot).mayPickup(minecraft.player)
                || findDestination(minecraft, activeMenu, activeMenu.getSlot(nextSlot).getItem()) < 0)) nextSlot++;
            if (nextSlot >= chestSlots) {
                settleUntil = ticks + SETTLE_DELAY;
                return;
            }
            click(minecraft, nextSlot++, ClickType.QUICK_MOVE);
            return;
        }
        if (openDeadline != 0) {
            if (minecraft.screen != null || ticks >= openDeadline) openDeadline = 0;
            return;
        }
        if (minecraft.screen != null || minecraft.player.isSpectator() || minecraft.player.isShiftKeyDown()
            || ticks % 5 != 0) return;
        VISITED.entrySet().removeIf(entry -> entry.getValue() <= ticks);
        BlockHitResult target = findChest(minecraft);
        if (target == null) return;
        chestPosition = target.getBlockPos().immutable();
        markVisited(minecraft, chestPosition);
        openDeadline = ticks + 100;
        minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND, target);
    }

    /** The client assigns containerMenu before firing the screen opening event. */
    public static boolean suppressScreen(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!enabled || !DungeonAccess.active(minecraft) || openDeadline == 0 || ticks >= openDeadline
            || !(screen instanceof MenuAccess<?> container)
            || minecraft.player.containerMenu != container.getMenu()
            || container.getMenu() == minecraft.player.inventoryMenu) return false;
        startMenu(container.getMenu());
        return true;
    }

    private static void startMenu(AbstractContainerMenu menu) {
        activeMenu = menu;
        openDeadline = 0;
        nextSlot = 0;
        nextActionAt = 0;
        settleUntil = 0;
        pass = 1;
        menuOpenedAt = ticks;
        sawItems = false;
    }

    private static void markVisited(Minecraft minecraft, BlockPos pos) {
        if (pos == null || minecraft.level == null) return;
        VISITED.put(pos, ticks + 200);
        var state = minecraft.level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            VISITED.put(pos.relative(ChestBlock.getConnectedDirection(state)).immutable(), ticks + 200);
        }
    }

    private static void finishChest(Minecraft minecraft) {
        markVisited(minecraft, chestPosition);
        if (minecraft.player.containerMenu == activeMenu) minecraft.player.closeContainer();
        activeMenu = null;
        chestPosition = null;
        openDeadline = 0;
        settleUntil = 0;
    }

    private static boolean isContainerSlot(Minecraft minecraft, Slot slot) {
        return slot.container != minecraft.player.getInventory();
    }

    private static int findDestination(Minecraft minecraft, AbstractContainerMenu menu, ItemStack stack) {
        int destination = -1;
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.getSlot(i);
            if (isContainerSlot(minecraft, slot) || !slot.mayPlace(stack)) continue;
            ItemStack existing = slot.getItem();
            if (existing.isEmpty()) {
                if (destination < 0) destination = i;
            } else if (ItemStack.isSameItemSameComponents(existing, stack)
                && existing.getCount() < slot.getMaxStackSize(stack)) {
                destination = i;
                break;
            }
        }
        return destination;
    }

    private static boolean hasTransferableItems(Minecraft minecraft, AbstractContainerMenu menu) {
        for (Slot slot : menu.slots) {
            if (isContainerSlot(minecraft, slot) && slot.hasItem() && slot.mayPickup(minecraft.player)
                && findDestination(minecraft, menu, slot.getItem()) >= 0) return true;
        }
        return false;
    }

    private static void click(Minecraft minecraft, int slot, ClickType type) {
        minecraft.gameMode.handleInventoryMouseClick(activeMenu.containerId, slot, 0, type, minecraft.player);
        nextActionAt = ticks + CLICK_DELAY;
    }

    private static BlockHitResult findChest(Minecraft minecraft) {
        Vec3 eye = minecraft.player.getEyePosition();
        double reach = range(minecraft);
        int radius = (int) Math.ceil(reach) + 1;
        BlockPos origin = BlockPos.containing(eye);
        BlockHitResult closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -radius, -radius),
                origin.offset(radius, radius, radius))) {
            if (!minecraft.level.hasChunkAt(pos) || !(minecraft.level.getBlockState(pos).getBlock() instanceof ChestBlock)) continue;
            if (VISITED.containsKey(pos)) continue;
            if (!minecraft.player.canInteractWithBlock(pos, 1.0) || new AABB(pos).distanceToSqr(eye) >= reach * reach) continue;
            BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
            if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) continue;
            double hitDistance = eye.distanceToSqr(hit.getLocation());
            if (hitDistance <= distance) {
                closest = hit;
                distance = hitDistance;
            }
        }
        return closest;
    }

    private static void reset() {
        VISITED.clear();
        ticks = 0;
        openDeadline = 0;
        activeMenu = null;
        nextSlot = 0;
        menuOpenedAt = 0;
        sawItems = false;
        nextActionAt = 0;
        settleUntil = 0;
        pass = 0;
        chestPosition = null;
    }
}
