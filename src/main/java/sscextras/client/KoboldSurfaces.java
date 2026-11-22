package sscextras.client;

import com.mojang.blaze3d.platform.GlStateManager;
import java.util.LinkedHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import net.minecraft.util.math.MathHelper;
import net.onixary.shapeShifterCurseFabric.util.FormTextureUtils;
import org.lwjgl.opengl.GL11;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.player.bodymorph.BodyMorphState;

/** The same pigment and painted eyes on the native skin and the authored Kobold UVs. */
public final class KoboldSurfaces {
    private static final int MAX = BodyMorphState.MAX_PROGRESS;
    private record Key(AbstractTexture skin, AbstractTexture atlas, int scales, int eyes, int eyeLift, boolean human) {}
    private record Pixels(int width, int height, int[] colors) {
        int at(int x, int y, int gridWidth, int gridHeight) {
            return colors[(y * height / gridHeight) * width + x * width / gridWidth];
        }
        static Pixels copy(NativeImage image) {
            return new Pixels(image.getWidth(), image.getHeight(), image.copyPixelsRgba());
        }
    }
    private static final LinkedHashMap<AbstractTexture, Pixels> SOURCES = new LinkedHashMap<>(16, .75f, true);
    private static final LinkedHashMap<Key, Identifier> SURFACES = new LinkedHashMap<>(32, .75f, true);

    private KoboldSurfaces() {}
    public static Identifier originalSkin(AbstractClientPlayerEntity player, Identifier skin) {
        var state = BodyMorphState.get(player);
        if (state.koboldScales() == 0 && state.koboldEyes() == 0
                || !KoboldMorph.original(FormTextureUtils.getPlayerForm_Render(player))
                || sscextras.entities.petrification.Petrification.replaceTexture(player)) return skin;
        var atlas = KoboldTextures.player(player, KoboldMorph.nearest(state.koboldBuild()));
        return texture(skin, atlas, state.koboldScales(), state.koboldEyes(), 0, true);
    }
    static Identifier texture(Identifier skin, Identifier atlas, int scales, int eyes, int eyeLift, boolean human) {
        if (human && scales == 0 && eyes == 0 && eyeLift == 0) return skin;
        if (!human && scales == MAX && eyes == MAX) return atlas;
        var manager = MinecraftClient.getInstance().getTextureManager();
        var key = new Key(manager.getTexture(skin), manager.getTexture(atlas), scales, eyes, eyeLift, human);
        var existing = SURFACES.get(key);
        if (existing != null) return existing;
        var skinPixels = pixels(key.skin);
        var atlasPixels = pixels(key.atlas);
        if (skinPixels == null || atlasPixels == null) return human ? skin : atlas;
        var image = paint(skinPixels, atlasPixels, scales / (float)MAX, eyes / (float)MAX, eyeLift, human);
        if (SURFACES.size() == 32) manager.destroyTexture(SURFACES.remove(SURFACES.keySet().iterator().next()));
        var id = manager.registerDynamicTexture("ssc_extras_kobold_surface", new NativeImageBackedTexture(image));
        SURFACES.put(key, id);
        return id;
    }
    private static Pixels pixels(AbstractTexture texture) {
        var known = SOURCES.get(texture);
        if (known != null) return known;
        Pixels pixels;
        if (texture instanceof NativeImageBackedTexture dynamic && dynamic.getImage() != null) {
            pixels = Pixels.copy(dynamic.getImage());
        } else {
            // Downloaded and legacy skins are already processed by Minecraft at this point.
            // Read a source once, including textures supplied by another skin loader.
            int binding = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
            int alignment = GlStateManager._getInteger(GL11.GL_PACK_ALIGNMENT);
            try {
                texture.bindTexture();
                int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
                int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                if (width == 0 || height == 0) return null;
                try (var image = new NativeImage(width, height, false)) {
                    image.loadFromTextureImage(0, false);
                    pixels = Pixels.copy(image);
                }
            } finally {
                GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, alignment);
                GlStateManager._bindTexture(binding);
            }
        }
        if (SOURCES.size() == 32) SOURCES.remove(SOURCES.keySet().iterator().next());
        SOURCES.put(texture, pixels);
        return pixels;
    }
    private static NativeImage paint(Pixels skin, Pixels atlas, float scales, float eyes, int eyeLift, boolean human) {
        // Four samples per vanilla texel retain the slit pupils of the authored 32-pixel face.
        int width = human ? (eyes > 0 || eyeLift > 0 ? Math.max(256, skin.width) : skin.width) : atlas.width;
        int height = human ? width * skin.height / skin.width : atlas.height;
        var result = new NativeImage(width, height, false);
        int pigment = atlas.at(0, 0, 128, 96);
        int complexion = ColorHelper.Argb.lerp(.5f, skin.at(9, 14, 64, 64), skin.at(14, 14, 64, 64));
        int skinLight = FormTextureUtils.getGreyScale(complexion), scaleLight = FormTextureUtils.getGreyScale(pigment);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int source, color, faceX, faceY;
            if (human) {
                source = skin.at(x, y, width, height);
                faceX = x * 256 / width - 32;
                faceY = y * 256 / height - 32;
                color = ColorHelper.Argb.lerp(scales, source, shade(pigment, source, skinLight));
            } else {
                source = atlas.at(x, y, width, height);
                int u = x * 128 / width, v = y * 96 / height;
                faceX = u - 96;
                faceY = v;
                color = ColorHelper.Argb.lerp(scales, shade(complexion, source, scaleLight), source);
            }
            // The two eye rectangles in the source face tile. Hair and hats have separate skin UVs.
            if (faceY >= 10 && faceY < 25 && (faceX >= 2 && faceX < 12 || faceX >= 20 && faceX < 30)) {
                // Both material passes put the eyes in the same place as the skull shortens.
                int skinFaceY = faceY + eyeLift;
                int bare = skin.at(32 + faceX, 32 + skinFaceY, 256, 256);
                boolean humanEye = skinFaceY / 4 == 4 && (faceX / 4 == 1 || faceX / 4 == 2 || faceX / 4 == 5 || faceX / 4 == 6);
                int base = humanEye ? bare : ColorHelper.Argb.lerp(scales, bare, shade(pigment, bare, skinLight));
                color = ColorHelper.Argb.lerp(eyes, base, atlas.at(96 + faceX, faceY, 128, 96));
            }
            result.setColor(x, y, source & 0xff000000 | color & 0x00ffffff);
        }
        return result;
    }
    private static int shade(int tone, int detail, int referenceLight) {
        int shift = (FormTextureUtils.getGreyScale(detail) - referenceLight) / 2;
        return 0xff000000 | (MathHelper.clamp((tone >> 16 & 255) + shift, 0, 255) << 16)
                | (MathHelper.clamp((tone >> 8 & 255) + shift, 0, 255) << 8) | MathHelper.clamp((tone & 255) + shift, 0, 255);
    }
    static void clear() {
        var manager = MinecraftClient.getInstance().getTextureManager();
        SURFACES.values().forEach(manager::destroyTexture);
        SURFACES.clear();
        SOURCES.clear();
    }
}
