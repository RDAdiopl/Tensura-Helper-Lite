package dev.codex.tensurahelper;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = TensuraHelper.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientKeybinds {
    private static final KeyMapping TOGGLE_MASS_NAMING = new KeyMapping(
        "key.tensurahelper.toggle_mass_naming", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");
    private static final KeyMapping TOGGLE_MASS_BREED = new KeyMapping(
        "key.tensurahelper.toggle_mass_breed", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");
    private static final KeyMapping OPEN_WARPS = new KeyMapping(
        "key.tensurahelper.open_warps", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");
    private static final KeyMapping OPEN_ENTITY_TRACKER = new KeyMapping(
        "key.tensurahelper.open_entity_tracker", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");
    private static final KeyMapping TOGGLE_INPUT_REPEATER = new KeyMapping(
        "key.tensurahelper.toggle_input_repeater", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");
    private static final KeyMapping TOGGLE_CHEST_COLLECTOR = new KeyMapping(
        "key.tensurahelper.toggle_chest_collector", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN,
        "key.categories.tensurahelper");

    private ClientKeybinds() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_MASS_NAMING);
        event.register(TOGGLE_MASS_BREED);
        event.register(OPEN_WARPS);
        event.register(OPEN_ENTITY_TRACKER);
        event.register(TOGGLE_INPUT_REPEATER);
        event.register(TOGGLE_CHEST_COLLECTOR);
    }

    public static void tick(Minecraft minecraft) {
        if (TOGGLE_CHEST_COLLECTOR.consumeClick() && minecraft.player != null && minecraft.screen == null) {
            ChestCollector.toggle(minecraft);
        }
        boolean pressed = TOGGLE_MASS_NAMING.consumeClick();
        if (pressed && minecraft.screen == null && minecraft.player != null) {
            MobNamingAutomation.setEnabled(minecraft, !ModuleSettings.massNaming);
        }
        if (TOGGLE_MASS_BREED.consumeClick() && minecraft.screen == null && minecraft.player != null) {
            ModuleSettings.massBreed = !ModuleSettings.massBreed;
            if (ModuleSettings.massBreed) AnimalBreeder.start();
            else AnimalBreeder.stop();
            ModuleSettings.save();
            ClientGameEvents.refreshMassBreed();
            ClientMessages.send(minecraft, "Mass Breed " + (ModuleSettings.massBreed ? "ON" : "OFF"));
        }
        if (OPEN_WARPS.consumeClick() && minecraft.screen == null && minecraft.player != null) {
            minecraft.setScreen(new WarpsScreen(null));
        }
        if (OPEN_ENTITY_TRACKER.consumeClick() && minecraft.screen == null && minecraft.player != null) {
            minecraft.setScreen(new EntityTrackerScreen(null));
        }

        if (TOGGLE_INPUT_REPEATER.consumeClick() && minecraft.player != null && minecraft.screen == null) {
            InputRepeater.toggle(minecraft);
        }

    }

    static boolean isInputRepeaterToggle(boolean mouse, int code) {
        InputConstants.Key candidate = (mouse ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM).getOrCreate(code);
        return TOGGLE_INPUT_REPEATER.getKey().equals(candidate);
    }


}

