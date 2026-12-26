package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Feeds nearby breed-ready animals using ordinary entity interactions. */
public final class AnimalBreeder {
    private static final double RANGE = 6.0;
    private static final int FEED_DELAY_TICKS = 5;
    private static final int STARTUP_WAIT_TICKS = 60;
    private static final int EMPTY_TIMEOUT_TICKS = 200;
    private static final int NO_ITEM_TIMEOUT_TICKS = 200;

    private static final Set<UUID> attempted = new HashSet<>();
    private static int delayTicks;
    private static int emptyTicks;
    private static int startupWaitTicks;
    private static int emptyHandTicks;
    private static String lastInteractedName = "";
    private static int screenSuppressionTicks;

    private AnimalBreeder() {}

    public static void start() {
        stop();
        startupWaitTicks = STARTUP_WAIT_TICKS;
    }

    public static void tick(Minecraft minecraft) {
        if (screenSuppressionTicks > 0) screenSuppressionTicks--;
        if (!ModuleSettings.massBreed) {
            stop();
            return;
        }
        if (minecraft.player == null || minecraft.gameMode == null || minecraft.level == null) {
            stop();
            ModuleSettings.massBreed = false;
            ClientGameEvents.refreshMassBreed();
            return;
        }
        // Use the inventory to arm/disarm the feature; actual feeding starts after it closes.
        if (minecraft.screen != null) return;
        if (startupWaitTicks > 0) {
            startupWaitTicks--;
            return;
        }
        if (!hasHeldItem(minecraft)) {
            if (++emptyHandTicks >= NO_ITEM_TIMEOUT_TICKS) {
                ModuleSettings.massBreed = false;
                ModuleSettings.save();
                ClientGameEvents.refreshMassBreed();
                stop();
                ClientMessages.send(minecraft, "Mass Breed stopped: both hands were empty for 10 seconds.");
                return;
            }
        } else {
            emptyHandTicks = 0;
        }
        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        Player player = minecraft.player;
        var animals = minecraft.level.getEntitiesOfClass(Animal.class,
            player.getBoundingBox().inflate(RANGE), animal -> animal.isAlive()
                && animal.canFallInLove() && !attempted.contains(animal.getUUID())
                && (animal.isFood(player.getMainHandItem()) || animal.isFood(player.getOffhandItem()))
                && animal.distanceToSqr(player) <= RANGE * RANGE);
        animals.sort(Comparator.comparingDouble(player::distanceToSqr));
        if (animals.isEmpty()) {
            if (++emptyTicks >= EMPTY_TIMEOUT_TICKS) {
                ModuleSettings.massBreed = false;
                ClientGameEvents.refreshMassBreed();
                stop();
            }
            return;
        }

        Animal target = animals.get(0);
        InteractionHand hand = foodHand(target, player);
        if (hand == null) {
            ModuleSettings.massBreed = false;
            ClientGameEvents.refreshMassBreed();
            stop();
            return;
        }

        emptyTicks = 0;
        attempted.add(target.getUUID());
        lastInteractedName = target.getName().getString();
        screenSuppressionTicks = 10;
        minecraft.gameMode.interact(player, target, hand);
        delayTicks = FEED_DELAY_TICKS;
    }

    public static boolean suppressInteractionScreen(Screen screen) {
        if (!ModuleSettings.massBreed || screenSuppressionTicks <= 0 || lastInteractedName.isBlank()) return false;
        if (!lastInteractedName.equalsIgnoreCase(screen.getTitle().getString())) return false;
        screenSuppressionTicks = 0;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) minecraft.player.closeContainer();
        return true;
    }

    public static void stop() {
        attempted.clear();
        delayTicks = 0;
        emptyTicks = 0;
        startupWaitTicks = 0;
        emptyHandTicks = 0;
        lastInteractedName = "";
        screenSuppressionTicks = 0;
    }

    private static boolean hasHeldItem(Minecraft minecraft) {
        Player player = minecraft.player;
        if (player == null || minecraft.level == null) return false;
        return !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty();
    }

    private static InteractionHand foodHand(Animal animal, Player player) {
        ItemStack mainHand = player.getMainHandItem();
        if (animal.isFood(mainHand)) return InteractionHand.MAIN_HAND;
        ItemStack offhand = player.getOffhandItem();
        if (animal.isFood(offhand)) return InteractionHand.OFF_HAND;
        return null;
    }
}
