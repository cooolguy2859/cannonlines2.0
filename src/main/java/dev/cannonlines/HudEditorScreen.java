package dev.cannonlines;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag a panel to move it; scroll over it or use the buttons to resize it. Changes save at once. */
final class HudEditorScreen extends Screen {
    private final Map<Hud.Panel, Hud.Bounds> bounds = new EnumMap<>(Hud.Panel.class);
    private Hud.Panel selected = Hud.Panel.ENEMY;
    private boolean dragging;
    private int dragX;
    private int dragY;
    private double offsetX;
    private double offsetY;

    HudEditorScreen() {
        super(Component.literal("HUD Editor"));
    }

    @Override
    protected void init() {
        int center = width / 2;
        int row = height / 2;
        addRenderableWidget(Button.builder(Component.literal("Smaller"), b -> selected.setScale(selected.scale() - 10))
            .bounds(center - 102, row, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Bigger"), b -> selected.setScale(selected.scale() + 10))
            .bounds(center + 2, row, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Reset"), b -> selected.reset())
            .bounds(center - 102, row + 24, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
            .bounds(center + 2, row + 24, 100, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x66000000);
        graphics.centeredText(font, "Drag a panel to move it. Scroll over it to resize.", width / 2, height / 2 - 30, 0xFFFFFFFF);
        graphics.centeredText(font, "Selected: " + selected.title + " (" + selected.scale() + "%)", width / 2, height / 2 - 16, 0xFF70E0C0);
        for (Hud.Panel panel : Hud.Panel.values()) {
            Hud.Bounds b = Hud.draw(panel, graphics, minecraft);
            bounds.put(panel, b);
            if (panel == selected) graphics.outline(b.x() - 1, b.y() - 1, b.width() + 2, b.height() + 2, 0xFF70E0C0);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private Hud.Panel panelAt(double x, double y) {
        for (Map.Entry<Hud.Panel, Hud.Bounds> entry : bounds.entrySet()) {
            if (entry.getValue().contains(x, y)) return entry.getKey();
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        Hud.Panel panel = panelAt(click.x(), click.y());
        if (click.button() == 0 && panel != null) {
            selected = panel;
            Hud.Bounds b = bounds.get(panel);
            // Alerts are anchored by their bottom-right corner.
            dragX = panel == Hud.Panel.ALERTS ? b.x() + b.width() : b.x();
            dragY = panel == Hud.Panel.ALERTS ? b.y() + b.height() : b.y();
            offsetX = click.x() - dragX;
            offsetY = click.y() - dragY;
            dragging = true;
            return true;
        }
        return super.mouseClicked(click, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (!dragging) return super.mouseDragged(click, deltaX, deltaY);
        selected.moveTo((int) (click.x() - offsetX), (int) (click.y() - offsetY), width, height);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        dragging = false;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        Hud.Panel panel = panelAt(x, y);
        if (panel == null) return super.mouseScrolled(x, y, scrollX, scrollY);
        selected = panel;
        panel.setScale(panel.scale() + (scrollY > 0 ? 10 : -10));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
