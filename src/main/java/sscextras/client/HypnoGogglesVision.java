package sscextras.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;
import sscextras.config.SscExtrasConfig;
import sscextras.items.goggles.HypnoGoggles;

/** A native animated sprite beneath the HUD; opacity belongs to the local client. */
public final class HypnoGogglesVision {
    private static final Identifier NORMAL = new Identifier("ssc-extras", "goggles/hypno_overlay");
    private static final Identifier CURSED = new Identifier("ssc-extras", "goggles/cursed_hypno_overlay");
    private HypnoGogglesVision() { }
    public static boolean active() {
        var client = MinecraftClient.getInstance();
        return client.player != null && client.player.isAlive() && !client.player.isSpectator()
                && client.getCameraEntity() == client.player && client.options.getPerspective().isFirstPerson()
                && HypnoGoggles.powered(HypnoGoggles.worn(client.player, false));
    }
    public static void render(DrawContext context, float delta) {
        if (!active()) return;
        var client = MinecraftClient.getInstance();
        boolean cursed = HypnoGoggles.worn(client.player, false).isOf(HypnoGoggles.CURSED);
        float opacity = SscExtrasConfig.hypnoGogglesOverlayOpacity();
        if (opacity <= 0) return;
        var sprite = client.getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).apply(cursed ? CURSED : NORMAL);
        int width = context.getScaledWindowWidth(), height = context.getScaledWindowHeight();
        int size = Math.max(width, height);
        context.drawSprite((width-size)/2, (height-size)/2, 0, size, size, sprite, 1, 1, 1, opacity);
    }
}
