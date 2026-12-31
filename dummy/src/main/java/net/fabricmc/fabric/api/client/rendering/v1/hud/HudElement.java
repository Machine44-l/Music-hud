package net.fabricmc.fabric.api.client.rendering.v1.hud;
public interface HudElement {
    void extractRenderState(net.minecraft.client.gui.GuiGraphics context, net.minecraft.client.DeltaTracker tickCounter);
}
