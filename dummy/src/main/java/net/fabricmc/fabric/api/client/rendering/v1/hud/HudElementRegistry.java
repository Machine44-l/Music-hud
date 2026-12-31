package net.fabricmc.fabric.api.client.rendering.v1.hud;
public interface HudElementRegistry {
    static void addLast(net.minecraft.resources.ResourceLocation id, HudElement element) {}
    static void attachElementAfter(net.minecraft.resources.ResourceLocation targetId, net.minecraft.resources.ResourceLocation newId, HudElement element) {}
}
