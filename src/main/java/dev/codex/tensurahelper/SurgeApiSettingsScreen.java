package dev.codex.tensurahelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** Local entry screen for the personal, read-only surge API key. */
public final class SurgeApiSettingsScreen extends HelperScreen {
    private static final String KEY_PATTERN = "ta_[A-Za-z0-9_-]{43}";
    private final Screen parent;
    private EditBox keyField;

    public SurgeApiSettingsScreen(Screen parent) {
        super(Component.literal("Surge API"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        keyField = new EditBox(font, center - 132, height / 2 - 22, 264, 20, Component.literal("Personal API key"));
        keyField.setMaxLength(46);
        keyField.setValue(ModuleSettings.surgeApiKey);
        keyField.setHint(Component.literal("ta_…"));
        keyField.setFormatter((value, cursor) -> FormattedCharSequence.forward("•".repeat(value.length()), Style.EMPTY));
        addRenderableWidget(keyField);
        addRenderableWidget(Button.builder(Component.literal("Save & Connect"), button -> saveKey())
            .bounds(center - 132, height / 2 + 8, 128, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Clear Key"), button -> {
            keyField.setValue("");
            saveKey();
        }).bounds(center + 4, height / 2 + 8, 128, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> onClose())
            .bounds(center - 48, height / 2 + 40, 96, 20).build());
        setInitialFocus(keyField);
    }

    private void saveKey() {
        String key = keyField.getValue().trim();
        if (!key.isEmpty() && !key.matches(KEY_PATTERN)) {
            SurgeApiClient.setStatus("Key format is invalid");
            return;
        }
        ModuleSettings.surgeApiKey = key;
        ModuleSettings.save();
        SurgeApiClient.configurationChanged();
        if (!key.isEmpty() && Minecraft.getInstance().player == null) {
            SurgeApiClient.setStatus("Saved; connect to a server to update surge");
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 67, 0xFFE5F9FF);
        graphics.drawCenteredString(font, "Read-only personal API key; kept in local client config.",
            width / 2, height / 2 - 48, 0xFF9BC8D6);
        graphics.drawCenteredString(font, "Surge data refreshes once per minute while connected.",
            width / 2, height / 2 - 36, 0xFF9BC8D6);
        graphics.drawCenteredString(font, SurgeApiClient.status(), width / 2, height / 2 + 72, 0xFF73E8F4);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
