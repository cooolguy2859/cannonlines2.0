package dev.cannonlines;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;


public final class AutoReconnectScreen extends Screen {
    private final AutoReconnectManager manager;

    public AutoReconnectScreen(AutoReconnectManager manager) {
        super(Component.literal("CannonLines • Auto-Reconnect"));
        this.manager = manager;
    }

    @Override
    protected void init() {
        int center = this.width / 2;
        int top = this.height / 2;
        this.addRenderableWidget(Button.builder(
            Component.literal(manager.isEnabled() ? "Disable Auto-Reconnect" : "Enable Auto-Reconnect"),
            button -> {
                manager.toggle(this.minecraft);
                this.minecraft.gui.setScreen(new AutoReconnectScreen(manager));
            }
        ).bounds(center - 105, top - 8, 210, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Close"), button -> this.onClose())
            .bounds(center - 105, top + 20, 210, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float deltaTicks) {
        context.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 65, 0xFFFFFFFF);
        context.centeredText(this.font,
            Component.literal("Status: " + manager.getStatus()), this.width / 2, this.height / 2 - 42, 0xFFD8D8D8);
        context.centeredText(this.font,
            Component.literal("Server: " + manager.getServerName()), this.width / 2, this.height / 2 - 29, 0xFFAAAAAA);
        context.centeredText(this.font,
            Component.literal("Reconnect attempts: " + manager.getAttempts()), this.width / 2, this.height / 2 + 49, 0xFFAAAAAA);
        super.extractRenderState(context, mouseX, mouseY, deltaTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
