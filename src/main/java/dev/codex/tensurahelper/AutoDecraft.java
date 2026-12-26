package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class AutoDecraft {
    private static final String MENU_CLASS = "io.github.manasmods.tensura.menu.UncraftingMenu";
    private static final int INPUT_MENU_SLOT = 0;
    private static final int SOURCE_MENU_SLOT = 45;
    private static final int SOURCE_INVENTORY_SLOT = 35;
    private static int activeContainer = -1;
    private static int abilitySlot = -1;
    private static int expectedCount;
    private static int startupDelayTicks;
    private static int waitTicks;
    private static int timeoutTicks;
    private static String skillId;
    private static ItemStack lockedItem = ItemStack.EMPTY;
    private static int cursorReturnSlot = -1;
    private static int cursorReturnContainer = -1;
    private static ItemStack cursorReturnExpected = ItemStack.EMPTY;
    private static boolean singleItemMode;
    private static Consumer<String> singleItemCompletion;
    private static String singleItemFailure;
    private static Phase phase = Phase.IDLE;

    private enum Phase {
        IDLE, PICKUP_SOURCE, INSERT_INPUT, RETURN_REMAINDER, WAIT_OUTPUT,
        WAIT_CONSUMED, WAIT_REOPEN, RELEASE_ABILITY, WAIT_MENU, RETURN_CURSOR
    }

    private AutoDecraft() {}

    public static void onToggle(boolean enabled) {
        startupDelayTicks = enabled ? 5 : 0;
    }





    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.gameMode == null) {
            if (singleItemMode) finishSingleItem("Player disconnected during decrafting.");
            else clearState();
            return;
        }
        if (phase == Phase.RETURN_CURSOR) {
            tickCursorReturn(minecraft);
            return;
        }
        if (!ModuleSettings.autoDecraft && !singleItemMode) {
            clearState();
            return;
        }
        if (startupDelayTicks > 0) {
            startupDelayTicks--;
            return;
        }

        AbstractContainerMenu menu = minecraft.player.containerMenu;
        boolean isUncrafting = minecraft.screen != null && menu != minecraft.player.inventoryMenu
            && menu.getClass().getName().equals(MENU_CLASS);

        if (!isUncrafting) {
            if (phase == Phase.WAIT_CONSUMED && menu == minecraft.player.inventoryMenu) {
                phase = Phase.WAIT_REOPEN;
                activeContainer = -1;
                waitTicks = 2;
                timeoutTicks = 0;
            }
            tickBetweenMenus(minecraft);
            return;
        }

        if (phase == Phase.WAIT_MENU || phase == Phase.RELEASE_ABILITY) {
            if (!skillMatches(menu) || !sourceMatches(minecraft, expectedCount) || !abilitySlotMatches(minecraft)) {
                disable("The source stack or active power changed.");
                return;
            }
            if (phase == Phase.RELEASE_ABILITY) invokeAbilityMethod("onAbilityReleased", abilitySlot);
            activeContainer = menu.containerId;
            phase = Phase.IDLE;
            waitTicks = 1;
        } else if (activeContainer != menu.containerId) {
            if (phase != Phase.IDLE && phase != Phase.WAIT_REOPEN) {
                disable("The decrafting menu changed unexpectedly.");
                return;
            }
            activeContainer = menu.containerId;
        }

        if (waitTicks > 0) {
            waitTicks--;
            return;
        }

        switch (phase) {
            case IDLE -> beginItem(minecraft, menu);
            case PICKUP_SOURCE -> insertInput(minecraft, menu);
            case INSERT_INPUT -> returnRemainder(minecraft, menu);
            case RETURN_REMAINDER -> waitForReturnedRemainder(minecraft, menu);
            case WAIT_OUTPUT -> takeOutput(minecraft, menu);
            case WAIT_CONSUMED -> finishItem(minecraft, menu);
            default -> { }
        }
    }

    private static void beginItem(Minecraft minecraft, AbstractContainerMenu menu) {
        Slot source = menu.getSlot(SOURCE_MENU_SLOT);
        if (!source.hasItem()) return;

        ItemStack offered = source.getItem();
        if (lockedItem.isEmpty()) {
            lockedItem = offered.copyWithCount(1);
            expectedCount = offered.getCount();
            skillId = getSkillId(menu);
            abilitySlot = findAbilitySlot(minecraft, menu);
            if (skillId == null) {
                disable("Could not identify the active Tensura power.");
                return;
            }
            if (abilitySlot < 0) {
                disable("Could not match this menu to an active Tensura power slot.");
                return;
            }
        } else if (!sourceMatches(minecraft, expectedCount) || !skillMatches(menu)) {
            disable("The item in inventory slot 9 changed; Auto Decraft stopped.");
            return;
        }

        if (!menu.getSlot(INPUT_MENU_SLOT).getItem().isEmpty() || !menu.getCarried().isEmpty()) {
            disable("The crafting input or cursor is occupied; Auto Decraft stopped.");
            return;
        }
        if (!menu.getSlot(INPUT_MENU_SLOT).mayPlace(offered)) {
            disable("The center input cannot accept this item right now; clear the output grid and try again.");
            return;
        }

        click(minecraft, menu.containerId, SOURCE_MENU_SLOT);
        phase = Phase.PICKUP_SOURCE;
        waitTicks = 3;
        timeoutTicks = 0;
    }

    private static void insertInput(Minecraft minecraft, AbstractContainerMenu menu) {
        ItemStack carried = menu.getCarried();
        if (!sameLockedItem(carried) || carried.getCount() != expectedCount
            || !menu.getSlot(SOURCE_MENU_SLOT).getItem().isEmpty()) {
            if (++timeoutTicks > 100) {
                disable("The saved inventory stack did not synchronize after pickup; Auto Decraft stopped.");
            }
            return;
        }
        if (!menu.getSlot(INPUT_MENU_SLOT).mayPlace(carried)) {
            disable("The center input rejected the item; Auto Decraft stopped.");
            return;
        }
        click(minecraft, menu.containerId, INPUT_MENU_SLOT);
        phase = Phase.INSERT_INPUT;
        waitTicks = 3;
        timeoutTicks = 0;
    }

    private static void returnRemainder(Minecraft minecraft, AbstractContainerMenu menu) {
        ItemStack input = menu.getSlot(INPUT_MENU_SLOT).getItem();
        ItemStack carried = menu.getCarried();
        if (!sameLockedItem(input) || input.getCount() != 1
            || (!carried.isEmpty() && (!sameLockedItem(carried) || carried.getCount() != expectedCount - 1))) {
            if (++timeoutTicks > 100) {
                disable("The center input did not synchronize after pickup; Auto Decraft stopped.");
            }
            return;
        }

        if (!carried.isEmpty()) {
            if (!menu.getSlot(SOURCE_MENU_SLOT).getItem().isEmpty()) {
                disable("Inventory slot 9 is occupied; Auto Decraft stopped.");
                return;
            }
            click(minecraft, menu.containerId, SOURCE_MENU_SLOT);
        }
        phase = Phase.RETURN_REMAINDER;
        waitTicks = 3;
        timeoutTicks = 0;
    }

    private static void waitForReturnedRemainder(Minecraft minecraft, AbstractContainerMenu menu) {
        int nextCount = expectedCount - 1;
        if (!menu.getCarried().isEmpty() || !sourceMatches(minecraft, nextCount)) {
            if (++timeoutTicks > 100) {
                disable("Inventory slot 9 did not synchronize the saved stack; Auto Decraft stopped.");
            }
            return;
        }
        expectedCount = nextCount;
        phase = Phase.WAIT_OUTPUT;
        timeoutTicks = 0;
    }

    private static void takeOutput(Minecraft minecraft, AbstractContainerMenu menu) {
        if (!sourceMatches(minecraft, expectedCount) || !skillMatches(menu)) {
            disable("The source stack or active power changed; Auto Decraft stopped.");
            return;
        }

        int output = findOutput(menu);
        if (output < 0) {
            if (++timeoutTicks > 100) disable("No uncrafting result appeared; Auto Decraft stopped.");
            return;
        }
        if (!fitsInInventory(minecraft, menu)) {
            disable("There is not enough inventory space for the returned parts.");
            return;
        }

        quickMove(minecraft, menu.containerId, output);
        phase = Phase.WAIT_CONSUMED;
        waitTicks = 2;
        timeoutTicks = 0;
    }

    private static void finishItem(Minecraft minecraft, AbstractContainerMenu menu) {
        if (!sourceMatches(minecraft, expectedCount) || !skillMatches(menu)) {
            disable("The source stack or active power changed; Auto Decraft stopped.");
            return;
        }
        if (!menu.getCarried().isEmpty()) {
            disable("An uncrafted result remained on the cursor; Auto Decraft stopped.");
            return;
        }
        if (!menu.getSlot(INPUT_MENU_SLOT).getItem().isEmpty()) {
            if (++timeoutTicks > 100) disable("The item was not consumed; Auto Decraft stopped.");
            return;
        }

        if (expectedCount <= 0) {
            minecraft.player.closeContainer();
            if (singleItemMode) finishSingleItem(null);
            else disable("All items in the saved stack have been decrafted.");
            return;
        }

        // Taking one result consumes the center item. Closing now lets Tensura return the
        // remaining decrafting results together instead of shift-clicking them individually.
        minecraft.player.closeContainer();
        phase = Phase.WAIT_REOPEN;
        activeContainer = -1;
        waitTicks = 2;
        timeoutTicks = 0;
    }

    private static void tickBetweenMenus(Minecraft minecraft) {
        switch (phase) {
            case WAIT_REOPEN -> {
                if (waitTicks > 0) {
                    waitTicks--;
                    return;
                }
                if (!sourceMatches(minecraft, expectedCount) || !abilitySlotMatches(minecraft)) {
                    disable("The saved item stack or active power changed; Auto Decraft stopped.");
                    return;
                }
                if (expectedCount <= 0) {
                    disable("All items in the saved stack have been decrafted.");
                    return;
                }
                if (abilitySlot < 0) {
                    disable("Could not safely reopen the menu through the active power.");
                    return;
                }
                if (!invokeAbilityMethod("onAbilityPressed", abilitySlot)) {
                    disable("Could not reopen the menu through the active power.");
                    return;
                }
                phase = Phase.RELEASE_ABILITY;
                waitTicks = 1;
            }
            case RELEASE_ABILITY -> {
                if (waitTicks > 0) {
                    waitTicks--;
                    return;
                }
                invokeAbilityMethod("onAbilityReleased", abilitySlot);
                phase = Phase.WAIT_MENU;
                timeoutTicks = 0;
            }
            case WAIT_MENU -> {
                if (++timeoutTicks > 100) disable("The active power did not reopen its menu.");
            }
            case IDLE -> { }
            default -> disable("The decrafting menu closed unexpectedly.");
        }
    }

    private static int findOutput(AbstractContainerMenu menu) {
        for (int slot = 10; slot <= 18; slot++) {
            if (!menu.getSlot(slot).getItem().isEmpty()) return slot;
        }
        return -1;
    }

    private static boolean sourceMatches(Minecraft minecraft, int count) {
        ItemStack source = minecraft.player.getInventory().getItem(SOURCE_INVENTORY_SLOT);
        if (count == 0) return source.isEmpty();
        return sameLockedItem(source) && source.getCount() == count;
    }

    private static boolean sameLockedItem(ItemStack stack) {
        return !lockedItem.isEmpty() && !stack.isEmpty()
            && ItemStack.isSameItemSameComponents(lockedItem, stack);
    }

    private static boolean skillMatches(AbstractContainerMenu menu) {
        return skillId != null && skillId.equals(getSkillId(menu));
    }

    private static String getSkillId(AbstractContainerMenu menu) {
        try {
            Object skill = menu.getClass().getMethod("getSkill").invoke(menu);
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Object id = skillType.getMethod("getRegistryName").invoke(skill);
            return id == null ? null : id.toString();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static int findAbilitySlot(Minecraft minecraft, AbstractContainerMenu menu) {
        try {
            Object wantedSkill = menu.getClass().getMethod("getSkill").invoke(menu);
            String wantedId = registryId(wantedSkill);
            if (wantedId.isEmpty()) return -1;
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Method getAbility = storages.getMethod("getAbilityFrom", net.minecraft.world.entity.LivingEntity.class);
            Object ability = getAbility.invoke(null, minecraft.player);
            Class<?> abilityType = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility");
            Method getAbilitySlot = abilityType.getMethod("getAbilitySlot", int.class);
            Class<?> slotType = Class.forName("io.github.manasmods.tensura.storage.ability.AbilitySlot");
            for (int index = 0; index < 3; index++) {
                Object slot = getAbilitySlot.invoke(ability, index);
                Object skill = slotType.getMethod("getSkill").invoke(slot);
                if (wantedId.equals(registryId(skill))) return index;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return -1;
    }

    private static boolean abilitySlotMatches(Minecraft minecraft) {
        if (abilitySlot < 0) return false;
        try {
            Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
            Method getAbility = storages.getMethod("getAbilityFrom", net.minecraft.world.entity.LivingEntity.class);
            Object ability = getAbility.invoke(null, minecraft.player);
            Class<?> abilityType = Class.forName("io.github.manasmods.tensura.storage.ability.IAbility");
            Object slot = abilityType.getMethod("getAbilitySlot", int.class).invoke(ability, abilitySlot);
            Class<?> slotType = Class.forName("io.github.manasmods.tensura.storage.ability.AbilitySlot");
            Object skill = slotType.getMethod("getSkill").invoke(slot);
            return skillId.equals(registryId(skill));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static String registryId(Object skill) {
        if (skill == null) return "";
        try {
            Class<?> skillType = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkill");
            Object id = skillType.getMethod("getRegistryName").invoke(skill);
            return id == null ? "" : id.toString();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "";
        }
    }

    private static boolean invokeAbilityMethod(String methodName, int slot) {
        try {
            Class<?> keybinds = Class.forName("io.github.manasmods.tensura.client.TensuraKeybinds");
            keybinds.getMethod(methodName, int.class).invoke(null, slot);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static boolean fitsInInventory(Minecraft minecraft, AbstractContainerMenu menu) {
        List<ItemStack> contents = new ArrayList<>(36);
        for (int index = 0; index < 36; index++) {
            contents.add(minecraft.player.getInventory().getItem(index).copy());
        }
        for (int slot = 10; slot <= 18; slot++) {
            ItemStack output = menu.getSlot(slot).getItem();
            if (!output.isEmpty() && !simulateAdd(contents, output.copy())) return false;
        }
        return true;
    }

    private static boolean simulateAdd(List<ItemStack> contents, ItemStack incoming) {
        for (ItemStack existing : contents) {
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, incoming)) continue;
            int capacity = Math.min(existing.getMaxStackSize(), incoming.getMaxStackSize()) - existing.getCount();
            int moved = Math.min(Math.max(capacity, 0), incoming.getCount());
            existing.grow(moved);
            incoming.shrink(moved);
            if (incoming.isEmpty()) return true;
        }
        for (int index = 0; index < contents.size(); index++) {
            if (!contents.get(index).isEmpty()) continue;
            int moved = Math.min(incoming.getMaxStackSize(), incoming.getCount());
            contents.set(index, incoming.copyWithCount(moved));
            incoming.shrink(moved);
            if (incoming.isEmpty()) return true;
        }
        return incoming.isEmpty();
    }

    private static void click(Minecraft minecraft, int containerId, int slot) {
        minecraft.gameMode.handleInventoryMouseClick(containerId, slot, 0, ClickType.PICKUP, minecraft.player);
    }

    private static void quickMove(Minecraft minecraft, int containerId, int slot) {
        minecraft.gameMode.handleInventoryMouseClick(containerId, slot, 0, ClickType.QUICK_MOVE, minecraft.player);
    }

    private static void disable(String message) {
        if (!singleItemMode) {
            ModuleSettings.autoDecraft = false;
            ModuleSettings.save();
            ClientGameEvents.refreshToggle();
        }
        singleItemFailure = message;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.gameMode != null
            && !minecraft.player.containerMenu.getCarried().isEmpty()
            && beginCursorReturn(minecraft)) {
            System.out.println("[Tensura Helper] Auto Decraft stopped: " + message
                + " Returning the cursor item to inventory before stopping.");
            return;
        }
        if (singleItemMode) {
            finishSingleItem(message);
            return;
        }
        clearState();
        System.out.println("[Tensura Helper] Auto Decraft stopped: " + message);
    }

    private static boolean beginCursorReturn(Minecraft minecraft) {
        AbstractContainerMenu menu = minecraft.player.containerMenu;
        ItemStack carried = menu.getCarried();
        int preferred = menu == minecraft.player.inventoryMenu ? SOURCE_INVENTORY_SLOT : SOURCE_MENU_SLOT;
        int target = -1;
        if (preferred < menu.slots.size() && canReceive(menu.getSlot(preferred), carried)) target = preferred;
        if (target < 0) {
            int first = menu == minecraft.player.inventoryMenu ? 0 : 19;
            for (int slot = first; slot < menu.slots.size(); slot++) {
                if (canReceive(menu.getSlot(slot), carried)) {
                    target = slot;
                    break;
                }
            }
        }
        if (target < 0) {
            System.out.println("[Tensura Helper] Cursor still holds an item; keep the menu open and place it manually.");
            return false;
        }
        ItemStack existing = menu.getSlot(target).getItem();
        cursorReturnExpected = existing.isEmpty() ? carried.copy() : existing.copyWithCount(existing.getCount() + carried.getCount());
        cursorReturnSlot = target;
        cursorReturnContainer = menu.containerId;
        phase = Phase.RETURN_CURSOR;
        waitTicks = 2;
        timeoutTicks = 0;
        click(minecraft, menu.containerId, target);
        return true;
    }

    private static void tickCursorReturn(Minecraft minecraft) {
        AbstractContainerMenu menu = minecraft.player.containerMenu;
        if (menu.containerId != cursorReturnContainer || cursorReturnSlot < 0 || cursorReturnSlot >= menu.slots.size()) {
            System.out.println("[Tensura Helper] Cursor return could not be confirmed; keep the menu open and place the item manually.");
            if (singleItemMode) finishSingleItem(singleItemFailure);
            else clearState();
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        ItemStack returned = menu.getSlot(cursorReturnSlot).getItem();
        if (menu.getCarried().isEmpty() && ItemStack.isSameItemSameComponents(cursorReturnExpected, returned)
            && cursorReturnExpected.getCount() == returned.getCount()) {
            System.out.println("[Tensura Helper] Auto Decraft stopped; cursor item returned to inventory.");
            if (singleItemMode) finishSingleItem(singleItemFailure);
            else clearState();
        } else if (++timeoutTicks > 100) {
            System.out.println("[Tensura Helper] Cursor return did not synchronize; keep the menu open and place it manually.");
            if (singleItemMode) finishSingleItem(singleItemFailure);
            else clearState();
        }
    }

    private static void finishSingleItem(String error) {
        Consumer<String> completion = singleItemCompletion;
        singleItemCompletion = null;
        singleItemMode = false;
        clearState();
        if (completion != null) completion.accept(error);
    }

    private static boolean canReceive(Slot slot, ItemStack carried) {
        if (!slot.mayPlace(carried)) return false;
        ItemStack existing = slot.getItem();
        if (existing.isEmpty()) return carried.getCount() <= slot.getMaxStackSize(carried);
        return ItemStack.isSameItemSameComponents(existing, carried)
            && existing.getCount() + carried.getCount() <= Math.min(existing.getMaxStackSize(), slot.getMaxStackSize(carried));
    }

    private static void clearState() {
        activeContainer = -1;
        abilitySlot = -1;
        expectedCount = 0;
        startupDelayTicks = 0;
        waitTicks = 0;
        timeoutTicks = 0;
        skillId = null;
        lockedItem = ItemStack.EMPTY;
        cursorReturnSlot = -1;
        cursorReturnContainer = -1;
        cursorReturnExpected = ItemStack.EMPTY;
        singleItemMode = false;
        singleItemCompletion = null;
        singleItemFailure = null;
        phase = Phase.IDLE;
    }
}
