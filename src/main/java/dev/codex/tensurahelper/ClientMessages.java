package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** Shared styling and visibility control for Tensura Helper's in-game notices. */
public final class ClientMessages {
    private ClientMessages() {}

    public static void send(Minecraft minecraft, String text) {
        if (ModuleSettings.showMessages && minecraft.player != null) {
            minecraft.player.displayClientMessage(
                Component.literal("[Tensura Helper] " + text).setStyle(Style.EMPTY.withItalic(true))
                    .withColor(0x55DDEE), false);
        }
    }
}
